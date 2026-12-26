# Krikbuzz Live — System Architecture

## 1. High-Level Architecture

Krikbuzz Live is a three-tier, real-time cricket match centre where **Java 21 / Spring Boot 3.4** is the authoritative system of record for all match state, scoring rules, predictions, chat persistence, authentication, and WebSocket delivery, while **Python 3.11+ / FastAPI** acts as a stateless AI microservice powered by **Google Gemini (`gemini-2.5-flash`)** with deterministic offline fallbacks.

```
Browser (HTML5 / CSS3 / Vanilla JS / Native WebSocket)
   │  REST (JSON + Bearer JWT) & WebSocket (/ws?matchId=demo&since=N)
   ▼
Java 21 Spring Boot Backend (:8080)
   ├── Security (BCrypt + JWT + Role RBAC)
   ├── MatchEngineService + CricketScoringService (Serialized per match)
   ├── PredictionService (Lock on over start + idempotent over-end scoring)
   ├── ChatService (5 msg / 10s rate limiter + AI moderation gate)
   ├── MatchWebSocketHub (Zero-gap replay + buffer + deduplication)
   ├── EventBroadcaster (Local hub + Redis Pub/Sub multi-instance fanout)
   └── Database (SQLite WAL on localhost / PostgreSQL via DATABASE_URL)
         │  Internal HTTP JSON (timeouts + circuit-safe fallback)
         ▼
Python FastAPI AI Microservice (:8001)
   ├── /ai/commentary       (Ball-only input → 1-line commentary)
   ├── /ai/moderate         (Deterministic gate + Gemini safety check)
   ├── /ai/ask              (Grounded Q&A using DB factSheet, temp 0.1)
   └── /ai/innings-summary  (Summary + 3 grounded highlights)
```

## 2. Zero-Gap WebSocket Reconnect Algorithm

1. Client connects to `/ws?matchId=demo&since=<last_received_seq>`.
2. `MatchWebSocketHub.registerAndReplay()` registers a `MatchSession` in `replaying = true` state **before** querying the database, so any live event published concurrently is buffered in `session.replayBuffer`.
3. Persisted balls with `seq > since` are queried in ascending `seq` order and sent under the session's `ReentrantLock`, advancing `lastSentSeq` on every delivery.
4. Still under the session lock, buffered live events are drained; any ball with `seq <= lastSentSeq` is discarded to prevent duplicates, newer events are sent, and `replaying` transitions to `false`.
5. Every ball event is committed to SQLite/PostgreSQL **before** broadcasting (`TransactionTemplate`), ensuring reconnecting clients can always replay persisted events.

## 3. Redis Pub/Sub Multi-Instance Scaling

### Event Publishing
When `EventBroadcaster.publish()` runs after a transaction commits:
- It broadcasts immediately to local WebSocket sessions (`hub.broadcastLocal(...)`).
- It publishes a `RedisEnvelope` (`originInstanceId`, `matchId`, `type`, `seq`, `eventId`, `payload`) to Redis channel `krikbuzz:match:<matchId>`.

### Event Subscription & Duplicate Handling
- Every Java instance subscribes to pattern `krikbuzz:match:*` via `RedisMessageListenerContainer`.
- Upon receiving an envelope, the subscriber ignores messages whose `originInstanceId` matches its own UUID (already delivered locally).
- Remote envelopes are routed through `hub.broadcastLocal(...)`, where `MatchSession.markAndSendIfNew()` enforces both `seq <= lastSentSeq` gating for ball events and a bounded `512`-key `eventId` deduplication window.

### Redis Failure Handling
- If `REDIS_ENABLED=false` or the Redis server is unreachable/fails mid-run, `EventBroadcaster` logs a rate-limited warning (at most once per 60s) and continues serving all local WebSocket clients without interrupting match simulation, predictions, or chat.
- `RedisMessageListenerContainer` uses a non-fatal error handler and a 15-second recovery interval to reconnect automatically when Redis returns.

### Scaling Limitations
- **Simulator Leadership**: In a multi-instance deployment, only one instance should have `SIMULATOR_ENABLED=true` (or use a distributed lock) so multiple instances do not emit competing deliveries simultaneously.
- **SQLite vs PostgreSQL**: SQLite WAL supports single-host development cleanly (`maximumPoolSize=1`), whereas multi-instance deployments must configure `DATABASE_URL` to point to a shared PostgreSQL cluster.
- **In-Memory Chat Rate Limiter**: The 5-messages/10s sliding window in `ChatService` is per-JVM; multi-instance strict global rate limiting should migrate the sliding window counter to Redis `INCR`/`ZSET`.

## 4. AI Grounding & Offline Resilience

- **Ball-Only Commentary**: `/ai/commentary` receives strictly the current delivery fields and never blocks the live scoreboard (executed on Java's `@Async("aiTaskExecutor")` pool).
- **Grounded Q&A**: Java's `MatchFactSheetService` computes a real-time JSON fact sheet directly from JPA tables (`matches`, `player_stats`, `ball_events`). Python invokes `gemini-2.5-flash` with `temperature=0.1` and strict instructions to refuse any question outside the fact sheet.
- **Offline Fallback**: Both Python (`gemini_service.py`) and Java (`AiBridgeService.java`) implement deterministic fallbacks so commentary, chat moderation, grounded Q&A, and innings summaries stay operational even when `GEMINI_API_KEY` is absent or an AI call times out.
