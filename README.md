# Krikbuzz Live — AI-Powered Real-Time Cricket Match Centre

Production-quality full-stack live cricket application featuring an Apple-inspired UI, an authoritative Java 21 Spring Boot backend, native WebSockets with zero-gap sequence replay, Redis Pub/Sub scaling support, SQLite/PostgreSQL persistence, and a Python FastAPI AI microservice powered by Google Gemini (`gemini-2.5-flash`) with deterministic offline fallback.

## Project Structure

```
Krikbuzz-Live/
├── frontend/               # Vanilla HTML5, CSS3, ES6 JS, PWA manifest & Service Worker
├── backend-java/           # Java 21, Spring Boot 3.4, Spring Security, JPA, WebSocket, Redis
├── ai-service/             # Python FastAPI + google-genai (gemini-2.5-flash) + fallback
├── tests/
│   ├── api_tests/          # Python AI unit tests & full-stack E2E tests
│   ├── websocket_tests/    # Zero-gap reconnect verification
│   └── load_tests/         # 50-client concurrent WebSocket load test
├── docs/                   # Architecture, API specification, and testing docs
├── docker-compose.yml      # Full stack with PostgreSQL + Redis + AI + Java backend
├── start-local.sh          # One-command local launcher
└── .env.example            # Environment variable template
```

## Quick Start (Localhost)

### 1. Configure Environment
```bash
cp .env.example .env
# Optional: set GEMINI_API_KEY in .env (runs cleanly with deterministic fallback if omitted)
```

### 2. Start Python AI Microservice (`:8001`)
```bash
cd ai-service
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8001
```

### 3. Start Java 21 Backend & Frontend (`:8080`)
```bash
cd backend-java
mvn spring-boot:run
```

### 4. Localhost URLs
- **Application UI**: `http://localhost:8080`
- **Java API Health**: `http://localhost:8080/api/health`
- **Python AI Health**: `http://localhost:8001/health`

### Seeded Admin Credentials (Local Testing)
- **Email**: `admin@krikbuzz.live`
- **Password**: `admin123`

## Deployment (Docker Compose with PostgreSQL + Redis)
```bash
docker compose up --build
```
Configure `DATABASE_URL` (`postgres://...` or `jdbc:sqlite:...`), `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and `GEMINI_API_KEY` via environment variables.

## Documentation
- [Architecture & Scaling](docs/architecture.md)
- [API Documentation](docs/api-documentation.md)
- [Testing & Load Test Guide](docs/testing.md)
