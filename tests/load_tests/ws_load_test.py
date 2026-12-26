"""50-client simultaneous WebSocket load test + reconnect verification."""

from __future__ import annotations

import asyncio
import json
import os
import statistics
import sys
import time
from typing import Dict, List
import httpx
import websockets

BASE_HTTP = os.environ.get("KRIKBUZZ_URL", "http://localhost:8080")
BASE_WS = BASE_HTTP.replace("http://", "ws://").replace("https://", "wss://")
ADMIN_EMAIL = os.environ.get("ADMIN_EMAIL", "admin@krikbuzz.live")
ADMIN_PASSWORD = os.environ.get("ADMIN_PASSWORD", "admin123")
CLIENT_COUNT = int(os.environ.get("WS_LOAD_CLIENTS", "50"))
LIVE_BALLS = int(os.environ.get("WS_LOAD_BALLS", "4"))


async def run_client(
    idx: int,
    since_seq: int,
    expected_seqs: List[int],
    all_sent_event: asyncio.Event,
    ready_event: asyncio.Event,
    stop_event: asyncio.Event,
    results: Dict[int, dict],
) -> None:
    ws_url = f"{BASE_WS}/ws?matchId=demo&since={since_seq}"
    received: List[int] = []
    timings: Dict[int, float] = {}
    duplicates = 0
    seen = set()

    async with websockets.connect(ws_url, open_timeout=10) as ws:
        ready_event.set()
        while not stop_event.is_set():
            try:
                raw = await asyncio.wait_for(ws.recv(), timeout=0.25)
            except asyncio.TimeoutError:
                if all_sent_event.is_set() and expected_seqs and all(s in seen for s in expected_seqs):
                    break
                continue
            msg = json.loads(raw)
            if msg.get("type") == "ball":
                seq = int(msg["seq"])
                if seq in seen:
                    duplicates += 1
                else:
                    seen.add(seq)
                    received.append(seq)
                    timings[seq] = time.perf_counter()
                if all_sent_event.is_set() and expected_seqs and all(s in seen for s in expected_seqs):
                    break

    results[idx] = {
        "received": received,
        "timings": timings,
        "duplicates": duplicates,
    }


async def main() -> int:
    async with httpx.AsyncClient(base_url=BASE_HTTP, timeout=15.0) as client:
        login = await client.post("/api/auth/login", json={"email": ADMIN_EMAIL, "password": ADMIN_PASSWORD})
        login.raise_for_status()
        admin_token = login.json()["token"]
        headers = {"Authorization": f"Bearer {admin_token}"}

        match_state = (await client.get("/api/matches/demo")).json()
        start_seq = int(match_state["lastSeq"])

    expected_seqs: List[int] = []
    all_sent_event = asyncio.Event()
    ready_events = [asyncio.Event() for _ in range(CLIENT_COUNT)]
    stop_event = asyncio.Event()
    results: Dict[int, dict] = {}

    tasks = [
        asyncio.create_task(run_client(i, start_seq, expected_seqs, all_sent_event, ready_events[i], stop_event, results))
        for i in range(CLIENT_COUNT)
    ]

    await asyncio.wait_for(asyncio.gather(*(e.wait() for e in ready_events)), timeout=15.0)
    print(f"Connected {CLIENT_COUNT} simultaneous WebSocket clients (since={start_seq}).")

    publish_times: Dict[int, float] = {}
    async with httpx.AsyncClient(base_url=BASE_HTTP, timeout=15.0) as client:
        for _ in range(LIVE_BALLS):
            t0 = time.perf_counter()
            r = await client.post("/api/matches/demo/simulate", headers=headers)
            r.raise_for_status()
            seq = int(r.json()["ball"]["seq"])
            publish_times[seq] = t0
            expected_seqs.append(seq)
            await asyncio.sleep(0.15)
    all_sent_event.set()

    # Wait until all 50 clients finish receiving all expected balls (max 6s)
    deadline = time.perf_counter() + 6.0
    while time.perf_counter() < deadline:
        if len(results) == CLIENT_COUNT:
            break
        await asyncio.sleep(0.1)

    stop_event.set()
    await asyncio.gather(*tasks)

    # Verify all 50 clients
    all_latencies_ms: List[float] = []
    total_dups = 0
    for idx in range(CLIENT_COUNT):
        r = results[idx]
        total_dups += r["duplicates"]
        seqs = [s for s in r["received"] if s in publish_times]
        assert seqs == sorted(seqs), f"Client {idx} out-of-order seqs: {seqs}"
        for target_seq in expected_seqs:
            assert target_seq in r["timings"], f"Client {idx} missed ball seq={target_seq}"
            lat_ms = (r["timings"][target_seq] - publish_times[target_seq]) * 1000.0
            all_latencies_ms.append(lat_ms)

    assert total_dups == 0, f"Detected {total_dups} duplicate deliveries across 50 clients"

    # Reconnect subset of 10 clients with since = expected_seqs[0] and verify missed balls replay
    reconnect_since = expected_seqs[0]
    reconnect_expected = expected_seqs[1:]
    reconnect_results: Dict[int, dict] = {}
    rec_ready = [asyncio.Event() for _ in range(10)]
    rec_sent = asyncio.Event()
    rec_sent.set()
    rec_stop = asyncio.Event()
    rec_tasks = [
        asyncio.create_task(run_client(i, reconnect_since, reconnect_expected, rec_sent, rec_ready[i], rec_stop, reconnect_results))
        for i in range(10)
    ]
    rec_deadline = time.perf_counter() + 5.0
    while time.perf_counter() < rec_deadline and len(reconnect_results) < 10:
        await asyncio.sleep(0.1)
    rec_stop.set()
    await asyncio.gather(*rec_tasks)
    for i in range(10):
        got = [s for s in reconnect_results[i]["received"] if s in reconnect_expected]
        assert got == reconnect_expected, f"Reconnect client {i} expected {reconnect_expected}, got {got}"
        assert reconnect_results[i]["duplicates"] == 0

    max_lat = max(all_latencies_ms)
    avg_lat = statistics.mean(all_latencies_ms)
    p95_lat = statistics.quantiles(all_latencies_ms, n=20)[18] if len(all_latencies_ms) >= 20 else max_lat

    print(
        f"LOAD TEST PASSED: clients={CLIENT_COUNT}, balls={len(expected_seqs)}, "
        f"total_deliveries={len(all_latencies_ms)}, duplicates={total_dups}, "
        f"avg_latency_ms={avg_lat:.2f}, p95_latency_ms={p95_lat:.2f}, max_latency_ms={max_lat:.2f}"
    )
    assert max_lat < 1000.0, f"Max latency {max_lat:.2f}ms exceeded 1000ms target!"
    return 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
