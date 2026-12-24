import json
import sqlite3
import time
from contextlib import closing

import httpx
import pytest
from fastapi.testclient import TestClient

import main

CODE = "8901058000290"  # Maggi, valid EAN-13
CODE_2 = "8901058017687"
UPC = "036000291452"  # valid UPC-A -> 0036000291452


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(main, "DB_PATH", str(tmp_path / "t.db"))
    monkeypatch.setenv("ASLI_ADMIN_TOKEN", "secret")
    for name in ("ASLI_TRUST_PROXY", "ASLI_LOOKUP_PER_MIN", "ASLI_SUBMIT_PER_HOUR", "ASLI_MAX_PENDING",
                 "ASLI_ADMIN_FAIL_PER_10MIN"):
        monkeypatch.delenv(name, raising=False)
    main.limiter.reset()
    return TestClient(main.app)


def fake_off(monkeypatch, status=200, payload=None, fail=False):
    calls = []

    def get(path, params):
        calls.append(path)
        if fail:
            raise httpx.ConnectError("down")
        return httpx.Response(status, json=payload, request=httpx.Request("GET", "http://off"))

    monkeypatch.setattr(main, "off_get", get)
    return calls


def admin_headers():
    return {"X-Admin-Token": "secret"}


def sample(**overrides):
    body = {"barcode": CODE, "name": "Local namkeen", "sodium_mg": 800}
    body.update(overrides)
    return body


# ------------------------------------------------------------------ product lookup

def test_rejects_bad_barcode(client):
    assert client.get("/v1/products/8901058000291").status_code == 422
    assert client.get("/v1/products/not-a-code").status_code == 422


def test_second_lookup_is_served_from_cache(client, monkeypatch):
    calls = fake_off(monkeypatch, payload={"product": {"code": CODE, "product_name": "Maggi"}})
    for _ in range(2):
        assert client.get(f"/v1/products/{CODE}").json()["product"]["product_name"] == "Maggi"
    assert len(calls) == 1


def test_upc_a_is_normalised_to_ean13(client, monkeypatch):
    calls = fake_off(monkeypatch, payload={"product": {"product_name": "Cola"}})
    body = client.get(f"/v1/products/{UPC}").json()
    assert body["product"]["code"] == "0" + UPC
    assert calls == [f"/api/v3/product/0{UPC}"]


def test_unknown_product_is_404_and_remembered(client, monkeypatch):
    calls = fake_off(monkeypatch, status=404, payload={})
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert len(calls) == 1


def test_failure_status_payload_is_treated_as_not_found(client, monkeypatch):
    calls = fake_off(monkeypatch, status=200, payload={"status": "failure", "errors": []})
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert len(calls) == 1


def test_remembered_miss_expires(client, monkeypatch):
    calls = fake_off(monkeypatch, status=404, payload={})
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    with closing(main.db()) as con, con:
        con.execute("UPDATE cache SET fetched_at = ?", (time.time() - main.MISS_TTL - 10,))
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert len(calls) == 2


def test_outage_is_503_not_404(client, monkeypatch):
    fake_off(monkeypatch, fail=True)
    r = client.get(f"/v1/products/{CODE}")
    assert r.status_code == 503
    assert r.headers.get("retry-after")


def test_stale_copy_is_served_when_off_is_down(client, monkeypatch):
    payload = {"product": {"product_name": "Maggi", "nutriments": {"sugars_100g": 1.8}}}
    fake_off(monkeypatch, payload=payload)
    assert client.get(f"/v1/products/{CODE}").status_code == 200
    with closing(main.db()) as con, con:
        con.execute("UPDATE cache SET fetched_at = ?", (time.time() - main.PRODUCT_TTL - 10,))
    fake_off(monkeypatch, fail=True)
    r = client.get(f"/v1/products/{CODE}")
    assert r.status_code == 200
    assert r.json()["product"]["product_name"] == "Maggi"


def test_slims_unknown_fields_and_keeps_what_the_app_reads(client, monkeypatch):
    payload = {"product": {
        "code": "0000", "product_name": " Parle-G ", "brands": "Parle", "categories": ["en:snacks", "en:biscuits"],
        "nutriments": {
            "sugars_100g": "25.5", "sodium_100g": 0.3, "energy-kj_100g": 999, "sugars_unit": "g",
            "nova-group": 4, "weird": {"nested": True},
        },
        "nova_group": "4", "additives_tags": ["en:e500", 12, None], "unknown_extra": "drop me",
        "image_front_url": "https://images.example/x.jpg",
    }}
    fake_off(monkeypatch, payload=payload)
    p = client.get(f"/v1/products/{CODE}").json()["product"]
    assert p["code"] == CODE
    assert p["product_name"] == "Parle-G"
    assert p["categories_tags"] == ["en:snacks", "en:biscuits"]
    assert p["nova_group"] == 4
    assert p["additives_tags"] == ["en:e500", "12"]
    assert p["nutriments"] == {"sugars_100g": "25.5", "sodium_100g": 0.3}
    assert "unknown_extra" not in p and "code" in p


