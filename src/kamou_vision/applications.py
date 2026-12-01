"""Suivi local et auditable des candidatures, sans envoi externe."""
from __future__ import annotations

from dataclasses import asdict, dataclass
from datetime import datetime, timedelta, timezone
from enum import StrEnum
import json
import os
from pathlib import Path
import tempfile
from typing import Iterable

from kamou_vision.opportunities.records import canonicalize_url


class ApplicationStatus(StrEnum):
    TO_PREPARE = "A_PREPARER"
    SENT = "ENVOYEE"
    FOLLOW_UP = "RELANCE_A_FAIRE"
    INTERVIEW = "ENTRETIEN"
    ACCEPTED = "ACCEPTEE"
    REJECTED = "REFUSEE"
    WITHDRAWN = "RETIRÉE"
    NO_RESPONSE = "SANS_REPONSE"


@dataclass(frozen=True, slots=True)
class ApplicationEvent:
    at: datetime
    status: ApplicationStatus
    note: str = ""

    def __post_init__(self) -> None:
        if self.at.tzinfo is None:
            raise ValueError("La date d'événement doit inclure un fuseau horaire")


@dataclass(frozen=True, slots=True)
class Application:
    application_id: str
    opportunity_id: str
    employer_name: str
    role: str
    source_url: str
    status: ApplicationStatus
    created_at: datetime
    sent_at: datetime | None = None
    next_follow_up_at: datetime | None = None
    contact_name: str = ""
    contact_email: str = ""
    notes: str = ""
    events: tuple[ApplicationEvent, ...] = ()

    def __post_init__(self) -> None:
        if not all(v.strip() for v in (self.application_id, self.opportunity_id, self.employer_name, self.role)):
            raise ValueError("Identifiant, offre, employeur et poste sont obligatoires")
        for value in (self.created_at, self.sent_at, self.next_follow_up_at):
            if value is not None and value.tzinfo is None:
                raise ValueError("Toutes les dates doivent inclure un fuseau horaire")
        canonicalize_url(self.source_url)
        if self.status == ApplicationStatus.SENT and self.sent_at is None:
            raise ValueError("Une candidature envoyée doit avoir une date d'envoi")


class ApplicationConflict(ValueError):
    """Une candidature existe déjà pour cette offre et cet employeur."""


def _dt(value: str | None) -> datetime | None:
    return datetime.fromisoformat(value) if value else None


def _serialize(item: Application) -> dict:
    data = asdict(item)
    for key in ("created_at", "sent_at", "next_follow_up_at"):
        if data[key] is not None:
            data[key] = data[key].isoformat()
    data["status"] = item.status.value
    data["events"] = [{"at": e.at.isoformat(), "status": e.status.value, "note": e.note} for e in item.events]
    return data


def _deserialize(data: dict) -> Application:
    events = tuple(ApplicationEvent(datetime.fromisoformat(e["at"]), ApplicationStatus(e["status"]), e.get("note", "")) for e in data.get("events", []))
    return Application(
        application_id=data["application_id"], opportunity_id=data["opportunity_id"],
        employer_name=data["employer_name"], role=data["role"], source_url=data["source_url"],
        status=ApplicationStatus(data["status"]), created_at=datetime.fromisoformat(data["created_at"]),
        sent_at=_dt(data.get("sent_at")), next_follow_up_at=_dt(data.get("next_follow_up_at")),
        contact_name=data.get("contact_name", ""), contact_email=data.get("contact_email", ""),
        notes=data.get("notes", ""), events=events,
    )


