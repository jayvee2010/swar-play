import { validatePack } from "./pack.js";

const DAY = 86400000;
const DEFAULT_ENDPOINT = "https://creditclaim.reskilll.com/llm/v1/chat/completions";
const DEFAULT_MODEL = "deepseek/deepseek-v4-pro";
const response = (code,body) => Response.json(body,{status:code,headers:{
  "Cache-Control":"no-store","X-Content-Type-Options":"nosniff"
}});

async function generate(key, endpoint = DEFAULT_ENDPOINT, model = DEFAULT_MODEL, maxTokens = 640) {
  if (new URL(endpoint).protocol !== "https:") throw Error("invalid_endpoint");
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 12000);
  try {
    const res = await fetch(endpoint,{
      method:"POST",redirect:"manual",signal:controller.signal,
      headers:{Authorization:"Bearer "+key.trim(),"Content-Type":"application/json"},
      body:JSON.stringify({
        model, max_tokens:maxTokens,stream:false,
        messages:[
          {role:"system",content:"Return one compact flat JSON object with keys scissorsEn, scissorsHi, bookEn, bookHi. Write a simple everyday clue about each object's use (3 to 8 words each). English clues: only A-Z letters, spaces, apostrophes and a final period (no hyphens, numbers, quotes or exclamation marks). Hindi clues: only literal Devanagari characters (never \\u escapes), spaces and a final danda (।). Never mention the words scissor, scissors, book, books, कैंची, किताब, पुस्तक, medicine, therapy, swipe, click or password. No markdown or code fences."},
          {role:"user",content:'Objects: scissors (कैंची) and book (किताब). Output JSON only: {"scissorsEn":"...","scissorsHi":"...","bookEn":"...","bookHi":"..."}'}
        ]
      })
    });
    if (!res.ok) throw Error("provider_http_"+res.status);
    const choice = (await res.json()).choices?.[0];
    if (choice?.finish_reason !== "stop") throw Error("provider_finish_"+(choice?.finish_reason||"missing"));
    return choice.message.content;
  } finally {
    clearTimeout(timer);
  }
}

export async function readPack(env, now=Date.now(), call=generate) {
  const db=env.DB;
  const row=await db.prepare("SELECT last_attempt,pack FROM quota WHERE id=1").first();
  const cents=Number(env.MAX_REQUEST_CENTS);
  const endpoint=(env.LLM_ENDPOINT||"").trim() || DEFAULT_ENDPOINT;
  const model=(env.LLM_MODEL||"").trim() || DEFAULT_MODEL;
  const rawMax=Number(env.LLM_MAX_TOKENS);
  const maxTokens=Number.isSafeInteger(rawMax) && rawMax>=256 && rawMax<=4096 ? rawMax : 640;
  if (env.AI_CREDIT_API_KEY?.trim() && Number.isSafeInteger(cents) && cents>0 && cents<=2000 &&
      (row.last_attempt===null || row.last_attempt<=now-DAY)) {
    // A single conditional SQL update arbitrates across all Worker instances.
    const claim=await db.prepare("UPDATE quota SET last_attempt=?,reserved_cents=reserved_cents+? WHERE id=1 AND (last_attempt IS NULL OR last_attempt<=?) AND reserved_cents+?<=2000")
      .bind(now,cents,now-DAY,cents).run();
    if (claim.meta.changes===1) {
      try {
        const raw=await call(env.AI_CREDIT_API_KEY, endpoint, model, maxTokens);
        const cleaned=typeof raw==="string" ? raw.trim().replace(/^```(?:json)?\s*|\s*```$/g,"").trim() : raw;
        let pack;
        try { pack=validatePack(cleaned); } catch (ve) {
          throw Error("invalid_pack:" + String(ve?.message || "unknown").replace(/[^a-zA-Z0-9_ ]/g,"").replace(/ +/g,"_").toLowerCase());
        }
        await db.prepare("UPDATE quota SET pack=? WHERE id=1 AND last_attempt=?")
          .bind(JSON.stringify(pack),now).run();
        return {...pack,source:"generated"};
      } catch (err) {
        // Failures retain their reservation. Log only safe stage codes, never keys or provider bodies.
        const msg = err?.message;
        const code = /^(invalid_endpoint|invalid_pack(:[a-z0-9_]+)?|provider_http_\d{3}|provider_finish_[a-z_]+)$/.test(msg)
          ? msg : (err?.name || "error");
        console.warn("clue_gen_failed", code);
      }
    }
  }
  return row.pack ? {...validatePack(row.pack),source:"cached"} : null;
}

export default {
  async fetch(request,env) {
    const url=new URL(request.url);
    if (request.method!=="GET" || request.body || url.search) return response(400,{error:"Unsupported request"});
    if (url.pathname==="/healthz") return response(200,{status:"ok"});
    if (url.pathname!=="/v1/card-packs/home") return response(404,{error:"Unknown preset"});
    try {
      const pack=await readPack(env);
      if (pack) return response(200,pack);
    } catch {}
    return response(503,{error:"Use bundled clues"});
  }
};
