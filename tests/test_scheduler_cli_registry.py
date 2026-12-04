from kamou_vision.collection.scheduler_cli import build_scheduled_sources


def test_scheduler_cli_uses_complete_multicountry_registry():
    sources = build_scheduled_sources()
    by_id = {item.registry.source_id: item for item in sources}

    assert "ca_ircc_news_rss_fr" in by_id
    assert "ca_ircc_news_rss" in by_id
    assert "fr_service_public_work_authorisation" in by_id
    assert "de_make_it_in_germany_work_visa" in by_id

    french_ircc = by_id["ca_ircc_news_rss_fr"]
    assert french_ircc.registry.collection_enabled is True
    assert french_ircc.registry.source_kind == "government_news"
    assert french_ircc.source.permits(french_ircc.registry.feed_url)
    assert french_ircc.source.permits(
        "https://www.canada.ca/fr/immigration-refuges-citoyennete/nouvelles/test.html"
    )
    assert "api.io.canada.ca" in french_ircc.source.allowed_hosts


def test_scheduler_cli_activates_only_the_two_validated_public_feeds():
    sources = build_scheduled_sources()
    enabled = {item.registry.source_id for item in sources if item.registry.collection_enabled}
    assert enabled == {"eu_eures_news", "ca_ircc_news_rss_fr"}
