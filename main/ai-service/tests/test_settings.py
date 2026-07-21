from app.core.settings import Settings


def test_agent_settings_have_stable_defaults(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-token")
    monkeypatch.setenv("LLM_API_KEY", "secret")
    monkeypatch.setenv("LLM_MODEL", "test-model")

    settings = Settings()

    assert settings.llm_base_url == "https://api.openai.com/v1"
    assert settings.llm_timeout_seconds == 60.0
    assert settings.qa_retrieval_top_k == 8


def test_settings_default_to_development_internal_token(monkeypatch) -> None:
    monkeypatch.delenv("PAPERX_INTERNAL_TOKEN", raising=False)

    assert Settings().internal_token == "paperx-local-development-token"


def test_environment_internal_token_overrides_development_default(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "real-token")

    assert Settings().internal_token == "real-token"
