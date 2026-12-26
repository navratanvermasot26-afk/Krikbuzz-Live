"""Fan chat moderation using deterministic rules + Gemini safety verification."""

from __future__ import annotations

import json
import re
from pydantic import BaseModel

from .gemini_service import gemini_service


class ModerationRequest(BaseModel):
    """Chat message payload to moderate."""

    text: str
    userName: str = "Fan"


class ModerationResponse(BaseModel):
    """Moderation verdict."""

    allowed: bool
    reason: str
    source: str


_BLOCKED_PATTERNS = [
    re.compile(r"\b(fuck|shit|bitch|asshole|bastard|dick|cunt|whore|slut|motherfucker)\b", re.IGNORECASE),
    re.compile(r"\b(kill\s+yourself|kys|die\s+loser|i\s+will\s+kill|bomb\s+threat)\b", re.IGNORECASE),
    re.compile(r"\b(idiot|moron|stupid\s+cheater|scam|fixers?|match\s+is\s+fixed)\b", re.IGNORECASE),
    re.compile(r"\b(nigger|faggot|retard|chutiya|madarchod|behenchod|bhosdike)\b", re.IGNORECASE),
    re.compile(r"(https?://\S+|www\.\S+)", re.IGNORECASE),
]

_SYSTEM_INSTRUCTION = (
    "You are a live sports chat moderator. Decide whether a cricket fan chat message is safe and civil. "
    "Block hate speech, slurs, profanity, harassment, threats, spam/links, or personal attacks. "
    "Allow normal sports excitement, cheering, friendly banter, and match discussion. "
    'Respond strictly with compact JSON: {"allowed": true, "reason": "ok"} or '
    '{"allowed": false, "reason": "short explanation"}.'
)


def deterministic_moderate(text: str) -> tuple[bool, str]:
    """Fast local moderation rule set."""
    cleaned = text.strip()
    if not cleaned:
        return False, "Message cannot be empty."
    if len(cleaned) > 400:
        return False, "Message exceeds the 400-character limit."
    if re.search(r"(.)\1{9,}", cleaned):
        return False, "Spam-like repeated characters are not allowed."

    for pattern in _BLOCKED_PATTERNS:
        if pattern.search(cleaned):
            return False, "Message violates community guidelines (abusive language or disallowed links)."

    return True, "ok"


async def moderate_message(req: ModerationRequest) -> ModerationResponse:
    """Moderate chat text: deterministic gate first, then Gemini if configured."""
    allowed, reason = deterministic_moderate(req.text)
    if not allowed:
        return ModerationResponse(allowed=False, reason=reason, source="fallback")

    if gemini_service.is_configured:
        prompt = f'User "{req.userName}" posted: {req.text.strip()}'
        raw = await gemini_service.generate_text(
            prompt=prompt,
            system_instruction=_SYSTEM_INSTRUCTION,
            temperature=0.0,
            max_output_tokens=100,
        )
        if raw:
            try:
                match = re.search(r"\{.*\}", raw, re.DOTALL)
                if match:
                    data = json.loads(match.group(0))
                    is_allowed = bool(data.get("allowed", True))
                    ai_reason = str(data.get("reason", "ok"))
                    return ModerationResponse(
                        allowed=is_allowed,
                        reason=ai_reason if not is_allowed else "ok",
                        source="gemini",
                    )
            except Exception:
                pass

    return ModerationResponse(allowed=True, reason="ok", source="fallback")
