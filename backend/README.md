# Asli backend

FastAPI + SQLite. Two jobs:

1. **Product lookup cache** in front of Open Food Facts, so scans are fast and we stay well inside
   OFF's published rate limit (15 product reads/min/IP). Responses are slimmed to the fields the
   app reads, cached for 7 days, and served stale if Open Food Facts is down.
2. **Community label submissions.** Anything a user photographs and sends is held as `pending`
   until a human approves it in `/admin`. Approved entries are served before Open Food Facts and
   stored in the same JSON shape, so the app has one parser.

## Run locally

```bash
cd backend
ASLI_ADMIN_TOKEN=change-me ASLI_CONTACT_EMAIL=you@example.com uv run uvicorn main:app --port 8000
```

- API docs: http://localhost:8000/docs
- Moderation UI: http://localhost:8000/admin (paste the admin token; it is kept in the browser tab only)
- Health: http://localhost:8000/health
- Tests: `uv run pytest -q`

Debug Android builds point at `http://10.0.2.2:8000` by default (the emulator's view of this machine).

## API

| Method | Path | Notes |
|---|---|---|
| `GET` | `/health` | `{"ok": true, "version": "0.2.0"}`; 503 if the database is unavailable |
| `GET` | `/v1/stats` | Counts of cached and approved community products |
| `GET` | `/v1/products/{barcode}` | `200 {"source": ..., "product": {...}}`, `404`, `422` invalid GTIN, `429`, `503` OFF down with no cached copy. Supports `ETag`/`If-None-Match` and `Cache-Control`. |
| `POST` | `/v1/submissions` | `201 {"id", "status": "pending"}`; `200 {"duplicate": true}` if identical content is already pending/approved |
| `GET` | `/v1/admin/submissions?status=pending\|approved\|rejected\|all` | Requires `X-Admin-Token` |
| `POST` | `/v1/admin/submissions/{id}/{approve\|reject\|reopen}` | Optional JSON body `{"note": "..."}` |
| `GET` | `/admin` | Self-contained moderation page (no external scripts) |

Barcodes are validated with the GS1 check digit and normalised like the app: UPC-A gains a leading
zero, a GTIN-14 with a leading zero is trimmed. GTIN-8 and GTIN-13 are kept as-is.

### Submission fields

All nutrition values are per 100 g (or per 100 ml when `is_drink` is true) and optional:
`energy_kcal` (0–910), `sugar_g` (0–100), `sat_fat_g` (0–100), `total_fat_g` (0–100),
`trans_fat_g` (0–100), `carbs_g` (0–100), `protein_g` (0–100), `fibre_g` (0–100),
`sodium_mg` (0–40 000). Text: `name` (2–120), `brand` (≤80), `quantity` (≤40),
`ingredients` (≤3000).

Refused with 422: unknown fields, sugar greater than carbohydrate, saturated or trans fat greater
than total fat, or a submission with neither ingredients nor a single nutrition value. Text is
NFKC-normalised, stripped of control/bidi/zero-width characters and excess whitespace.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `ASLI_DB` | `backend/asli.db` | SQLite file (WAL mode). Put it on a persistent volume in production. |
| `ASLI_ADMIN_TOKEN` | unset | Admin endpoints are closed while unset. Use a long random value. |
| `ASLI_CONTACT_EMAIL` | unset | Included in the Open Food Facts `User-Agent`, as OFF asks. |
| `ASLI_OFF_URL` | `https://world.openfoodfacts.org` | Point at staging (`https://world.openfoodfacts.net`) for testing. |
| `ASLI_TRUST_PROXY` | `0` | Set to `1` only behind a trusted proxy (Fly/Render/nginx) so per-IP limits use `Fly-Client-IP` / the last `X-Forwarded-For` hop. Leave off when directly exposed. |
| `ASLI_LOOKUP_PER_MIN` | `120` | Product lookups per IP per minute. `0` disables. |
| `ASLI_SUBMIT_PER_HOUR` | `20` | Submissions per IP per hour. `0` disables. |
| `ASLI_MAX_PENDING` | `1000` | Global pending-queue cap. |
| `ASLI_ADMIN_FAIL_PER_10MIN` | `20` | Wrong admin tokens per IP before a 10-minute cool-down. |
| `ASLI_LOG_LEVEL` | `INFO` | Python log level. |

Rate-limit windows live in memory (one process) and deliberately never store IP addresses on disk.

## Deploy

**Fly.io** (config in `fly.toml`, persistent volume mounted at `/data`):

```bash
cd backend
fly launch --no-deploy --copy-config   # once; rename app in fly.toml
fly volumes create asli_data --region bom --size 1
fly secrets set ASLI_ADMIN_TOKEN="$(openssl rand -hex 24)" ASLI_CONTACT_EMAIL=you@example.com
fly deploy
```

Then build the app against it:

```bash
./gradlew :app:assembleDebug -PasliBackend=https://<your-app>.fly.dev
```

**Any Docker host**:

```bash
docker build -t asli-api backend
docker run -d -p 8000:8000 -v asli_data:/data \
  -e ASLI_ADMIN_TOKEN=... -e ASLI_CONTACT_EMAIL=... -e ASLI_TRUST_PROXY=1 asli-api
```

Keep **one** instance: SQLite and the in-memory rate limiter assume a single process.

## Operations

- **Backup:** `sqlite3 /data/asli.db ".backup '/data/backup.db'"` (safe while running), then copy off-box.
- **Moderation:** open `/admin`, paste the token, review the nutrition values against the label,
  then Approve or Reject (optionally with a note). Mistakes can be reopened or approval revoked.
  Only approve what the label actually says — never fill gaps with guesses.
- **Data licence:** Open Food Facts data is ODbL; image URLs point at OFF (CC-BY-SA).
  The app attributes OFF on every product page. Submissions sent to Asli are user-provided label data;
  if OFF integration is added later, OFF asks that contributions be shared back with them.
- **Privacy:** submissions contain no account, device ID or IP. Don't add logging of request bodies.

## Known limits

- Product lookups are cached per barcode; there is no batch or search endpoint yet.
- `fiber_100g` is the only fibre spelling read by the app, matching OFF.
- Nutrition values OFF only has in "prepared" form (`*_prepared_100g`) are not used, because the pack
  as sold is different from the prepared dish.
