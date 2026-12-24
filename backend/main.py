"""Asli backend.

A small, production-minded service with two jobs:

1. Cache Open Food Facts product lookups so the phone gets a fast, stable answer
   (and so we are polite to OFF's rate limits), falling back to the last good copy
   if OFF is down.
2. Take label submissions from users and hold them for review. Only approved
   submissions are served, ahead of Open Food Facts, and they are stored in Open
   Food Facts' own JSON shape so the app only needs one parser.

Run locally:
    ASLI_ADMIN_TOKEN=change-me uv run uvicorn main:app --port 8000
Moderation UI: http://localhost:8000/admin
"""
from __future__ import annotations

import hashlib
import json
import logging
import os
import re
import secrets
import sqlite3
import threading
import time
import unicodedata
from contextlib import closing
from pathlib import Path
from typing import Any, Literal

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request
from fastapi.middleware.gzip import GZipMiddleware
from fastapi.responses import HTMLResponse, JSONResponse, PlainTextResponse, Response
from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

VERSION = "0.2.0"
DB_PATH = os.environ.get("ASLI_DB", os.path.join(os.path.dirname(__file__), "asli.db"))
OFF = os.environ.get("ASLI_OFF_URL", "https://world.openfoodfacts.org").rstrip("/")
CONTACT = os.environ.get("ASLI_CONTACT_EMAIL", "").strip()
UA = f"Asli/{VERSION} ({CONTACT or 'Indian food label scanner; set ASLI_CONTACT_EMAIL'})"

# Nutriments the app reads, per 100 g or 100 ml. Everything else OFF sends is dropped.
NUTRIENT_KEYS = (
    "energy-kcal_100g", "sugars_100g", "saturated-fat_100g", "sodium_100g", "fat_100g",
    "trans-fat_100g", "carbohydrates_100g", "proteins_100g", "fiber_100g",
)
PRODUCT_KEYS = (
    "product_name", "brands", "quantity", "image_front_url", "ingredients_text", "ingredients_text_en",
    "additives_tags", "allergens_tags", "nova_group", "categories_tags",
)
FIELDS = ",".join(["code", *PRODUCT_KEYS, "nutriments"])

PRODUCT_TTL = 7 * 24 * 3600
MISS_TTL = 6 * 3600
COMMUNITY_MAX_AGE = 300
OFF_MAX_AGE = 3600

MAX_BODY_BYTES = 64 * 1024
MAX_PENDING_PER_BARCODE = 5


def max_pending_total() -> int:
    return _env_int("ASLI_MAX_PENDING", 1000)

ADMIN_HTML = Path(__file__).with_name("admin.html")

log = logging.getLogger("asli")
logging.basicConfig(level=os.environ.get("ASLI_LOG_LEVEL", "INFO").upper())

app = FastAPI(title="Asli API", version=VERSION, docs_url="/docs", redoc_url=None)
# Product payloads with long ingredient lists compress well; tiny replies stay untouched.
app.add_middleware(GZipMiddleware, minimum_size=1024)


# --------------------------------------------------------------------------- db

_initialised: set[str] = set()
_init_lock = threading.Lock()


def db() -> sqlite3.Connection:
    path = DB_PATH
    if path not in _initialised:
        with _init_lock:
            if path not in _initialised:
                _ensure_schema(path)
                _initialised.add(path)
    con = sqlite3.connect(path, timeout=10)
    con.row_factory = sqlite3.Row
    con.execute("PRAGMA busy_timeout = 10000")
    con.execute("PRAGMA foreign_keys = ON")
    return con


