"""Builds the offline catalogue bundled with the app: the most-scanned Indian products on Open Food Facts.

    python tools/build_catalog.py [pages]

Data (c) Open Food Facts contributors, Open Database License (ODbL).
"""
import gzip
import json
import pathlib
import sys
import time
import urllib.parse
import urllib.request

OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/catalog.bin"
FIELDS = ("code,product_name,brands,quantity,categories_tags,ingredients_text,ingredients_text_en,"
          "additives_tags,allergens_tags,nutriments,nova_group,image_front_url")
KEEP = ("energy-kcal_100g", "sugars_100g", "saturated-fat_100g", "sodium_100g", "fat_100g",
        "trans-fat_100g", "carbohydrates_100g", "proteins_100g", "fiber_100g")


def fetch(page: int) -> list:
    query = urllib.parse.urlencode({
        "q": 'countries:"en:india"', "sort_by": "-unique_scans_n", "page_size": 100, "page": page, "fields": FIELDS,
    })
    req = urllib.request.Request(f"https://search.openfoodfacts.org/search?{query}",
                                 headers={"User-Agent": "Asli/0.1 (catalogue build)"})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)["hits"]
        except Exception as e:
            print(f"page {page} attempt {attempt + 1}: {e}", flush=True)
            time.sleep(15 * (attempt + 1))
    return []


def slim(p: dict) -> dict | None:
    name = (p.get("product_name") or "").strip()
    nutriments = {k: v for k, v in (p.get("nutriments") or {}).items() if k in KEEP and v != ""}
    ingredients = (p.get("ingredients_text_en") or p.get("ingredients_text") or "").strip()
    if not name or not p.get("code") or (not ingredients and "sugars_100g" not in nutriments):
        return None
    out = {k: p[k] for k in ("code", "brands", "quantity", "additives_tags", "allergens_tags", "nova_group",
                             "image_front_url") if p.get(k)}
    if isinstance(out.get("brands"), list):
        out["brands"] = ",".join(b.removeprefix("xx:") for b in out["brands"])
    out.update(product_name=name, ingredients_text=ingredients, nutriments=nutriments,
               categories_tags=(p.get("categories_tags") or [])[-6:])
    return out


def main() -> None:
    pages = int(sys.argv[1]) if len(sys.argv) > 1 else 40
    products: dict[str, dict] = {}
    for page in range(1, pages + 1):
        batch = fetch(page)
        if not batch:
            break
        for p in batch:
            if s := slim(p):
                products[s["code"]] = s
        print(f"page {page}: {len(products)} kept", flush=True)
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_bytes(gzip.compress(json.dumps(list(products.values()), separators=(",", ":")).encode(), 9))
        time.sleep(3)  # Be polite to a free service.
    print(f"done: {len(products)} products, {OUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
