"""WebSocket zero-gap reconnect replay verification against live Java server."""

from __future__ import annotations

import asyncio
import json
import os
import sys
import httpx
import websockets

BASE_HTTP = os.environ.get("KRIKBUZZ_URL", "http://localhost:8080")
BASE_WS = BASE_HTTP.replace("http://", "ws://").replace("https://", "wss://")
ADMIN_EMAIL = os.environ.get("ADMIN_EMAIL", "admin@krikbuzz.live")
ADMIN_PASSWORD = os.environ.get("ADMIN_PASSWORD", "admin123")


async def main() -> int:
    async with httpx.AsyncClient(base_url=BASE_HTTP, timeout=10.0) as client:
        login = await client.post("/api/auth/login", json={"email": ADMIN_EMAIL, "password": ADMIN_PASSWORD})
        login.raise_for_status()
        admin_token = login.json()["token"]
        headers = {"Authorization": f"Bearer {admin_token}"}

        match_before = (await client.get("/api/matches/demo")).json()
        since_seq = int(match_before["lastSeq"])

        # Trigger 3 immediate balls while client is disconnected
        pushed_seqs = []
        for _ in range(3):
            r = await client.post("/api/matches/demo/simulate", headers=headers)
            r.raise_for_status()
            pushed_seqs.append(int(r.json()["ball"]["seq"]))

    replayed = []
    live_seqs = []
    ws_url = f"{BASE_WS}/ws?matchId=demo&since={since_seq}"

    async with websockets.connect(ws_url) as ws:
        # Collect the 3 missed balls replayed on connect
        while len(replayed) < 3:
            raw = await asyncio.wait_for(ws.recv(), timeout=5.0)
            msg = json.loads(raw)
            if msg.get("type") == "ball":
                replayed.append(int(msg["seq"]))

        # Trigger 2 more live balls while connected
        async with httpx.AsyncClient(base_url=BASE_HTTP, timeout=10.0) as client:
            for _ in range(2):
                r = await client.post("/api/matches/demo/simulate", headers=headers)
                r.raise_for_status()
                live_seqs.append(int(r.json()["ball"]["seq"]))

        received_live = []
        while len(received_live) < 2:
            raw = await asyncio.wait_for(ws.recv(), timeout=5.0)
            msg = json.loads(raw)
            if msg.get("type") == "ball" and int(msg["seq"]) > replayed[-1]:
                received_live.append(int(msg["seq"]))

    all_seqs = replayed + received_live
    assert replayed == pushed_seqs, f"Expected replay {pushed_seqs}, got {replayed}"
    assert received_live == live_seqs, f"Expected live {live_seqs}, got {received_live}"
    assert len(all_seqs) == len(set(all_seqs)), f"Duplicate seq detected: {all_seqs}"
    assert all_seqs == sorted(all_seqs), f"Out-of-order seqs: {all_seqs}"

    print(f"PASS: WebSocket reconnect replayed {replayed} and streamed live {received_live} with 0 gaps/duplicates.")
    return 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
