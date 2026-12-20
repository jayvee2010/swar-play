import { createServer } from "node:http";

export function makeServer(store, limit = 120) {
  let minute = 0, requests = 0;
  return createServer({ maxHeaderSize:8192, requestTimeout:15000, headersTimeout:5000 }, async (req,res) => {
    function reply(status,data) {
      res.writeHead(status, {
        "Content-Type":"application/json; charset=utf-8",
        "Cache-Control":"no-store",
        "X-Content-Type-Options":"nosniff",
        "Connection":"close"
      });
      res.end(JSON.stringify(data));
    }
    if (req.method !== "GET" || req.headers["transfer-encoding"] ||
        Number(req.headers["content-length"] ?? 0) !== 0) return reply(400,{error:"GET only"});
    if (req.url === "/healthz") return reply(200,{status:"ok"});
    if (req.url !== "/v1/card-packs/home") return reply(404,{error:"unknown preset"});
    const bucket = Math.floor(Date.now()/60000);
    if (minute !== bucket) { minute = bucket; requests = 0; }
    if (++requests > limit) return reply(429,{error:"busy"});
    try {
      const pack = await store.read();
      if (pack) return reply(200,pack);
    } catch { /* Provider, storage and validation details stay private. */ }
    reply(503,{error:"use bundled clues"});
  });
}
