from kamou_vision.applications import ApplicationStatus
from kamou_vision.applications_cli import main


def test_cli_add_list_transition_and_summary(tmp_path, capsys):
    path = tmp_path / "apps.json"
    assert main(["--data", str(path), "add", "--id", "a1", "--offer-id", "o1",
                 "--employer", "Entreprise test", "--role", "Maçon",
                 "--url", "https://example.org/job/1",
                 "--created-at", "2026-11-27T09:00:00+00:00",
                 "--follow-up-at", "2026-11-28T09:00:00+00:00"]) == 0
    assert "Candidature enregistrée" in capsys.readouterr().out
    assert main(["--data", str(path), "list"]) == 0
    assert "Entreprise test" in capsys.readouterr().out
    assert main(["--data", str(path), "transition", "--id", "a1",
                 "--status", ApplicationStatus.SENT.value,
                 "--at", "2026-11-27T10:00:00+00:00", "--note", "CV envoyé"]) == 0
    assert "Statut mis à jour" in capsys.readouterr().out
    assert main(["--data", str(path), "summary"]) == 0
    assert '"ENVOYEE": 1' in capsys.readouterr().out


def test_cli_rejects_datetime_without_timezone(tmp_path, capsys):
    import pytest
    with pytest.raises(SystemExit) as error:
        main(["--data", str(tmp_path / "apps.json"), "add", "--id", "a1",
              "--offer-id", "o1", "--employer", "Entreprise", "--role", "Maçon",
              "--url", "https://example.org/job/1", "--created-at", "2026-11-27T09:00:00"])
    assert error.value.code == 2


def test_cli_schedule_follow_up(tmp_path, capsys):
    path = tmp_path / "apps.json"
    assert main(["--data", str(path), "add", "--id", "a1", "--offer-id", "o1",
                 "--employer", "Entreprise test", "--role", "Maçon",
                 "--url", "https://example.org/job/1"]) == 0
    capsys.readouterr()
    assert main(["--data", str(path), "follow-up", "--id", "a1",
                 "--at", "2026-11-30T09:00:00+00:00", "--note", "Relance email"]) == 0
    assert "Relance programmée" in capsys.readouterr().out
    assert main(["--data", str(path), "due", "--at", "2026-12-01T09:00:00+00:00"]) == 0
    assert "Entreprise test" in capsys.readouterr().out
