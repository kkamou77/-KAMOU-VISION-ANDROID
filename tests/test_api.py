import sqlite3

from fastapi.testclient import TestClient

from kamou_vision import api


def test_health_reports_missing_database(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_DATABASE", str(tmp_path / "missing.sqlite3"))
    response = TestClient(api.app).get("/health")
    assert response.status_code == 200
    assert response.json()["database_available"] is False


def test_senegal_regions_returns_fourteen_stable_codes():
    response = TestClient(api.app).get("/api/v1/senegal/regions")
    assert response.status_code == 200
    payload = response.json()
    assert payload["country_code"] == "SN"
    assert payload["count"] == 14
    assert len(payload["regions"]) == 14
    assert len({item["code"] for item in payload["regions"]}) == 14
    assert {item["name"] for item in payload["regions"]} == set(api.SENEGAL_REGIONS[i][1] for i in range(14))
    assert payload["localities_status"] == "NOT_YET_AVAILABLE"


def test_opportunities_exposes_unverified_feed_items_without_inventing_employer_or_country(tmp_path, monkeypatch):
    path = tmp_path / "collection.sqlite3"
    with sqlite3.connect(path) as db:
        db.executescript("""
        CREATE TABLE feed_items (
            source_id TEXT, item_id TEXT, title TEXT, url TEXT, summary TEXT,
            published_at TEXT, verification_status TEXT, first_seen_at TEXT, last_seen_at TEXT
        );
        INSERT INTO feed_items VALUES (
            'source-a', 'item-1', 'Maçon coffreur', 'https://jobs.example/1', 'Annonce test',
            NULL, 'A_VERIFIER', '2026-12-01T10:00:00+00:00', '2026-12-01T10:00:00+00:00'
        );
        """)
    monkeypatch.setenv("KAMOU_DATABASE", str(path))
    response = TestClient(api.app).get("/api/v1/opportunities?limit=10")
    assert response.status_code == 200
    item = response.json()["items"][0]
    assert item["id"] == "source-a:item-1"
    assert item["status"] == "A_VERIFIER"
    assert item["employer"] == ""
    assert item["country"] == ""


def test_opportunities_support_status_and_literal_text_filters(tmp_path, monkeypatch):
    path = tmp_path / "collection.sqlite3"
    with sqlite3.connect(path) as db:
        db.executescript("""
        CREATE TABLE feed_items (
            source_id TEXT, item_id TEXT, title TEXT, url TEXT, summary TEXT,
            published_at TEXT, verification_status TEXT, first_seen_at TEXT, last_seen_at TEXT
        );
        INSERT INTO feed_items VALUES
            ('s', '1', 'Maçon coffreur', 'https://jobs.example/1', 'BTP en Italie', NULL, 'A_VERIFIER', '2026-12-01', '2026-12-01'),
            ('s', '2', 'Ouvrier agricole', 'https://jobs.example/2', 'Récolte', NULL, 'QUALIFIE', '2026-12-02', '2026-12-02');
        """)
    monkeypatch.setenv("KAMOU_DATABASE", str(path))
    client = TestClient(api.app)
    response = client.get("/api/v1/opportunities", params={"status": "a_verifier", "q": "coffreur"})
    assert response.status_code == 200
    assert [item["id"] for item in response.json()["items"]] == ["s:1"]
    assert client.get("/api/v1/opportunities", params={"q": "absent"}).json()["items"] == []
