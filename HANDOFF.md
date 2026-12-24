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
| `core/` | Pure Kotlin: barcode/QR parsing, INS additive table, scoring, claim checks, allergen/diet alerts, label text parser, Open Food Facts JSON, alternatives, storefront shelves/search/rails (`Shop.kt`). Tests in `core/src/test` |
| `app/` | Kotlin + Jetpack Compose: CameraX, ML Kit (barcode, text), Room, DataStore, OkHttp, Coil. Screens in `ui/` (Home, Scan, Product, Label, History, Compare, You) |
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
./gradlew :app:connectedDebugAndroidTest      # needs emulator/device; no backend needed
./gradlew :app:assembleRelease -PasliBackend=https://your.host   # signed when keystore config/env set; see docs/RELEASE.md
(cd backend && uv run pytest -q)
(cd backend && ASLI_ADMIN_TOKEN=... uv run uvicorn main:app --port 8000)
```
Debug default backend is `http://10.0.2.2:8000` (emulator only; cleartext allowed for that host only). Release default backend is empty (direct OFF, label sharing hidden). Signing, R8 notes, pre-release checklist and Play Console notes are in `docs/RELEASE.md`; project overview in `README.md`; listing text in `fastlane/metadata/android/en-US/`.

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
- Keep AGP pinned to **9.4.0**: the owner's Android Studio supports up to AGP 9.4.0 and refuses to sync a project on 9.5.3.
- Open Food Facts `/api/v2/search` returned 503 repeatedly. Single product `/api/v3/product/{code}` worked. Bulk fetch uses `search.openfoodfacts.org`.
- `compileSdk` needs 37.2 (libraries require 37.1+).
- AVD `Pixel_7_Pro`: went `offline` in adb and hung (only 2.8 GB of 15 GB RAM free at the time). Second attempt interrupted by a session failure. Prefer a physical phone.
- Two adb installs exist (`D:\projects\platform-tools` and the SDK); same version.

## Not done
- No physical-phone pass yet (emulator only). Live camera scanning of a physical pack is untested. Instrumented Compose tests exist (`app/src/androidTest/.../AppFlowTest.kt`, 10 flows) and pass on the emulator; they do not cover camera frames, OCR from a photo, or the share-to-admin flow.
- Backend not deployed (Dockerfile/fly.toml/README ready; needs hosting credentials). Rate limits are per IP, not per user; SQLite + in-memory limiter is single-process.
- No real release signing key or Play Console account/upload; no crash reporting; no Play screenshots/feature graphic. Signing hook, R8 keep rule, `docs/RELEASE.md`, `README.md` and `fastlane` listing text are ready; only a debug-key-signed release has been verified on the emulator.
- Privacy note in `docs/PRIVACY.md` is still a draft: needs owner/legal review, operator/entity, contact, host region, retention details and a public URL. Play Data safety answers in `docs/RELEASE.md` are suggestions to verify against the current form.
- No Hindi or regional languages; OCR reads Latin script only.
- GS1 India (DataKart) and FSSAI data sources not integrated; access terms not verified.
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

