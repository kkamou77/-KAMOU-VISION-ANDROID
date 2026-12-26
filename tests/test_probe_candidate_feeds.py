from types import SimpleNamespace

from kamou_vision.collection.source_registry import complete_registry
from scripts.probe_candidate_feeds import candidate_entries, probe


def test_probe_candidates_include_all_complete_registry_feed_urls():
    candidates = candidate_entries()
    ids = {entry.source_id for entry in candidates}
    assert "ca_ircc_news_rss" in ids
    assert "ca_ircc_news_rss_fr" in ids
    assert all(entry.feed_url for entry in candidates)
    fodem = next(entry for entry in candidates if entry.source_id == "sn_fodem_dakar")
    assert fodem.feed_url == "https://fodem.sn/feed/"
    assert fodem.collection_enabled is False


def test_probe_parses_official_canada_atom_entry_for_activated_source():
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
    assert entry.collection_enabled is True



def test_dakar_municipal_portal_probe_reports_readable_page_without_enabling_source():
    from scripts.probe_candidate_feeds import probe_dakar_municipal_portal

    class FakeFetcher:
        def fetch(self, url, source):
            assert source.permits(url)
            if url.endswith("/robots.txt"):
                return SimpleNamespace(
                    http_status=200,
                    content_type="text/plain",
                    fetched=True,
                    error=None,
                    text="User-agent: *\\nAllow: /\\n",
                )
            if url.endswith("/publications/actualites"):
                return SimpleNamespace(
                    http_status=200,
                    content_type="text/html",
                    fetched=True,
                    error=None,
                    text="Actualités de la Ville de Dakar — appel à candidatures, formation et jeunesse",
                )
            return SimpleNamespace(
                http_status=404,
                content_type="text/html",
                fetched=False,
                error="HTTP 404",
                text="",
            )

    rows = probe_dakar_municipal_portal(FakeFetcher())
    page = next(row for row in rows if row["url"].endswith("/publications/actualites"))
    assert page["status"] == "HTML_PAGE_READABLE"
    assert set(page["keyword_hits"]) == {"appel à candidatures", "formation", "jeunesse"}
    assert "Actualités de la Ville" in page["preview"]
    assert all(row["url"].startswith("https://mairiedakar.sn/") for row in rows)
    assert any(row["url"].endswith("/robots.txt") for row in rows)
    robots = next(row for row in rows if row["url"].endswith("/robots.txt"))
    assert robots["status"] == "ROBOTS_POLICY_READABLE"
    assert robots["robots_directives"] == ["User-agent: *", "Allow: /"]



def test_fodem_portal_probe_checks_official_pages_without_enabling_collection():
    from scripts.probe_candidate_feeds import probe_fodem_portal

    class FakeFetcher:
        def fetch(self, url, source):
            assert source.permits(url)
            if url.endswith("/robots.txt"):
                return SimpleNamespace(
                    http_status=200,
                    content_type="text/plain",
                    fetched=True,
                    error=None,
                    text="User-agent: *\\nAllow: /\\nContent-Signal: search=yes, ai-input=yes, ai-train=no\\n",
                )
            if url.endswith("/feed/"):
                rss = """<?xml version="1.0"?><rss version="2.0"><channel><title>FODEM</title><item><title>Programme de formation</title><link>https://fodem.sn/formation/</link><description>Information municipale.</description><pubDate>Fri, 25 Dec 2026 10:00:00 GMT</pubDate></item></channel></rss>"""
                return SimpleNamespace(
                    http_status=200,
                    content_type="application/rss+xml",
                    fetched=True,
                    error=None,
                    text=rss,
                )
            if url.endswith("/demande-de-financement/"):
                return SimpleNamespace(
                    http_status=200,
                    content_type="text/html",
                    fetched=True,
                    error=None,
                    text="FODEM — financement local pour les entrepreneurs de Dakar",
                )
            return SimpleNamespace(
                http_status=404,
                content_type="text/html",
                fetched=False,
                error="HTTP 404",
                text="",
            )

    rows = probe_fodem_portal(FakeFetcher())
    page = next(row for row in rows if row["url"].endswith("/demande-de-financement/"))
    assert page["status"] == "HTML_PAGE_READABLE"
    assert "financement" in page["keyword_hits"]
    assert "FODEM" in page["preview"]
    assert any(row["url"].endswith("/robots.txt") for row in rows)
    robots = next(row for row in rows if row["url"].endswith("/robots.txt"))
    assert robots["status"] == "ROBOTS_POLICY_READABLE"
    assert robots["content_signals"] == ["Content-Signal: search=yes, ai-input=yes, ai-train=no"]
    feed = next(row for row in rows if row["url"].endswith("/feed/"))
    assert feed["status"] == "VALID_XML_FEED"
    assert feed["parseable_items"] == 1