def test_etag_allows_304(client, monkeypatch):
    fake_off(monkeypatch, payload={"product": {"product_name": "Maggi"}})
    first = client.get(f"/v1/products/{CODE}")
    etag = first.headers["etag"]
    assert first.headers["cache-control"].startswith("public")
    second = client.get(f"/v1/products/{CODE}", headers={"If-None-Match": etag})
    assert second.status_code == 304
    assert second.content == b""


def test_large_product_payload_is_gzipped(client, monkeypatch):
    name = ("Namkeen " * 300).strip()
    fake_off(monkeypatch, payload={"product": {"product_name": name, "ingredients_text": "gram flour, " * 200}})
    r = client.get(f"/v1/products/{CODE}")
    assert r.status_code == 200
    assert r.headers.get("content-encoding") == "gzip"
    assert "accept-encoding" in r.headers.get("vary", "").lower()
    assert r.json()["product"]["product_name"] == name
    # A conditional request still revalidates against the same ETag.
    again = client.get(f"/v1/products/{CODE}", headers={"If-None-Match": r.headers["etag"]})
    assert again.status_code == 304
    assert client.get("/health").headers.get("content-encoding") is None


def test_lookup_rate_limit_per_ip(client, monkeypatch):
    monkeypatch.setenv("ASLI_TRUST_PROXY", "1")
    monkeypatch.setenv("ASLI_LOOKUP_PER_MIN", "2")
    fake_off(monkeypatch, status=404, payload={})
    h = {"X-Forwarded-For": "1.2.3.4"}
    assert client.get(f"/v1/products/{CODE}", headers=h).status_code == 404
    assert client.get(f"/v1/products/{CODE}", headers=h).status_code == 404
    blocked = client.get(f"/v1/products/{CODE}", headers=h)
    assert blocked.status_code == 429
    assert int(blocked.headers["retry-after"]) >= 1
    # Another shopper is unaffected.
    assert client.get(f"/v1/products/{CODE}", headers={"X-Forwarded-For": "5.6.7.8"}).status_code == 404


def test_forwarded_header_is_not_trusted_by_default(client, monkeypatch):
    monkeypatch.setenv("ASLI_LOOKUP_PER_MIN", "1")
    fake_off(monkeypatch, status=404, payload={})
    assert client.get(f"/v1/products/{CODE}", headers={"X-Forwarded-For": "1.1.1.1"}).status_code == 404
    assert client.get(f"/v1/products/{CODE}", headers={"X-Forwarded-For": "2.2.2.2"}).status_code == 429


# -------------------------------------------------------------------- submissions

