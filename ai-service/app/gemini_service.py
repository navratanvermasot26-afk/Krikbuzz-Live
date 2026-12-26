"""Google Gemini API client wrapper with safe async timeouts and offline fallback."""

from __future__ import annotations

import asyncio
import logging
from typing import Optional

from google import genai
from google.genai import types

from .config import get_settings

logger = logging.getLogger("krikbuzz.ai.gemini")


class GeminiService:
    """Thin resilient wrapper over google-genai targeting gemini-2.5-flash."""

    def __init__(self) -> None:
        self.settings = get_settings()
        self._client: Optional[genai.Client] = None
        if self.settings.gemini_api_key and self.settings.gemini_api_key.strip():
            try:
                self._client = genai.Client(api_key=self.settings.gemini_api_key.strip())
            except Exception as exc:
                logger.warning("Failed to initialize Gemini client, using fallback: %s", exc)
                self._client = None

    @property
    def is_configured(self) -> bool:
        """Whether a Gemini client is ready for live calls."""
        return self._client is not None

    async def generate_text(
        self,
        prompt: str,
        system_instruction: str,
        temperature: float = 0.2,
        max_output_tokens: int = 300,
    ) -> Optional[str]:
        """Call Gemini asynchronously with timeout; return None on any failure."""
        if not self._client:
            return None

        def _invoke() -> str:
            response = self._client.models.generate_content(
                model=self.settings.gemini_model,
                contents=prompt,
                config=types.GenerateContentConfig(
                    system_instruction=system_instruction,
                    temperature=temperature,
                    max_output_tokens=max_output_tokens,
                ),
            )
            return (response.text or "").strip()

        try:
            text = await asyncio.wait_for(
                asyncio.to_thread(_invoke),
                timeout=self.settings.request_timeout_seconds,
            )
            return text or None
        except Exception as exc:
            logger.warning("Gemini call failed, falling back deterministically: %s", exc)
            return None


gemini_service = GeminiService()
