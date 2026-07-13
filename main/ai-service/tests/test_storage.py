from app.core.storage import normalize_minio_endpoint


def test_normalize_minio_endpoint_removes_http_scheme() -> None:
    assert normalize_minio_endpoint("http://localhost:9000") == "localhost:9000"


def test_normalize_minio_endpoint_keeps_plain_host_port() -> None:
    assert normalize_minio_endpoint("localhost:9000") == "localhost:9000"
