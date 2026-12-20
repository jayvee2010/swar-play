# SwarPlay on Cloudflare Free

Standalone alternative to the Node container. Use only one public service and one persistent D1 database. No credentials are included. Your existing Android code already supports this response format.

## Prepare
Revoke the exposed Reskilll key. Confirm sponsored API use is allowed for the public demo. Get a replacement privately. Confirm rates, any reasoning fees, minimum fees and max_tokens billing before enabling calls.

Use Node 24 in the extracted folder with a free Cloudflare account. Run:

    npm test
    npx wrangler@4 login
    npx wrangler@4 d1 create swarplay-clues

If prompted to add another database binding, decline. Replace REPLACE_WITH_YOUR_DATABASE_ID in wrangler.jsonc with the database UUID returned. Keep just one DB binding. Then run:

    npx wrangler@4 d1 execute swarplay-clues --remote --file=./schema.sql
    npx wrangler@4 deploy

Keep the assigned workers.dev HTTPS origin. The path /healthz tests reachability without generation. The path /v1/card-packs/home returns 503 until a pack is available. It accepts no user messages. Any visitor can trigger a refresh once configured.

## Enable paid requests only after verifying costs
Set the new provider key and a verified whole-cent upper bound per request through the interactive secret prompts. No secrets in command arguments. Leave MAX_REQUEST_CENTS unset until pricing is verified.

    npx wrangler@4 secret put AI_CREDIT_API_KEY
    npx wrangler@4 secret put MAX_REQUEST_CENTS

One attempt per rolling 24 hours across all installs. Reservations stay charged after failures. The ledger caps total reservations at 2000 US cents. This is not a provider billing guarantee. Configure a provider-side limit if available. Do not delete or replace D1 or deploy a second paid backend. Check reserved spending:

    npx wrangler@4 d1 execute swarplay-clues --remote --command="SELECT last_attempt,reserved_cents FROM quota"

Once ready, open /v1/card-packs/home. This can spend credits. Expect generated then cached. Validate both languages before saving. Worker quota exhaustion or generation failure can interrupt downloads. Offline clues remain available. For a free demo use workers.dev. Consider a production domain and edge rate limiting before wider release.

## Build the Android app
In the swar-play Android project root use the actual deployed origin only, without /v1 or a trailing path:

    gradle -PSWARPLAY_CLUE_ORIGIN=https://swarplay-clues.YOUR-SUBDOMAIN.workers.dev :app:testDebugUnitTest :app:assembleDebug

For distribution build assembleRelease with the same property and sign using your Android release key. Use Words → Get AI clues for review on two devices. Approve clues locally. Test offline after restart. This service only generates common household clues. Live play, sensors and control decisions remain on the phone.
