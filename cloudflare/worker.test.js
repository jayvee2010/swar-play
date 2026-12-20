import test from "node:test";
import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import worker,{readPack} from "./worker.js";
const content=JSON.stringify({scissorsEn:"Cut paper with these.",scissorsHi:"इससे कागज़ काटते हैं।",bookEn:"Turn the pages to read.",bookHi:"इसके पन्ने पलटते हैं।"});
function fixture(t) {
  const db=new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("schema.sql",import.meta.url),"utf8"));
  t.after(()=>db.close());
  return {AI_CREDIT_API_KEY:"fake",MAX_REQUEST_CENTS:"1000",DB:{
    prepare(sql) {
      const statement=db.prepare(sql);
      return {first:async()=>statement.get(),bind:(...args)=>({run:async()=>({meta:statement.run(...args)})})};
    }
  }};
}
test("racing callers reserve once and failure cannot reset the cap",async t=>{
 const env=fixture(t);
 let calls=0;
 const run=async()=>{calls++; return content};
 await Promise.all(Array.from({length:30},()=>readPack(env,1,run)));
 assert.equal(calls,1);
 assert.equal((await readPack(env,2,run)).source,"cached");
 assert.equal((await readPack(env,86400001,async()=>{throw Error("timeout")})).source,"cached");
 await readPack(env,172800001,run);
 assert.equal(calls,1);
});
test("no billing configuration, no generation",async t=>{
 const env=fixture(t);
 delete env.MAX_REQUEST_CENTS;
 let count=0;
 assert.equal(await readPack(env,5,async()=>{count++;return content}),null);
 assert.equal(count,0);
});
test("public endpoint is fixed and health probe never needs credentials",async()=>{
 for (const [path,status] of [["/healthz",200],["/v1/card-packs/home?q=abc",400],["/chat",404],["/v1/card-packs/home",503]])
 assert.equal((await worker.fetch(new Request("https://example.org"+path),{})).status,status);
});
test("custom LLM_ENDPOINT and LLM_MODEL are forwarded cleanly",async t=>{
 const env=fixture(t);
 env.LLM_ENDPOINT="https://api.groq.com/openai/v1/chat/completions";
 env.LLM_MODEL="llama-3.3-70b-versatile";
 let seen;
 const pack=await readPack(env,1,async(k,ep,m)=>{seen={k,ep,m};return content;});
 assert.equal(pack.source,"generated");
 assert.deepEqual(seen,{k:"fake",ep:env.LLM_ENDPOINT,m:env.LLM_MODEL});
});
