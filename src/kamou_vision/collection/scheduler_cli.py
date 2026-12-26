"""Commande de cycle unique du planificateur de collecte."""
from __future__ import annotations
import argparse
import json
from urllib.parse import urlsplit

from kamou_vision.collection.feed_connector import FeedConnector
from kamou_vision.collection.scheduler import CollectionScheduler, ScheduledSource, SchedulePolicy
from kamou_vision.collection.source_registry import RegistryEntry, complete_registry
from kamou_vision.collection.sources import Source
from kamou_vision.collection.store import CollectionStore


def build_scheduled_sources(entries: tuple[RegistryEntry, ...] | None = None) -> list[ScheduledSource]:
    """Construit les sources du cycle depuis le registre mondial complet."""
    registry = complete_registry() if entries is None else entries
    scheduled = []
    for entry in registry:
        host = entry.official_domain
        # Autoriser le domaine officiel, son sous-domaine www et l'hôte du flux.
        # Certains flux institutionnels (IRCC) hébergent les articles sur www.canada.ca
        # alors que le flux Atom est servi par api.io.canada.ca.
        allowed_hosts = {host, f"www.{host}"}
        if entry.feed_url and urlsplit(entry.feed_url).hostname:
            allowed_hosts.add(urlsplit(entry.feed_url).hostname)
        if entry.source_id == "se_arbetsformedlingen_jobsearch":
            allowed_hosts.update({"arbetsformedlingen.se", "www.arbetsformedlingen.se"})
        source = Source(entry.source_id, entry.publisher,
                        f"https://{host}/", frozenset(allowed_hosts), entry.source_kind)
        # FODEM publie des dispositifs locaux sensibles aux dates; l'actualiser à chaque cycle horaire.
        # Les sources actives sont vérifiées à chaque cycle horaire; FODEM passe en priorité.
        policy = SchedulePolicy(
            interval_minutes=60,
            priority=20 if entry.source_id == "sn_fodem_dakar" else 60,
        )
        scheduled.append(ScheduledSource(entry, source, policy))
    return scheduled


def main() -> int:
    parser = argparse.ArgumentParser(description="Cycle unique du planificateur KAMOU VISION")
    parser.add_argument("--db", default="data/collection.sqlite3", help="Base SQLite")
    parser.add_argument("--limit", type=int, default=10, help="Nombre maximal de sources par cycle")
    parser.add_argument("--force", action="store_true", help="Exécute les sources activées sans attendre leur prochain créneau")
    args = parser.parse_args()
    scheduler = CollectionScheduler(CollectionStore(args.db), FeedConnector())
    print(json.dumps(scheduler.run_cycle(build_scheduled_sources(), args.limit, force=args.force),
                     ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
