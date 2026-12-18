'use strict';

/**
 * Domain layer for the SwarPlay session backend.
 *
 * Holds the schema shared with the Android app (`SessionSummaryJson`), strict validation,
 * de-duplication by session id, aggregate totals and file persistence.
 *
 * Privacy: only aggregate counts and timings are accepted. There is deliberately no field
 * for package names, per-prompt events, audio or video, so an upload can never carry raw
 * sensor recordings.
 */

const fs = require('node:fs');
const path = require('node:path');

const SCHEMA = 'swarplay.session-history';
const VERSION = 2;
const MODES = new Set(['ACCESSIBILITY', 'REHABILITATION']);
const SESSION_FIELDS = [
  'id',
  'mode',
  'started_at',
  'ended_at',
  'prompts_used',
  'confirmed_cues',
  'skipped_cues',
  'uncertain_cues',
  'approved_moves',
  'completed_moves',
  'cancelled_moves'
];
const NON_NEGATIVE_INTEGERS = [
  'started_at',
  'ended_at',
  'prompts_used',
  'confirmed_cues',
  'skipped_cues',
  'uncertain_cues',
  'approved_moves',
  'completed_moves',
  'cancelled_moves'
];

class ValidationError extends Error {
  constructor(message) {
    super(message);
    this.name = 'ValidationError';
    this.status = 400;
  }
}

class StatusError extends Error {
  constructor(status, message) {
    super(message);
    this.name = 'StatusError';
    this.status = status;
  }
}

