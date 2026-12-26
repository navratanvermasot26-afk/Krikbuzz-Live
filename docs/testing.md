# Krikbuzz Live — Testing Guide

## 1. Automated Test Suites

### Java Backend Unit & Integration Tests (JUnit 5 + Spring Boot Test)
Covers:
- Cricket scoring rules: legal/illegal balls (`WIDE`, `NO_BALL`), 6-ball over completion, wickets, innings transitions, match reset with monotonic `seq`.
- Health check, fan signup, duplicate signup conflict (`409`), seeded admin login, RBAC enforcement (`403` for fan on `/simulate`, `200` for admin).
- Prediction locking (`409` once over begins), duplicate prevention (`409`), exact/adjacent scoring (`+10`/`+3`/`0`), idempotent re-scoring, leaderboard updates.
- Chat moderation (`422`), rate limiting (`429` after 5 messages in 10s), unapproved message exclusion.
- Grounded Ask the Match fallback when AI service is unreachable.
- WebSocket reconnect replay (`?matchId=demo&since=N`) and duplicate prevention.

Run:
```bash
cd backend-java
mvn test
```

### Python AI Microservice Tests (`pytest`)
Covers:
- `GET /health`
- `POST /ai/commentary` (ball-only deterministic commentary)
- `POST /ai/moderate` (profanity/abuse rejection + clean cheer approval)
- `POST /ai/ask` (grounded score, top scorer, top bowler, and out-of-scope refusal)
- `POST /ai/innings-summary` (3 grounded highlights)

Run:
```bash
ai-service/.venv/bin/pytest -v tests/api_tests/test_ai_service.py
```

### Live End-to-End Integration Verification
Runs against live `:8080` Java + `:8001` Python processes:
```bash
ai-service/.venv/bin/python tests/api_tests/test_live_e2e.py
```

### WebSocket Zero-Gap Reconnect Test
Runs against live `:8080`:
```bash
ai-service/.venv/bin/python tests/websocket_tests/test_ws_reconnect.py
```

### 50-Client Simultaneous WebSocket Load Test
Connects 50 concurrent WebSocket clients, broadcasts live deliveries, verifies ordering, zero duplicates, `<1000ms` latency, and reconnect replay:
```bash
ai-service/.venv/bin/python tests/load_tests/ws_load_test.py
```

#### Observed Load Test Results (Localhost)
- **Simultaneous Clients**: `50`
- **Live Balls Broadcast**: `4` (`200` total deliveries)
- **Duplicates**: `0`
- **Ordering**: 100% strictly monotonic across all 50 clients
- **Reconnect Replay**: 10/10 reconnecting clients received all missed balls without gaps or duplicates
- **Latency**: `avg = 20.38 ms`, `p95 = 29.75 ms`, `max = 30.75 ms` (target `< 1000 ms`)

