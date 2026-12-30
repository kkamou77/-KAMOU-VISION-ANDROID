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
    assert payload["localities_status"] == "SEARCHABLE_VIA_ANSD_RGPH5"
    assert payload["localities_endpoint"] == "/api/v1/senegal/localities"
    assert payload["localities_license"] == "CC-BY-4.0"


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
    assert item["location"] == ""
    assert item["source_name"] == "source-a"
    assert item["source_reference_url"] == ""
    assert item["publication_type"] == "INFORMATION"
    assert item["category"] == "Informations"
    assert item["last_verified_at"] is None
    assert item["review_due_at"] is None



def test_opportunities_returns_stored_location_and_registered_source_metadata(tmp_path, monkeypatch):
    path = tmp_path / "collection.sqlite3"
    with sqlite3.connect(path) as db:
        db.executescript("""
        CREATE TABLE feed_items (
            source_id TEXT, item_id TEXT, title TEXT, url TEXT, summary TEXT,
            published_at TEXT, employer TEXT, country TEXT, location TEXT,
            verification_status TEXT, first_seen_at TEXT, last_seen_at TEXT
        );
        INSERT INTO feed_items VALUES (
            'se_arbetsformedlingen_jobsearch', 'job-42', 'Maçon coffreur',
            'https://arbetsformedlingen.se/platsbanken/annonser/42', 'Poste BTP',
            '2026-12-29T10:00:00+00:00', 'Entreprise BTP AB', 'Suède',
            'Malmö, Skåne län', 'A_VERIFIER',
            '2026-12-29T10:00:00+00:00', '2026-12-30T10:00:00+00:00'
        );
        """)
    monkeypatch.setenv("KAMOU_DATABASE", str(path))
    response = TestClient(api.app).get("/api/v1/opportunities?limit=10")
    assert response.status_code == 200
    item = response.json()["items"][0]
    assert item["id"] == "se_arbetsformedlingen_jobsearch:job-42"
    assert item["employer"] == "Entreprise BTP AB"
    assert item["country"] == "Suède"
    assert item["location"] == "Malmö, Skåne län"
    assert item["publication_type"] == "EMPLOI"
    assert item["category"] == "Offres d'emploi"
    assert item["source_name"] == "Suède - Arbetsförmedlingen / JobTech JobSearch"
    assert item["source_reference_url"].startswith("https://")
    assert item["collected_at"] == "2026-12-30T10:00:00+00:00"
    assert item["last_verified_at"] is None
    assert item["review_due_at"] is None



def test_opportunities_support_offset_pagination_and_report_total(tmp_path, monkeypatch):
    path = tmp_path / "collection.sqlite3"
    with sqlite3.connect(path) as db:
        db.executescript("""
        CREATE TABLE feed_items (
            source_id TEXT, item_id TEXT, title TEXT, url TEXT, summary TEXT,
            published_at TEXT, verification_status TEXT, first_seen_at TEXT, last_seen_at TEXT
        );
        INSERT INTO feed_items VALUES
            ('s', '1', 'Offre 1', 'https://jobs.example/1', 'Test', NULL, 'A_VERIFIER', '2026-12-03', '2026-12-03'),
            ('s', '2', 'Offre 2', 'https://jobs.example/2', 'Test', NULL, 'A_VERIFIER', '2026-12-02', '2026-12-02'),
            ('s', '3', 'Offre 3', 'https://jobs.example/3', 'Test', NULL, 'A_VERIFIER', '2026-12-01', '2026-12-01');
        """)
    monkeypatch.setenv("KAMOU_DATABASE", str(path))
    response = TestClient(api.app).get("/api/v1/opportunities", params={"limit": 2, "offset": 1})
    assert response.status_code == 200
    payload = response.json()
    assert payload["total"] == 3
    assert payload["limit"] == 2
    assert payload["offset"] == 1
    assert [item["id"] for item in payload["items"]] == ["s:2", "s:3"]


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

