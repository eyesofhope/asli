"""Asli backend: a cache in front of Open Food Facts plus a moderated queue of user-submitted labels.

Products are returned in Open Food Facts' own JSON shape so the app has one parser.
"""
import json
import os
import re
import sqlite3
import time
from contextlib import closing

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

DB_PATH = os.environ.get("ASLI_DB", os.path.join(os.path.dirname(__file__), "asli.db"))
OFF = "https://world.openfoodfacts.org"
UA = {"User-Agent": "Asli/0.1 (Indian food label scanner)"}
FIELDS = ",".join([
    "code", "product_name", "brands", "quantity", "categories_tags", "ingredients_text",
    "ingredients_text_en", "additives_tags", "allergens_tags", "nutriments", "nova_group",
    "image_front_url",
])
PRODUCT_TTL = 7 * 24 * 3600
MISS_TTL = 6 * 3600

app = FastAPI(title="Asli API", version="0.1.0")


def db() -> sqlite3.Connection:
    con = sqlite3.connect(DB_PATH, timeout=10)
    con.row_factory = sqlite3.Row
    con.executescript(
        """
        CREATE TABLE IF NOT EXISTS cache (key TEXT PRIMARY KEY, body TEXT, fetched_at REAL NOT NULL);
        CREATE TABLE IF NOT EXISTS submissions (
            id INTEGER PRIMARY KEY AUTOINCREMENT, barcode TEXT NOT NULL, body TEXT NOT NULL,
            status TEXT NOT NULL DEFAULT 'pending', created_at REAL NOT NULL);
        CREATE INDEX IF NOT EXISTS submissions_lookup ON submissions (barcode, status);
        """
    )
    return con


def cached(key: str, ttl: float):
    """Returns (hit, value). A stored NULL means 'known not to exist'."""
    with closing(db()) as con:
        row = con.execute("SELECT body, fetched_at FROM cache WHERE key = ?", (key,)).fetchone()
    if not row:
        return False, None
    age = time.time() - row["fetched_at"]
    if age > (ttl if row["body"] is not None else MISS_TTL):
        return False, None
    return True, json.loads(row["body"]) if row["body"] is not None else None


def stale(key: str):
    with closing(db()) as con:
        row = con.execute("SELECT body FROM cache WHERE key = ?", (key,)).fetchone()
    return json.loads(row["body"]) if row and row["body"] is not None else None


def store(key: str, value) -> None:
    with closing(db()) as con, con:
        con.execute(
            "INSERT OR REPLACE INTO cache VALUES (?, ?, ?)",
            (key, None if value is None else json.dumps(value), time.time()),
        )


def off_get(path: str, params: dict) -> httpx.Response:
    return httpx.get(f"{OFF}{path}", params=params, headers=UA, timeout=12)


def valid_gtin(code: str) -> bool:
    if not re.fullmatch(r"\d{8}|\d{12,14}", code):
        return False
    total = sum(int(c) * (3 if i % 2 == 0 else 1) for i, c in enumerate(reversed(code[:-1])))
    return (10 - total % 10) % 10 == int(code[-1])


def require_gtin(barcode: str) -> str:
    if not valid_gtin(barcode):
        raise HTTPException(422, "Not a valid product barcode")
    return barcode


@app.get("/health")
def health():
    return {"ok": True}


@app.get("/v1/products/{barcode}")
def product(barcode: str):
    require_gtin(barcode)
    with closing(db()) as con:
        row = con.execute(
            "SELECT body FROM submissions WHERE barcode = ? AND status = 'approved' ORDER BY id DESC LIMIT 1",
            (barcode,),
        ).fetchone()
    if row:
        return {"source": "Asli community (reviewed)", "product": json.loads(row["body"])}

    key = f"p:{barcode}"
    hit, value = cached(key, PRODUCT_TTL)
    if not hit:
        try:
            r = off_get(f"/api/v3/product/{barcode}", {"fields": FIELDS})
            if r.status_code == 404:
                value = None
            else:
                r.raise_for_status()
                value = r.json()["product"]
            store(key, value)
        except (httpx.HTTPError, KeyError, ValueError):
            value = stale(key)
            if value is None:
                raise HTTPException(503, "Product database is unreachable")
    if value is None:
        raise HTTPException(404, "Product not found")
    return {"source": "Open Food Facts", "product": value}


class Submission(BaseModel):
    barcode: str
    name: str = Field(min_length=2, max_length=120)
    brand: str = Field(default="", max_length=80)
    ingredients: str = Field(default="", max_length=3000)
    is_drink: bool = False
    energy_kcal: float | None = Field(default=None, ge=0, le=910)
    sugar_g: float | None = Field(default=None, ge=0, le=100)
    sat_fat_g: float | None = Field(default=None, ge=0, le=100)
    sodium_mg: float | None = Field(default=None, ge=0, le=40000)
    protein_g: float | None = Field(default=None, ge=0, le=100)
    fibre_g: float | None = Field(default=None, ge=0, le=100)


MAX_PENDING_PER_BARCODE = 5


@app.post("/v1/submissions", status_code=201)
def submit(s: Submission):
    require_gtin(s.barcode)
    nutriments = {
        "energy-kcal_100g": s.energy_kcal, "sugars_100g": s.sugar_g, "saturated-fat_100g": s.sat_fat_g,
        "sodium_100g": None if s.sodium_mg is None else s.sodium_mg / 1000,
        "proteins_100g": s.protein_g, "fiber_100g": s.fibre_g,
    }
    body = {
        "code": s.barcode, "product_name": s.name.strip(), "brands": s.brand.strip(),
        "ingredients_text": s.ingredients.strip(),
        "categories_tags": ["en:beverages"] if s.is_drink else [],
        "nutriments": {k: v for k, v in nutriments.items() if v is not None},
    }
    with closing(db()) as con, con:
        pending = con.execute(
            "SELECT COUNT(*) FROM submissions WHERE barcode = ? AND status = 'pending'", (s.barcode,)
        ).fetchone()[0]
        if pending >= MAX_PENDING_PER_BARCODE:
            raise HTTPException(429, "This product is already waiting for review")
        cur = con.execute(
            "INSERT INTO submissions (barcode, body, created_at) VALUES (?, ?, ?)",
            (s.barcode, json.dumps(body), time.time()),
        )
    return {"id": cur.lastrowid, "status": "pending"}


def admin(x_admin_token: str = Header(default="")):
    token = os.environ.get("ASLI_ADMIN_TOKEN")
    if not token or x_admin_token != token:
        raise HTTPException(403, "Admin token required")


@app.get("/v1/admin/submissions", dependencies=[Depends(admin)])
def pending_submissions():
    with closing(db()) as con:
        rows = con.execute("SELECT id, barcode, body FROM submissions WHERE status = 'pending' ORDER BY id").fetchall()
    return [{"id": r["id"], "barcode": r["barcode"], "product": json.loads(r["body"])} for r in rows]


@app.post("/v1/admin/submissions/{submission_id}/{decision}", dependencies=[Depends(admin)])
def decide(submission_id: int, decision: str):
    if decision not in ("approve", "reject"):
        raise HTTPException(422, "Decision must be approve or reject")
    status = "approved" if decision == "approve" else "rejected"
    with closing(db()) as con, con:
        cur = con.execute("UPDATE submissions SET status = ? WHERE id = ?", (status, submission_id))
    if cur.rowcount == 0:
        raise HTTPException(404, "No such submission")
    return {"id": submission_id, "status": status}
