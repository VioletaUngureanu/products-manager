# CosmeticManager — REST + WebSocket server

A tiny local server for the server-integration milestone. **No cloud services** — it runs on your
machine and stores products in a JSON file on disk.

## Run

```bash
cd server
npm install
npm start
```

The server listens on `http://0.0.0.0:3000`.

- From the **Android emulator**, reach it at `http://10.0.2.2:3000` (the emulator's alias for the
  host machine). The app is already configured to use that base URL.
- WebSocket endpoint: `ws://10.0.2.2:3000/ws`.

`npm run dev` restarts automatically on file changes.

## REST API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/products` | List all products |
| `GET` | `/products/:id` | One product |
| `POST` | `/products` | Create (server assigns the id) |
| `PATCH` | `/products/:id` | Update in place (same id) |
| `DELETE` | `/products/:id` | Delete by id |
| `GET` | `/health` | Liveness probe |

- The server **owns the id and `updatedAt`**; the client never sends an id on create.
- Send an **`Idempotency-Key`** header on writes so a replayed offline edit is applied once.
- `PATCH` may include `baseUpdatedAt`; if it is older than the server's copy the server answers
  **409** with the current product (Last-Write-Wins).
- Errors use a friendly envelope: `{ "error": { "code", "message" } }` — never a raw stack trace.
- Every operation is logged with a timestamp (server-logs criterion).

## WebSocket events

After any change the server broadcasts to all clients:

```json
{ "type": "created", "product": { ... } }
{ "type": "updated", "product": { ... } }
{ "type": "deleted", "id": 7 }
```

## Quick manual test

```bash
curl localhost:3000/products
curl -X POST localhost:3000/products -H 'Content-Type: application/json' \
  -d '{"name":"Test","category":"FACE","shelfLifeMonths":12}'
```
