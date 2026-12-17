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
    total_duration_ms: 5500
  });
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
    { ...fixture, schema: 'someone.else' },
    { ...fixture, sessions: [{ ...fixture.sessions[0], approved_moves: -3 }] },
    { not: 'a session' }
  ];
  for (const payload of cases) {
    const response = await fetch(`${baseUrl}/api/v1/sessions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    assert.equal(response.status, 400, JSON.stringify(payload));
    assert.match((await response.json()).error, /schema|version|field|mode|negative|payload/);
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
