import socket
from urllib.parse import urlsplit

import json

from kamou_vision.collection.fetcher import SafeFetcher, extract_text
from kamou_vision.collection.sources import Source


class FakeResponse:
    status = 200

    def getheader(self, name, default=""):
        return "application/atom+xml" if name.lower() == "content-type" else default

    def read(self, limit):
        return b"<feed xmlns='http://www.w3.org/2005/Atom'/>"


class FakeConnection:
    def __init__(self, *args, **kwargs):
        self.request_target = None

    def request(self, method, target, headers):
        self.request_target = target

    def getresponse(self):
        return FakeResponse()

    def close(self):
        pass


def test_fetcher_percent_encodes_non_ascii_query_parameters():
    connections = []

    def factory(*args, **kwargs):
        connection = FakeConnection()
        connections.append(connection)
        return connection

    def resolver(host, port, type):
        return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", port))]

    source = Source(
        "ircc-fr",
        "IRCC français",
        "https://api.io.canada.ca/",
        frozenset({"api.io.canada.ca"}),
        "government_news",
    )
    url = (
        "https://api.io.canada.ca/io-server/gc/news/fr/v2"
        "?atomtitle=Immigration,%20Réfugiés%20et%20Citoyenneté%20Canada"
    )
    result = SafeFetcher(
        resolver=resolver,
        connection_factory=factory,
    ).fetch(url, source)

    assert result.fetched is True
    target = connections[0].request_target
    assert target.isascii()
    assert "R%C3%A9fugi%C3%A9s" in target
    assert "Citoyennet%C3%A9" in target



def test_fetcher_does_not_truncate_large_json_responses_at_100kb():
    payload = json.dumps({"hits": [{"headline": "A" * 150_000}]})
    extracted = extract_text(payload.encode("utf-8"), "application/json")
    assert len(extracted) == len(payload)
    assert json.loads(extracted)["hits"][0]["headline"] == "A" * 150_000
