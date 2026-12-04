import pytest
from kamou_vision.collection.feeds import parse_feed
from kamou_vision.collection.sources import Source

SRC = Source("jobs", "Flux de test", "https://jobs.example/feed.xml", frozenset({"jobs.example"}), "job_board")


def test_parse_rss_and_keep_items_unverified():
    xml = b'''<?xml version="1.0"?><rss version="2.0"><channel><item>
    <title>Muratore - Piacenza</title><link>https://jobs.example/offre/12</link>
    <description>Contrat de chantier</description><pubDate>Wed, 25 Nov 2026 10:00:00 GMT</pubDate>
    <guid>12</guid></item></channel></rss>'''
    items = parse_feed(xml, SRC)
    assert len(items) == 1
    assert items[0].title == "Muratore - Piacenza"
    assert items[0].published_at.isoformat() == "2026-11-25T10:00:00+00:00"
    assert items[0].verification_status == "A_VERIFIER"


def test_parse_atom_namespaced_feed():
    xml = b'''<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>Muratore</title>
    <link href="https://jobs.example/1"/><id>urn:1</id><updated>2026-11-25T12:00:00Z</updated>
    <summary>Maconnerie</summary></entry></feed>'''
    items = parse_feed(xml, SRC)
    assert len(items) == 1 and items[0].url.endswith("/1")


def test_rejects_external_entity_declarations():
    with pytest.raises(ValueError, match="DOCTYPE"):
        parse_feed(b'<!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><rss/>', SRC)


def test_filters_untrusted_links_and_non_https():
    xml = b'''<rss><channel>
    <item><title>Bad host</title><link>https://evil.example/job</link></item>
    <item><title>HTTP</title><link>http://jobs.example/job</link></item>
    <item><title>Good</title><link>https://jobs.example/job</link></item>
    </channel></rss>'''
    items = parse_feed(xml, SRC)
    assert [item.title for item in items] == ["Good"]


def test_deduplicates_entries_and_rejects_oversized_payload():
    xml = b'''<rss><channel><item><title>Alpha</title><link>https://jobs.example/a</link><guid>same</guid></item>
    <item><title>Beta</title><link>https://jobs.example/b</link><guid>same</guid></item></channel></rss>'''
    assert len(parse_feed(xml, SRC)) == 1
    with pytest.raises(ValueError, match="2 Mo"):
        parse_feed(b"x" * 2_000_001, SRC)


def test_rejects_unknown_xml_format():
    with pytest.raises(ValueError, match="Format non pris en charge"):
        parse_feed(b"<html/>", SRC)


def test_filters_cms_boilerplate_titles_from_official_feeds():
    xml = b'''<rss><channel>
    <item><title>Footer</title><link>https://jobs.example/footer</link></item>
    <item><title>Lorem ipsum dolor sit amet</title><link>https://jobs.example/placeholder</link></item>
    <item><title>Actualite EURES - Travail en Europe</title><link>https://jobs.example/news/1</link></item>
    </channel></rss>'''
    items = parse_feed(xml, SRC)
    assert [item.title for item in items] == ["Actualite EURES - Travail en Europe"]
