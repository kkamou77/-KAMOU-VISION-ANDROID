"""CLI de sonde explicite d'une référence institutionnelle."""
from __future__ import annotations

import argparse
import json

from kamou_vision.collection.official_probe import probe_official_source
from kamou_vision.collection.provenance import CaptureLedger


def main() -> int:
    parser = argparse.ArgumentParser(description="Tester une référence officielle sans qualifier son contenu")
    parser.add_argument("--source-id", required=True, help="Identifiant exact dans le registre documentaire")
    parser.add_argument("--ledger", default="data/official_captures.jsonl")
    parser.add_argument("--live", action="store_true", help="Autorise explicitement la requête HTTPS réelle")
    args = parser.parse_args()
    if not args.live:
        parser.error("Aucune requête réseau sans --live explicite")
    outcome = probe_official_source(args.source_id, ledger=CaptureLedger(args.ledger))
    print(json.dumps({
        "source_id": outcome.source_id,
        "publisher": outcome.publisher,
        "reference_url": outcome.reference_url,
        "technical_status": outcome.technical_status,
        "http_status": outcome.http_status,
        "content_type": outcome.content_type,
        "content_sha256": outcome.content_sha256,
        "error": outcome.error,
        "record_hash": outcome.record_hash,
        "warning": outcome.warning,
    }, ensure_ascii=False, indent=2))
    return 0 if outcome.technical_status == "ACCESSIBLE" else 2


if __name__ == "__main__":
    raise SystemExit(main())
