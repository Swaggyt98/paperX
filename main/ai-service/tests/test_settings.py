import pytest

from app.core.settings import Settings


def test_agent_settings_have_stable_defaults(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-token")
    monkeypatch.setenv("LLM_API_KEY", "secret")
    monkeypatch.setenv("LLM_MODEL", "test-model")

    settings = Settings()

    assert settings.llm_base_url == "https://api.openai.com/v1"
    assert settings.llm_timeout_seconds == 60.0
    assert settings.qa_retrieval_top_k == 8


def test_settings_requires_internal_token(monkeypatch) -> None:
    monkeypatch.delenv("PAPERX_INTERNAL_TOKEN", raising=False)
    monkeypatch.setenv("APP_ENV", "production")

    with pytest.raises(RuntimeError, match="PAPERX_INTERNAL_TOKEN"):
        Settings()


def test_settings_does_not_assume_local_environment(monkeypatch) -> None:
    monkeypatch.delenv("PAPERX_INTERNAL_TOKEN", raising=False)
    monkeypatch.delenv("APP_ENV", raising=False)

    with pytest.raises(RuntimeError, match="PAPERX_INTERNAL_TOKEN"):
        Settings()


def test_local_settings_use_development_internal_token(monkeypatch) -> None:
    monkeypatch.delenv("PAPERX_INTERNAL_TOKEN", raising=False)
    monkeypatch.setenv("APP_ENV", "local")

    assert Settings().internal_token == "paperx-local-development-token"
