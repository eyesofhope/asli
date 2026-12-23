import httpx
import pytest
from fastapi.testclient import TestClient

import main

CODE = "8901058000290"


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(main, "DB_PATH", str(tmp_path / "t.db"))
    monkeypatch.setenv("ASLI_ADMIN_TOKEN", "secret")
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


def test_rejects_bad_barcode(client):
    assert client.get("/v1/products/8901058000291").status_code == 422


def test_second_lookup_is_served_from_cache(client, monkeypatch):
    calls = fake_off(monkeypatch, payload={"product": {"code": CODE, "product_name": "Maggi"}})
    for _ in range(2):
        assert client.get(f"/v1/products/{CODE}").json()["product"]["product_name"] == "Maggi"
    assert len(calls) == 1


def test_unknown_product_is_404_and_remembered(client, monkeypatch):
    calls = fake_off(monkeypatch, status=404, payload={})
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert len(calls) == 1


def test_outage_is_503_not_404(client, monkeypatch):
    fake_off(monkeypatch, fail=True)
    assert client.get(f"/v1/products/{CODE}").status_code == 503


def test_submission_is_hidden_until_approved(client, monkeypatch):
    fake_off(monkeypatch, status=404, payload={})
    r = client.post("/v1/submissions", json={"barcode": CODE, "name": "Local namkeen", "sodium_mg": 800})
    assert r.status_code == 201
    assert client.get(f"/v1/products/{CODE}").status_code == 404
    assert client.post(f"/v1/admin/submissions/{r.json()['id']}/approve").status_code == 403
    client.post(f"/v1/admin/submissions/{r.json()['id']}/approve", headers={"X-Admin-Token": "secret"})
    body = client.get(f"/v1/products/{CODE}").json()
    assert body["source"].startswith("Asli community")
    assert body["product"]["nutriments"]["sodium_100g"] == 0.8


def test_impossible_values_are_refused(client):
    r = client.post("/v1/submissions", json={"barcode": CODE, "name": "x y", "sugar_g": 400})
    assert r.status_code == 422