def _ensure_schema(path: str) -> None:
    parent = os.path.dirname(os.path.abspath(path))
    if parent:
        os.makedirs(parent, exist_ok=True)
    with closing(sqlite3.connect(path, timeout=10)) as con, con:
        con.execute("PRAGMA journal_mode = WAL")
        con.execute("PRAGMA synchronous = NORMAL")
        con.executescript(
            """
            CREATE TABLE IF NOT EXISTS cache (
                key TEXT PRIMARY KEY,
                body TEXT,
                fetched_at REAL NOT NULL
            );
            CREATE TABLE IF NOT EXISTS submissions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                barcode TEXT NOT NULL,
                body TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                created_at REAL NOT NULL,
                decided_at REAL,
                decision_note TEXT NOT NULL DEFAULT '',
                content_hash TEXT NOT NULL DEFAULT ''
            );
            CREATE INDEX IF NOT EXISTS submissions_lookup ON submissions (barcode, status, id);
            CREATE INDEX IF NOT EXISTS submissions_status ON submissions (status, id);
            """
        )
        # Databases created by 0.1.x lack the moderation columns.
        cols = {r[1] for r in con.execute("PRAGMA table_info(submissions)")}
        for name, ddl in (
            ("decided_at", "REAL"),
            ("decision_note", "TEXT NOT NULL DEFAULT ''"),
            ("content_hash", "TEXT NOT NULL DEFAULT ''"),
        ):
            if name not in cols:
                con.execute(f"ALTER TABLE submissions ADD COLUMN {name} {ddl}")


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
            "INSERT OR REPLACE INTO cache (key, body, fetched_at) VALUES (?, ?, ?)",
            (key, None if value is None else json.dumps(value, ensure_ascii=False), time.time()),
        )


# ------------------------------------------------------------------------ limiters

class SlidingWindow:
    """Per-key sliding-window counter kept in memory (single process).

    We deliberately do not persist IP addresses: the window is only for abuse
    control and disappears on restart.
    """

    def __init__(self) -> None:
        self._hits: dict[str, list[float]] = {}
        self._lock = threading.Lock()

    def _trim(self, hits: list[float], cutoff: float) -> None:
        while hits and hits[0] <= cutoff:
            hits.pop(0)

    def check(self, bucket: str, key: str, limit: int, window: float) -> tuple[bool, int]:
        """Counts one hit and returns (allowed, retry_after_seconds)."""
        if limit <= 0:
            return True, 0
        now = time.time()
        cutoff = now - window
        with self._lock:
            hits = self._hits.setdefault(f"{bucket}:{key}", [])
            self._trim(hits, cutoff)
            if len(hits) >= limit:
                return False, max(1, int(hits[0] + window - now) + 1)
            hits.append(now)
            if len(self._hits) > 50_000:
                self._prune(cutoff)
            return True, 0

    def blocked(self, bucket: str, key: str, limit: int, window: float) -> bool:
        if limit <= 0:
            return False
        cutoff = time.time() - window
        with self._lock:
            hits = self._hits.get(f"{bucket}:{key}")
            if not hits:
                return False
            self._trim(hits, cutoff)
            return len(hits) >= limit

    def record(self, bucket: str, key: str, window: float) -> None:
        cutoff = time.time() - window
        with self._lock:
            hits = self._hits.setdefault(f"{bucket}:{key}", [])
            self._trim(hits, cutoff)
            hits.append(time.time())

    def clear(self, bucket: str, key: str) -> None:
        with self._lock:
            self._hits.pop(f"{bucket}:{key}", None)

    def _prune(self, cutoff: float) -> None:
        for k in [k for k, v in self._hits.items() if not v or v[-1] <= cutoff]:
            self._hits.pop(k, None)

    def reset(self) -> None:
        with self._lock:
            self._hits.clear()


limiter = SlidingWindow()


def _env_int(name: str, default: int) -> int:
    try:
        return int(os.environ.get(name, default))
    except ValueError:
        return default


def client_ip(request: Request) -> str:
    """The caller's address. Forwarded headers are only trusted when ASLI_TRUST_PROXY=1."""
    if os.environ.get("ASLI_TRUST_PROXY", "").lower() in ("1", "true", "yes"):
        fly = request.headers.get("fly-client-ip")
        if fly:
            return fly.strip()
        forwarded = request.headers.get("x-forwarded-for")
        if forwarded:
            # The last entry is the one appended by our own trusted proxy.
            return forwarded.split(",")[-1].strip()
    return request.client.host if request.client else "unknown"


def limit_or_429(request: Request, bucket: str, limit_env: str, default: int, window: float) -> None:
    allowed, retry = limiter.check(bucket, client_ip(request), _env_int(limit_env, default), window)
    if not allowed:
        raise HTTPException(429, "Too many requests. Please wait and try again.", headers={"Retry-After": str(retry)})


