# Krikbuzz Live — API Documentation

Base URL (Localhost): `http://localhost:8080`  
AI Microservice URL (Localhost): `http://localhost:8001`

---

## Java Backend Endpoints (`:8080`)

### Health
- **GET** `/api/health`
- **Response `200 OK`**:
  ```json
  {"status":"ok"}
  ```

### Authentication
- **POST** `/api/auth/signup`
  - **Request**:
    ```json
    {"email":"fan@example.com","password":"password123","name":"Fan"}
    ```
  - **Response `200 OK`**:
    ```json
    {"token":"JWT_TOKEN","user":{"id":1,"email":"fan@example.com","name":"Fan","role":"fan"}}
    ```
  - **Errors**: `400` validation error, `409` duplicate email. Public signup always assigns `"role": "fan"`.

- **POST** `/api/auth/login`
  - **Request**:
    ```json
    {"email":"fan@example.com","password":"password123"}
    ```
  - **Response `200 OK`**:
    ```json
    {"token":"JWT_TOKEN","user":{"id":1,"email":"fan@example.com","name":"Fan","role":"fan"}}
    ```
  - **Errors**: `401` invalid credentials.

### Matches & Ball History
- **GET** `/api/matches` — Returns available matches including always-live `demo` match.
- **GET** `/api/matches/{id}` — Returns full current scoreboard, batters, bowlers, and recent deliveries.
- **GET** `/api/matches/{id}/balls?since=0`
  - **Response `200 OK`**:
    ```json
    {"balls":[{"type":"ball","seq":1,"innings":1,"over":1,"ballInOver":1,"batter":"Rohit Sharma","bowler":"Mitchell Starc","runs":4,"commentary":"..."}]}
    ```

### Predictions (Bearer JWT Required)
- **POST** `/api/matches/{id}/predictions`
  - **Request**:
    ```json
    {"innings":1,"over":5,"bucket":"6-10"}
    ```
  - **Buckets**: `"0-5"`, `"6-10"`, `"11+"`.
  - **Scoring**: After 6th legal ball of the over — Exact: `10` pts, Adjacent: `3` pts, Other: `0` pts.
  - **Errors**: `401` unauthenticated, `409` over already started (locked) or duplicate prediction.
- **GET** `/api/matches/{id}/predictions` — Returns the authenticated user's prediction history.
- **GET** `/api/matches/{id}/leaderboard` — Returns ranked users (`rank`, `userId`, `name`, `totalPoints`, `correctPredictions`, `partialPredictions`, `totalPredictions`).

### Fan Chat (Bearer JWT Required for POST)
- **GET** `/api/matches/{id}/chat` — Returns latest 50 approved chat messages.
- **POST** `/api/matches/{id}/chat`
  - **Request**: `{"text":"What a fantastic shot!"}`
  - **Errors**: `401` unauthenticated, `422` rejected by AI/fallback moderation, `429` rate limit (>5 messages in 10 seconds).

### Ask the Match & AI Insights
- **POST** `/api/matches/{id}/ask`
  - **Request**: `{"question":"Who is the top scorer?"}`
  - **Response `200 OK`**: `{"answer":"Grounded answer from match data.","source":"gemini|fallback"}`
- **POST** `/api/matches/{id}/innings-summary`
  - **Response `200 OK`**: `{"summary":"...","highlights":["...","...","..."],"source":"gemini|fallback"}`

### Admin Simulation (`ROLE_ADMIN` Required)
- **POST** `/api/matches/{id}/simulate`
  - **Errors**: `401` unauthenticated, `403` when called by a `fan` user.

---

## WebSocket Protocol (`ws://localhost:8080/ws?matchId=demo&since=0`)

- **Ball Event**: `{"type":"ball","seq":1,"innings":1,"over":1,"ballInOver":1,"batter":"...","bowler":"...","runs":4,...,"matchState":{...}}`
- **Commentary Event**: `{"type":"commentary","seq":1,"matchId":"demo","commentary":"..."}`
- **Leaderboard Update**: `{"type":"leaderboard_update","matchId":"demo","seq":6,"leaderboard":[...]}`
- **Chat Message**: `{"type":"chat","id":1,"matchId":"demo","userId":2,"userName":"Fan","text":"...","createdAt":"..."}`

---

## Python AI Microservice Endpoints (`:8001`)

- **GET** `/health`
- **POST** `/ai/commentary`
- **POST** `/ai/moderate`
- **POST** `/ai/ask`
- **POST** `/ai/innings-summary`
