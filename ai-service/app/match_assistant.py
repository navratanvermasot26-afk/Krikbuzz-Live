"""Grounded Ask the Match Q&A service using fact sheet only (temperature 0.1)."""

from __future__ import annotations

import json
import re
from typing import Any, Dict, List
from pydantic import BaseModel

from .gemini_service import gemini_service


class AskRequest(BaseModel):
    """Question + database-derived match fact sheet from Java."""

    question: str
    factSheet: Dict[str, Any]


class AskResponse(BaseModel):
    """Grounded natural language answer."""

    answer: str
    source: str


_SYSTEM_INSTRUCTION = (
    "You are Krikbuzz Match Assistant, a strictly grounded live cricket Q&A assistant. "
    "You MUST answer ONLY using the JSON factSheet supplied in the user prompt. "
    "NEVER invent scores, player statistics, ball counts, player identities, historical records, or future predictions. "
    "If the factSheet does not contain enough information to answer the question, explicitly say: "
    "'That information is not available in the current live match data.' "
    "Keep answers concise, clear, and factual."
)


def _format_score(fs: Dict[str, Any]) -> str:
    team = fs.get("battingTeam", "IND")
    runs = fs.get("runs", 0)
    wickets = fs.get("wickets", 0)
    overs = fs.get("overs", "0.0")
    innings = fs.get("innings", 1)
    rr = fs.get("runRate", 0.0)
    target = fs.get("target")
    base = f"{team} is {runs}/{wickets} after {overs} overs in Innings {innings} (Run Rate: {rr})."
    if target:
        base += f" Target to win: {target}."
    return base


