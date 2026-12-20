'use strict';

/**
 * SwarPlay session backend: a small, dependency-free HTTP service that stores the
 * privacy-minimal session exports produced by the Android app and serves aggregates.
 *
 *   GET    /                          browser dashboard for totals and recent sessions
 *   GET    /health                    liveness plus stored session count (never needs a token)
 *   GET    /api/v1/sessions           stored sessions, newest first
 *                                     filters: limit, mode, since, until
 *   GET    /api/v1/sessions/summary   aggregate totals with a per-mode breakdown; same filters
 *   GET    /api/v1/sessions/daily     per-UTC-day aggregates, oldest first; same filters
 *   POST   /api/v1/sessions           store an export document, an array or one session
 *   DELETE /api/v1/sessions           delete every stored session
 *
 * Auth: when a token is configured (SWARPLAY_API_TOKEN or `createServer({ token })`), every
 * /api/v1/* route requires `Authorization: Bearer <token>`; /health and / stay open. Without
 * a token the service is open, so keep it on 127.0.0.1 or a trusted network. There is no TLS:
 * terminate HTTPS in front of it for anything beyond a local prototype.
 *
 * Usage: `npm start`.
 * Environment: PORT, SWARPLAY_STORE_PATH, SWARPLAY_API_TOKEN.
 */

const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const {
  MODES,
  SessionStore,
  ValidationError,
  StatusError,
  parsePayload,
  totalsFor,
  dailyTotalsFor
} = require('./lib/session-store');

const DEFAULT_PORT = 8787;
const DEFAULT_HOST = '127.0.0.1';
const DEFAULT_MAX_BODY_BYTES = 1_000_000;
const DEFAULT_LIMIT = 100;
const MAX_LIMIT = 500;
const DASHBOARD_PATH = path.join(__dirname, 'public', 'index.html');

class PayloadTooLargeError extends Error {
  constructor(limit) {
    super(`request body exceeds ${limit} bytes`);
    this.name = 'PayloadTooLargeError';
    this.status = 413;
  }
}

function sendJson(res, status, payload, headers = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    ...headers
  });
  res.end(body);
}

function sendHtml(res, status, html) {
  res.writeHead(status, {
    'Content-Type': 'text/html; charset=utf-8',
    'Content-Length': Buffer.byteLength(html),
    'Cache-Control': 'no-store'
  });
  res.end(html);
}

function readBody(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    let tooLarge = false;
    req.on('data', (chunk) => {
      if (tooLarge) return;
      size += chunk.length;
      if (size > maxBytes) {
        // Reject once, then keep draining so the client still receives the 413 response.
        tooLarge = true;
        chunks.length = 0;
        reject(new PayloadTooLargeError(maxBytes));
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (!tooLarge) resolve(Buffer.concat(chunks).toString('utf8'));
    });
    req.on('error', (error) => {
      if (!tooLarge) reject(error);
    });
  });
}

function parseLimit(url) {
  const raw = url.searchParams.get('limit');
  if (raw === null) return DEFAULT_LIMIT;
  const value = Number(raw);
  if (!Number.isInteger(value) || value < 1 || value > MAX_LIMIT) {
    throw new ValidationError(`'limit' must be an integer between 1 and ${MAX_LIMIT}`);
  }
  return value;
}

/** Parses `mode`, `since` and `until` query parameters; throws ValidationError on bad input. */
function parseFilters(url) {
  const filters = {};
  const mode = url.searchParams.get('mode');
  if (mode !== null) {
    if (!MODES.has(mode)) {
      throw new ValidationError(`unknown mode '${mode}', expected one of ${Array.from(MODES).join(', ')}`);
    }
    filters.mode = mode;
  }
  for (const key of ['since', 'until']) {
    const raw = url.searchParams.get(key);
    if (raw === null) continue;
    if (!/^\d{1,16}$/.test(raw)) {
      throw new ValidationError(`'${key}' must be a non-negative integer timestamp in milliseconds`);
    }
    filters[key] = Number(raw);
  }
  if (filters.since !== undefined && filters.until !== undefined && filters.since > filters.until) {
    throw new ValidationError("'since' must not be after 'until'");
  }
  return filters;
}

function bearerToken(req) {
  const header = req.headers.authorization;
  if (typeof header !== 'string') return null;
  const match = /^Bearer\s+(\S+)$/i.exec(header.trim());
  return match ? match[1] : null;
}

/** Constant-time bearer-token check; an unconfigured token leaves the route open. */
function isAuthorized(req, token) {
  if (!token) return true;
  const presented = bearerToken(req);
  if (presented === null) return false;
  const given = Buffer.from(presented, 'utf8');
  const expected = Buffer.from(token, 'utf8');
  return given.length === expected.length && crypto.timingSafeEqual(given, expected);
}

