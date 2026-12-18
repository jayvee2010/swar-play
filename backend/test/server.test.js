'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const { createServer } = require('../server');
const { SessionStore } = require('../lib/session-store');
const fixture = require('../fixtures/sample-export.json');

let directory;
let store;
let server;
let baseUrl;

test.before(async () => {
  directory = fs.mkdtempSync(path.join(os.tmpdir(), 'swarplay-server-'));
  store = new SessionStore({ filePath: path.join(directory, 'sessions.json') });
  server = createServer({ store });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

test.after(async () => {
  await new Promise((resolve) => server.close(resolve));
  fs.rmSync(directory, { recursive: true, force: true });
});

test.beforeEach(() => {
  store.clear();
});

test('GET /health reports the stored session count', async () => {
  const response = await fetch(`${baseUrl}/health`);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: 'ok', sessions: 0 });
});

test('POST accepts the app export document and GET lists it back', async () => {
  const posted = await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(fixture)
  });
  assert.equal(posted.status, 201);
  assert.deepEqual(await posted.json(), { added: 1, duplicates: 0, total: 1 });

  const listed = await fetch(`${baseUrl}/api/v1/sessions`);
  assert.equal(listed.status, 200);
  const body = await listed.json();
  assert.equal(body.total, 1);
  assert.equal(body.count, 1);
  assert.deepEqual(body.sessions[0], fixture.sessions[0]);
});

test('re-uploading the same export is idempotent', async () => {
  for (let attempt = 0; attempt < 2; attempt += 1) {
    await fetch(`${baseUrl}/api/v1/sessions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(fixture)
    });
  }
  const body = await (await fetch(`${baseUrl}/api/v1/sessions`)).json();
  assert.equal(body.total, 1);
});

test('POST accepts a single session entry', async () => {
  const response = await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(fixture.sessions[0])
  });
  assert.equal(response.status, 201);
  assert.deepEqual(await response.json(), { added: 1, duplicates: 0, total: 1 });
});

test('GET /summary aggregates every stored session', async () => {
  await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(fixture)
  });
  await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      ...fixture.sessions[0],
      id: 's2',
      mode: 'ACCESSIBILITY',
      started_at: 10_000,
      ended_at: 12_500,
      prompts_used: 1,
      approved_moves: 7
    })
  });

  const summary = await (await fetch(`${baseUrl}/api/v1/sessions/summary`)).json();
  assert.deepEqual(summary, {
    sessions: 2,
    prompts_used: 4,
    confirmed_cues: 4,
    skipped_cues: 2,
    uncertain_cues: 0,
    approved_moves: 11,
    completed_moves: 6,
    cancelled_moves: 2,
    total_duration_ms: 5500,
    by_mode: {
      ACCESSIBILITY: {
        sessions: 1,
        prompts_used: 1,
        confirmed_cues: 2,
        skipped_cues: 1,
        uncertain_cues: 0,
        approved_moves: 7,
        completed_moves: 3,
        cancelled_moves: 1,
        total_duration_ms: 2500
      },
      REHABILITATION: {
        sessions: 1,
        prompts_used: 3,
        confirmed_cues: 2,
        skipped_cues: 1,
        uncertain_cues: 0,
        approved_moves: 4,
        completed_moves: 3,
        cancelled_moves: 1,
        total_duration_ms: 3000
      }
    }
  });
});

test('GET filters by mode and time window and summary honours the same filters', async () => {
  const post = (session) => fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(session)
  });
  await post({ ...fixture.sessions[0], id: 'r1', mode: 'REHABILITATION', started_at: 0, ended_at: 100 });
  await post({ ...fixture.sessions[0], id: 'a1', mode: 'ACCESSIBILITY', started_at: 200, ended_at: 300 });
  await post({ ...fixture.sessions[0], id: 'r2', mode: 'REHABILITATION', started_at: 400, ended_at: 500 });

  const byMode = await (await fetch(`${baseUrl}/api/v1/sessions?mode=REHABILITATION`)).json();
  assert.deepEqual(byMode.sessions.map((entry) => entry.id), ['r2', 'r1']);
  assert.equal(byMode.count, 2);
  assert.equal(byMode.matched, 2);
  assert.equal(byMode.total, 3);

  const window = await (await fetch(`${baseUrl}/api/v1/sessions?since=250&limit=1`)).json();
  assert.deepEqual(window.sessions.map((entry) => entry.id), ['r2']);
  assert.equal(window.matched, 2);
  assert.equal(window.count, 1);

  const summary = await (await fetch(`${baseUrl}/api/v1/sessions/summary?mode=ACCESSIBILITY`)).json();
  assert.equal(summary.sessions, 1);
  assert.equal(summary.prompts_used, 3);
  assert.equal(summary.by_mode.REHABILITATION.sessions, 0);

  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?mode=THERAPY`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?since=abc`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?since=10&until=5`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions/summary?mode=THERAPY`)).status, 400);
});

test('GET /api/v1/sessions/daily groups by UTC day and honours filters', async () => {
  const hour = 3_600_000;
  const post = (session) => fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(session)
  });
  const dayOne = Date.UTC(2026, 11, 16, 10);
  const dayTwo = Date.UTC(2026, 11, 17, 10);
  await post({ ...fixture.sessions[0], id: 'd1', started_at: dayOne, ended_at: dayOne + hour });
  await post({ ...fixture.sessions[0], id: 'd2', mode: 'ACCESSIBILITY', started_at: dayOne + 2 * hour, ended_at: dayOne + 3 * hour });
  await post({ ...fixture.sessions[0], id: 'd3', started_at: dayTwo, ended_at: dayTwo + hour });
  await post({ ...fixture.sessions[0], id: 'd4', started_at: dayTwo + 2 * hour, ended_at: dayTwo + 3 * hour });

  const all = await (await fetch(`${baseUrl}/api/v1/sessions/daily`)).json();
  assert.deepEqual(all.days.map((d) => d.date), ['2026-12-16', '2026-12-17']);
  assert.deepEqual(all.days.map((d) => d.sessions), [2, 2]);
  assert.equal(all.days[0].completed_moves, 6);
  assert.equal(all.days[0].cancelled_moves, 2);

  const rehab = await (await fetch(`${baseUrl}/api/v1/sessions/daily?mode=REHABILITATION`)).json();
  assert.deepEqual(rehab.days.map((d) => d.sessions), [1, 2]);

  const windowed = await (await fetch(`${baseUrl}/api/v1/sessions/daily?since=${dayTwo}`)).json();
  assert.deepEqual(windowed.days.map((d) => d.date), ['2026-12-17']);

  const refused = await fetch(`${baseUrl}/api/v1/sessions/daily`, { method: 'DELETE' });
  assert.equal(refused.status, 405);
  assert.equal(refused.headers.get('allow'), 'GET');
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions/daily?mode=THERAPY`)).status, 400);
});

