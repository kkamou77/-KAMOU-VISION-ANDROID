from types import SimpleNamespace

from kamou_vision.collection.source_registry import complete_registry
from scripts.probe_candidate_feeds import candidate_entries, probe


def test_probe_candidates_include_all_complete_registry_feed_urls():
    candidates = candidate_entries()
    ids = {entry.source_id for entry in candidates}
    assert "ca_ircc_news_rss" in ids
    assert "ca_ircc_news_rss_fr" in ids
    assert all(entry.feed_url for entry in candidates)


def test_probe_parses_official_canada_atom_entry_without_activating_source():
    entry = next(item for item in complete_registry()
                 if item.source_id == "ca_ircc_news_rss_fr")
    atom = '''<?xml version="1.0" encoding="utf-8"?>
    <feed xmlns="http://www.w3.org/2005/Atom">
      <entry>
        <title>Nouvelle annonce officielle sur l’immigration</title>
        <link rel="alternate" href="https://www.canada.ca/fr/immigration-refuges-citoyennete/nouvelles/annonce.html"/>
        <id>https://www.canada.ca/fr/immigration-refuges-citoyennete/nouvelles/annonce.html</id>
        <updated>2026-12-04T10:00:00Z</updated>
        <summary>Information institutionnelle de test.</summary>
      </entry>
    </feed>'''.encode("utf-8")
    fetch_result = SimpleNamespace(
        http_status=200,
        content_type="application/atom+xml",
        fetched=True,
        error=None,
        text=atom.decode("utf-8"),
    )

    class FakeFetcher:
        def fetch(self, url, source):
            assert url == entry.feed_url
            # Les articles IRCC sont publiés sur le sous-domaine officiel www.canada.ca.
            assert source.permits("https://www.canada.ca/fr/immigration-refuges-citoyennete/nouvelles/annonce.html")
            return fetch_result

    result = probe(entry, FakeFetcher())
    assert result["status"] == "VALID_XML_FEED"
    assert result["item_count"] == 1
    assert result["parseable_items"] == 1
    assert result["sample_items"][0]["title"].startswith("Nouvelle annonce")
    assert entry.collection_enabled is False