### 2026-12-24 (session 3)
- Privacy prep committed in `47808b6`: `android:allowBackup="false"` + draft `docs/PRIVACY.md`.
- Instrumented Compose UI tests added (`app/src/androidTest/java/in/asli/app/AppFlowTest.kt`, 5 tests; `./gradlew :app:connectedDebugAndroidTest` BUILD SUCCESSFUL on emulator API 36, 5 passed): typed catalogue lookup for Parle-G scores 34 with high sugar/sat-fat warnings; invalid barcode shows error and keeps Look up disabled; Diabetes concern shows an alert without changing the score (toggled off afterwards); manual label entry saves and removes using new `label-*` testTags; history clear dialog Keep/Clear. Uses `androidx.compose.ui.test.junit4.v2.createAndroidComposeRule` with `GrantPermissionRule`.
- Real bug found by the tests: `CameraPreview` unbound camera/ML Kit analyser off the main thread in `finally`, throwing `IllegalStateException: Not in main thread` under test. Now unbinds inside `withContext(Dispatchers.Main.immediate)`. Still needs a live physical-phone camera check.
- Release path: optional release signing reading git-ignored `keystore.properties` or `ASLI_KEYSTORE`/`ASLI_KEYSTORE_PASSWORD`/`ASLI_KEY_ALIAS`/`ASLI_KEY_PASSWORD`; version 0.2.0 (code 2); `testOptions.animationsDisabled` + androidTest deps. First R8-minified release crashed on the scan screen (`BarcodeScanning.getClient` → NPE) because R8 shrank ML Kit's component registrars; `app/proguard-rules.pro` now keeps `com.google.firebase.components.ComponentRegistrar` constructors and `getComponents()`. Rebuilt, signed with the local debug keystore, `apksigner verify` passed (v2, 1 signer), installed on the emulator and verified the typed Parle-G lookup returns score 34. Real upload key/Play upload still to do.
- Docs: root `README.md` (layout, commands, data/licences); `docs/RELEASE.md` (signing, release checklist, Play Data safety suggestions, verified scope); `fastlane/metadata/android/en-US/{title,short_description,full_description}.txt` (checked against Play length limits).
- Backend: `GZipMiddleware` (minimum 1024 bytes) — large product payloads return `Content-Encoding: gzip` with `Vary: Accept-Encoding`, ETag/304 still works, small `/health` untouched. `uv run pytest -q`: 30 passed.
- Core: 5 new `LabelParserTest` cases (ingredient boundaries at Contains/Allergen/FSSAI, kJ→kcal, salt mg/g→sodium + sodium g/header-unit, Saturated/Trans Fatty Acids + carbohydrates/protein/fibre rows, sodium-bearing additive names ignored). `:core:test`: 38 passed, 0 failures.
- Licensing/About: bundled both OFL font licence texts in `app/src/main/assets/licenses/`; added an "About" section on the You screen (version from `BuildConfig.VERSION_NAME`, "no account, no ads, no analytics" note) and a "Font licences" dialog reading the bundled texts. Added instrumented test `aboutShowsVersionAndBundledFontLicences`; `:app:connectedDebugAndroidTest`: 6 passed, 0 failures. Screens checked on the emulator (light mode, About section + licence dialog).

### 2026-12-24 (session 4): storefront home
- `core/Shop.kt`: `Shelf` (11 shelves: Biscuits, Drinks, Snacks & namkeen, Noodles & pasta, Dairy, Breakfast, Health & drink mixes, Chocolates & sweets, Sauces & spreads, Atta/rice/dal, Oils/ghee/salt), classifier, `listed()` junk/non-food filter (drops barcode-named and non-food beauty/supplement entries), word-prefix `matches`/ranked `relevance`, pack de-duplication, `harmful` (AVOID then LIMIT with high warnings, worst first) and `goodPicks` (GOOD only, with ingredients, never not-enough-data), both spread one shelf per round. `Scoring`: `hasIngredients()` used for missing-data and good picks; `isDrink` handles dehydrated/coffee mixes, never treats confectionery/biscuits as drinks. `Claims`/`Additives` precompile regexes; `Profile.alerts` skips allergen scanning when no allergy concern is set.
- Homepage (`ui/HomeScreen.kt`, `startDestination="home"`): fixed header + search field (live search over ~2,216 listed packs with relevance ordering; empty state offers scan), dark "Scan a pack" banner, horizontal shelf chips (selecting a shelf swaps the rails for the filtered good-first 2-column grid), personal-health strip, "For you" rail when concerns are set, "Harmful to watch" and "Good picks" rails, and "All products" 2-column grid with real pack photos (Coil, lettered fallback). Cards show coloured grade pill (score + Good/Okay/Limit/Avoid/No data/Cooking), 2-line name, brand · pack size (sanitised against scraped junk), red high-nutrient line or "Missing …"/"Nothing high", and a "FOR YOU" badge for personal alerts. Personal alerts never change scores.
- `AsliViewModel`: scores the bundled catalogue once, parallelised in chunks on `Dispatchers.Default` (was ~2.5 s single-thread on emulator), de-duplicates, precomputes harmful/good rails, combines with DataStore concerns on the worker pool; `ShopState` exposes items, rails, personal rail and flagged count. Loading screen "Stocking the shelves…".
- Navigation: `home` is the start route; `scan` is pushed with a Back button; label save pops to `home` (no duplicate stack from product route).
- Product screen: `Health overview` (verdict, score, warning hexagons, personal alerts, key nutrients) and `Product overview` (brand, pack size, shelf, NOVA processing, listed categories) are explicit sections.
- Verification: `:core:test` 43 passed (catalogue report: 2,442 listed of 2,531 before de-dupe; no shelf 245); `:app:connectedDebugAndroidTest` 10 passed in 81 s (new flows: home rails/grades/warnings, search → product overview, empty search CTA, shelf chip filter); release minified build signed with local debug keystore, installed and checked home/scan/back on emulator. Screens checked light, dark, and 1.3× font (card metadata/warning rows scale with font scale); scan Back verified.
