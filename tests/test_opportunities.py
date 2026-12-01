from datetime import datetime, timezone, timedelta
import pytest
from kamou_vision.opportunities.records import Opportunity, OfferStatus, canonicalize_url, find_duplicates

NOW = datetime(2026, 11, 26, 12, tzinfo=timezone.utc)


def offer(url="https://jobs.example.it/annuncio/123?utm_source=x", **kwargs):
    return Opportunity(source_id="portal", employer_name="Impresa Edile", title="Muratore",
                       location="Piacenza", url=url, observed_at=NOW, **kwargs)


def test_tracking_parameters_and_fragment_do_not_create_different_url():
    assert canonicalize_url("https://JOBS.example.it/a/?utm_source=x#top") == "https://jobs.example.it/a"


def test_offer_without_expiry_remains_unknown_not_active():
    assert offer().status == OfferStatus.UNKNOWN


def test_offer_expiry_is_evaluated_against_observation_time():
    assert offer(expires_at=NOW - timedelta(seconds=1)).status == OfferStatus.EXPIRED
    assert offer(expires_at=NOW + timedelta(days=1)).status == OfferStatus.ACTIVE


def test_duplicate_detection_by_url_or_business_fingerprint():
    a = offer()
    b = offer("https://jobs.example.it/annuncio/123?utm_campaign=mail")
    c = offer("https://other.example.it/annuncio/999")
    assert find_duplicates([a, b, c]) == ((0, 1), (0, 2), (1, 2))


def test_rejects_http_or_invalid_dates():
    with pytest.raises(ValueError):
        offer("http://jobs.example.it/a")
    with pytest.raises(ValueError):
        offer(expires_at=datetime(2026, 12, 1))
