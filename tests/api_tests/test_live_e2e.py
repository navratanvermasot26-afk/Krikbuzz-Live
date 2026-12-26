"""End-to-end verification across running Java (:8080) and Python AI (:8001) services."""

from __future__ import annotations

import os
import sys
import time
import httpx

JAVA_URL = os.environ.get("KRIKBUZZ_URL", "http://localhost:8080")
AI_URL = os.environ.get("AI_SERVICE_URL", "http://localhost:8001")


def main() -> int:
    with httpx.Client(timeout=10.0) as client:
        # 1. Health checks
        jh = client.get(f"{JAVA_URL}/api/health")
        assert jh.status_code == 200 and jh.json() == {"status": "ok"}

        ah = client.get(f"{AI_URL}/health")
        assert ah.status_code == 200 and ah.json()["status"] == "ok"

        # 2. Signup fan & login admin
        email = f"e2e_{int(time.time() * 1000)}@example.com"
        su = client.post(f"{JAVA_URL}/api/auth/signup", json={"email": email, "password": "password123", "name": "E2E Fan"})
        assert su.status_code == 200
        fan_token = su.json()["token"]
        assert su.json()["user"]["role"] == "fan"

        adm = client.post(f"{JAVA_URL}/api/auth/login", json={"email": "admin@krikbuzz.live", "password": "admin123"})
        assert adm.status_code == 200
        admin_token = adm.json()["token"]

        # 3. RBAC check
        assert client.post(f"{JAVA_URL}/api/matches/demo/simulate", headers={"Authorization": f"Bearer {fan_token}"}).status_code == 403
        sim = client.post(f"{JAVA_URL}/api/matches/demo/simulate", headers={"Authorization": f"Bearer {admin_token}"})
        assert sim.status_code == 200
        seq = sim.json()["ball"]["seq"]

        # 4. Wait briefly for async Python AI commentary to attach to the ball
        time.sleep(1.0)
        balls = client.get(f"{JAVA_URL}/api/matches/demo/balls?since={max(0, seq - 1)}").json()["balls"]
        assert any(b["seq"] == seq and b.get("commentary") for b in balls), "Expected AI commentary persisted on ball"

        # 5. Chat moderation (422) & valid post (200)
        bad = client.post(
            f"{JAVA_URL}/api/matches/demo/chat",
            headers={"Authorization": f"Bearer {fan_token}"},
            json={"text": "you total idiot scam"},
        )
        assert bad.status_code == 422

        good = client.post(
            f"{JAVA_URL}/api/matches/demo/chat",
            headers={"Authorization": f"Bearer {fan_token}"},
            json={"text": "What an exciting contest!"},
        )
        assert good.status_code == 200

        # 6. Ask the Match grounded Q&A & Innings Summary
        ask = client.post(f"{JAVA_URL}/api/matches/demo/ask", json={"question": "What is the current score?"})
        assert ask.status_code == 200 and len(ask.json()["answer"]) > 5

        summary = client.post(f"{JAVA_URL}/api/matches/demo/innings-summary")
        assert summary.status_code == 200 and len(summary.json()["highlights"]) == 3

    print("PASS: End-to-end live integration verified successfully.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
