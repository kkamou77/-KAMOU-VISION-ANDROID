from io import BytesIO
from kamou_vision.collection.fetcher import SafeFetcher
from kamou_vision.collection.sources import Source

SOURCE = Source("test", "Source de test", "https://registry.example", frozenset({"registry.example"}), "government_registry")


def public_resolver(host, port, type=None):
    return [(None, None, None, None, ("93.184.216.34", 443))]


class Headers(dict):
    pass


class FakeResponse:
    status = 200
    def __init__(self, body=b"<html><script>secret</script><p>Registre officiel</p></html>", content_type="text/html; charset=utf-8", status=200):
        self.body = BytesIO(body)
        self.status = status
        self.headers = Headers({"Content-Type": content_type})
    def getheader(self, name, default=""):
        return self.headers.get(name, default)
    def read(self, n=-1):
        return self.body.read(n)


class FakeConnection:
    def __init__(self, hostname, ip, port, *, timeout, context, response=None, calls=None):
        self.hostname, self.ip, self.port = hostname, ip, port
        self.response = response or FakeResponse()
        self.calls = calls if calls is not None else {}
        self.calls["connection"] = (hostname, ip, port, timeout)
    def request(self, method, path, headers):
        self.calls["request"] = (method, path, headers)
    def getresponse(self):
        return self.response
    def close(self):
        self.calls["closed"] = True


def factory_for(response=None, calls=None):
    return lambda hostname, ip, port, **kwargs: FakeConnection(hostname, ip, port, response=response, calls=calls, **kwargs)


def test_fetches_allowlisted_https_and_extracts_visible_text():
    calls = {}
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for(calls=calls)).fetch("https://registry.example/company/1", SOURCE)
    assert result.fetched and result.http_status == 200
    assert "Registre officiel" in result.text
    assert "secret" not in result.text
    assert calls["connection"][1] == "93.184.216.34"
    assert calls["request"][2]["Host"] == "registry.example"
    assert calls["closed"] is True


def test_blocks_unlisted_domain_before_network():
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for()).fetch("https://evil.example/", SOURCE)
    assert not result.fetched and "liste autorisée" in result.error


def test_blocks_http_and_credentials():
    fetcher = SafeFetcher(resolver=public_resolver, connection_factory=factory_for())
    assert not fetcher.fetch("http://registry.example/", SOURCE).fetched
    assert not fetcher.fetch("https://user:pass@registry.example/", SOURCE).fetched


def test_blocks_private_dns_resolution():
    def private_resolver(host, port, type=None):
        return [(None, None, None, None, ("127.0.0.1", 443))]
    result = SafeFetcher(resolver=private_resolver, connection_factory=factory_for()).fetch("https://registry.example/", SOURCE)
    assert not result.fetched and "privé" in result.error


def test_blocks_mixed_public_and_private_dns_answers():
    def mixed_resolver(host, port, type=None):
        return [
            (None, None, None, None, ("93.184.216.34", 443)),
            (None, None, None, None, ("10.0.0.5", 443)),
        ]
    result = SafeFetcher(resolver=mixed_resolver, connection_factory=factory_for()).fetch("https://registry.example/", SOURCE)
    assert not result.fetched and "privé" in result.error


def test_rejects_non_standard_https_port():
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for()).fetch("https://registry.example:8443/", SOURCE)
    assert not result.fetched and "443" in result.error


def test_rejects_binary_content():
    response = FakeResponse(b"%PDF-1.7", "application/pdf")
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for(response)).fetch("https://registry.example/report", SOURCE)
    assert not result.fetched and "non textuel" in result.error


def test_rejects_empty_text():
    response = FakeResponse(b"<html><script>hidden</script></html>")
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for(response)).fetch("https://registry.example/empty", SOURCE)
    assert not result.fetched and "vide" in result.error


def test_limits_response_size():
    response = FakeResponse(b"x" * 100, "text/plain")
    result = SafeFetcher(max_bytes=10, resolver=public_resolver, connection_factory=factory_for(response)).fetch("https://registry.example/large", SOURCE)
    assert not result.fetched and "limite" in result.error


def test_rejects_redirect_without_following_it():
    response = FakeResponse(b"", "text/html", status=302)
    result = SafeFetcher(resolver=public_resolver, connection_factory=factory_for(response)).fetch("https://registry.example/move", SOURCE)
    assert not result.fetched and "redirection" in result.error


def test_pinned_https_connection_uses_ip_for_socket_and_hostname_for_tls(monkeypatch):
    from kamou_vision.collection import fetcher

    observed = {}
    class RawSocket:
        def close(self):
            observed["raw_closed"] = True
    class FakeTLSContext:
        def wrap_socket(self, raw, server_hostname):
            observed["tls_server_hostname"] = server_hostname
            return "tls-socket"
    def fake_create_connection(address, timeout):
        observed["socket_address"] = address
        observed["timeout"] = timeout
        return RawSocket()

    monkeypatch.setattr(fetcher.socket, "create_connection", fake_create_connection)
    connection = fetcher._PinnedHTTPSConnection(
        "registry.example", "93.184.216.34", 443,
        timeout=3.5, context=FakeTLSContext(),
    )
    connection.connect()
    assert observed["socket_address"] == ("93.184.216.34", 443)
    assert observed["tls_server_hostname"] == "registry.example"
    assert connection.sock == "tls-socket"


def test_hostname_is_resolved_once_then_passed_as_literal_ip():
    resolutions = []
    def resolver(host, port, type=None):
        resolutions.append((host, port))
        return [(None, None, None, None, ("93.184.216.34", 443))]
    calls = {}
    result = SafeFetcher(resolver=resolver, connection_factory=factory_for(calls=calls)).fetch(
        "https://registry.example/path?q=1", SOURCE
    )
    assert result.fetched
    assert resolutions == [("registry.example", 443)]
    assert calls["connection"][1] == "93.184.216.34"
    assert calls["request"][1] == "/path?q=1"


def test_fetcher_accepts_rss_and_atom_mime_types():
    for mime in ("application/rss+xml", "application/atom+xml"):
        response = FakeResponse(b"<rss><channel/></rss>", mime)
        result = SafeFetcher(resolver=public_resolver,
                             connection_factory=factory_for(response)).fetch(
            "https://registry.example/feed", SOURCE)
        assert result.fetched and result.content_type == mime
