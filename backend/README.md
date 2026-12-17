# SwarPlay session backend

A small, **zero-dependency** Node.js service that stores the privacy-minimal session exports
produced by the SwarPlay Android app and serves aggregate totals over HTTP.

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
npm test          # 22 tests, node:test, no dependencies to install
npm start         # http://127.0.0.1:8787
```

Requires Node 18 or newer. There is no `npm install` step: the service uses only `node:http`,
`node:fs` and `node:test`.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/health` | Liveness plus the stored session count |
| `GET` | `/api/v1/sessions?limit=N` | Stored sessions, **newest first** (default 100, max 500) |
| `GET` | `/api/v1/sessions/summary` | Aggregate totals across every stored session |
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
#  "uncertain_cues":0,"approved_moves":4,"total_duration_ms":3000}
```

### Response codes

- `200` / `201` — success
- `400` — schema violation or malformed JSON; **nothing is stored**
- `404` — unknown path
- `405` — unsupported method (an `Allow` header is returned)
- `413` — request body above 1 MB

Uploads are **idempotent**: sessions are de-duplicated by `id`, so re-posting the same export
reports `duplicates` instead of creating a second record.

## The shared schema

`fixtures/sample-export.json` is the contract fixture. It is byte-for-byte the document
produced by `SessionSummaryJson.write(...)` on the device and asserted by
`SessionSummaryJsonTest.writesTheVersionedContractDocument` in the Android test suite, so both
sides are pinned to the same format.

```json
{
  "schema": "swarplay.session-history",
  "version": 1,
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
      "approved_moves": 4
    }
  ]
}
```

Validation is deliberately strict: unknown session fields, missing fields, non-integer or
negative counters, an unknown `mode`, `ended_at < started_at` and an unsupported `schema` or
`version` are all rejected with `400`. Unknown **top-level** document keys are ignored so the
app can add metadata without breaking older services; changing a session field requires a
`version` bump on both sides.

Counts are engineering logs, not medical results.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8787` | Listening port |
| `SWARPLAY_STORE_PATH` | `backend/data/sessions.json` | JSON file used for persistence |

The store keeps at most 1000 sessions (oldest dropped) and is written atomically via a
temporary file plus rename. A corrupt store file makes startup fail loudly rather than
silently discarding history.

## Tests

```bash
npm test
```

`test/session-store.test.js` covers schema validation, payload shapes, de-duplication,
bounding, totals, persistence across restarts and corrupt-file handling.
`test/server.test.js` exercises the HTTP surface end to end: happy paths, idempotency,
aggregation, every rejection code, `404`/`405` and the body-size limit.

## Limitations

- **No authentication and no TLS.** It binds to `127.0.0.1` by default and is intended for a
  trusted local network. Do not expose it publicly without a real gateway in front of it.
- Storage is a single JSON file: no indexing, no concurrency control beyond one process, and
  no encryption at rest.
- Nothing it returns is a clinical measurement, and no clinical efficacy claim is made.
