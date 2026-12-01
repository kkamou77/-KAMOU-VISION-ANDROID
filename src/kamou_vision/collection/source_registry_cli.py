"""Export du registre de sources documentées."""
from __future__ import annotations
import argparse
from kamou_vision.collection.europe_catalog import EUROPEAN_REGISTRY
from kamou_vision.collection.source_registry import ITALY_REGISTRY, export_registry


def main() -> int:
    parser = argparse.ArgumentParser(description="Exporter le registre documentaire KAMOU VISION")
    parser.add_argument("--output", default="data/source_registry.json")
    parser.add_argument("--scope", choices=("europe", "italy"), default="europe")
    args = parser.parse_args()
    entries = EUROPEAN_REGISTRY if args.scope == "europe" else ITALY_REGISTRY
    path = export_registry(args.output, entries)
    print(f"Registre exporté: {path}")
    print(f"Sources documentées: {len(entries)} ({args.scope})")
    print("Collecte réseau: désactivée")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
