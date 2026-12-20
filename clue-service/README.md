# SwarPlay public clue service

This folder is a standalone deployment unit. Only the clue service belongs on the public host. Do not expose the separate session dashboard. The Android app needs only the public HTTPS origin. People installing an online APK do not need a key, login, local server or individual setup.

## Before deployment

1. Revoke the credential previously shared in chat through the issuer. Review prior usage. Obtain a new one privately. Do not paste it in chat, commit it, use a Gradle property for it or put it in the APK.
2. Confirm that Reskilll permits public demo traffic and supports the model and authentication in src/lib/aiClient.js. Confirm input, reasoning and output billing, any minimum fee, credit expiry and the maximum charge for a request. The fixed request uses DeepSeek V4 Pro and asks for at most 640 output tokens.
3. Set MAX_REQUEST_CENTS to the verified upper bound in whole US cents, rounded up, including all fees. If no reliable bound is known leave it blank. Set a provider-side hard cap if offered. Without the key and a valid bound the service only serves an existing pack or returns 503. The local ledger limits reservations, not the provider's actual invoice.
4. Use one persistent SQLite database and one server instance. Keep the database when updating or restarting. A missing, reset or separate database starts a new budget. No more than one generation attempt per rolling 24 hours and 2000 cents in cumulative reservations per database. Every attempt stays charged against the local limit even after timeouts, rejected responses or a crash. The remaining $30 of the stated credit is intentionally outside the app's allowance.

## Test without credits

Use Node 24. From this folder run:

~~~sh
npm ci --ignore-scripts
npm test
~~~

These tests use synthetic data and a local HTTP server. They do not contact Reskilll. For local development, copy .env.example to .env.local, keep HOST=127.0.0.1 and run npm run dev. The checked-in example contains no key. Leave both billing variables empty for a no-spend smoke test.

## Deploy after approval

Build the Dockerfile with this directory as the build context. The image includes production dependencies and src only. Run one container using a persistent volume mounted on /data, writable by the non-root node user. Expose container port 8080 behind a managed HTTPS endpoint. Restrict direct port access to the proxy. Configure health checks on /healthz only and impose per-client throttling at the edge. Do not mount the Docker socket, session data or repository.

Inject AI_CREDIT_API_KEY and MAX_REQUEST_CENTS as private runtime secrets. For a file-based setup mount .env.local as a read-only secret outside the image and start Node with --env-file pointing to it. Never bake it into a Docker layer or a CI artifact. Set DATA_DIR=/data and use the host's PORT. Leave HOST unset in the container.

- GET /healthz only checks the web process, never the model. It does not prove billing, storage or provider access works.
- GET /v1/card-packs/home is the only public content route. No query strings, body, arbitrary prompt, model choice or personal context. Anyone with the URL can request this same generic pack and trigger the first eligible refresh. It is intentionally public. The service accepts at most 120 pack requests per minute per process. Add edge throttling and limit hosting charges separately.
- The model sees only the fixed household catalogue. Hosting intermediaries can still observe network metadata such as IP addresses. Avoid recording request bodies, generated content, secrets or client identifiers in logs.
- Expect HTTP 200 with source generated or cached and scissorsEn, scissorsHi, bookEn, bookHi. A failure falls back to the previous pack or 503. Review all clues on the device. Validation cannot guarantee translation quality. Delete a saved pack in Words to return to built-in content.
- Inspect budget.sqlite locally with SELECT at,cents,input_tokens,output_tokens FROM attempts ORDER BY at DESC. Reconcile these values with actual provider charges. Missing token counts may still represent a billed attempt. Never expose this database publicly.

## Build for all installations

After deploying, verify the HTTPS certificate and /healthz from a separate network. With billing approved, request /v1/card-packs/home once and verify the next request uses cache. The first eligible request can cost money. Check the provider's usage page. Do not use this route for uptime probes.

At the Android repository root, use JDK 17 and Gradle 8.9. Substitute the actual stable origin without a path. This URL is public.

~~~sh
gradle -PSWARPLAY_CLUE_ORIGIN=https://YOUR-REAL-HOST.example :app:testDebugUnitTest :app:assembleDebug
gradle -PSWARPLAY_CLUE_ORIGIN=https://YOUR-REAL-HOST.example :app:assembleRelease
~~~

Alternatively configure the SWARPLAY_CLUE_ORIGIN environment variable or the GitHub Actions repository variable of that name. Only the public hostname goes there. Release builds require a configured origin or an explicit -PSWARPLAY_OFFLINE_RELEASE=true with no origin. Sign the release APK using the team's private Android signing process. Keep that signing key separate from API credentials. Do not distribute a debug build as a production release.

Test on two clean installations over different networks. Open Words, choose Get AI clues for review, approve both clues and try the Meaning hint in preview. Switch to airplane mode, restart, and verify both words and both languages. Check that declining replacement leaves the old pack intact. Stop the server and verify built-in clues still work. Maintain the same hostname and renew credentials on the host without rebuilding the app. An expired sponsor credit or server outage prevents fresh generation but leaves reviewed and built-in content available.
