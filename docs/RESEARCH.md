# Market, competitor and data-source research

Snapshot: 24 December 2026. Sources were read directly on this date unless marked otherwise. Where a
figure comes only from the handoff or a single secondary page, it says so. Search engines were
unavailable during this pass, so nothing here should be treated as a substitute for re-checking
regulatory status before release.

## 1. Who we are up against

| App | What it does | What users like / why it sells | Weak spots Asli can beat |
|---|---|---|---|
| **TruthIn** (Natfirst, India) | Barcode scan, health rating "built with doctors and nutritionists". India Today (17 Dec 2025): 55,000+ indexed products, 8,000+ ingredients, 200+ nutrients; company claims 1.3 M downloads, ~150k monthly active users. ICMR–NIN recognised it as a "Promising Innovation" (Dec 2025). | Trust through medical/nutritionist association and a large Indian product index. | Barcode-only per LabelSaaf's Sept 2026 comparison, so an uncatalogued pack gives no answer. Closed method; commercial backing. No visible offline mode or label-photo fallback. |
| **LabelSaaf** (India, web + iOS + Android) | Label OCR (photo of nutrition table + ingredients) and barcode; score 0–100 in five bands; every point traced to a printed figure. Uses Nutri-Score 2023 point ladders with cut-offs re-fitted on Indian packs. Flags added sugar above 10 g/100 g (cites ICMR–NIN 2024). Rubric is versioned; missing rows cap the score instead of being guessed. | "Works on any pack" via label photo; radical transparency (method page, "what we refuse" page); no ads, no brand pay. | No offline catalogue; no Indian diet profiles (Jain/vegetarian) or personal allergy alerts; no "name vs. label" claim checks; no alternatives from the shelf; score bands are their own, not tied to the awaited FSSAI warning limits. |
| **FactsScan** (India) | Barcode → score /100 and A–E grade. LabelSaaf listed Play 4.35 (265 ratings, 1 lakh+ installs) and App Store 4.17 (35 ratings) on 25 Sep 2026. | Simple grade, established install base. | Database-only; little public methodology; no offline or OCR fallback visible. |
| **Open Food Facts** (non-profit, global) | Volunteer barcode database (~23,000 Indian products per LabelSaaf, Sep 2026); open data (ODbL). Play 4.04 from 7,664 ratings, 10 lakh+ installs. | Free, open, huge global coverage, community contributions. | Data often incomplete or stale, no Indian-specific verdict, no guidance for shoppers. This is also our primary data source. |
| **Yuka** (France, global) | Barcode → score /100 with three weighted parts (60% nutrition, 30% additives, 10% organic per handoff), flagged additives, better-product suggestions, strict independence (no ads, no brand influence; premium-funded). ~91 M users claimed on site. Not listed in India's App Store; India absent from its availability list (LabelSaaf, Sep 2026). | Strong brand trust, clean instant verdict, alternative suggestions, independence. | Not built for India: no Indian packaged-food coverage, no FSSAI/Indian threshold framing, no Indian diet profiles, not officially available here. |
| **GS1 India Smart Consumer** | Official app backed by DataKart (brand-owner supplied master data): manufacturer, ingredients, FSSAI licence number, shelf life, expiry/authenticity checks, product reviews/promos. | Authoritative brand-supplied data; promoted by FMCG brands (Lay's, Pepsi, Tropicana, etc.). | Not a health verdict: no score, no warning flags, no comparisons. Only covers brands that publish to DataKart. Potential partner/data source rather than pure rival. |

### What the market rewards
1. **An instant, legible verdict** (a number/band/colour) rather than a data dump.
2. **Trust and independence** — "no brand can pay", transparent method, named sources. Every serious
   competitor leads with this, and LabelSaaf even publishes a "what we refuse" page. Our no-account,
   on-device deterministic scoring and visible arithmetic fit this directly.
3. **It must answer for the pack in the shopper's hand** — barcode first, label-photo fallback when
   the barcode is missing. This is the clearest functional gap between TruthIn/FactsScan and LabelSaaf.
4. **Indian specificity** — Indian products, Indian names and aliases (maida/atta, vanaspati,
   jaggery, palmolein, INS numbers printed without "E"), Indian diet contexts (vegetarian, Jain,
   eggetarian), and the FSSAI warning-label debate. Yuka shows the value of alternatives.
5. **"Why did it get this score?"** is the most common user question according to LabelSaaf's FAQ.
   We already show every deduction; keep that front and centre.

### Where Asli is differentiated today
- Works with **no signal** for ~2,500 popular Indian products (OFF snapshot) — none of the Indian
  rivals advertise offline coverage.
- **On-device label reading** (ML Kit OCR + parser + manual correction) when the barcode is unknown
  or the data is incomplete — equals LabelSaaf and beats barcode-only apps.
- **Never calls a product Good on missing data**: requires sugar, saturated fat, sodium *and* an
  ingredient list (tightened in this pass).
- **Name vs. label checks** (e.g. "atta" on the front, maida listed first) stated as facts.
- **Personal alerts** for Indian diets/allergies (Jain, vegetarian, diabetes, hypertension, etc.)
  that never alter the comparable score.
- **Alternatives from the same shelf** once categories are present, and a **moderated community
  label backend** so missing products improve over time.
- **Drink-aware thresholds** using per-100 ml limits, including colas and flavoured milks (fixed in
  this pass; the snapshot previously had no categories and scored colas as solids).

### Gaps still open (priority order)
1. Hindi and regional-language OCR/labels (ML Kit Latin only today).
2. No deployment of the backend yet; submissions cannot reach other users until it is hosted.
3. FSSAI/GS1 data; brand-verified ingredient data would raise trust (DataKart partnership route).
4. Barcode-from-photo and OCR accuracy on real Indian packs (curved packs, dual columns, per-serve
   vs per-100 tables).
5. Additive table needs a qualified food-safety reviewer; currently curated from named sources.
6. Onboarding/education ("how we score", "what we refuse") is buried in the You tab.

## 2. Data sources and APIs

| Source | What it gives | Access / cost | Licence | Fit for Asli |
|---|---|---|---|---|
| **Open Food Facts API v3** (`world.openfoodfacts.org/api/v3/product/{code}`) | Per-product JSON: name, brands, categories, ingredients text, additives tags, allergens, nutriments, NOVA, image URL. Search via `search.openfoodfacts.org` (Search-a-licious). | Free. **Rate limits: 15 product reads/min/IP and 10 searches/min/IP**; global 503s possible. Bulk users asked to use nightly dumps (MongoDB / JSONL / Parquet / CSV). Custom `User-Agent: App/Version (contact)` required; writes need an account. Staging: `world.openfoodfacts.net` (`off:off`). | ODbL (database), DbCL (contents), CC-BY-SA (images). Share-alike: share improvements back; attribute prominently. | **Primary source** for barcode data and the bundled catalogue. Our backend cache exists to respect the 15/min limit and survive OFF outages. Note `search` returns categories in `categories`, not `categories_tags` (fixed in `tools/build_catalog.py`). Values OFF only has as `*_prepared_100g` are deliberately ignored. |
| **GS1 India DataKart / Smart Consumer** | Brand-owner master data: product name, ingredients, FSSAI licence, manufacturer, shelf life, pack details; synced to GS1 Cloud / Verified by GS1. | DataKart login is tied to a GS1 India barcode subscription; "DataKart for Solution Providers" and premium tiers exist. Access terms and API availability not verified in this pass. | GS1 India terms (not open). | Best long-term route to **verified Indian product identity and ingredients**. Needs an outreach email/partnership conversation before any integration. Not a nutrition database. |
| **FSSAI** | Regulator; FoSCoS licence numbers are printed on packs; draft FoPL policy; no public product-level nutrition API found. | Public website/regulations only. | Government data, terms vary. | Use FSSAI licence numbers (if obtained via DataKart) for authenticity; use notified FoPL thresholds when published. Do not scrape. |
| **ICMR–NIN IFCT 2017** | Indian Food Composition Tables for ~500 generic Indian foods (raw/ cooked staples, dals, vegetables, etc.). | Published tables/PDF; no official API found. | Academic/government publication; verify reuse terms. | Useful later for generic/loose foods and recipes; not for branded packs. |
| **USDA FoodData Central** | Generic foods + US branded foods, nutrition per 100 g. | Free API key; 1,000 requests/hour/IP (DEMO_KEY 30/hr). | Public domain (CC0). | Low priority: not Indian packaged products. Possible fallback for generic ingredients. |
| **Nutritionix / Edamam** (commercial) | Natural-language nutrition, branded/restaurant items, UPC lookup. | Paid API tiers; keys required; terms not verified in this pass. | Commercial. | Only if expanding to restaurant/loose foods; US-centric coverage and cost make it a poor fit for Indian packs now. |
| **Retailer apps (Blinkit, Zepto, BigBasket, Amazon, Flipkart)** | Product listings sometimes include label photos. | No public API; scraping is against terms and brittle. | Not licensed for reuse. | Do not scrape. Could later accept user-submitted label photos (already supported). |

### Architecture implications
- Keep **OFF behind our own cache** (implemented): barcode → slimmed product, 7-day TTL, stale copy
  on outage, request coalescing. One upstream call per barcode per week instead of one per scan.
- Cache normalised **barcode keys** (UPC-A → EAN-13, padded GTIN-14 trimmed) to match OFF keys.
- Ship the **offline snapshot** (~1,500–2,500 popular India products, gzip JSON, currently 2,531
  raw entries) so scanning never depends on signal; refresh periodically with `tools/build_catalog.py`.
- Community contributions are **moderated** before display; promote them into the snapshot
  occasionally and (per ODbL) consider offering them back to OFF.
- Do not fetch OFF directly from phones in normal builds — the rate limit is per IP, and carrier NAT
  would share it across many users. The `-PasliBackend=` debug build option remains only for
  development.

## 3. Regulatory context (verify before release)

- FSSAI's **2022 draft** front-of-pack labelling policy proposed a Health Star Rating-style system;
  consumer and public-health groups opposed it as a potential "health halo" (India Today,
  17 Dec 2025).
- A Supreme Court public-interest case pressed for mandatory **warning labels** on foods high in
  salt, sugar and fat and ultra-processed foods. India Today (17 Dec 2025) reported the Court
  directed FSSAI to submit final recommendations by **20 January 2026**.
- The handoff records a **Supreme Court judgment of 26 November 2026** asking FSSAI to base
  front-of-pack warnings on **total sugar, saturated fat and salt/sodium**, with final FSSAI limits
  **not yet notified** as of 24 Dec 2026. The judgment PDF was not re-fetched in this pass.
- Asli therefore uses provisional thresholds, clearly labelled in-app:
  - Solids per 100 g: **21 g sugar, 5 g saturated fat, 450 mg sodium** (values cited in that
    judgment / FSSAI 2022 draft).
  - Drinks per 100 ml: **5 g sugar, 3 g saturated fat, 100 mg sodium** (Chile Law 20.606 final
    limits).
- LabelSaaf additionally cites **ICMR–NIN 2024** guidance flagging added sugar above **10 g/100 g**.
  We do not score added sugar separately (OFF data rarely distinguishes it); worth watching when
  FSSAI notifies rules.
- Re-check: Supreme Court judgment text, FSSAI notified FoPL limits, and the ICMR–NIN 2024 added
  sugar guidance before public release. Update `Scoring.kt`, `YouScreen.kt` and this document
  together, and bump a rubric version shown to users.

## 4. Selling points to sharpen

1. **"Works without internet, and on packs no app has listed yet."** — offline snapshot + on-device
   label reading. Make this a first-run message, not a hidden feature.
2. **"See the maths."** — every point traceable to a number on the pack; show the cap reasons and
   the source for each additive. LabelSaaf proves customers reward this.
3. **"The front of the pack doesn't get a vote."** — name-vs-label checks are unique today.
4. **"Made for Indian kitchens and diets."** — Jain/vegetarian/eggetarian, maida/atta, vanaspati,
   Indian aliases; avoid generic Western scoring.
5. **"No account, no ads, no brand money."** — already true, but it must be visible in-app.
