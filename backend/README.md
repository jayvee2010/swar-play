# SwarPlay session backend

A small, **zero-dependency** Node.js service that stores the privacy-minimal session exports
produced by the SwarPlay Android app and serves aggregates over HTTP — plus a built-in browser
dashboard for looking at them.

It exists so a session history can leave the phone in a controlled, inspectable format. It is
**not** a clinic platform: there are no accounts, no therapist workflows and no clinical
interpretation of anything it returns.

## Privacy model

The service accepts **aggregate counts and timings only**. The schema has no field for a
foreground package name, a per-prompt event log, capability scores, audio or video, so an
upload can never carry raw sensor recordings — matching the product invariant that raw camera
and microphone recordings are never persisted.

Session records are addressed by a random `id` generated on the device. Nothing identifies a
person.

## Quick start

```bash
cd backend
npm test          # 27 tests, node:test, no dependencies to install
npm start         # http://127.0.0.1:8787  (dashboard at http://127.0.0.1:8787/)
```

Requires Node 18 or newer. There is no `npm install` step: the service uses only `node:http`,
`node:fs`, `node:crypto` and `node:test`. Open `http://127.0.0.1:8787/` in a browser for a
dashboard of totals, a 14-day activity chart, per-mode breakdown and recent sessions.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | Browser dashboard (HTML, no external assets) |
| `GET` | `/health` | Liveness plus the stored session count — never requires a token |
| `GET` | `/api/v1/sessions` | Stored sessions, **newest first**. Query: `limit`, `mode`, `since`, `until` |
| `GET` | `/api/v1/sessions/summary` | Aggregate totals plus a per-mode breakdown. Same filters as above |
| `GET` | `/api/v1/sessions/daily` | Per-UTC-day aggregates, oldest first. Same filters as above |
| `POST` | `/api/v1/sessions` | Store an export document, an array of sessions, or one session |
| `DELETE` | `/api/v1/sessions` | Delete every stored session |

```bash
curl -s http://127.0.0.1:8787/health
# {"status":"ok","sessions":0}

curl -s -X POST http://127.0.0.1:8787/api/v1/sessions \
  -H 'Content-Type: application/json' \
  --data-binary @fixtures/sample-export.json
# {"added":1,"duplicates":0,"total":1}

curl -s http://127.0.0.1:8787/api/v1/sessions/summary
# {"sessions":1,"prompts_used":3,"confirmed_cues":2,"skipped_cues":1,
#  "uncertain_cues":0,"approved_moves":4,"completed_moves":3,"cancelled_moves":1,
#  "total_duration_ms":3000,"by_mode":{"ACCESSIBILITY":{...},"REHABILITATION":{...}}}
```

`approved_moves` counts moves the session policy approved for dispatch; `completed_moves`
and `cancelled_moves` are Android's reconciled gesture outcomes (`onCompleted` versus
`onCancelled`, refused dispatches or rejections after approval). A gesture still in flight
when the session stopped is approved but has no outcome yet, so
`completed_moves + cancelled_moves <= approved_moves`.

### Filters

`GET /api/v1/sessions`, `GET /api/v1/sessions/summary` and `GET /api/v1/sessions/daily`
accept:

| Parameter | Meaning |
| --- | --- |
| `limit` | Rows to return, 1–500 (default 100); only on `/sessions` |
| `mode` | `ACCESSIBILITY` or `REHABILITATION` |
| `since` | Keep sessions that **ended at or after** this millisecond timestamp |
| `until` | Keep sessions that **started at or before** this millisecond timestamp |

Invalid values (`mode=THERAPY`, `since=abc`, `since` after `until`) answer `400`. The listing
reports `count` (returned), `matched` (after filters, before `limit`) and `total` (all stored).
The daily series groups sessions by the **UTC date they started**, omits days without sessions
and returns `{ "days": [ { "date": "2026-12-18", "sessions": 2, ...totals } ] }` oldest first.

### Authentication

By default the service is **open** and binds to `127.0.0.1`. Set `SWARPLAY_API_TOKEN` to
require `Authorization: Bearer <token>` on every `/api/v1/*` route; `/health` and `/` stay
open. Tokens are compared in constant time. There is **no TLS** — terminate HTTPS in front of
the service (or use it only on a trusted local network) for anything beyond a prototype.

The Android app's **Backend sync** section sends the same `Authorization` header when a token
is entered there.

### Response codes

- `200` / `201` — success
- `400` — schema violation, bad filter or malformed JSON; **nothing is stored**
- `401` — missing or invalid bearer token (a token is configured); `WWW-Authenticate: Bearer`
- `404` — unknown path
- `405` — unsupported method
- `413` — request body above 1 MB

Uploads are **idempotent**: sessions are de-duplicated by `id`, so re-posting the same export
reports `duplicates` instead of creating a second record.

## The shared schema

`fixtures/sample-export.json` is the contract fixture. It is the document produced by
`SessionSummaryJson.write(...)` on the device and asserted byte-for-byte by
`SessionSummaryJsonTest.writesTheVersionedContractDocument` in the Android test suite, so both
sides are pinned to the same format.

```json
{
  "schema": "swarplay.session-history",
  "version": 2,
  "exported_at": 1765000000000,
  "sessions": [
    {
      "id": "s1",
      "mode": "REHABILITATION",
      "started_at": 1000,
      "ended_at": 4000,
      "prompts_used": 3,
      "confirmed_cues": 2,
      "skipped_cues": 1,
      "uncertain_cues": 0,
      "approved_moves": 4,
      "completed_moves": 3,
      "cancelled_moves": 1
    }
  ]
}
```

Version 2 added `completed_moves` and `cancelled_moves`; version 1 documents are rejected
with `400` rather than upgraded by guesswork.

Validation is deliberately strict: unknown session fields, missing fields, non-integer or
negative counters, `completed_moves + cancelled_moves > approved_moves`, an unknown `mode`,
`ended_at < started_at` and an unsupported `schema` or `version` are all rejected with `400`.
Unknown **top-level** document keys are ignored so the app can add metadata without breaking
older services; changing a session field requires a `version` bump on both sides.

Counts are engineering logs, not medical results.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8787` | Listening port |
| `SWARPLAY_STORE_PATH` | `backend/data/sessions.json` | JSON file used for persistence |
| `SWARPLAY_API_TOKEN` | _(unset)_ | When set, `/api/v1/*` requires `Authorization: Bearer <token>` |

The store keeps at most 1000 sessions (oldest dropped) and is written atomically via a
temporary file plus rename. A corrupt store file makes startup fail loudly rather than
silently discarding history. Each request is logged as one line
(`METHOD url status duration`), and `SIGINT`/`SIGTERM` shut the server down cleanly.

## Tests

```bash
npm test
```

`test/session-store.test.js` covers schema validation, payload shapes, de-duplication,
bounding, totals with per-mode breakdown, daily grouping, filters, persistence across restarts
and corrupt-file handling. `test/server.test.js` exercises the HTTP surface end to end: happy
paths, idempotency, aggregation, daily aggregation, filters, token auth (`401`), the dashboard,
request logging, every rejection code, `404`/`405` and the body-size limit.

## Limitations

- **No TLS.** Set `SWARPLAY_API_TOKEN` and put a real gateway in front before exposing it
  beyond a trusted local network.
- The token is a shared secret, not user accounts: anyone with it can read and delete all
  sessions.
- Storage is a single JSON file: no indexing, no concurrency control beyond one process, and
  no encryption at rest.
- Nothing it returns is a clinical measurement, and no clinical efficacy claim is made.
