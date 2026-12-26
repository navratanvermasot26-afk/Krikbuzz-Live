"""FastAPI entry point for the Krikbuzz Live AI microservice."""

from __future__ import annotations

import logging
from fastapi import FastAPI

from .commentary import CommentaryRequest, CommentaryResponse, generate_commentary
from .config import get_settings
from .gemini_service import gemini_service
from .insights import InningsSummaryRequest, InningsSummaryResponse, generate_innings_summary
from .match_assistant import AskRequest, AskResponse, answer_match_question
from .moderation import ModerationRequest, ModerationResponse, moderate_message

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s - %(message)s",
)

settings = get_settings()

app = FastAPI(
    title="Krikbuzz Live AI Microservice",
    version="1.0.0",
    description="Gemini-powered cricket commentary, moderation, grounded Q&A, and innings insights with deterministic fallback.",
)


@app.get("/health")
async def health() -> dict:
    """Health check endpoint."""
    return {
        "status": "ok",
        "service": "krikbuzz-ai",
        "model": settings.gemini_model,
        "geminiConfigured": gemini_service.is_configured,
    }


@app.post("/ai/commentary", response_model=CommentaryResponse)
async def ai_commentary(req: CommentaryRequest) -> CommentaryResponse:
    """Generate one-line commentary using ball data only."""
    return await generate_commentary(req)


@app.post("/ai/moderate", response_model=ModerationResponse)
async def ai_moderate(req: ModerationRequest) -> ModerationResponse:
    """Moderate fan chat message before persistence."""
    return await moderate_message(req)


@app.post("/ai/ask", response_model=AskResponse)
async def ai_ask(req: AskRequest) -> AskResponse:
    """Answer user question grounded strictly in the supplied match fact sheet."""
    return await answer_match_question(req)


@app.post("/ai/innings-summary", response_model=InningsSummaryResponse)
async def ai_innings_summary(req: InningsSummaryRequest) -> InningsSummaryResponse:
    """Generate an innings summary with three grounded highlights."""
    return await generate_innings_summary(req)