async function route(req, res, store, options) {
  const { maxBodyBytes, token, dashboardHtml } = options;
  const url = new URL(req.url, 'http://localhost');
  const { pathname } = url;

  if (pathname === '/health') {
    if (req.method !== 'GET') throw methodNotAllowed(req, pathname);
    return sendJson(res, 200, { status: 'ok', sessions: store.size });
  }

  if (pathname === '/') {
    if (req.method !== 'GET') throw methodNotAllowed(req, pathname);
    return sendHtml(res, 200, dashboardHtml);
  }

  if (pathname.startsWith('/api/v1/') && !isAuthorized(req, token)) {
    const error = new StatusError(401, 'missing or invalid bearer token');
    error.headers = { 'WWW-Authenticate': 'Bearer' };
    throw error;
  }

  if (pathname === '/api/v1/sessions') {
    if (req.method === 'GET') {
      const limit = parseLimit(url);
      const matched = store.query({ limit: 0, ...parseFilters(url) });
      return sendJson(res, 200, {
        count: Math.min(limit, matched.length),
        matched: matched.length,
        total: store.size,
        sessions: matched.slice(0, limit)
      });
    }
    if (req.method === 'POST') {
      const raw = await readBody(req, maxBodyBytes);
      let body;
      try {
        body = JSON.parse(raw);
      } catch (error) {
        throw new ValidationError(`request body is not valid JSON: ${error.message}`);
      }
      return sendJson(res, 201, store.add(parsePayload(body)));
    }
    if (req.method === 'DELETE') {
      return sendJson(res, 200, { cleared: store.clear() });
    }
    throw methodNotAllowed(req, pathname);
  }

  if (pathname === '/api/v1/sessions/summary') {
    if (req.method !== 'GET') throw methodNotAllowed(req, pathname);
    return sendJson(res, 200, totalsFor(store.query({ limit: 0, ...parseFilters(url) })));
  }

  if (pathname === '/api/v1/sessions/daily') {
    if (req.method !== 'GET') throw methodNotAllowed(req, pathname);
    const days = dailyTotalsFor(store.query({ limit: 0, ...parseFilters(url) }));
    return sendJson(res, 200, { days });
  }

  throw new StatusError(404, `no route for ${pathname}`);
}

function methodNotAllowed(req, pathname) {
  const error = new StatusError(405, `${req.method} is not allowed for ${pathname}`);
  error.headers = { Allow: pathname === '/api/v1/sessions' ? 'GET, POST, DELETE' : 'GET' };
  return error;
}

function applyLocalCors(req, res) {
  const origin = req.headers.origin;
  if (typeof origin === 'string' && /^http:\/\/(127\.0\.0\.1|localhost)(:\d+)?$/.test(origin)) {
    res.setHeader('Access-Control-Allow-Origin', origin);
    res.setHeader('Vary', 'Origin');
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, DELETE, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  }
}

function createServer({
  store,
  token = null,
  maxBodyBytes = DEFAULT_MAX_BODY_BYTES,
  logger = null,
  dashboardHtml
} = {}) {
  if (!store) throw new Error('createServer requires a store');
  const html = dashboardHtml === undefined ? fs.readFileSync(DASHBOARD_PATH, 'utf8') : dashboardHtml;
  const options = { maxBodyBytes, token, dashboardHtml: html };
  return http.createServer((req, res) => {
    const startedAt = process.hrtime.bigint();
    if (logger) {
      res.on('finish', () => {
        const elapsedMs = Number(process.hrtime.bigint() - startedAt) / 1e6;
        logger(`${req.method} ${req.url} ${res.statusCode} ${elapsedMs.toFixed(1)}ms`);
      });
    }
    applyLocalCors(req, res);
    if (req.method === 'OPTIONS') {
      res.writeHead(204);
      res.end();
      return;
    }
    route(req, res, store, options).catch((error) => {
      const status = Number.isInteger(error.status) ? error.status : 500;
      if (status >= 500) console.error(error);
      const message = status >= 500 ? 'internal server error' : error.message;
      sendJson(res, status, { error: message }, error.headers || {});
    });
  });
}

function start({
  port = DEFAULT_PORT,
  host = DEFAULT_HOST,
  storePath = process.env.SWARPLAY_STORE_PATH || path.join(__dirname, 'data', 'sessions.json'),
  token = process.env.SWARPLAY_API_TOKEN || null,
  maxBodyBytes,
  logger = (line) => console.log(line)
} = {}) {
  const store = new SessionStore({ filePath: storePath });
  const server = createServer({ store, token, maxBodyBytes, logger });
  server.listen(port, host, () => {
    const portInUse = server.address().port;
    console.log(
      `SwarPlay session backend listening on http://${host}:${portInUse} ` +
        (token ? '(bearer token required for /api/v1/*)' : '(no token configured: open on this host)')
    );
  });
  return server;
}

if (require.main === module) {
  const server = start({ port: Number(process.env.PORT || DEFAULT_PORT) });
  const shutdown = () => {
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(1), 5000).unref();
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

module.exports = { createServer, start, DEFAULT_PORT, DEFAULT_LIMIT, MAX_LIMIT };
