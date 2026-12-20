import { DatabaseSync } from "node:sqlite";
import { validatePack } from "./pack.js";

const DAY = 86400000;
const CAP_CENTS = 2000;

export function createPackStore(file, { generate, maxCents, now = Date.now }) {
  const db = new DatabaseSync(file);
  db.exec("PRAGMA busy_timeout=3000; CREATE TABLE IF NOT EXISTS attempts (at INTEGER PRIMARY KEY, cents INTEGER NOT NULL, pack TEXT, input_tokens INTEGER, output_tokens INTEGER)");
  const latest = db.prepare("SELECT at,pack FROM attempts WHERE pack IS NOT NULL ORDER BY at DESC LIMIT 1");
  const totals = db.prepare("SELECT MAX(at) AS last, COALESCE(SUM(cents),0) AS spent FROM attempts");
  const reserve = db.prepare("INSERT INTO attempts(at,cents) VALUES(?,?)");
  const complete = db.prepare("UPDATE attempts SET pack=?,input_tokens=?,output_tokens=? WHERE at=?");

  function claim(at) {
    if (!generate || !Number.isSafeInteger(maxCents) || maxCents <= 0 || maxCents > CAP_CENTS) return false;
    db.exec("BEGIN IMMEDIATE");
    try {
      const { last, spent } = totals.get();
      const allowed = (last === null || at-last >= DAY) && spent+maxCents <= CAP_CENTS;
      if (allowed) reserve.run(at,maxCents);
      db.exec("COMMIT");
      return allowed;
    } catch (e) {
      db.exec("ROLLBACK");
      throw e;
    }
  }

  async function load() {
    const at = now();
    if (claim(at)) {
      try {
        const { content, usage } = await generate();
        const pack = validatePack(content);
        const count = n => Number.isSafeInteger(n) && n >= 0 ? n : null;
        complete.run(JSON.stringify(pack),count(usage?.prompt_tokens),count(usage?.completion_tokens),at);
        return { source:"generated", ...pack };
      } catch {
        // Failed and ambiguous requests can be billable. Never refund or retry automatically.
      }
    }
    const prior = latest.get();
    return prior ? { source:"cached", ...validatePack(prior.pack) } : null;
  }
  let current;
  return {
    read() {
      current ??= load().finally(() => { current = null; });
      return current;
    },
    totals: () => totals.get(),
    close: () => db.close()
  };
}