# --------------------------------------------------------------------------- OFF

_client_lock = threading.Lock()
_client: httpx.Client | None = None


def off_client() -> httpx.Client:
    global _client
    with _client_lock:
        if _client is None:
            _client = httpx.Client(
                timeout=httpx.Timeout(connect=3.0, read=8.0, write=3.0, pool=2.0),
                headers={"User-Agent": UA},
                follow_redirects=True,
            )
        return _client


def off_get(path: str, params: dict) -> httpx.Response:
    return off_client().get(f"{OFF}{path}", params=params)


def as_str_list(value: Any) -> list[str]:
    if not isinstance(value, list):
        return []
    return [str(v).strip() for v in value if isinstance(v, (str, int, float)) and str(v).strip()]


def slim_product(p: dict, barcode: str) -> dict:
    """Keeps only the fields the app understands, so responses and the cache stay small and stable."""
    out: dict[str, Any] = {"code": barcode}
    for key in PRODUCT_KEYS:
        value = p.get(key)
        if value in (None, "", []):
            continue
        if key in ("additives_tags", "allergens_tags", "categories_tags"):
            items = as_str_list(value)
            if items:
                out[key] = items
        elif key == "nova_group":
            try:
                out[key] = int(value)
            except (TypeError, ValueError):
                pass
        elif isinstance(value, (str, int, float)):
            out[key] = str(value).strip() if isinstance(value, str) else value
    if "categories_tags" not in out and p.get("categories"):
        items = as_str_list(p.get("categories"))
        if items:
            out["categories_tags"] = items
    n = p.get("nutriments") if isinstance(p.get("nutriments"), dict) else {}
    nutriments: dict[str, Any] = {}
    for key in NUTRIENT_KEYS:
        v = n.get(key)
        if isinstance(v, bool) or v in (None, ""):
            continue
        if isinstance(v, (int, float)) or (isinstance(v, str) and re.fullmatch(r"-?\d+(\.\d+)?", v.strip())):
            nutriments[key] = v.strip() if isinstance(v, str) else v
    out["nutriments"] = nutriments
    return out


_key_locks: dict[str, threading.Lock] = {}
_key_locks_guard = threading.Lock()


def _lock_for(key: str) -> threading.Lock:
    with _key_locks_guard:
        if len(_key_locks) > 10_000:
            _key_locks.clear()
        return _key_locks.setdefault(key, threading.Lock())


def fetch_remote_product(barcode: str) -> dict | None:
    """Fetches one product from OFF, raising on outage so the caller can fall back to stale data."""
    r = off_get(f"/api/v3/product/{barcode}", {"fields": FIELDS})
    if r.status_code == 404:
        return None
    if r.status_code == 429 or r.status_code >= 500:
        raise httpx.HTTPStatusError("OFF unavailable", request=r.request, response=r)
    r.raise_for_status()
    payload = r.json()
    if not isinstance(payload, dict):
        raise ValueError("Unexpected OFF response")
    product = payload.get("product")
    if not isinstance(product, dict):
        return None
    return slim_product(product, barcode)


# ------------------------------------------------------------------------ barcodes

def valid_gtin(code: str) -> bool:
    if not re.fullmatch(r"\d{8}|\d{12,14}", code):
        return False
    total = sum(int(c) * (3 if i % 2 == 0 else 1) for i, c in enumerate(reversed(code[:-1])))
    return (10 - total % 10) % 10 == int(code[-1])


def normalise_gtin(code: str) -> str:
    """Same normalisation as the app: UPC-A becomes 13 digits, a padded GTIN-14 is trimmed."""
    if len(code) == 12:
        return "0" + code
    if len(code) == 14 and code.startswith("0"):
        return code[1:]
    return code


def require_gtin(barcode: str) -> str:
    if not valid_gtin(barcode):
        raise HTTPException(422, "Not a valid product barcode")
    return normalise_gtin(barcode)


# -------------------------------------------------------------------------- http

