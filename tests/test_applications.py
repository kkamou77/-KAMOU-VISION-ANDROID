from datetime import datetime, timedelta, timezone
import json
import pytest
from kamou_vision.applications import (
    Application, ApplicationConflict, ApplicationEvent, ApplicationStatus, ApplicationTracker,
)

UTC = timezone.utc
NOW = datetime(2026, 11, 26, 12, tzinfo=UTC)

def make_app(**kwargs):
    base = dict(application_id="app-1", opportunity_id="offer-1", employer_name="Entreprise A",
                role="Maçon coffreur-ferrailleur", source_url="https://example.org/job/1",
                status=ApplicationStatus.SENT, created_at=NOW, sent_at=NOW,
                next_follow_up_at=NOW + timedelta(days=7), events=(ApplicationEvent(NOW, ApplicationStatus.SENT, "CV envoyé"),))
    base.update(kwargs)
    return Application(**base)

def test_round_trip_and_summary(tmp_path):
    tracker = ApplicationTracker(tmp_path / "data" / "applications.json")
    tracker.add(make_app())
    assert tracker.list()[0] == make_app()
    assert tracker.summary()["TOTAL"] == 1
    assert tracker.summary()["ENVOYEE"] == 1

def test_duplicate_id_and_active_offer_rejected(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(make_app())
    with pytest.raises(ApplicationConflict): tracker.add(make_app())
    with pytest.raises(ApplicationConflict): tracker.add(make_app(application_id="app-2"))

def test_due_followups_and_terminal_status(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(make_app(next_follow_up_at=NOW - timedelta(days=1)))
    assert len(tracker.due_follow_ups(NOW)) == 1
    tracker.update(make_app(status=ApplicationStatus.REJECTED, next_follow_up_at=NOW - timedelta(days=1)))
    assert tracker.due_follow_ups(NOW) == ()

def test_timezone_required():
    with pytest.raises(ValueError): make_app(created_at=datetime(2026, 11, 26))

def test_corrupt_store_is_not_silently_overwritten(tmp_path):
    path = tmp_path / "apps.json"
    path.write_text("{broken", encoding="utf-8")
    with pytest.raises(ValueError): ApplicationTracker(path).list()


def test_schedule_follow_up_preserves_status_and_adds_history(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(make_app())
    new_due = NOW + timedelta(days=12)
    updated = tracker.schedule_follow_up("app-1", new_due, note="Relancer par email")
    assert updated.status == ApplicationStatus.SENT
    assert updated.next_follow_up_at == new_due
    assert updated.events[-1].note == "Relancer par email"
    assert tracker.list()[0] == updated


def test_schedule_follow_up_rejects_closed_application_and_naive_date(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(make_app(status=ApplicationStatus.REJECTED, next_follow_up_at=None))
    with pytest.raises(ValueError, match="clôturée"):
        tracker.schedule_follow_up("app-1", NOW)
    with pytest.raises(ValueError, match="fuseau horaire"):
        tracker.schedule_follow_up("app-1", datetime(2026, 11, 27))


def test_due_follow_ups_are_sorted_by_deadline(tmp_path):
    tracker = ApplicationTracker(tmp_path / "apps.json")
    tracker.add(make_app(application_id="later", opportunity_id="offer-later",
                         next_follow_up_at=NOW - timedelta(days=1)))
    tracker.add(make_app(application_id="sooner", opportunity_id="offer-sooner",
                         next_follow_up_at=NOW - timedelta(days=3)))
    assert [x.application_id for x in tracker.due_follow_ups(NOW)] == ["sooner", "later"]
