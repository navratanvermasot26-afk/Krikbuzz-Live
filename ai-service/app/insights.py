"""AI innings summary generator producing a concise summary + 3 highlights."""

from __future__ import annotations

import json
import re
from typing import Any, Dict, List
from pydantic import BaseModel

from .gemini_service import gemini_service


class InningsSummaryRequest(BaseModel):
    """Fact sheet supplied by Java backend."""

    factSheet: Dict[str, Any]


class InningsSummaryResponse(BaseModel):
    """Grounded innings summary with exactly 3 bullet highlights."""

    summary: str
    highlights: List[str]
    source: str


_SYSTEM_INSTRUCTION = (
    "You are a cricket match analyst. Summarize ONLY the supplied live match factSheet JSON. "
    "Return strict JSON with keys 'summary' (1-2 sentences) and 'highlights' (an array of EXACTLY 3 concise strings). "
    "Never invent facts outside the JSON."
)


def deterministic_summary(fs: Dict[str, Any]) -> InningsSummaryResponse:
    """Build grounded summary and 3 highlights directly from fact sheet."""
    team = fs.get("battingTeam", "IND")
    bowling = fs.get("bowlingTeam", "AUS")
    runs = fs.get("runs", 0)
    wickets = fs.get("wickets", 0)
    overs = fs.get("overs", "0.0")
    rr = fs.get("runRate", 0.0)
    innings = fs.get("innings", 1)
    extras = fs.get("extras", 0)
    batters: List[Dict[str, Any]] = fs.get("batters", []) or []
    bowlers: List[Dict[str, Any]] = fs.get("bowlers", []) or []

    active_batters = [b for b in batters if b.get("balls", 0) > 0 or b.get("runs", 0) > 0]
    top_batter = max(active_batters, key=lambda b: b.get("runs", 0), default=None)
    top_bowler = max([bw for bw in bowlers if bw.get("balls", 0) > 0], key=lambda bw: (bw.get("wickets", 0), -bw.get("runsConceded", 0)), default=None)

    summary = (
        f"In Innings {innings}, {team} stand at {runs}/{wickets} after {overs} overs "
        f"against {bowling} at a run rate of {rr}."
    )
    h1 = f"Scoreboard pace: {team} scoring at {rr} runs per over with {extras} extra(s) conceded."
    if top_batter:
        h2 = (
            f"Batting standout: {top_batter['name']} leads with {top_batter['runs']} runs "
            f"off {top_batter['balls']} balls ({top_batter.get('fours', 0)}x4, {top_batter.get('sixes', 0)}x6)."
        )
    else:
        h2 = f"Crease update: {fs.get('striker', 'Openers')} and {fs.get('nonStriker', 'partner')} are building the innings."

    if top_bowler:
        h3 = (
            f"Bowling impact: {top_bowler['name']} has figures of "
            f"{top_bowler['wickets']}/{top_bowler['runsConceded']} in {top_bowler['overs']} overs."
        )
    else:
        h3 = f"Bowling unit: {bowling} are probing early lines as the innings gets underway."

    return InningsSummaryResponse(summary=summary, highlights=[h1, h2, h3], source="fallback")


async def generate_innings_summary(req: InningsSummaryRequest) -> InningsSummaryResponse:
    """Generate grounded innings summary + 3 highlights via Gemini or fallback."""
    if gemini_service.is_configured:
        prompt = f"FactSheet:\n{json.dumps(req.factSheet, ensure_ascii=False)}"
        raw = await gemini_service.generate_text(
            prompt=prompt,
            system_instruction=_SYSTEM_INSTRUCTION,
            temperature=0.1,
            max_output_tokens=260,
        )
        if raw:
            try:
                match = re.search(r"\{.*\}", raw, re.DOTALL)
                if match:
                    data = json.loads(match.group(0))
                    summary = str(data.get("summary", "")).strip()
                    highlights = [str(item).strip() for item in data.get("highlights", []) if str(item).strip()]
                    if summary and len(highlights) >= 3:
                        return InningsSummaryResponse(
                            summary=summary,
                            highlights=highlights[:3],
                            source="gemini",
                        )
            except Exception:
                pass

    return deterministic_summary(req.factSheet)
