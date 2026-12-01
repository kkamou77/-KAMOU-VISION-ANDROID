from datetime import datetime, timedelta, timezone
from pathlib import Path
import pytest
from kamou_vision.applications import Application, ApplicationStatus, ApplicationTracker
from kamou_vision.dashboard import render_dashboard, write_dashboard

NOW = datetime(2026, 11, 26, 12, tzinfo=timezone.utc)


def _application(**changes):
    values = dict(application_id="app-1", opportunity_id="offer-1", employer_name="Entreprise <A>",
                  role="Maçon coffreur-ferrailleur", source_url="https://example.org/job/1",
                  status=ApplicationStatus.SENT, created_at=NOW, sent_at=NOW,
                  next_follow_up_at=NOW - timedelta(days=1))
    values.update(changes)
    return Application(**values)


def test_dashboard_shows_counts_and_due_followup(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(_application())
    html = render_dashboard(tracker, now=NOW)
    assert "Total des candidatures" in html
    assert "Relance à faire" in html
    assert "Entreprise &lt;A&gt;" in html
    assert "échéance" in html


def test_dashboard_escapes_untrusted_text_and_url(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(_application(employer_name='<script>alert(1)</script>'))
    html = render_dashboard(tracker, now=NOW)
    assert "<script>alert(1)</script>" not in html
    assert "&lt;script&gt;" in html
    assert "default-src 'none'" in html


def test_empty_dashboard_is_clear(tmp_path):
    html = render_dashboard(ApplicationTracker(tmp_path / "missing.json"), now=NOW)
    assert "Aucune candidature enregistrée" in html
    assert "Aucune relance échue" in html


def test_naive_dashboard_datetime_rejected(tmp_path):
    with pytest.raises(ValueError):
        render_dashboard(ApplicationTracker(tmp_path / "apps.json"), now=datetime(2026, 11, 26))


def test_write_dashboard_creates_file(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    path = write_dashboard(tracker, tmp_path / "out" / "dashboard.html", now=NOW)
    assert path.is_file()
    assert path.read_text(encoding="utf-8").startswith("<!doctype html>")
