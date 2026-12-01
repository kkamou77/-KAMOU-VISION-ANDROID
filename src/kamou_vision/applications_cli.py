"""Gestion en ligne de commande du registre local des candidatures."""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path

from kamou_vision.applications import Application, ApplicationStatus, ApplicationTracker


def _datetime(value: str) -> datetime:
    try:
        result = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError as exc:
        raise argparse.ArgumentTypeError("Date invalide; utiliser ISO 8601, par exemple 2026-11-27T09:00:00+00:00") from exc
    if result.tzinfo is None:
        raise argparse.ArgumentTypeError("La date doit inclure un fuseau horaire, par exemple +00:00")
    return result


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Gère les candidatures KAMOU VISION sans contacter les employeurs")
    parser.add_argument("--data", default="data/applications.json", help="Chemin du registre local JSON")
    sub = parser.add_subparsers(dest="command", required=True)

    add = sub.add_parser("add", help="Enregistrer une candidature")
    add.add_argument("--id", required=True, dest="application_id")
    add.add_argument("--offer-id", required=True, dest="opportunity_id")
    add.add_argument("--employer", required=True)
    add.add_argument("--role", required=True)
    add.add_argument("--url", required=True, dest="source_url")
    add.add_argument("--created-at", type=_datetime, default=None)
    add.add_argument("--sent-at", type=_datetime)
    add.add_argument("--follow-up-at", type=_datetime)
    add.add_argument("--contact-name", default="")
    add.add_argument("--contact-email", default="")
    add.add_argument("--notes", default="")
    add.add_argument("--status", choices=[s.value for s in ApplicationStatus], default=ApplicationStatus.TO_PREPARE.value)

    follow_up = sub.add_parser("follow-up", help="Programmer ou déplacer la date de relance")
    follow_up.add_argument("--id", required=True, dest="application_id")
    follow_up.add_argument("--at", required=True, type=_datetime, dest="due_at")
    follow_up.add_argument("--note", default="")

    transition = sub.add_parser("transition", help="Changer le statut et ajouter un événement à l'historique")
    transition.add_argument("--id", required=True, dest="application_id")
    transition.add_argument("--status", required=True, choices=[s.value for s in ApplicationStatus])
    transition.add_argument("--at", type=_datetime, default=None)
    transition.add_argument("--note", default="")

    sub.add_parser("list", help="Afficher les candidatures enregistrées")
    due = sub.add_parser("due", help="Afficher les relances arrivées à échéance")
    due.add_argument("--at", type=_datetime, default=None)
    sub.add_parser("summary", help="Afficher le résumé par statut")
    return parser


def main(argv: list[str] | None = None) -> int:
    args = _parser().parse_args(argv)
    tracker = ApplicationTracker(Path(args.data))
    try:
        if args.command == "add":
            created_at = args.created_at or datetime.now(timezone.utc)
            sent_at = args.sent_at
            if args.status == ApplicationStatus.SENT.value and sent_at is None:
                sent_at = created_at
            app = Application(
                application_id=args.application_id, opportunity_id=args.opportunity_id,
                employer_name=args.employer, role=args.role, source_url=args.source_url,
                status=ApplicationStatus(args.status), created_at=created_at,
                sent_at=sent_at, next_follow_up_at=args.follow_up_at,
                contact_name=args.contact_name, contact_email=args.contact_email, notes=args.notes,
            )
            tracker.add(app)
            print(f"Candidature enregistrée : {app.application_id}")
        elif args.command == "follow-up":
            item = tracker.schedule_follow_up(args.application_id, args.due_at, note=args.note)
            print(f"Relance programmée : {item.application_id} → {item.next_follow_up_at.isoformat()}")
        elif args.command == "transition":
            item = tracker.transition(args.application_id, ApplicationStatus(args.status), args.at or datetime.now(timezone.utc), args.note)
            print(f"Statut mis à jour : {item.application_id} → {item.status.value}")
        elif args.command == "list":
            for item in tracker.list():
                print(f"{item.application_id}\t{item.status.value}\t{item.employer_name}\t{item.role}")
            if not tracker.list():
                print("Aucune candidature enregistrée.")
        elif args.command == "due":
            items = tracker.due_follow_ups(args.at or datetime.now(timezone.utc))
            for item in items:
                print(f"{item.application_id}\t{item.employer_name}\t{item.role}\t{item.next_follow_up_at.isoformat()}")
            if not items:
                print("Aucune relance échue.")
        elif args.command == "summary":
            print(json.dumps(tracker.summary(), ensure_ascii=False, indent=2))
        return 0
    except (OSError, ValueError, KeyError) as exc:
        print(f"Erreur : {exc}")
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
