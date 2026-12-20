import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { createClient, generatePack } from "./lib/aiClient.js";
import { createPackStore } from "./lib/ledger.js";
import { makeServer } from "./lib/http.js";

const { DATA_DIR, AI_CREDIT_API_KEY, MAX_REQUEST_CENTS, HOST, PORT } = process.env;
if (!DATA_DIR) throw Error("Configure DATA_DIR on persistent storage");
mkdirSync(DATA_DIR,{recursive:true,mode:0o700});
const client = AI_CREDIT_API_KEY?.trim() ? createClient(AI_CREDIT_API_KEY) : null;
const maxCents = Number(MAX_REQUEST_CENTS);
const store = createPackStore(join(DATA_DIR,"budget.sqlite"), {
  generate: client ? () => generatePack(client) : null, maxCents
});
makeServer(store).listen(Number(PORT || 8080),HOST || "0.0.0.0");
console.info("Clue service started. Reserved US cents:",store.totals().spent);