def deterministic_answer(question: str, fs: Dict[str, Any]) -> str:
    """Answer supported match-stats questions strictly from factSheet; refuse others."""
    q = question.strip().lower()
    batters: List[Dict[str, Any]] = fs.get("batters", []) or []
    bowlers: List[Dict[str, Any]] = fs.get("bowlers", []) or []
    recent: List[Dict[str, Any]] = fs.get("recentBalls", []) or []

    # Check if user asks about something clearly outside live match fact sheet
    out_of_scope_markers = [
        "world cup", "weather", "rain", "stadium capacity", "umpire", "toss", "2011", "2019", "2023",
        "ipl", "icc ranking", "who will win", "predict", "salary", "age", "birthday", "wife", "coach",
        "yesterday", "next match", "capital of", "president", "bitcoin", "stock",
    ]
    if any(marker in q for marker in out_of_scope_markers):
        return "That information is not available in the current live match data."

    # Check specific player mention in fact sheet
    for b in batters:
        name = str(b.get("name", ""))
        if name and name.lower() in q:
            status = "not out" if not b.get("out") else "out"
            return (
                f"{name} ({b.get('team', '')}) has scored {b.get('runs', 0)} runs off "
                f"{b.get('balls', 0)} balls ({b.get('fours', 0)} fours, {b.get('sixes', 0)} sixes, "
                f"SR {b.get('strikeRate', 0.0)}) and is currently {status}."
            )
    for bw in bowlers:
        name = str(bw.get("name", ""))
        if name and name.lower() in q:
            return (
                f"{name} ({bw.get('team', '')}) has bowled {bw.get('overs', '0.0')} overs, "
                f"conceding {bw.get('runsConceded', 0)} runs for {bw.get('wickets', 0)} wickets "
                f"(Economy: {bw.get('economy', 0.0)})."
            )

    if any(k in q for k in ["top scorer", "most runs", "highest scorer", "leading scorer", "best batter", "best batsman"]):
        active = [b for b in batters if b.get("balls", 0) > 0 or b.get("runs", 0) > 0]
        if not active:
            return "No runs have been scored yet in the current innings."
        max_runs = max(b.get("runs", 0) for b in active)
        leaders = [b for b in active if b.get("runs", 0) == max_runs]
        parts = [f"{b['name']} ({b['runs']} off {b['balls']} balls)" for b in leaders]
        prefix = "The top scorer is " if len(leaders) == 1 else "Top scorers (tied): "
        return prefix + ", ".join(parts) + "."

    if any(k in q for k in ["most wickets", "top bowler", "leading wicket", "best bowler", "highest wickets"]):
        active = [bw for bw in bowlers if bw.get("wickets", 0) > 0]
        if not active:
            return "No bowlers have taken a wicket yet in this match cycle."
        max_w = max(bw.get("wickets", 0) for bw in active)
        leaders = [bw for bw in active if bw.get("wickets", 0) == max_w]
        parts = [f"{bw['name']} ({bw['wickets']} wickets for {bw['runsConceded']} runs in {bw['overs']} overs)" for bw in leaders]
        return "Most wickets: " + ", ".join(parts) + "."

    if any(k in q for k in ["how many wickets", "wickets have fallen", "wickets down", "wickets lost"]):
        return (
            f"{fs.get('wickets', 0)} wicket(s) have fallen for {fs.get('battingTeam', 'IND')} "
            f"in Innings {fs.get('innings', 1)} ({fs.get('runs', 0)}/{fs.get('wickets', 0)} in {fs.get('overs', '0.0')} overs)."
        )

    if any(k in q for k in ["run rate", "crr", "rrr", "required rate"]):
        rr = fs.get("runRate", 0.0)
        rrr = fs.get("requiredRunRate")
        if rrr is not None:
            return f"The current run rate is {rr}, and the required run rate is {rrr}."
        return f"The current run rate is {rr} ({fs.get('runs', 0)} runs in {fs.get('overs', '0.0')} overs)."

    if any(k in q for k in ["current score", "score", "scorecard", "match status", "who is winning", "target"]):
        return _format_score(fs)

    if any(k in q for k in ["batter", "batsman", "batting", "crease", "striker", "bowler", "bowling"]):
        striker = fs.get("striker")
        non_striker = fs.get("nonStriker")
        bowler = fs.get("currentBowler")
        return (
            f"Currently at the crease: {striker or 'N/A'} (striker) and {non_striker or 'N/A'} (non-striker). "
            f"Current bowler: {bowler or 'N/A'}."
        )

    if any(k in q for k in ["extras", "wide", "no-ball", "no ball"]):
        return f"Total extras in the current innings: {fs.get('extras', 0)}."

    if any(k in q for k in ["recent", "last ball", "last delivery", "previous ball"]):
        if not recent:
            return "No deliveries have been bowled yet in the current innings."
        last = recent[-1]
        return (
            f"Last delivery ({last.get('over')}.{last.get('ballInOver')}): "
            f"{last.get('bowler')} to {last.get('batter')}, {last.get('runs')} run(s)"
            + (f", WICKET ({last.get('wicketType')})" if last.get("wicket") else "")
            + "."
        )

    if any(k in q for k in ["summarise", "summarize", "summary", "overview", "innings"]):
        active = [b for b in batters if b.get("balls", 0) > 0 or b.get("runs", 0) > 0]
        top_b = max(active, key=lambda x: x.get("runs", 0), default=None)
        top_bw = max([bw for bw in bowlers if bw.get("wickets", 0) > 0], key=lambda x: x.get("wickets", 0), default=None)
        summary = _format_score(fs)
        if top_b:
            summary += f" Top batter: {top_b['name']} ({top_b['runs']} off {top_b['balls']})."
        if top_bw:
            summary += f" Top bowler: {top_bw['name']} ({top_bw['wickets']}/{top_bw['runsConceded']})."
        return summary

    # Guardrail: if no live-match keyword matches, refuse rather than guessing
    if re.search(r"\b(score|runs?|overs?|wickets?|batter|bowler|match|team|ind|aus|rate|innings|extras)\b", q):
        return _format_score(fs)

    return "That information is not available in the current live match data."


async def answer_match_question(req: AskRequest) -> AskResponse:
    """Answer user's match question grounded strictly in Java's fact sheet."""
    if not req.question.strip():
        return AskResponse(answer="Please enter a question about the live match.", source="fallback")

    if gemini_service.is_configured:
        prompt = (
            "Live Match Fact Sheet (JSON):\n"
            f"{json.dumps(req.factSheet, ensure_ascii=False)}\n\n"
            f"User Question: {req.question.strip()}"
        )
        ai_answer = await gemini_service.generate_text(
            prompt=prompt,
            system_instruction=_SYSTEM_INSTRUCTION,
            temperature=0.1,
            max_output_tokens=220,
        )
        if ai_answer:
            return AskResponse(answer=ai_answer, source="gemini")

    return AskResponse(answer=deterministic_answer(req.question, req.factSheet), source="fallback")
