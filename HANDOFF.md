# Asli: handoff (24 Dec 2026)

## Prompt for the next agent
You are continuing an Android app called **Asli** in `D:\projects\asli` (Windows 11, git-bash). Read this whole file, then the code, before changing anything. Do not rewrite what works.

**Owner's brief (their intent):** A supermarket-style scanner for Indian shoppers. Scan a pack's barcode or QR and see whether the product is good or bad for health based on its **ingredients and nutrition**, not its front-of-pack advertising. High sugar, fat, salt and harmful ingredients must be obvious. It should be a production-quality, competitive app: fast scanning, real APIs and backend, tested, with a current, human-designed UI (no purple gradients, no generic "AI" look). Research Indian competitors and improve on them. The owner has Android Studio and an emulator and is happy to be asked for things. They have limited AI credits, so be economical. They asked not to sink time into the emulator if it misbehaves.

**Your tasks, in order**
1. Run the app on a real phone (or a working emulator) and fix what breaks. The UI has never been seen running.
2. Check each flow: barcode scan, QR with GS1 Digital Link, marketing QR dialog, typed number, photo of barcode, label OCR, profile alerts, history, compare, offline, dark mode, large font, camera permission denied.
3. Review the UI on screen and polish it.
4. Work through "Not done" below.
Never invent nutrition data, legal thresholds or test results. Missing data must never produce a "Good" verdict.

## Layout
| Path | What |
|---|---|
| `core/` | Pure Kotlin: barcode/QR parsing, INS additive table, scoring, claim checks, allergen/diet alerts, label text parser, Open Food Facts JSON, alternatives. Tests in `core/src/test` |
| `app/` | Kotlin + Jetpack Compose: CameraX, ML Kit (barcode, text), Room, DataStore, OkHttp, Coil. Screens in `ui/` (Scan, Product, Label, History, Compare, You) |
| `app/src/main/assets/catalog.bin` | Offline snapshot, about 2,500 popular products sold in India (gzip JSON, ODbL) |
| `backend/` | FastAPI + SQLite: cache over Open Food Facts, user label submissions with admin approval |
| `tools/` | `build_catalog.py` (refresh snapshot), `make_fixtures.py` and `fixtures/` (test barcode, QR, label images) |

## Commands
```bash
cd /d/projects/asli
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"
./gradlew :core:test :app:assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug -PasliBackend=    # phone build without a backend (queries Open Food Facts directly)
./gradlew :app:assembleDebug -PasliBackend=https://your.host
(cd backend && uv run pytest -q)
(cd backend && ASLI_ADMIN_TOKEN=... uv run uvicorn main:app --port 8000)
```
Debug default backend is `http://10.0.2.2:8000` (emulator only; cleartext allowed for that host only).

## Design decisions (keep unless the owner says otherwise)
- Scoring is deterministic and on-device, starts at 100, shows every deduction. No LLM decides health.
- Verdicts: Good / Okay sometimes / Limit / Avoid / Not enough data / Cooking ingredient (salt, sugar, oil not scored).
- Personal alerts never change the score. No account. Brands cannot pay to change scores.
- "Name vs. label" checks state facts (e.g. "atta" name but maida listed first), never accuse.
- Visual style: warm paper background, ink text, colour only for judgements, heavy nutrition-label rules, red warning hexagons, Bricolage Grotesque + Instrument Sans (OFL, in `docs/licenses`).

## Thresholds and research
- Supreme Court judgment of 26 Nov 2026 directs FSSAI to base front-of-pack warnings on **total sugar, saturated fat and salt/sodium**. FSSAI has not notified final limits. **Re-check this before release.**
- Provisional, per 100 g solids: sugar 21 g, saturated fat 5 g, sodium 450 mg (values cited in that judgment). Per 100 ml drinks: 5 g, 3 g, 100 mg (Chile, Law 20.606).
- Source: https://www.sci.gov.in/sci-get-pdf/?diary_no=359882025&type=j&order_date=2026-11-26&from=latest_judgements_order
- Competitors looked at: TruthIn (India), Yuka (global, score weighted 60 nutrition / 30 additives / 10 organic). Overview: https://labelsaaf.com/learn/food-label-scanner-apps-india
- Intended edge: offline-first, works when a product is missing (read the label on-device), visible score working, name-vs-label checks, Indian diet profiles (Jain, vegetarian), alternatives from the same category.
- UI trend research was shallow. Do more if redesigning.