def test_submission_is_hidden_until_approved(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    r = client.post("/v1/submissions", json=sample())
    assert r.status_code == 201
    assert r.json() == {"id": r.json()["id"], "status": "pending"}
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert client.post(f"/v1/admin/submissions/{r.json()['id']}/approve").status_code == 403
    assert client.post(f"/v1/admin/submissions/{r.json()['id']}/approve", headers=admin_headers()).status_code == 200
    body = client.get(f"/v1/products/{CODE}").json()
    assert body["source"].startswith("Asli community")
    assert body["product"]["nutriments"]["sodium_100g"] == 0.8
    assert "sugars_100g" not in body["product"]["nutriments"]  # unstated stays unstated


def test_approved_submission_wins_over_a_remembered_off_404(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    assert client.get(f"/v1/products/{CODE}").status_code == 404  # cached miss
    sid = client.post("/v1/submissions", json=sample()).json()["id"]
    client.post(f"/v1/admin/submissions/{sid}/approve", headers=admin_headers())
    assert client.get(f"/v1/products/{CODE}").json()["source"] == "Asli community (reviewed)"


def test_full_nutrition_and_quantity_round_trip(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    body = sample(
        barcode=CODE_2, name="  Masala   chips\t", brand="Local", quantity=" 90 g ", ingredients="Potato,\n Salt,  Colour (150d)",
        is_drink=True, energy_kcal=520, sugar_g=4, sat_fat_g=6, total_fat_g=30, trans_fat_g=0.2, carbs_g=55,
        protein_g=6, fibre_g=3, sodium_mg=1200,
    )
    sid = client.post("/v1/submissions", json=body).json()["id"]
    client.post(f"/v1/admin/submissions/{sid}/approve", headers=admin_headers())
    p = client.get(f"/v1/products/{CODE_2}").json()["product"]
    assert p["product_name"] == "Masala chips"
    assert p["quantity"] == "90 g"
    assert p["ingredients_text"] == "Potato,\nSalt, Colour (150d)"
    assert p["categories_tags"] == ["en:beverages"]
    n = p["nutriments"]
    assert n["sugars_100g"] == 4
    assert n["fat_100g"] == 30
    assert n["trans-fat_100g"] == 0.2
    assert n["carbohydrates_100g"] == 55
    assert n["fiber_100g"] == 3
    assert n["sodium_100g"] == 1.2


def test_impossible_values_are_refused(client):
    assert client.post("/v1/submissions", json=sample(sugar_g=400)).status_code == 422
    assert client.post("/v1/submissions", json=sample(sugar_g=40, carbs_g=30)).status_code == 422
    assert client.post("/v1/submissions", json=sample(sat_fat_g=12, total_fat_g=8)).status_code == 422
    assert client.post("/v1/submissions", json=sample(sodium_mg=50000)).status_code == 422
    assert client.post("/v1/submissions", json={"barcode": CODE, "name": "Only a name"}).status_code == 422
    assert client.post("/v1/submissions", json=sample(mystery_field=1)).status_code == 422


def test_duplicate_submission_is_idempotent(client):
    first = client.post("/v1/submissions", json=sample())
    assert first.status_code == 201
    second = client.post("/v1/submissions", json=sample())
    assert second.status_code == 200
    assert second.json()["duplicate"] is True
    assert second.json()["id"] == first.json()["id"]
    pending = client.get("/v1/admin/submissions", headers=admin_headers()).json()
    assert len(pending) == 1


def test_text_is_sanitised_before_storage(client):
    r = client.post("/v1/submissions", json=sample(name="Bad\u200b name\x00\u202e!", ingredients="  水\u200b  ,\t\nSugar  "))
    assert r.status_code == 201
    item = client.get("/v1/admin/submissions", headers=admin_headers()).json()[0]
    assert item["product"]["product_name"] == "Bad name!"
    assert item["product"]["ingredients_text"] == "水 ,\nSugar"


def test_pending_cap_per_barcode_counts_only_distinct_content(client):
    for i in range(main.MAX_PENDING_PER_BARCODE):
        assert client.post("/v1/submissions", json=sample(sugar_g=i + 1)).status_code == 201
    assert client.post("/v1/submissions", json=sample(sugar_g=99)).status_code == 429
    # An identical copy of an existing pending submission is still recognised as a duplicate.
    assert client.post("/v1/submissions", json=sample(sugar_g=1)).status_code == 200


def test_global_pending_cap(client, monkeypatch):
    monkeypatch.setenv("ASLI_MAX_PENDING", "2")
    for i in range(2):
        assert client.post("/v1/submissions", json=sample(barcode=CODE_2 if i else CODE, sugar_g=1)).status_code == 201
    assert client.post("/v1/submissions", json=sample(sugar_g=2)).status_code == 429


def test_submission_rate_limit_per_ip(client, monkeypatch):
    monkeypatch.setenv("ASLI_TRUST_PROXY", "1")
    monkeypatch.setenv("ASLI_SUBMIT_PER_HOUR", "2")
    h = {"X-Forwarded-For": "9.9.9.9"}
    assert client.post("/v1/submissions", json=sample(sugar_g=1), headers=h).status_code == 201
    assert client.post("/v1/submissions", json=sample(sugar_g=2), headers=h).status_code == 201
    r = client.post("/v1/submissions", json=sample(sugar_g=3), headers=h)
    assert r.status_code == 429
    assert client.post("/v1/submissions", json=sample(sugar_g=3), headers={"X-Forwarded-For": "8.8.8.8"}).status_code == 201


# -------------------------------------------------------------------------- admin

def test_admin_token_required_and_cooldown_after_failures(client, monkeypatch):
    monkeypatch.setenv("ASLI_ADMIN_FAIL_PER_10MIN", "3")
    assert client.get("/v1/admin/submissions").status_code == 403
    for _ in range(3):
        assert client.get("/v1/admin/submissions", headers={"X-Admin-Token": "wrong"}).status_code == 403
    assert client.get("/v1/admin/submissions", headers=admin_headers()).status_code == 429
    main.limiter.reset()
    assert client.get("/v1/admin/submissions", headers=admin_headers()).status_code == 200


def test_admin_without_configured_token_is_always_closed(client, monkeypatch):
    monkeypatch.setenv("ASLI_ADMIN_TOKEN", "")
    assert client.get("/v1/admin/submissions", headers={"X-Admin-Token": ""}).status_code == 403


def test_moderation_flow_notes_filters_and_reopen(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    a = client.post("/v1/submissions", json=sample(sugar_g=1)).json()["id"]
    b = client.post("/v1/submissions", json=sample(sugar_g=2)).json()["id"]
    c = client.post("/v1/submissions", json=sample(barcode=CODE_2, sugar_g=3)).json()["id"]

    r = client.post(f"/v1/admin/submissions/{a}/approve", headers=admin_headers(), json={"note": "label matches"})
    assert r.json() == {"id": a, "status": "approved", "note": "label matches"}
    assert client.post(f"/v1/admin/submissions/{b}/reject", headers=admin_headers()).status_code == 200
    assert client.post(f"/v1/admin/submissions/{c}/maybe", headers=admin_headers()).status_code == 422
    assert client.post("/v1/admin/submissions/9999/approve", headers=admin_headers()).status_code == 404

    pending = client.get("/v1/admin/submissions?status=pending", headers=admin_headers()).json()
    approved = client.get("/v1/admin/submissions?status=approved", headers=admin_headers()).json()
    rejected = client.get("/v1/admin/submissions?status=rejected", headers=admin_headers()).json()
    everything = client.get("/v1/admin/submissions?status=all", headers=admin_headers()).json()
    assert [x["id"] for x in pending] == [c]
    assert [(x["id"], x["note"]) for x in approved] == [(a, "label matches")]
    assert approved[0]["decided_at"] > 0
    assert [x["id"] for x in rejected] == [b]
    assert len(everything) == 3

    assert client.post(f"/v1/admin/submissions/{a}/reopen", headers=admin_headers()).json()["status"] == "pending"
    assert client.get(f"/v1/products/{CODE}").status_code == 404  # no longer served
    reopened = client.get("/v1/admin/submissions?status=pending", headers=admin_headers()).json()
    assert reopened[0]["decided_at"] is None and reopened[0]["note"] == ""


def test_admin_page_is_served_without_secrets(client):
    r = client.get("/admin")
    assert r.status_code == 200
    assert "Asli moderation" in r.text
    assert "secret" not in r.text
    assert "script-src 'unsafe-inline'" in r.headers["content-security-policy"]
    assert r.headers["x-frame-options"] == "DENY"


# ----------------------------------------------------------------- ops / hygiene

def test_security_headers_on_api(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    r = client.get("/health")
    assert r.json()["ok"] is True
    assert r.headers["x-content-type-options"] == "nosniff"
    assert r.headers["x-frame-options"] == "DENY"
    assert r.headers["referrer-policy"] == "no-referrer"


def test_oversized_and_wrong_type_bodies_are_refused(client):
    big = b'{"barcode":"' + b"x" * 70000 + b'"}'
    assert client.post("/v1/submissions", content=big, headers={"content-type": "application/json"}).status_code == 413
    assert client.post("/v1/submissions", content=b"{}", headers={"content-type": "text/plain"}).status_code == 415


def test_stats_reports_counts(client, monkeypatch):
    fake_off(monkeypatch, payload={"product": {"product_name": "Maggi"}})
    client.get(f"/v1/products/{CODE}")
    sid = client.post("/v1/submissions", json=sample(barcode=CODE_2, sugar_g=1)).json()["id"]
    client.post(f"/v1/admin/submissions/{sid}/approve", headers=admin_headers())
    s = client.get("/v1/stats").json()
    assert s["version"] == main.VERSION
    assert s["approved_community_products"] == 1
    assert s["pending_submissions"] == 0
    assert s["cached_products"] == 1


def test_old_database_is_migrated(tmp_path, monkeypatch):
    path = tmp_path / "old.db"
    with closing(sqlite3.connect(path)) as con, con:
        con.executescript(
            """
            CREATE TABLE cache (key TEXT PRIMARY KEY, body TEXT, fetched_at REAL NOT NULL);
            CREATE TABLE submissions (
                id INTEGER PRIMARY KEY AUTOINCREMENT, barcode TEXT NOT NULL, body TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending', created_at REAL NOT NULL);
            INSERT INTO submissions (barcode, body, created_at) VALUES
                ('8901058000290', '{"code":"8901058000290","product_name":"Old"}', 1);
            """
        )
    monkeypatch.setattr(main, "DB_PATH", str(path))
    monkeypatch.setenv("ASLI_ADMIN_TOKEN", "secret")
    monkeypatch.delenv("ASLI_TRUST_PROXY", raising=False)
    main.limiter.reset()
    c = TestClient(main.app)
    items = c.get("/v1/admin/submissions", headers=admin_headers()).json()
    assert items[0]["product"]["product_name"] == "Old"
    assert items[0]["note"] == ""
    assert c.post(f"/v1/admin/submissions/{items[0]['id']}/approve", headers=admin_headers()).status_code == 200