@app.middleware("http")
async def guard(request: Request, call_next):
    length = request.headers.get("content-length")
    if length and length.isdigit() and int(length) > MAX_BODY_BYTES:
        return JSONResponse({"detail": "Request body too large"}, status_code=413)
    if request.method in ("POST", "PUT", "PATCH"):
        cl = request.headers.get("content-type", "")
        if cl and not cl.lower().startswith("application/json"):
            return JSONResponse({"detail": "Content-Type must be application/json"}, status_code=415)
    try:
        response = await call_next(request)
    except HTTPException:
        raise
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "no-referrer")
    response.headers.setdefault("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
    return response


def json_etag_response(request: Request, payload: dict, max_age: int) -> Response:
    raw = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).encode()
    etag = '"' + hashlib.sha256(raw).hexdigest()[:32] + '"'
    headers = {
        "ETag": etag,
        "Cache-Control": f"public, max-age={max_age}",
        "X-Content-Type-Options": "nosniff",
    }
    inm = request.headers.get("if-none-match", "")
    if etag in [t.strip() for t in inm.split(",")]:
        return Response(status_code=304, headers=headers)
    return Response(content=raw, media_type="application/json", headers=headers)


# ------------------------------------------------------------------------ routes

@app.get("/health")
def health():
    try:
        with closing(db()) as con:
            con.execute("SELECT 1").fetchone()
    except sqlite3.Error:
        raise HTTPException(503, "Database unavailable")
    return {"ok": True, "version": VERSION}


@app.get("/v1/stats")
def stats(request: Request):
    with closing(db()) as con:
        pending = con.execute("SELECT COUNT(*) FROM submissions WHERE status = 'pending'").fetchone()[0]
        approved = con.execute("SELECT COUNT(DISTINCT barcode) FROM submissions WHERE status = 'approved'").fetchone()[0]
        cached_products = con.execute("SELECT COUNT(*) FROM cache WHERE body IS NOT NULL").fetchone()[0]
    response = json_etag_response(request, {
        "version": VERSION, "approved_community_products": approved, "pending_submissions": pending,
        "cached_products": cached_products,
    }, 60)
    return response


@app.get("/v1/products/{barcode}")
def product(barcode: str, request: Request):
    limit_or_429(request, "lookup", "ASLI_LOOKUP_PER_MIN", 120, 60)
    code = require_gtin(barcode)

    row = None
    with closing(db()) as con:
        row = con.execute(
            "SELECT body FROM submissions WHERE barcode = ? AND status = 'approved' ORDER BY id DESC LIMIT 1",
            (code,),
        ).fetchone()
    if row:
        return json_etag_response(request, {
            "source": "Asli community (reviewed)", "product": json.loads(row["body"]),
        }, COMMUNITY_MAX_AGE)

    key = f"p:{code}"
    hit, value = cached(key, PRODUCT_TTL)
    if hit:
        if value is None:
            raise HTTPException(404, "Product not found")
        return json_etag_response(request, {"source": "Open Food Facts", "product": value}, OFF_MAX_AGE)

    # Coalesce simultaneous misses for the same barcode into one upstream call.
    with _lock_for(key):
        hit, value = cached(key, PRODUCT_TTL)
        if not hit:
            try:
                value = fetch_remote_product(code)
                store(key, value)
                log.info("lookup barcode=%s source=off found=%s", code, value is not None)
            except (httpx.HTTPError, ValueError, KeyError) as exc:
                value = stale(key)
                if value is None:
                    log.warning("lookup barcode=%s source=off error=%s", code, type(exc).__name__)
                    raise HTTPException(503, "Product database is unreachable", headers={"Retry-After": "30"})
                log.info("lookup barcode=%s source=stale", code)
    if value is None:
        raise HTTPException(404, "Product not found")
    return json_etag_response(request, {"source": "Open Food Facts", "product": value}, OFF_MAX_AGE)


