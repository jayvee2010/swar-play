'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const {
  ValidationError,
  validateSession,
  parsePayload,
  totalsFor,
  dailyTotalsFor,
  SessionStore
} = require('../lib/session-store');
const fixture = require('../fixtures/sample-export.json');

const validSession = fixture.sessions[0];

function withTempStore(mutate, options = {}) {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'swarplay-store-'));
  const filePath = path.join(directory, 'sessions.json');
  try {
    return mutate(new SessionStore({ filePath, ...options }), filePath);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
}

function rejects(block, pattern) {
  assert.throws(block, (error) => {
    assert.ok(error instanceof ValidationError, `expected ValidationError, got ${error}`);
    assert.equal(error.status, 400);
    assert.match(error.message, pattern);
    return true;
  });
}

test('the app fixture satisfies the shared schema', () => {
  assert.equal(fixture.schema, 'swarplay.session-history');
  assert.equal(fixture.version, 2);
  assert.deepEqual(parsePayload(fixture), fixture.sessions);
});

test('validateSession rejects unknown, missing and mistyped fields', () => {
  rejects(() => validateSession({ ...validSession, package: 'com.example' }), /unknown field\(s\) package/);
  rejects(() => {
    const { prompts_used, ...without } = validSession;
    return validateSession(without);
  }, /missing field 'prompts_used'/);
  rejects(() => validateSession({ ...validSession, id: '' }), /'id' must be a non-empty string/);
  rejects(() => validateSession({ ...validSession, mode: 'THERAPY' }), /unknown mode 'THERAPY'/);
  rejects(() => validateSession({ ...validSession, prompts_used: 1.5 }), /'prompts_used' must be an integer/);
  rejects(() => validateSession({ ...validSession, approved_moves: -1 }), /'approved_moves' must not be negative/);
  rejects(() => validateSession({ ...validSession, completed_moves: -1 }), /'completed_moves' must not be negative/);
  rejects(() => validateSession({ ...validSession, cancelled_moves: 1.5 }), /'cancelled_moves' must be an integer/);
  rejects(
    () => validateSession({ ...validSession, completed_moves: 4, cancelled_moves: 1 }),
    /'completed_moves' plus 'cancelled_moves' must not exceed 'approved_moves'/
  );
  rejects(() => validateSession({ ...validSession, ended_at: 999 }), /'ended_at' must not precede 'started_at'/);
  rejects(() => validateSession(null), /must be a JSON object/);
});

test('parsePayload accepts a document, an array or a single session', () => {
  assert.deepEqual(parsePayload(fixture), fixture.sessions);
  assert.deepEqual(parsePayload(fixture.sessions), fixture.sessions);
  assert.deepEqual(parsePayload(validSession), [validSession]);
});

test('parsePayload rejects unsupported schema, version and shapes', () => {
  rejects(() => parsePayload({ ...fixture, schema: 'other.schema' }), /unsupported schema/);
  rejects(() => parsePayload({ ...fixture, version: 1 }), /unsupported version 1/);
  rejects(() => parsePayload({ ...fixture, version: 3 }), /unsupported version 3/);
  rejects(() => parsePayload({ sessions: [] }), /missing 'schema'/);
  rejects(() => parsePayload({ ...fixture, sessions: 'nope' }), /'sessions' must be an array/);
  rejects(() => parsePayload({ hello: 'world' }), /payload must be/);
  rejects(() => parsePayload('string'), /JSON object or array/);
});

test('store de-duplicates by session id', () => {
  withTempStore((store) => {
    assert.deepEqual(store.add(fixture.sessions), { added: 1, duplicates: 0, total: 1 });
    assert.deepEqual(store.add(fixture.sessions), { added: 0, duplicates: 1, total: 1 });
    assert.equal(store.size, 1);
  });
});

test('store lists newest first and honours the limit', () => {
  withTempStore((store) => {
    store.add(fixture.sessions);
    store.add([{ ...validSession, id: 's2' }]);
    assert.deepEqual(store.list(1).map((entry) => entry.id), ['s2']);
    assert.deepEqual(store.list().map((entry) => entry.id), ['s2', 's1']);
  });
});

test('store bounds the number of retained sessions', () => {
  withTempStore((store) => {
    for (let index = 0; index < 5; index += 1) {
      store.add([{ ...validSession, id: `s${index}` }]);
    }
    assert.equal(store.size, 3);
    assert.deepEqual(store.list().map((entry) => entry.id), ['s4', 's3', 's2']);
  }, { maxSessions: 3 });
});

