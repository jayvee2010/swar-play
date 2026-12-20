import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createPackStore } from "../src/lib/ledger.js";
import { makeServer } from "../src/lib/http.js";
import { createClient, generatePack, MODELS } from "../src/lib/aiClient.js";
import { validatePack } from "../src/lib/pack.js";

const sample = {scissorsEn:"Use these to cut paper.",scissorsHi:"इससे कागज़ काटते हैं।",
                bookEn:"Turn the pages to read.",bookHi:"इसके पन्ने पलटते हैं।"};
const content = JSON.stringify(sample);
const day = 86400000;
test("SDK uses only the Reskilll gateway and the fixed household catalogue",async () => {
  const client = createClient("synthetic-test-only");
  assert.equal(client.baseURL,"https://creditclaim.reskilll.com/llm/v1");
  assert.equal(client.maxRetries,0);
  let body;
  client.chat.completions.create = async input => {
    body = input;
    return { choices:[{finish_reason:"stop",message:{content}}] };
  };
  assert.deepEqual(validatePack((await generatePack(client)).content),sample);
  assert.equal(body.model,MODELS.smart);
  assert.equal(body.max_tokens,640);
  assert.equal(body.messages.length,2);
});
test("reject malformed, repeated, unsafe and answer-leaking fields", () => {
  for (const value of ["", "{}", content.replace("{",'{"bookHi":"bad",'),
    ...["book","cut with scissors","<p>text</p>","किताब","Use this medicine","word ".repeat(15)]
       .map(scissorsEn=>JSON.stringify({...sample,scissorsEn})),
    JSON.stringify({...sample,bookHi:"Use this now"}), JSON.stringify({...sample,extra:true})])
    assert.throws(()=>validatePack(value));
});
test("one request per 24h including concurrent downloads, restart and spend limit", async () => {
  const file = join(mkdtempSync(join(tmpdir(),"swar-")),"test.sqlite");
  let now = 10, calls = 0;
  const opts = {now:()=>now,maxCents:1000,generate:async()=>{ calls++; return {content}; }};
  let store = createPackStore(file,opts);
  const packs = await Promise.all(Array.from({length:50},()=>store.read()));
  assert.equal(calls,1);
  assert.equal(packs[0].source,"generated");
  store.close();
  store = createPackStore(file,opts);
  assert.equal((await store.read()).source,"cached");
  now += day;
  await store.read();
  now += day;
  assert.equal((await store.read()).source,"cached");
  assert.equal(calls,2);
  assert.equal(store.totals().spent,2000);
  store.close();
});
test("no cost configuration means no provider traffic",async()=>{
  for (const maxCents of [0,-2,NaN,2001,0.5]) {
    let called = false;
    const store = createPackStore(":memory:",{maxCents,generate:async()=>{called=true;}});
    assert.equal(await store.read(),null);
    assert.equal(called,false);
    store.close();
  }
});
test("timeouts and rejected responses keep reservations and prior pack",async()=>{
  let now=0;
  const store=createPackStore(":memory:",{now:()=>now,maxCents:10,generate:async()=>{
    if (now === day) throw Error("provider timeout");
    return {content:now ? "{}":content};
  }});
  await store.read();
  for(now=day;now<=2*day;now+=day) assert.equal((await store.read()).source,"cached");
  assert.equal(store.totals().spent,30);
  store.close();
});
test("real HTTP interface accepts no arbitrary prompts and never exposes errors", async t=>{
  let calls=0;
  const server=makeServer({read:async()=>{
    if (++calls===1) return {source:"cached",...sample};
    throw Error("private provider detail");
  }},2);
  await new Promise(resolve=>server.listen(0,"127.0.0.1",resolve));
  t.after(()=>server.close());
  const url="http://127.0.0.1:"+server.address().port+"/v1/card-packs/home";
  assert.equal((await fetch(url+"?prompt=bad")).status,404);
  assert.equal((await fetch(url,{method:"POST",body:"hello"})).status,400);
  assert.equal((await (await fetch(url)).json()).bookEn,sample.bookEn);
  const unavailable=await fetch(url);
  assert.equal(unavailable.status,503);
  assert.doesNotMatch(await unavailable.text(),/private/);
  assert.equal((await fetch(url)).status,429);
  assert.equal(calls,2);
});
