import { validatePack } from "./pack.js";

const DAY = 86400000;
const endpoint = "https://creditclaim.reskilll.com/llm/v1/chat/completions";
const response = (code,body) => Response.json(body,{status:code,headers:{
  "Cache-Control":"no-store","X-Content-Type-Options":"nosniff"
}});

async function generate(key) {
  const res = await fetch(endpoint,{
    method:"POST",redirect:"error",signal:AbortSignal.timeout(12000),
    headers:{Authorization:"Bearer "+key,"Content-Type":"application/json"},
    body:JSON.stringify({
      model:"deepseek/deepseek-v4-pro", max_tokens:640,stream:false,
      messages:[
        {role:"system",content:"Write a short everyday clue for each object in simple English and natural Hindi in Devanagari. Two to twelve words each. Do not include answers, commands, game advice, medical content, numbers or markup. Return only literal flat JSON without escapes."},
        {role:"user",content:'Objects are scissors (कैंची) and book (किताब). Return {"scissorsEn":"...","scissorsHi":"...","bookEn":"...","bookHi":"..."}.'}
      ]
    })
  });
  if (!res.ok) throw Error("Unavailable");
  const choice = (await res.json()).choices?.[0];
  if (choice?.finish_reason !== "stop") throw Error("Incomplete");
  return choice.message.content;
}

export async function readPack(env, now=Date.now(), call=generate) {
  const db=env.DB;
  const row=await db.prepare("SELECT last_attempt,pack FROM quota WHERE id=1").first();
  const cents=Number(env.MAX_REQUEST_CENTS);
  if (env.AI_CREDIT_API_KEY?.trim() && Number.isSafeInteger(cents) && cents>0 && cents<=2000 &&
      (row.last_attempt===null || row.last_attempt<=now-DAY)) {
    // A single conditional SQL update arbitrates across all Worker instances.
    const claim=await db.prepare("UPDATE quota SET last_attempt=?,reserved_cents=reserved_cents+? WHERE id=1 AND (last_attempt IS NULL OR last_attempt<=?) AND reserved_cents+?<=2000")
      .bind(now,cents,now-DAY,cents).run();
    if (claim.meta.changes===1) {
      try {
        const pack=validatePack(await call(env.AI_CREDIT_API_KEY));
        await db.prepare("UPDATE quota SET pack=? WHERE id=1 AND last_attempt=?")
          .bind(JSON.stringify(pack),now).run();
        return {...pack,source:"generated"};
      } catch { /* Failures retain their reservation. No retries or provider error output. */ }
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