def test_senegal_job_search_treats_sql_wildcards_as_literal_text(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    monkeypatch.setenv("KAMOU_ADMIN_TOKEN", "admin-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)

    registered = client.post("/api/v1/employers/register", json={
        "email": "literal@example.sn",
        "company_name": "Entreprise Littérale",
        "password": "mot-de-passe-solide-2026",
    })
    assert registered.status_code == 201
    token = client.post("/api/v1/employers/login", json={
        "email": "literal@example.sn",
        "password": "mot-de-passe-solide-2026",
    }).json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    for title in ("Chantier 100% réel", "Chantier 100X réel", "Chantier A_B réel", "Chantier A-B réel"):
        created = client.post("/api/v1/employers/jobs", headers=headers, json={
            "title": title,
            "region_code": "DK",
            "city": "Dakar",
            "description": "Annonce de chantier destinée au test de recherche littérale.",
        })
        assert created.status_code == 201
        job_id = created.json()["job_id"]
        published = client.post(
            f"/api/v1/admin/jobs/{job_id}/publish",
            headers={"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"},
        )
        assert published.status_code == 200

    percent = client.get("/api/v1/senegal/jobs", params={"q": "100%"})
    assert [item["title"] for item in percent.json()["items"]] == ["Chantier 100% réel"]

    underscore = client.get("/api/v1/senegal/jobs", params={"q": "A_B"})
    assert [item["title"] for item in underscore.json()["items"]] == ["Chantier A_B réel"]


def test_employer_registration_login_and_moderated_publication(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    monkeypatch.setenv("KAMOU_ADMIN_TOKEN", "admin-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)

    registered = client.post("/api/v1/employers/register", json={
        "email": "contact@example.sn",
        "company_name": "Entreprise Test BTP",
        "password": "mot-de-passe-solide-2026",
    })
    assert registered.status_code == 201
    assert registered.json()["status"] == "CREATED"

    duplicate = client.post("/api/v1/employers/register", json={
        "email": "CONTACT@example.sn",
        "company_name": "Entreprise Test BTP",
        "password": "mot-de-passe-solide-2026",
    })
    assert duplicate.status_code == 409

    login = client.post("/api/v1/employers/login", json={
        "email": "contact@example.sn",
        "password": "mot-de-passe-solide-2026",
    })
    assert login.status_code == 200
    assert login.json()["company_name"] == "Entreprise Test BTP"
    token = login.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    invalid_region = client.post("/api/v1/employers/jobs", headers=headers, json={
        "title": "Maçon coffreur",
        "region_code": "XX",
        "city": "Dakar",
        "description": "Recherche maçon coffreur expérimenté pour chantier.",
    })
    assert invalid_region.status_code == 422

    created = client.post("/api/v1/employers/jobs", headers=headers, json={
        "title": "Maçon coffreur",
        "region_code": "DK",
        "city": "Dakar",
        "description": "Recherche maçon coffreur expérimenté pour chantier.",
    })
    assert created.status_code == 201
    job_id = created.json()["job_id"]
    assert created.json()["status"] == "PENDING_REVIEW"
    assert created.json()["public"] is False
    assert client.get("/api/v1/senegal/jobs").json()["count"] == 0

    denied = client.post(f"/api/v1/admin/jobs/{job_id}/publish")
    assert denied.status_code == 403

    published = client.post(
        f"/api/v1/admin/jobs/{job_id}/publish",
        headers={"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"},
    )
    assert published.status_code == 200
    found = client.get("/api/v1/senegal/jobs", params={"region_code": "DK", "city": "Dakar"})
    assert found.status_code == 200
    assert found.json()["count"] == 1
    assert found.json()["items"][0]["company_name"] == "Entreprise Test BTP"

    # The employer's worksite coordinates are optional but must be a valid pair.
    nearby = client.get("/api/v1/senegal/jobs", params={
        "latitude": 14.6928, "longitude": -17.4467, "radius_km": 5
    })
    assert nearby.status_code == 200
    assert nearby.json()["count"] == 0  # This first announcement had no coordinates.

    invalid_pair = client.post("/api/v1/employers/jobs", headers=headers, json={
        "title": "Ferrailleur chantier",
        "region_code": "DK",
        "city": "Dakar",
        "description": "Recherche ferrailleur expérimenté pour chantier.",
        "latitude": 14.6928,
    })
    assert invalid_pair.status_code == 422

    outside_senegal = client.post("/api/v1/employers/jobs", headers=headers, json={
        "title": "Coffreur chantier",
        "region_code": "DK",
        "city": "Dakar",
        "description": "Recherche coffreur expérimenté pour chantier.",
        "latitude": 48.8566,
        "longitude": 2.3522,
    })
    assert outside_senegal.status_code == 422

    geo_job = client.post("/api/v1/employers/jobs", headers=headers, json={
        "title": "Ferrailleur proche",
        "region_code": "DK",
        "city": "Dakar",
        "description": "Recherche ferrailleur expérimenté pour chantier.",
        "latitude": 14.6928,
        "longitude": -17.4467,
    })
    assert geo_job.status_code == 201
    geo_job_id = geo_job.json()["job_id"]
    assert client.post(
        f"/api/v1/admin/jobs/{geo_job_id}/publish",
        headers={"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"},
    ).status_code == 200
    nearby = client.get("/api/v1/senegal/jobs", params={
        "latitude": 14.6928, "longitude": -17.4467, "radius_km": 5
    })
    assert nearby.status_code == 200
    assert nearby.json()["count"] == 1
    assert nearby.json()["items"][0]["distance_km"] == 0.0

    # Nearby results are ranked by actual distance, not announcement date.
    for title, latitude in [("Chantier éloigné", 14.7128), ("Chantier intermédiaire", 14.7028)]:
        created = client.post("/api/v1/employers/jobs", headers=headers, json={
            "title": title,
            "region_code": "DK",
            "city": "Dakar",
            "description": "Recherche ouvrier expérimenté pour chantier.",
            "latitude": latitude,
            "longitude": -17.4467,
        })
        assert created.status_code == 201
        assert client.post(
            f"/api/v1/admin/jobs/{created.json()['job_id']}/publish",
            headers={"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"},
        ).status_code == 200

    nearby = client.get("/api/v1/senegal/jobs", params={
        "latitude": 14.6928, "longitude": -17.4467, "radius_km": 5
    })
    assert nearby.status_code == 200
    assert nearby.json()["count"] == 3
    assert [item["title"] for item in nearby.json()["items"]] == [
        "Ferrailleur proche", "Chantier intermédiaire", "Chantier éloigné"
    ]
    assert [item["distance_km"] for item in nearby.json()["items"]] == sorted(
        item["distance_km"] for item in nearby.json()["items"]
    )


def test_employer_job_creation_requires_valid_bearer_token(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)
    payload = {
        "title": "Ouvrier polyvalent",
        "region_code": "TH",
        "city": "Thiès",
        "description": "Recherche ouvrier polyvalent pour travaux de bâtiment.",
    }
    assert client.post("/api/v1/employers/jobs", json=payload).status_code == 401
    assert client.post(
        "/api/v1/employers/jobs",
        headers={"Authorization": "Bearer token-factice"},
        json=payload,
    ).status_code == 401


def test_employer_authentication_fails_closed_without_server_secret(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.delenv("KAMOU_EMPLOYER_TOKEN_SECRET", raising=False)
    client = TestClient(api.app)
    registered = client.post("/api/v1/employers/register", json={
        "email": "contact@example.sn",
        "company_name": "Entreprise Test BTP",
        "password": "mot-de-passe-solide-2026",
    })
    assert registered.status_code == 201
    login = client.post("/api/v1/employers/login", json={
        "email": "contact@example.sn",
        "password": "mot-de-passe-solide-2026",
    })
    assert login.status_code == 503


def test_senegal_localities_proxy_returns_only_requested_administrative_levels(monkeypatch):
    import json

    class FakeResponse:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def read(self, size=-1):
            return json.dumps({
                'data': [
                    {'id': 'com-1', 'name': 'Grand Yoff', 'level': 'commune'},
                    {'id': 'vil-1', 'name': 'Dakar', 'level': 'ville'},
                    {'id': 'reg-1', 'name': 'Dakar', 'level': 'region'},
                ]
            }).encode()

    def fake_urlopen(request, timeout):
        assert request.full_url.startswith('https://apps.orvlabs.com/v1/geographie?')
        assert timeout == 8
        return FakeResponse()

    monkeypatch.setattr(api.urllib.request, 'urlopen', fake_urlopen)
    api._LOCALITY_CACHE.clear()
    response = TestClient(api.app).get('/api/v1/senegal/localities', params={'q': 'Dakar'})
    assert response.status_code == 200
    payload = response.json()
    assert payload['source'] == 'ANSD, RGPH-5 2023, via 221'
    assert payload['license'] == 'CC-BY-4.0'
    assert {item['level'] for item in payload['items']} == {'commune', 'ville'}
    assert payload['count'] == 2


def test_senegal_localities_rejects_unsupported_levels():
    response = TestClient(api.app).get(
        '/api/v1/senegal/localities', params={'q': 'Dakar', 'level': 'region'}
    )
    assert response.status_code == 422



def _create_employer_for_test(client, email, company):
    registered = client.post("/api/v1/employers/register", json={
        "email": email,
        "company_name": company,
        "password": "mot-de-passe-solide-2026",
    })
    assert registered.status_code == 201
    login = client.post("/api/v1/employers/login", json={
        "email": email,
        "password": "mot-de-passe-solide-2026",
    })
    assert login.status_code == 200
    return {"Authorization": f"Bearer {login.json()['access_token']}"}


def test_employer_can_list_only_its_own_job_announcements(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)
    first = _create_employer_for_test(client, "one@example.sn", "Entreprise Une")
    second = _create_employer_for_test(client, "two@example.sn", "Entreprise Deux")
    payload = {
        "title": "Maçon coffreur", "region_code": "DK", "city": "Dakar",
        "description": "Recherche maçon coffreur expérimenté pour chantier.",
    }
    assert client.post("/api/v1/employers/jobs", headers=first, json=payload).status_code == 201
    assert client.post("/api/v1/employers/jobs", headers=second, json={**payload, "title": "Ferrailleur"}).status_code == 201
    own = client.get("/api/v1/employers/jobs", headers=first)
    assert own.status_code == 200
    assert own.json()["count"] == 1
    assert own.json()["items"][0]["title"] == "Maçon coffreur"
    assert own.json()["items"][0]["status"] == "PENDING_REVIEW"
    assert client.get("/api/v1/employers/jobs").status_code == 401


def test_admin_can_review_pending_jobs_and_reject_without_publication(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    monkeypatch.setenv("KAMOU_ADMIN_TOKEN", "admin-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)
    employer = _create_employer_for_test(client, "review@example.sn", "Entreprise À vérifier")
    created = client.post("/api/v1/employers/jobs", headers=employer, json={
        "title": "Coffreur bancheur", "region_code": "TH", "city": "Thiès",
        "description": "Recherche coffreur bancheur expérimenté pour chantier.",
    })
    job_id = created.json()["job_id"]
    assert client.get("/api/v1/admin/jobs/pending").status_code == 403
    admin = {"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"}
    queue = client.get("/api/v1/admin/jobs/pending", headers=admin)
    assert queue.status_code == 200
    assert queue.json()["count"] == 1
    assert queue.json()["items"][0]["id"] == job_id
    rejected = client.post(f"/api/v1/admin/jobs/{job_id}/reject", headers=admin)
    assert rejected.status_code == 200
    assert rejected.json()["status"] == "REJECTED"
    assert client.get("/api/v1/admin/jobs/pending", headers=admin).json()["count"] == 0
    assert client.get("/api/v1/senegal/jobs").json()["count"] == 0
    assert client.post(f"/api/v1/admin/jobs/{job_id}/reject", headers=admin).status_code == 404


def test_published_job_can_be_reported_and_admin_can_resolve_or_remove(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    monkeypatch.setenv("KAMOU_EMPLOYER_TOKEN_SECRET", "test-secret-that-is-at-least-32-bytes-long")
    monkeypatch.setenv("KAMOU_ADMIN_TOKEN", "admin-secret-that-is-at-least-32-bytes-long")
    client = TestClient(api.app)
    employer = _create_employer_for_test(client, "report@example.sn", "Entreprise Signalée")
    created = client.post("/api/v1/employers/jobs", headers=employer, json={
        "title": "Maçon coffreur", "region_code": "DK", "city": "Dakar",
        "description": "Recherche maçon coffreur expérimenté pour chantier.",
    })
    job_id = created.json()["job_id"]
    admin = {"X-Admin-Token": "admin-secret-that-is-at-least-32-bytes-long"}
    assert client.post(f"/api/v1/admin/jobs/{job_id}/publish", headers=admin).status_code == 200
    report = client.post(f"/api/v1/senegal/jobs/{job_id}/reports", json={
        "reason": "FALSE_INFORMATION", "details": "Conditions annoncées inexactes."
    })
    assert report.status_code == 201
    report_id = report.json()["report_id"]
    assert client.get("/api/v1/admin/job-reports").status_code == 403
    queue = client.get("/api/v1/admin/job-reports", headers=admin)
    assert queue.status_code == 200 and queue.json()["count"] == 1
    resolved = client.post(f"/api/v1/admin/job-reports/{report_id}/resolve", headers=admin)
    assert resolved.status_code == 200 and resolved.json()["listing_removed"] is False
    assert client.get("/api/v1/senegal/jobs").json()["count"] == 1
    second = client.post(f"/api/v1/senegal/jobs/{job_id}/reports", json={
        "reason": "SCAM", "details": "Demande de paiement suspecte."
    })
    removed = client.post(
        f"/api/v1/admin/job-reports/{second.json()['report_id']}/resolve?remove_listing=true",
        headers=admin,
    )
    assert removed.status_code == 200 and removed.json()["listing_removed"] is True
    assert client.get("/api/v1/senegal/jobs").json()["count"] == 0


def test_job_reports_reject_invalid_reasons_and_unpublished_jobs(tmp_path, monkeypatch):
    monkeypatch.setenv("KAMOU_EMPLOYER_DATABASE", str(tmp_path / "employers.sqlite3"))
    client = TestClient(api.app)
    assert client.post("/api/v1/senegal/jobs/999/reports", json={
        "reason": "UNKNOWN", "details": "Signalement"
    }).status_code == 422
    assert client.post("/api/v1/senegal/jobs/999/reports", json={
        "reason": "SCAM", "details": "Signalement"
    }).status_code == 404
