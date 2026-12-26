"""Automated tests for the Python AI microservice (with deterministic fallback)."""

import sys
from pathlib import Path

from fastapi.testclient import TestClient

AI_ROOT = Path(__file__).resolve().parents[2] / "ai-service"
sys.path.insert(0, str(AI_ROOT))

from app.main import app  # noqa: E402

client = TestClient(app)

SAMPLE_FACT_SHEET = {
    "matchId": "demo",
    "title": "India vs Australia · T20 Live Showcase",
    "status": "LIVE",
    "innings": 1,
    "battingTeam": "IND",
    "bowlingTeam": "AUS",
    "runs": 128,
    "wickets": 3,
    "overs": "15.2",
    "legalBalls": 92,
    "runRate": 8.35,
    "extras": 6,
    "striker": "Virat Kohli",
    "nonStriker": "Suryakumar Yadav",
    "currentBowler": "Pat Cummins",
    "batters": [
        {"name": "Rohit Sharma", "team": "IND", "runs": 42, "balls": 26, "fours": 5, "sixes": 2, "strikeRate": 161.5, "out": True},
        {"name": "Virat Kohli", "team": "IND", "runs": 58, "balls": 36, "fours": 6, "sixes": 1, "strikeRate": 161.1, "out": False},
        {"name": "Suryakumar Yadav", "team": "IND", "runs": 22, "balls": 14, "fours": 2, "sixes": 1, "strikeRate": 157.1, "out": False},
    ],
    "bowlers": [
        {"name": "Mitchell Starc", "team": "AUS", "overs": "3.0", "balls": 18, "runsConceded": 32, "wickets": 1, "economy": 10.67},
        {"name": "Pat Cummins", "team": "AUS", "overs": "3.2", "balls": 20, "runsConceded": 24, "wickets": 2, "economy": 7.2},
    ],
    "recentBalls": [
        {"over": 15, "ballInOver": 2, "batter": "Virat Kohli", "bowler": "Pat Cummins", "runs": 4, "wicket": False}
    ],
}


def test_health():
    res = client.get("/health")
    assert res.status_code == 200
    data = res.json()
    assert data["status"] == "ok"
    assert data["model"] == "gemini-2.5-flash"


def test_commentary_ball_only():
    res = client.post(
        "/ai/commentary",
        json={
            "seq": 10,
            "innings": 1,
            "over": 2,
            "ballInOver": 4,
            "batter": "Virat Kohli",
            "bowler": "Mitchell Starc",
            "runs": 4,
            "runsOffBat": 4,
            "extras": 0,
            "wicket": False,
            "battingTeam": "IND",
            "bowlingTeam": "AUS",
            "teamRuns": 18,
            "teamWickets": 0,
        },
    )
    assert res.status_code == 200
    text = res.json()["commentary"]
    assert "Virat Kohli" in text or "Mitchell Starc" in text
    assert len(text) > 10


def test_moderation_blocks_abuse_and_allows_cheering():
    ok_res = client.post("/ai/moderate", json={"userName": "Fan", "text": "What a brilliant cover drive by Kohli!"})
    assert ok_res.status_code == 200
    assert ok_res.json()["allowed"] is True

    bad_res = client.post("/ai/moderate", json={"userName": "Troll", "text": "You are an asshole and total scam!"})
    assert bad_res.status_code == 200
    assert bad_res.json()["allowed"] is False


def test_ask_grounded_answers_and_refusal():
    score_res = client.post("/ai/ask", json={"question": "What is the current score?", "factSheet": SAMPLE_FACT_SHEET})
    assert score_res.status_code == 200
    assert "128/3" in score_res.json()["answer"]

    top_res = client.post("/ai/ask", json={"question": "Who is the top scorer?", "factSheet": SAMPLE_FACT_SHEET})
    assert "Virat Kohli" in top_res.json()["answer"]
    assert "58" in top_res.json()["answer"]

    bowler_res = client.post("/ai/ask", json={"question": "Who has taken the most wickets?", "factSheet": SAMPLE_FACT_SHEET})
    assert "Pat Cummins" in bowler_res.json()["answer"]

    refusal_res = client.post("/ai/ask", json={"question": "Who won the 2011 World Cup?", "factSheet": SAMPLE_FACT_SHEET})
    assert "not available" in refusal_res.json()["answer"].lower()


def test_innings_summary_returns_three_highlights():
    res = client.post("/ai/innings-summary", json={"factSheet": SAMPLE_FACT_SHEET})
    assert res.status_code == 200
    data = res.json()
    assert "128/3" in data["summary"]
    assert len(data["highlights"]) == 3
