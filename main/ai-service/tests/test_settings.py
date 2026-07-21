import os

from app.core.settings import Settings, load_project_env


def test_settings_load_agent_defaults_from_project_env(tmp_path, monkeypatch) -> None:
    names = (
        "LLM_BASE_URL",
        "LLM_API_KEY",
        "LLM_MODEL",
        "LLM_TIMEOUT_SECONDS",
        "QA_RETRIEVAL_TOP_K",
    )
    env_file = tmp_path / ".env"
    env_file.write_text(
        "LLM_BASE_URL=https://llm.example/v1\n"
        "LLM_API_KEY=local-secret\n"
        "LLM_MODEL=local-model\n"
        "LLM_TIMEOUT_SECONDS=45\n"
        "QA_RETRIEVAL_TOP_K=6\n",
        encoding="utf-8",
    )
    for name in names:
        monkeypatch.delenv(name, raising=False)

    try:
        load_project_env(env_file)

        settings = Settings()
        assert settings.llm_base_url == "https://llm.example/v1"
        assert settings.llm_api_key == "local-secret"
        assert settings.llm_model == "local-model"
        assert settings.llm_timeout_seconds == 45.0
        assert settings.qa_retrieval_top_k == 6
    finally:
        for name in names:
            os.environ.pop(name, None)


def test_agent_settings_have_stable_defaults(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-token")
    monkeypatch.delenv("LLM_BASE_URL", raising=False)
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