## Environment pitfalls
- Open Food Facts `/api/v2/search` returned 503 repeatedly. Single product `/api/v3/product/{code}` worked. Bulk fetch uses `search.openfoodfacts.org`.
- `compileSdk` needs 37.2 (libraries require 37.1+).
- AVD `Pixel_7_Pro`: went `offline` in adb and hung (only 2.8 GB of 15 GB RAM free at the time). Second attempt interrupted by a session failure. Prefer a physical phone.
- Two adb installs exist (`D:\projects\platform-tools` and the SDK); same version.

## Not done
- No physical-phone pass yet (emulator only), and no instrumented/UI tests.
- Backend not deployed (Dockerfile/fly.toml/README ready; needs hosting credentials). Rate limits are per IP, not per user; SQLite + in-memory limiter is single-process.
- No release signing, crash reporting or Play listing. Draft privacy note in `docs/PRIVACY.md` matches current code but needs owner/legal review, contact + host details, and a public URL; cloud backup is now off (`allowBackup="false"`) so local history/profile/labels stay on the phone.
- No Hindi or regional languages; OCR reads Latin script only.
- GS1 India (DataKart) and FSSAI data sources not integrated; access terms not verified. Live camera scanning of a physical pack is untested.
- Additive table is hand-curated from model knowledge with named sources; **a nutritionist or food-safety reviewer must verify it** before public release.
- Thresholds remain provisional pending FSSAI notification.

## Status log
### 2026-12-24 (session 2)
- Backend v0.2.0 (`43aa842`): SQLite WAL cache with stale fallback during OFF outages, per-barcode fetch coalescing, 404 caching, community label submissions + moderation queue with `/admin` page and caps, sliding-window IP rate limits (`ASLI_TRUST_PROXY` opt-in), ETag/Cache-Control + security headers, `/v1/stats`, Dockerfile/fly.toml/README. `uv run pytest -q`: 29 passed.
- Research notes in `docs/RESEARCH.md`: Indian/global competitors, data source licences/limits, FSSAI/Supreme Court status, architecture implications. Web search tool was unavailable (HTTP 402); only direct fetches of known URLs worked.
- Core/catalogue fixes (`086a3d4`): `tools/build_catalog.py` now keeps categories; catalogue rebuilt (2,531 products, 2,340 with categories; 394 KB gzip). `Scoring.isDrink` rewritten to use specific drink tags/words, handle powders/preparations/syrups/concentrates, ignore generic parent tags, and fall back to names only when tags are unusable. Missing ingredients now count as missing data, so blank lists never score Good. Label edit keeps total fat and carbohydrate with cross-field validation; share payload sends them; history scoring runs on `Dispatchers.Default`. `:core:test`: 33 passed. Catalogue report: Limit 1489, Not enough data 495, Good 129, Okay 158, Avoid 157, Not rated 103; 0 Good without ingredients.
- Emulator flow pass (Android 16, 1440×3120 @ 560 dpi): typed numbers (invalid check digit, found, real-but-empty OFF entry, not found, offline error + retry), photo barcode (Maggi), GS1 QR (Parle-G), marketing QR dialog, label OCR + manual edit + saturated>total fat error + share → admin approve → served as "Asli community (reviewed)", profile alerts (diabetes + milk allergy; score unchanged), history + compare, true offline lookup from bundled catalogue (airplane mode, backend off), text share sheet, camera denied, dark mode, 1.3× font scale.
- On-screen fixes: `AsliTheme` now provides `LocalContentColor` (dark mode headings were black); warning hexagon reads "HIGH SAT FAT"; "1 teaspoons" grammar; trace values display "<0.1"; scan screen forces light status/nav icons on its dark background; camera-off prompt points to photo/typed number; scan option row fits at 1.3×; history has "Clear this list" with confirmation; label share shows sent toast; You copy covers missing ingredients.
- Privacy/release prep: `android:allowBackup="false"` (local scan history, health concerns and saved labels no longer eligible for cloud backup); added `docs/PRIVACY.md` describing actual data flows (on-device ML Kit, lookups to backend/OFF, optional label submission, no analytics) with `TODO` placeholders for owner/legal.
- Design polish pass (`c924f77`): shared `TextLink` (48 dp touch target, flush with body margin) and `ClearHistoryDialog` in Components; "Clear scan history" on both History footer and You (hidden when no history; confirms first; saved labels kept; verified clearing empties the list and hides the You link while approved label stays); product pack-photo falls back gracefully if the image fails; ingredient "Show all" only appears when the text actually overflows; data warnings use error colour; compare basis says "Per 100 g", "Per 100 ml" or both depending on the pair; scan header tagline "Read the pack, not the ad."; dark-mode check of typed-number sheet and label form; marketing-QR dialog re-checked; backend suite (29) and core suite (33) still green.