test('GET / serves the dashboard page and rejects other methods', async () => {
  const response = await fetch(`${baseUrl}/`);
  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /text\/html/);
  const html = await response.text();
  assert.match(html, /SwarPlay session backend/);
  assert.match(html, /Daily activity/);
  assert.match(html, /api\/v1\/sessions\/daily/);

  const refused = await fetch(`${baseUrl}/`, { method: 'POST' });
  assert.equal(refused.status, 405);
  assert.equal(refused.headers.get('allow'), 'GET');
});

test('GET limit must be a positive integer within the allowed range', async () => {
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?limit=0`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?limit=abc`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?limit=501`)).status, 400);
  assert.equal((await fetch(`${baseUrl}/api/v1/sessions?limit=500`)).status, 200);
});

test('POST rejects payloads that break the schema', async () => {
  const cases = [
    { ...fixture, sessions: [{ ...fixture.sessions[0], package: 'com.example' }] },
    { ...fixture, version: 99 },
    { ...fixture, version: 1 },
    { ...fixture, schema: 'someone.else' },
    { ...fixture, sessions: [{ ...fixture.sessions[0], approved_moves: -3 }] },
    { ...fixture, sessions: [{ ...fixture.sessions[0], completed_moves: 4, cancelled_moves: 1 }] },
    { not: 'a session' }
  ];
  for (const payload of cases) {
    const response = await fetch(`${baseUrl}/api/v1/sessions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    assert.equal(response.status, 400, JSON.stringify(payload));
    assert.match((await response.json()).error, /schema|version|field|mode|negative|exceed|payload/);
  }
  assert.equal((await (await fetch(`${baseUrl}/api/v1/sessions`)).json()).total, 0);
});