class Submission(BaseModel):
    model_config = ConfigDict(extra="forbid")

    barcode: str
    name: str = Field(min_length=2, max_length=120)
    brand: str = Field(default="", max_length=80)
    quantity: str = Field(default="", max_length=40)
    ingredients: str = Field(default="", max_length=3000)
    is_drink: bool = False
    energy_kcal: float | None = Field(default=None, ge=0, le=910)
    sugar_g: float | None = Field(default=None, ge=0, le=100)
    sat_fat_g: float | None = Field(default=None, ge=0, le=100)
    sodium_mg: float | None = Field(default=None, ge=0, le=40000)
    total_fat_g: float | None = Field(default=None, ge=0, le=100)
    trans_fat_g: float | None = Field(default=None, ge=0, le=100)
    carbs_g: float | None = Field(default=None, ge=0, le=100)
    protein_g: float | None = Field(default=None, ge=0, le=100)
    fibre_g: float | None = Field(default=None, ge=0, le=100)

    @field_validator("name", "brand", "quantity", "ingredients")
    @classmethod
    def clean_text(cls, v: str) -> str:
        return clean_text(v)

    @model_validator(mode="after")
    def sensible(self) -> "Submission":
        nutrients = [self.energy_kcal, self.sugar_g, self.sat_fat_g, self.sodium_mg, self.total_fat_g,
                     self.trans_fat_g, self.carbs_g, self.protein_g, self.fibre_g]
        if not self.ingredients and all(v is None for v in nutrients):
            raise ValueError("Add the ingredients or at least one nutrition value")
        if self.sugar_g is not None and self.carbs_g is not None and self.sugar_g > self.carbs_g + 0.5:
            raise ValueError("Sugar cannot be more than carbohydrate")
        if self.sat_fat_g is not None and self.total_fat_g is not None and self.sat_fat_g > self.total_fat_g + 0.5:
            raise ValueError("Saturated fat cannot be more than total fat")
        if self.trans_fat_g is not None and self.total_fat_g is not None and self.trans_fat_g > self.total_fat_g + 0.5:
            raise ValueError("Trans fat cannot be more than total fat")
        return self

    def product_body(self, code: str) -> dict:
        pairs = {
            "energy-kcal_100g": self.energy_kcal,
            "sugars_100g": self.sugar_g,
            "saturated-fat_100g": self.sat_fat_g,
            "sodium_100g": None if self.sodium_mg is None else round(self.sodium_mg / 1000, 6),
            "fat_100g": self.total_fat_g,
            "trans-fat_100g": self.trans_fat_g,
            "carbohydrates_100g": self.carbs_g,
            "proteins_100g": self.protein_g,
            "fiber_100g": self.fibre_g,
        }
        body: dict[str, Any] = {
            "code": code, "product_name": self.name, "brands": self.brand,
            "ingredients_text": self.ingredients,
            "categories_tags": ["en:beverages"] if self.is_drink else [],
            "nutriments": {k: v for k, v in pairs.items() if v is not None},
        }
        if self.quantity:
            body["quantity"] = self.quantity
        return body


_control = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f\u200b-\u200f\u202a-\u202e\ufeff]")
_spaces = re.compile(r"[ \t\r\f\v]+")


def clean_text(value: str) -> str:
    value = unicodedata.normalize("NFKC", value or "")
    value = _control.sub("", value)
    lines = [_spaces.sub(" ", line).strip() for line in value.replace("\r\n", "\n").replace("\r", "\n").split("\n")]
    return "\n".join(line for line in lines if line).strip()


def content_hash(clean: Submission, code: str) -> str:
    canonical = json.dumps(clean.product_body(code), sort_keys=True, ensure_ascii=False, separators=(",", ":"))
    return hashlib.sha256(canonical.encode()).hexdigest()


@app.post("/v1/submissions", status_code=201)
def submit(s: Submission, request: Request, response: Response):
    limit_or_429(request, "submit", "ASLI_SUBMIT_PER_HOUR", 20, 3600)
    code = require_gtin(s.barcode)
    body = s.product_body(code)
    digest = content_hash(s, code)

    with closing(db()) as con, con:
        duplicate = con.execute(
            "SELECT id, status FROM submissions WHERE barcode = ? AND content_hash = ? AND status IN ('pending', 'approved') ORDER BY id DESC LIMIT 1",
            (code, digest),
        ).fetchone()
        if duplicate:
            response.status_code = 200
            return {"id": duplicate["id"], "status": duplicate["status"], "duplicate": True}
        pending = con.execute(
            "SELECT COUNT(*) FROM submissions WHERE barcode = ? AND status = 'pending'", (code,)
        ).fetchone()[0]
        if pending >= MAX_PENDING_PER_BARCODE:
            raise HTTPException(429, "This product is already waiting for review")
        total_pending = con.execute("SELECT COUNT(*) FROM submissions WHERE status = 'pending'").fetchone()[0]
        if total_pending >= max_pending_total():
            raise HTTPException(429, "The review queue is full right now. Please try again later.")
        cur = con.execute(
            "INSERT INTO submissions (barcode, body, created_at, content_hash) VALUES (?, ?, ?, ?)",
            (code, json.dumps(body, ensure_ascii=False), time.time(), digest),
        )
    return {"id": cur.lastrowid, "status": "pending"}


