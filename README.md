# Asli

An Android food-label scanner for Indian shoppers. Point it at a pack's barcode or QR code to see
what is actually inside — sugar, saturated fat, sodium, additives, allergens and claims — judged on
the ingredients and nutrition table, not the front-of-pack advertising.

- **Deterministic, on-device scoring.** Starts at 100 and shows every deduction. No LLM decides
  whether a food is healthy, and no brand can pay to change a score.
- **A storefront home, not a camera screen.** Search or browse ~2,200 real Indian packs across
  eleven shelves, each card showing its grade and high sugar / saturated fat / salt flags, with
  "Harmful to watch" and "Good picks" rails scored on the phone. Every product opens to a health
  overview (verdict, warning hexagons, nutrients, personal alerts) and a product overview (brand,
  pack size, shelf, NOVA processing, ingredients, additives).
- **Works when a product is missing.** A bundled offline catalogue of ~2,500 popular Indian
  products answers scans with no network at all; when the barcode is unknown, read the label with
  the camera or type the numbers and get the same score.
- **Personal alerts without changing the score.** Tick concerns such as diabetes, high blood
  pressure, milk allergy, Jain or vegan, and products are flagged for you on the phone. No account.
- **No ads, no analytics, no cloud backup.** Health concerns, scan history and saved labels stay in
  app-private storage.
- **Community corrections.** A label you photograph can be sent for review; approved entries are
  served to everyone as "Asli community (reviewed)".

Asli is not medical advice, and its front-of-pack thresholds are provisional until FSSAI notifies
final limits (see [HANDOFF.md](HANDOFF.md) and [docs/RESEARCH.md](docs/RESEARCH.md)).

## Layout

| Path | What |
|---|---|
| `core/` | Pure Kotlin: GTIN/GS1 Digital Link parsing, INS additive table, scoring, claim checks, allergen/diet alerts, OCR label parser, Open Food Facts JSON, alternatives, storefront shelves/search (`Shop.kt`). Unit tests in `core/src/test`. |
| `app/` | Kotlin + Jetpack Compose: CameraX, bundled ML Kit barcode + text recognition, Room, DataStore, OkHttp, Coil. Screens in `app/src/main/java/in/asli/app/ui/` (Home, Scan, Product, Label, History, Compare, You). Instrumented Compose tests in `app/src/androidTest/`. |
| `app/src/main/assets/catalog.bin` | Offline snapshot of popular Indian products (gzip JSON, derived from Open Food Facts, ODbL). |
| `backend/` | FastAPI + SQLite: a caching, rate-limited lookup service in front of Open Food Facts plus a moderated community-label queue with an `/admin` page. |
| `tools/` | `build_catalog.py` (refresh the offline snapshot), `make_fixtures.py` + `fixtures/` (test barcodes, QR codes and label photos). |
| `docs/` | [PRIVACY.md](docs/PRIVACY.md) (draft), [RESEARCH.md](docs/RESEARCH.md), [RELEASE.md](docs/RELEASE.md), font/additive licences in `docs/licenses/`. |
| `fastlane/` | Play Store listing text (title, short and full description). |

## Build and test

Prerequisites: JDK 17 (Android Studio's bundled JBR is fine), Android SDK with API 37.2, and
[uv](https://docs.astral.sh/uv/) for the backend. Set `JAVA_HOME` to your JDK first.

```powershell
# Unit tests + debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew :core:test :app:assembleDebug --console=plain

# Instrumented Compose UI tests (needs a running emulator or device; no backend needed)
./gradlew :app:connectedDebugAndroidTest --console=plain

# Backend tests
cd backend
uv run pytest -q
```

### Run the backend locally

```powershell
cd backend
$env:ASLI_ADMIN_TOKEN="change-me"; $env:ASLI_CONTACT_EMAIL="you@example.com"
uv run uvicorn main:app --port 8000
```

Debug builds point at `http://10.0.2.2:8000` (the host machine as seen from the Android emulator;
cleartext is allowed for that host only, in the debug manifest). Moderation UI:
<http://localhost:8000/admin>. See [backend/README.md](backend/README.md) for the API, configuration
and deployment (Dockerfile and `fly.toml` are included).

Want a debug build that skips the backend and queries Open Food Facts directly?

```powershell
./gradlew :app:assembleDebug -PasliBackend= --console=plain
```

### Release builds

Release builds are minified with R8, signed when a keystore is supplied, and default to **no
backend** (direct Open Food Facts lookups; the "share label for review" option is hidden). To ship
with the backend, pass its HTTPS URL:

```powershell
./gradlew :app:assembleRelease -PasliBackend=https://api.example.com --console=plain
```

Signing, the release pre-flight checklist and Play Console notes are in
[docs/RELEASE.md](docs/RELEASE.md).

## Data and licences

- Product data comes from [Open Food Facts](https://world.openfoodfacts.org) (ODbL) and Asli
  community labels. The app and backend send a descriptive `User-Agent`; set `ASLI_CONTACT_EMAIL`
  on the backend as Open Food Facts asks.
- Fonts (Bricolage Grotesque, Instrument Sans) are under the SIL Open Font License; licence files
  are in `docs/licenses/`.
- Scores, thresholds and the additive table are Asli's own; the additive table is hand-curated and
  still needs review by a nutritionist or food-safety professional before public release.