function isPlainObject(value) {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Validates one session entry and returns it unchanged, or throws a 400-level error. */
function validateSession(value, where = 'session') {
  if (!isPlainObject(value)) throw new ValidationError(`${where} must be a JSON object`);

  const unknown = Object.keys(value).filter((key) => !SESSION_FIELDS.includes(key));
  if (unknown.length > 0) {
    throw new ValidationError(`${where}: unknown field(s) ${unknown.join(', ')}`);
  }
  for (const field of SESSION_FIELDS) {
    if (!Object.prototype.hasOwnProperty.call(value, field)) {
      throw new ValidationError(`${where}: missing field '${field}'`);
    }
  }

  if (typeof value.id !== 'string' || value.id.trim() === '') {
    throw new ValidationError(`${where}: 'id' must be a non-empty string`);
  }
  if (!MODES.has(value.mode)) {
    throw new ValidationError(`${where}: unknown mode '${value.mode}'`);
  }
  for (const field of NON_NEGATIVE_INTEGERS) {
    if (!Number.isInteger(value[field])) {
      throw new ValidationError(`${where}: '${field}' must be an integer`);
    }
    if (value[field] < 0) {
      throw new ValidationError(`${where}: '${field}' must not be negative`);
    }
  }
  if (value.ended_at < value.started_at) {
    throw new ValidationError(`${where}: 'ended_at' must not precede 'started_at'`);
  }
  if (value.completed_moves + value.cancelled_moves > value.approved_moves) {
    throw new ValidationError(`${where}: 'completed_moves' plus 'cancelled_moves' must not exceed 'approved_moves'`);
  }
  return value;
}

/**
 * Accepts three payload shapes, all validated with the same strictness:
 *  - a full export document from the app (`{schema, version, sessions:[...]}`)
 *  - a bare array of session entries
 *  - a single session entry
 */
function parsePayload(body) {
  if (Array.isArray(body)) {
    return body.map((entry, index) => validateSession(entry, `sessions[${index}]`));
  }
  if (!isPlainObject(body)) {
    throw new ValidationError('request body must be a JSON object or array');
  }
  if (Object.prototype.hasOwnProperty.call(body, 'sessions')) {
    if (typeof body.schema !== 'string') throw new ValidationError("missing 'schema'");
    if (body.schema !== SCHEMA) {
      throw new ValidationError(`unsupported schema '${body.schema}', expected '${SCHEMA}'`);
    }
    if (body.version !== VERSION) {
      throw new ValidationError(`unsupported version ${body.version}, expected ${VERSION}`);
    }
    if (!Array.isArray(body.sessions)) throw new ValidationError("'sessions' must be an array");
    return body.sessions.map((entry, index) => validateSession(entry, `sessions[${index}]`));
  }
  if (Object.prototype.hasOwnProperty.call(body, 'id')) {
    return [validateSession(body, 'session')];
  }
  throw new ValidationError('payload must be a session-history document, an array or a single session');
}

function emptyTotals() {
  return {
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
}

function addToTotals(totals, session) {
  totals.sessions += 1;
  totals.prompts_used += session.prompts_used;
  totals.confirmed_cues += session.confirmed_cues;
  totals.skipped_cues += session.skipped_cues;
  totals.uncertain_cues += session.uncertain_cues;
  totals.approved_moves += session.approved_moves;
  totals.completed_moves += session.completed_moves;
  totals.cancelled_moves += session.cancelled_moves;
  totals.total_duration_ms += session.ended_at - session.started_at;
}

/** Aggregate view over sessions plus a per-mode breakdown; field names mirror the JSON schema. */
function totalsFor(sessions) {
  const totals = emptyTotals();
  const byMode = {};
  for (const mode of MODES) byMode[mode] = emptyTotals();
  for (const session of sessions) {
    addToTotals(totals, session);
    addToTotals(byMode[session.mode], session);
  }
  totals.by_mode = byMode;
  return totals;
}

/** UTC calendar date of a millisecond timestamp, e.g. `2026-12-18`. */
function dayKey(millis) {
  return new Date(millis).toISOString().slice(0, 10);
}

/**
 * Groups sessions by the UTC date they started and returns one aggregate per day,
 * oldest first. Days without sessions are omitted, so the result is sparse.
 */
function dailyTotalsFor(sessions) {
  const days = new Map();
  for (const session of sessions) {
    const key = dayKey(session.started_at);
    if (!days.has(key)) days.set(key, emptyTotals());
    addToTotals(days.get(key), session);
  }
  return Array.from(days, ([date, totals]) => ({ date, ...totals }))
    .sort((a, b) => a.date.localeCompare(b.date));
}

/** De-duplicating, bounded, file-backed collection of session entries. */
class SessionStore {
  constructor({ filePath, maxSessions = 1000 } = {}) {
    if (maxSessions < 1) throw new Error('maxSessions must be positive');
    this.filePath = filePath || null;
    this.maxSessions = maxSessions;
    this.sessions = new Map();
    this.load();
  }

  get size() {
    return this.sessions.size;
  }

  load() {
    if (!this.filePath || !fs.existsSync(this.filePath)) return this;
    const raw = fs.readFileSync(this.filePath, 'utf8');
    if (!raw.trim()) return this;

    let document;
    try {
      document = JSON.parse(raw);
    } catch (error) {
      throw new Error(`corrupt session store at ${this.filePath}: ${error.message}`);
    }
    if (!isPlainObject(document) || document.schema !== SCHEMA || document.version !== VERSION ||
        !Array.isArray(document.sessions)) {
      throw new Error(`corrupt session store at ${this.filePath}: unexpected document shape`);
    }
    for (const entry of document.sessions) {
      this.sessions.set(entry.id, validateSession(entry, 'stored session'));
    }
    this.trim();
    return this;
  }

  /** Stores new entries, skipping ids already present. Returns counts plus the new total. */
  add(summaries) {
    let added = 0;
    let duplicates = 0;
    for (const summary of summaries) {
      if (this.sessions.has(summary.id)) {
        duplicates += 1;
      } else {
        this.sessions.set(summary.id, summary);
        added += 1;
      }
    }
    this.trim();
    this.save();
    return { added, duplicates, total: this.sessions.size };
  }

  /**
   * Newest first, capped at [limit]. Optional filters: [mode], [since] keeps sessions that
   * ended at or after it, [until] keeps sessions that started at or before it (ms timestamps).
   */
  query({ limit = 100, mode, since, until } = {}) {
    let entries = Array.from(this.sessions.values());
    if (mode) entries = entries.filter((entry) => entry.mode === mode);
    if (since !== undefined) entries = entries.filter((entry) => entry.ended_at >= since);
    if (until !== undefined) entries = entries.filter((entry) => entry.started_at <= until);
    entries.reverse();
    return limit > 0 ? entries.slice(0, limit) : entries;
  }

  list(limit = 100) {
    return this.query({ limit });
  }

  totals(filters = {}) {
    return totalsFor(this.query({ limit: 0, ...filters }));
  }

  clear() {
    const cleared = this.sessions.size;
    this.sessions.clear();
    this.save();
    return cleared;
  }

  save() {
    if (!this.filePath) return;
    fs.mkdirSync(path.dirname(this.filePath), { recursive: true });
    const document = {
      schema: SCHEMA,
      version: VERSION,
      exported_at: Date.now(),
      sessions: Array.from(this.sessions.values())
    };
    const temporaryPath = `${this.filePath}.tmp`;
    fs.writeFileSync(temporaryPath, JSON.stringify(document), 'utf8');
    fs.renameSync(temporaryPath, this.filePath);
  }

  trim() {
    while (this.sessions.size > this.maxSessions) {
      this.sessions.delete(this.sessions.keys().next().value);
    }
  }
}

module.exports = {
  SCHEMA,
  VERSION,
  MODES,
  SESSION_FIELDS,
  ValidationError,
  StatusError,
  validateSession,
  parsePayload,
  totalsFor,
  dailyTotalsFor,
  SessionStore
};