# ------------------------------------------------------------------------- admin

ADMIN_FAIL_WINDOW = 600


def admin(request: Request, x_admin_token: str = Header(default="")):
    token = os.environ.get("ASLI_ADMIN_TOKEN", "")
    ip = client_ip(request)
    if limiter.blocked("admin-fail", ip, _env_int("ASLI_ADMIN_FAIL_PER_10MIN", 20), ADMIN_FAIL_WINDOW):
        raise HTTPException(429, "Too many failed admin attempts. Wait a few minutes.")
    if not token or not x_admin_token or not secrets.compare_digest(x_admin_token, token):
        if token and x_admin_token:
            limiter.record("admin-fail", ip, ADMIN_FAIL_WINDOW)
        raise HTTPException(403, "Admin token required")
    limiter.clear("admin-fail", ip)


def _submission_row(r: sqlite3.Row) -> dict:
    return {
        "id": r["id"], "barcode": r["barcode"], "status": r["status"],
        "created_at": r["created_at"], "decided_at": r["decided_at"], "note": r["decision_note"],
        "product": json.loads(r["body"]),
    }


@app.get("/admin", response_class=HTMLResponse)
def admin_page():
    html = ADMIN_HTML.read_text(encoding="utf-8")
    return HTMLResponse(html, headers={
        "Cache-Control": "no-store",
        "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; "
                                   "connect-src 'self'; img-src 'self' data:; form-action 'none'; frame-ancestors 'none'; base-uri 'none'",
        "X-Frame-Options": "DENY",
        "X-Content-Type-Options": "nosniff",
        "Referrer-Policy": "no-referrer",
    })


@app.get("/v1/admin/submissions", dependencies=[Depends(admin)])
def list_submissions(status: Literal["pending", "approved", "rejected", "all"] = Query("pending")):
    with closing(db()) as con:
        if status == "all":
            rows = con.execute("SELECT * FROM submissions ORDER BY id DESC LIMIT 500").fetchall()
        else:
            rows = con.execute(
                "SELECT * FROM submissions WHERE status = ? ORDER BY id DESC LIMIT 500", (status,)
            ).fetchall()
    return [_submission_row(r) for r in rows]


class Decision(BaseModel):
    model_config = ConfigDict(extra="forbid")
    note: str = Field(default="", max_length=500)


@app.post("/v1/admin/submissions/{submission_id}/{decision}", dependencies=[Depends(admin)])
def decide(submission_id: int, decision: str, body: Decision | None = None):
    if decision not in ("approve", "reject", "reopen"):
        raise HTTPException(422, "Decision must be approve, reject or reopen")
    status = {"approve": "approved", "reject": "rejected", "reopen": "pending"}[decision]
    note = clean_text(body.note)[:500] if body else ""
    with closing(db()) as con, con:
        if status == "pending":
            cur = con.execute(
                "UPDATE submissions SET status = 'pending', decided_at = NULL, decision_note = '' WHERE id = ?",
                (submission_id,),
            )
        else:
            cur = con.execute(
                "UPDATE submissions SET status = ?, decided_at = ?, decision_note = ? WHERE id = ?",
                (status, time.time(), note, submission_id),
            )
    if cur.rowcount == 0:
        raise HTTPException(404, "No such submission")
    return {"id": submission_id, "status": status, "note": note}


@app.get("/", response_class=PlainTextResponse)
def root():
    return PlainTextResponse(
        f"Asli API {VERSION}\n"
        "GET /health\nGET /v1/products/{barcode}\nPOST /v1/submissions\nGET /admin (moderation)\n"
    )