class ApplicationTracker:
    """Dépôt JSON local, écriture atomique et détection des doublons."""
    def __init__(self, path: str | Path):
        self.path = Path(path)

    def list(self) -> tuple[Application, ...]:
        if not self.path.exists():
            return ()
        try:
            raw = json.loads(self.path.read_text(encoding="utf-8"))
            if raw.get("schema_version") != 1 or not isinstance(raw.get("applications"), list):
                raise ValueError("Format de registre inconnu")
            items = tuple(_deserialize(x) for x in raw["applications"])
        except (json.JSONDecodeError, KeyError, TypeError) as exc:
            raise ValueError("Registre de candidatures illisible ou corrompu") from exc
        ids = [x.application_id for x in items]
        if len(ids) != len(set(ids)):
            raise ValueError("Le registre contient des identifiants en double")
        return items

    def add(self, application: Application) -> Application:
        items = self.list()
        if any(x.application_id == application.application_id for x in items):
            raise ApplicationConflict("Cet identifiant de candidature existe déjà")
        if any(x.opportunity_id == application.opportunity_id for x in items
               if x.status not in {ApplicationStatus.WITHDRAWN, ApplicationStatus.REJECTED}):
            raise ApplicationConflict("Une candidature active existe déjà pour cette offre")
        self._save((*items, application))
        return application

    def update(self, application: Application) -> Application:
        items = self.list()
        if not any(x.application_id == application.application_id for x in items):
            raise KeyError(application.application_id)
        if any(x.application_id != application.application_id and x.opportunity_id == application.opportunity_id
               and x.status not in {ApplicationStatus.WITHDRAWN, ApplicationStatus.REJECTED}
               for x in items) and application.status not in {ApplicationStatus.WITHDRAWN, ApplicationStatus.REJECTED}:
            raise ApplicationConflict("Une autre candidature active existe déjà pour cette offre")
        self._save(tuple(application if x.application_id == application.application_id else x for x in items))
        return application

    def transition(self, application_id: str, status: ApplicationStatus, at: datetime, note: str = "") -> Application:
        if at.tzinfo is None:
            raise ValueError("La date de transition doit inclure un fuseau horaire")
        current = next((x for x in self.list() if x.application_id == application_id), None)
        if current is None:
            raise KeyError(application_id)
        event = ApplicationEvent(at, status, note)
        updated = Application(
            application_id=current.application_id, opportunity_id=current.opportunity_id,
            employer_name=current.employer_name, role=current.role, source_url=current.source_url,
            status=status, created_at=current.created_at,
            sent_at=current.sent_at or (at if status == ApplicationStatus.SENT else None),
            next_follow_up_at=current.next_follow_up_at,
            contact_name=current.contact_name, contact_email=current.contact_email,
            notes=current.notes, events=(*current.events, event),
        )
        return self.update(updated)

    def schedule_follow_up(self, application_id: str, due_at: datetime, *, note: str = "") -> Application:
        """Planifie ou déplace une relance sans changer le statut de la candidature."""
        if due_at.tzinfo is None:
            raise ValueError("La date de relance doit inclure un fuseau horaire")
        current = next((x for x in self.list() if x.application_id == application_id), None)
        if current is None:
            raise KeyError(application_id)
        terminal = {ApplicationStatus.ACCEPTED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN}
        if current.status in terminal:
            raise ValueError("Impossible de programmer une relance pour une candidature clôturée")
        detail = note.strip() or f"Relance planifiée pour le {due_at.isoformat()}"
        event = ApplicationEvent(datetime.now(timezone.utc), current.status, detail)
        updated = Application(
            application_id=current.application_id, opportunity_id=current.opportunity_id,
            employer_name=current.employer_name, role=current.role, source_url=current.source_url,
            status=current.status, created_at=current.created_at, sent_at=current.sent_at,
            next_follow_up_at=due_at, contact_name=current.contact_name,
            contact_email=current.contact_email, notes=current.notes,
            events=(*current.events, event),
        )
        return self.update(updated)

    def due_follow_ups(self, now: datetime, *, grace_days: int = 0) -> tuple[Application, ...]:
        if now.tzinfo is None or grace_days < 0:
            raise ValueError("Date timezone-aware et délai positif requis")
        cutoff = now - timedelta(days=grace_days)
        terminal = {ApplicationStatus.ACCEPTED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN}
        due = [x for x in self.list() if x.next_follow_up_at and x.next_follow_up_at <= cutoff and x.status not in terminal]
        return tuple(sorted(due, key=lambda x: x.next_follow_up_at))

    def summary(self) -> dict[str, int]:
        counts = {s.value: 0 for s in ApplicationStatus}
        for item in self.list():
            counts[item.status.value] += 1
        counts["TOTAL"] = sum(counts.values())
        return counts

    def _save(self, items: Iterable[Application]) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        payload = json.dumps({"schema_version": 1, "applications": [_serialize(x) for x in items]}, ensure_ascii=False, indent=2)
        fd, temp_name = tempfile.mkstemp(prefix=f".{self.path.name}.", dir=self.path.parent, text=True)
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as stream:
                stream.write(payload)
                stream.flush()
                os.fsync(stream.fileno())
            os.replace(temp_name, self.path)
        finally:
            if os.path.exists(temp_name):
                os.unlink(temp_name)