test('POST rejects a malformed JSON body', async () => {
  const response = await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: '{"schema":"swarplay.session-history",'
  });
  assert.equal(response.status, 400);
  assert.match((await response.json()).error, /not valid JSON/);
});

test('DELETE clears every stored session', async () => {
  await fetch(`${baseUrl}/api/v1/sessions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(fixture)
  });
  const deleted = await fetch(`${baseUrl}/api/v1/sessions`, { method: 'DELETE' });
  assert.deepEqual(await deleted.json(), { cleared: 1 });
  const body = await (await fetch(`${baseUrl}/api/v1/sessions`)).json();
  assert.equal(body.total, 0);
});

test('unknown routes return 404 and unsupported methods return 405', async () => {
  assert.equal((await fetch(`${baseUrl}/nope`)).status, 404);

  const response = await fetch(`${baseUrl}/api/v1/sessions`, { method: 'PUT' });
  assert.equal(response.status, 405);
  assert.equal(response.headers.get('allow'), 'GET, POST, DELETE');

  assert.equal((await fetch(`${baseUrl}/health`, { method: 'POST' })).status, 405);
});

test('an oversized body is rejected with 413', async () => {
  const smallStore = new SessionStore({});
  const smallServer = createServer({ store: smallStore, maxBodyBytes: 512 });
  await new Promise((resolve) => smallServer.listen(0, '127.0.0.1', resolve));
  try {
    const response = await fetch(`http://127.0.0.1:${smallServer.address().port}/api/v1/sessions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...fixture, padding: 'x'.repeat(2048) })
    });
    assert.equal(response.status, 413);
  } finally {
    await new Promise((resolve) => smallServer.close(resolve));
  }
});

async function withServer(options, run) {
  const scopedServer = createServer(options);
  await new Promise((resolve) => scopedServer.listen(0, '127.0.0.1', resolve));
  try {
    await run(`http://127.0.0.1:${scopedServer.address().port}`);
  } finally {
    await new Promise((resolve) => scopedServer.close(resolve));
  }
}

test('with a token configured, /api/v1/* requires a matching bearer token', async () => {
  await withServer({ store: new SessionStore({}), token: 'secret-token' }, async (url) => {
    assert.equal((await fetch(`${url}/health`)).status, 200);
    assert.equal((await fetch(`${url}/`)).status, 200);

    const denied = await fetch(`${url}/api/v1/sessions/summary`);
    assert.equal(denied.status, 401);
    assert.equal(denied.headers.get('www-authenticate'), 'Bearer');

    assert.equal((await fetch(`${url}/api/v1/sessions/daily`)).status, 401);

    const wrong = await fetch(`${url}/api/v1/sessions`, { headers: { Authorization: 'Bearer wrong' } });
    assert.equal(wrong.status, 401);

    const malformed = await fetch(`${url}/api/v1/sessions`, { headers: { Authorization: 'secret-token' } });
    assert.equal(malformed.status, 401);

    const posted = await fetch(`${url}/api/v1/sessions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer secret-token' },
      body: JSON.stringify(fixture)
    });
    assert.equal(posted.status, 201);

    const summary = await (await fetch(`${url}/api/v1/sessions/summary`, {
      headers: { Authorization: 'Bearer secret-token' }
    })).json();
    assert.equal(summary.sessions, 1);

    const cleared = await fetch(`${url}/api/v1/sessions`, {
      method: 'DELETE',
      headers: { Authorization: 'Bearer secret-token' }
    });
    assert.equal(cleared.status, 200);
  });
});

test('the request logger receives one line per request', async () => {
  const lines = [];
  await withServer({ store: new SessionStore({}), logger: (line) => lines.push(line) }, async (url) => {
    await fetch(`${url}/health`);
    await fetch(`${url}/nope`);
    for (let attempt = 0; attempt < 50 && lines.length < 2; attempt += 1) {
      await new Promise((resolve) => setTimeout(resolve, 10));
    }
  });
  assert.equal(lines.length, 2);
  assert.match(lines[0], /^GET \/health 200 \d+\.\dms$/);
  assert.match(lines[1], /^GET \/nope 404 \d+\.\dms$/);
});
