"""AI and deterministic fallback ball-by-ball commentary generator."""

from __future__ import annotations

from typing import Optional
from pydantic import BaseModel

from .gemini_service import gemini_service


class CommentaryRequest(BaseModel):
    """Ball-only payload supplied by the Java backend."""

    seq: int
    innings: int
    over: int
    ballInOver: int
    batter: str
    bowler: str
    runs: int
    runsOffBat: int = 0
    extras: int = 0
    extraType: Optional[str] = None
    wicket: bool = False
    wicketType: Optional[str] = None
    dismissedBatter: Optional[str] = None
    battingTeam: str = "IND"
    bowlingTeam: str = "AUS"
    teamRuns: int = 0
    teamWickets: int = 0


class CommentaryResponse(BaseModel):
    """Generated one-line commentary response."""

    commentary: str
    source: str


_SYSTEM_INSTRUCTION = (
    "You are an elite live cricket television commentator. "
    "Write exactly ONE crisp, vivid commentary sentence (maximum 24 words) "
    "describing ONLY the current delivery provided in the input JSON. "
    "Do not invent scores, milestones, weather, pitch history, or events outside the payload. "
    "Output plain text only without quotes or markdown."
)


def deterministic_commentary(req: CommentaryRequest) -> str:
    """Generate varied, accurate one-line cricket commentary without external AI."""
    ball_label = f"{req.over}.{req.ballInOver}"
    idx = req.seq % 3

    if req.wicket:
        kind = (req.wicketType or "out").lower()
        victim = req.dismissedBatter or req.batter
        templates = [
            f"OUT at {ball_label}! {req.bowler} strikes — {victim} is {kind} as {req.bowlingTeam} celebrate.",
            f"Big breakthrough! {req.bowler} removes {victim} ({kind}), leaving {req.battingTeam} at {req.teamRuns}/{req.teamWickets}.",
            f"Wicket! {victim} walks back {kind} off {req.bowler} on {ball_label}.",
        ]
        return templates[idx]

    if req.extraType == "WIDE":
        if req.extras > 1:
            return f"Wide down the leg side by {req.bowler}, and they race through for {req.extras} extras."
        return f"Wide called against {req.bowler} — drifting just outside the tramline, one extra to {req.battingTeam}."

    if req.extraType == "NO_BALL":
        if req.runsOffBat >= 4:
            return f"No-ball by {req.bowler} and {req.batter} punishes it for {req.runsOffBat} plus the extra!"
        return f"Overstepped! No-ball from {req.bowler}; {req.runs} total runs added and a free hit awaits."

    if req.runsOffBat == 6:
        templates = [
            f"SIX! {req.batter} launches {req.bowler} deep into the stands over long-on!",
            f"Maximum! {req.batter} picks the length early and dispatches {req.bowler} over the rope.",
            f"Clean strike from {req.batter}! High and handsome for six off {req.bowler}.",
        ]
        return templates[idx]

    if req.runsOffBat == 4:
        templates = [
            f"FOUR! {req.batter} threads the gap through the covers off {req.bowler}.",
            f"Cracking boundary! {req.batter} leans into {req.bowler} and races it to the fence.",
            f"Shot! {req.batter} finds the boundary effortlessly off {req.bowler}.",
        ]
        return templates[idx]

    if req.runs == 0:
        templates = [
            f"Dot ball — {req.bowler} hits a tight line and {req.batter} defends solidly.",
            f"No run on {ball_label}; sharp delivery from {req.bowler}, neatly negotiated by {req.batter}.",
            f"Good discipline from {req.bowler}, keeping {req.batter} quiet with a dot.",
        ]
        return templates[idx]

    if req.runs == 1:
        return f"{req.batter} tucks {req.bowler} into the gap for a quick single."
    if req.runs == 2:
        return f"Well-placed by {req.batter} off {req.bowler}, pushing hard for two runs."
    return f"Great running between the wickets! {req.batter} collects {req.runs} runs off {req.bowler}."


async def generate_commentary(req: CommentaryRequest) -> CommentaryResponse:
    """Generate one-line commentary using Gemini with deterministic fallback."""
    prompt = (
        f"Ball {req.over}.{req.ballInOver} (Innings {req.innings}, seq {req.seq}): "
        f"{req.bowler} to {req.batter}. "
        f"Runs={req.runs}, RunsOffBat={req.runsOffBat}, Extras={req.extras} ({req.extraType or 'none'}), "
        f"Wicket={req.wicket} ({req.wicketType or 'none'}), "
        f"Score={req.battingTeam} {req.teamRuns}/{req.teamWickets}."
    )
    ai_text = await gemini_service.generate_text(
        prompt=prompt,
        system_instruction=_SYSTEM_INSTRUCTION,
        temperature=0.4,
        max_output_tokens=80,
    )
    if ai_text:
        first_line = ai_text.splitlines()[0].strip().strip('"').strip("'")
        if first_line:
            return CommentaryResponse(commentary=first_line, source="gemini")

    return CommentaryResponse(commentary=deterministic_commentary(req), source="fallback")
