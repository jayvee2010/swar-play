'use strict';

/**
 * SwarPlay session backend: a small, dependency-free HTTP service that stores the
 * privacy-minimal session exports produced by the Android app and serves aggregates.
 *
 * It is a local/trusted-network prototype. It has no authentication and no TLS; do not
 * expose it to the public internet without putting it behind a real gateway.
 *
 *   GET    /health                     liveness plus stored session count
 *   GET    /api/v1/sessions?limit=N    stored sessions, newest first (default 100, max 500)
 *   GET    /api/v1/sessions/summary    aggregate totals across every stored session
 *   POST   /api/v1/sessions            store an export document, an array or one session
 *   DELETE /api/v1/sessions            delete every stored session
 *
 * Usage: `npm start` (PORT and SWARPLAY_STORE_PATH are read from the environment).
 */

const http = require('node:http');
const path = require('node:path');
const { SessionStore, ValidationError, StatusError, parsePayload } = require('./lib/session-store');

const DEFAULT_PORT = 8787;
const DEFAULT_HOST = '127.0.0.1';
const DEFAULT_MAX_BODY_BYTES = 1_000_000;
const DEFAULT_LIMIT = 100;
const MAX_LIMIT = 500;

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

async function route(req, res, store, maxBodyBytes) {
  const url = new URL(req.url, 'http://localhost');
  const { pathname } = url;

  if (pathname === '/health') {
    if (req.method !== 'GET') throw methodNotAllowed(req, pathname);
    return sendJson(res, 200, { status: 'ok', sessions: store.size });
  }

  if (pathname === '/api/v1/sessions') {
    if (req.method === 'GET') {
      const sessions = store.list(parseLimit(url));
      return sendJson(res, 200, { count: sessions.length, total: store.size, sessions });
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
    return sendJson(res, 200, store.totals());
  }

  throw new StatusError(404, `no route for ${pathname}`);
}

function methodNotAllowed(req, pathname) {
  const error = new StatusError(405, `${req.method} is not allowed for ${pathname}`);
  error.allow = pathname === '/api/v1/sessions' ? 'GET, POST, DELETE' : 'GET';
  return error;
}

function createServer({ store, maxBodyBytes = DEFAULT_MAX_BODY_BYTES } = {}) {
  if (!store) throw new Error('createServer requires a store');
  return http.createServer((req, res) => {
    route(req, res, store, maxBodyBytes).catch((error) => {
      const status = Number.isInteger(error.status) ? error.status : 500;
      if (status >= 500) console.error(error);
      const message = status >= 500 ? 'internal server error' : error.message;
      sendJson(res, status, { error: message }, error.allow ? { Allow: error.allow } : {});
    });
  });
}

function start({
  port = DEFAULT_PORT,
  host = DEFAULT_HOST,
  storePath = process.env.SWARPLAY_STORE_PATH || path.join(__dirname, 'data', 'sessions.json'),
  maxBodyBytes
} = {}) {
  const store = new SessionStore({ filePath: storePath });
  const server = createServer({ store, maxBodyBytes });
  server.listen(port, host, () => {
    console.log(`SwarPlay session backend listening on http://${host}:${server.address().port}`);
  });
  return server;
}

if (require.main === module) {
  start({ port: Number(process.env.PORT || DEFAULT_PORT) });
}

module.exports = { createServer, start, DEFAULT_PORT, DEFAULT_LIMIT, MAX_LIMIT };