test('totals aggregate every stored session and break them down by mode', () => {
  const totals = totalsFor([
    { ...validSession, id: 'a' },
    { ...validSession, id: 'b', prompts_used: 1, approved_moves: 9, started_at: 10, ended_at: 25 },
    { ...validSession, id: 'c', mode: 'ACCESSIBILITY', prompts_used: 0, confirmed_cues: 0, skipped_cues: 0, approved_moves: 5 }
  ]);
  const rehabilitation = {
    sessions: 2,
    prompts_used: 4,
    confirmed_cues: 4,
    skipped_cues: 2,
    uncertain_cues: 0,
    approved_moves: 13,
    completed_moves: 6,
    cancelled_moves: 2,
    total_duration_ms: 3015
  };
  const accessibility = {
    sessions: 1,
    prompts_used: 0,
    confirmed_cues: 0,
    skipped_cues: 0,
    uncertain_cues: 0,
    approved_moves: 5,
    completed_moves: 3,
    cancelled_moves: 1,
    total_duration_ms: 3000
  };
  assert.deepEqual(totals, {
    sessions: 3,
    prompts_used: 4,
    confirmed_cues: 4,
    skipped_cues: 2,
    uncertain_cues: 0,
    approved_moves: 18,
    completed_moves: 9,
    cancelled_moves: 3,
    total_duration_ms: 6015,
    by_mode: { ACCESSIBILITY: accessibility, REHABILITATION: rehabilitation }
  });
});

test('dailyTotalsFor groups sessions by UTC start date, oldest first', () => {
  const hour = 3_600_000;
  const days = dailyTotalsFor([
    { ...validSession, id: 'b', started_at: Date.UTC(2026, 11, 17, 23), ended_at: Date.UTC(2026, 11, 17, 23) + hour },
    { ...validSession, id: 'a', started_at: Date.UTC(2026, 11, 16, 9), ended_at: Date.UTC(2026, 11, 16, 9) + hour },
    {
      ...validSession, id: 'c', mode: 'ACCESSIBILITY', prompts_used: 0, confirmed_cues: 0,
      skipped_cues: 0, approved_moves: 5, started_at: Date.UTC(2026, 11, 17, 8),
      ended_at: Date.UTC(2026, 11, 17, 8) + hour
    }
  ]);
  assert.deepEqual(days.map((day) => day.date), ['2026-12-16', '2026-12-17']);
  assert.equal(days[0].sessions, 1);
  assert.equal(days[0].prompts_used, 3);
  assert.equal(days[0].completed_moves, 3);
  assert.equal(days[0].cancelled_moves, 1);
  assert.equal(days[0].total_duration_ms, hour);
  assert.equal(days[1].sessions, 2);
  assert.equal(days[1].prompts_used, 3);
  assert.equal(days[1].approved_moves, 9);
  assert.equal(days[1].completed_moves, 6);
  assert.equal(days[1].cancelled_moves, 2);
  assert.equal(days[1].total_duration_ms, 2 * hour);
  assert.deepEqual(dailyTotalsFor([]), []);
});

test('query filters by mode and time window', () => {
  withTempStore((store) => {
    store.add([
      { ...validSession, id: 'a', mode: 'ACCESSIBILITY', started_at: 0, ended_at: 100 },
      { ...validSession, id: 'b', mode: 'REHABILITATION', started_at: 200, ended_at: 300 },
      { ...validSession, id: 'c', mode: 'REHABILITATION', started_at: 400, ended_at: 500 }
    ]);
    assert.deepEqual(store.query({ mode: 'REHABILITATION' }).map((entry) => entry.id), ['c', 'b']);
    assert.deepEqual(store.query({ mode: 'ACCESSIBILITY' }).map((entry) => entry.id), ['a']);
    assert.deepEqual(store.query({ since: 250 }).map((entry) => entry.id), ['c', 'b']);
    assert.deepEqual(store.query({ until: 250 }).map((entry) => entry.id), ['b', 'a']);
    assert.deepEqual(store.query({ mode: 'REHABILITATION', since: 250, until: 450 }).map((entry) => entry.id), ['c', 'b']);
    assert.equal(store.totals({ mode: 'ACCESSIBILITY' }).sessions, 1);
    assert.equal(store.totals({ since: 250 }).sessions, 2);
  });
});

test('store persists across instances and reports totals after reload', () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'swarplay-store-'));
  const filePath = path.join(directory, 'sessions.json');
  try {
    new SessionStore({ filePath }).add(fixture.sessions);
    const reloaded = new SessionStore({ filePath });
    assert.equal(reloaded.size, 1);
    assert.deepEqual(reloaded.list()[0], validSession);
    assert.equal(reloaded.totals().prompts_used, 3);

    reloaded.clear();
    assert.equal(new SessionStore({ filePath }).size, 0);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
});

test('clear removes every session', () => {
  withTempStore((store) => {
    store.add(fixture.sessions);
    assert.equal(store.clear(), 1);
    assert.equal(store.size, 0);
    const zeros = {
      sessions: 0,
      prompts_used: 0,
      confirmed_cues: 0,
      skipped_cues: 0,
      uncertain_cues: 0,
      approved_moves: 0,
      completed_moves: 0,
      cancelled_moves: 0,
      total_duration_ms: 0
    };
    assert.deepEqual(store.totals(), { ...zeros, by_mode: { ACCESSIBILITY: zeros, REHABILITATION: zeros } });
  });
});

test('a corrupt store file fails loudly instead of losing data silently', () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'swarplay-store-'));
  const filePath = path.join(directory, 'sessions.json');
  try {
    fs.writeFileSync(filePath, '{"schema":"swarplay.session-history",', 'utf8');
    assert.throws(() => new SessionStore({ filePath }), /corrupt session store/);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
});
