"""Settings, read from environment variables (and from a .env file next to this package)."""
from __future__ import annotations

import os
import secrets
from dataclasses import dataclass, field
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parent.parent


def load_env_file(path: Path) -> None:
    """Reads KEY=VALUE lines into the environment.

    Variables that are already set (and not empty) win over the file. Inside the file a later line
    wins over an earlier one, so a block added further down replaces the defaults above it.
    """
    if not path.is_file():
        return
    found: dict[str, str] = {}
    # utf-8-sig: Notepad on Windows may put an invisible mark at the start of the file.
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        key, value = key.strip(), value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        found[key] = value
    for key, value in found.items():
        if not os.environ.get(key):
            os.environ[key] = value


def _int(name: str, default: int, lowest: int, highest: int) -> int:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError:
        raise SystemExit(f"{name} must be a whole number, not {raw!r}") from None
    return max(lowest, min(highest, value))


@dataclass(frozen=True)
class Settings:
    openai_api_key: str
    openai_model: str
    openai_base_url: str | None
    openai_timeout: int
    max_output_tokens: int
    reasoning_effort: str | None
    access_tokens: tuple[str, ...]
    """True when the access code was made up by the server (and is stored in data_dir)."""
    token_generated: bool
    data_dir: Path
    per_minute: int
    per_day: int
    global_per_minute: int
    max_message_chars: int
    history_max_messages: int
    history_max_chars: int
    max_chats: int
    personas_file: Path | None
    max_messages_per_chat: int = field(default=400)
    api_style: str = field(default="responses")
    """How the model is asked: "responses" (OpenAI's Responses API) or "chat" (chat completions,
    which every OpenAI-compatible service speaks: Groq, Gemini, Ollama, OpenRouter and others)."""
    provider: str = field(default="OpenAI")
    """Who answers, for messages to the player: "OpenAI", "Groq", "Ollama", ..."""

    @property
    def ready(self) -> bool:
        return bool(self.openai_api_key)

    @property
    def is_openai(self) -> bool:
        return self.provider == "OpenAI"

    @property
    def key_problem(self) -> str:
        """Why the server cannot answer when it has no key, in words for the phone."""
        return f"The server has no {'OpenAI' if self.is_openai else 'API'} key yet."

    @property
    def key_advice(self) -> str:
        """The same for the player who just asked something, with what the owner has to do."""
        return f"The ChatGPT server has no {'OpenAI' if self.is_openai else 'API'} key yet. Its owner must set OPENAI_API_KEY."


_KNOWN_PROVIDERS = (
    ("api.openai.com", "OpenAI"),
    ("api.groq.com", "Groq"),
    ("generativelanguage.googleapis.com", "Gemini"),
    ("openrouter.ai", "OpenRouter"),
    ("api.cerebras.ai", "Cerebras"),
    ("api.mistral.ai", "Mistral"),
    (":11434", "Ollama"),
)


def provider_of(base_url: str | None) -> str:
    """A name for whoever answers at this address, for messages to the player."""
    if not base_url:
        return "OpenAI"
    lower = base_url.lower()
    for part, name in _KNOWN_PROVIDERS:
        if part in lower:
            return name
    return "the AI service"


def _api_style(base_url: str | None) -> str:
    raw = os.environ.get("OPENAI_API_STYLE", "").strip().lower()
    if raw in ("responses", "chat"):
        return raw
    if raw:
        raise SystemExit(f"OPENAI_API_STYLE must be \"responses\" or \"chat\", not {raw!r}")
    # OpenAI itself: the Responses API. Anyone else: chat completions, which they all speak.
    return "responses" if provider_of(base_url) == "OpenAI" else "chat"


def _access_tokens(data_dir: Path) -> tuple[tuple[str, ...], bool]:
    given = tuple(t.strip() for t in os.environ.get("PHONE_ACCESS_TOKEN", "").split(",") if t.strip())
    if given:
        for t in given:
            if len(t) < 8:
                raise SystemExit("PHONE_ACCESS_TOKEN: an access code must be at least 8 characters long")
        return given, False
    # Nothing configured: never run open to everybody. Make a code up once and keep it.
    file = data_dir / "access-code.txt"
    if file.is_file():
        saved = file.read_text(encoding="utf-8").strip()
        if len(saved) >= 8:
            return (saved,), True
    code = secrets.token_urlsafe(18)
    data_dir.mkdir(parents=True, exist_ok=True)
    file.write_text(code + "\n", encoding="utf-8")
    try:
        file.chmod(0o600)
    except OSError:
        pass
    return (code,), True


def load() -> Settings:
    load_env_file(BACKEND_DIR / ".env")
    data_dir = Path(os.environ.get("DATA_DIR", "").strip() or "data")
    if not data_dir.is_absolute():
        data_dir = BACKEND_DIR / data_dir
    tokens, generated = _access_tokens(data_dir)
    personas = os.environ.get("PERSONAS_FILE", "").strip()
    effort = os.environ.get("OPENAI_REASONING_EFFORT", "").strip().lower() or None
    base_url = os.environ.get("OPENAI_BASE_URL", "").strip() or None
    return Settings(
        api_style=_api_style(base_url),
        provider=os.environ.get("AI_PROVIDER_NAME", "").strip()[:24] or provider_of(base_url),
        openai_api_key=os.environ.get("OPENAI_API_KEY", "").strip(),
        openai_model=os.environ.get("OPENAI_MODEL", "").strip() or "gpt-5.4-mini",
        openai_base_url=base_url,
        openai_timeout=_int("OPENAI_TIMEOUT_SECONDS", 60, 5, 600),
        max_output_tokens=_int("OPENAI_MAX_OUTPUT_TOKENS", 2000, 64, 100_000),
        reasoning_effort=effort,
        access_tokens=tokens,
        token_generated=generated,
        data_dir=data_dir,
        per_minute=_int("RATE_LIMIT_PER_MINUTE", 6, 1, 10_000),
        per_day=_int("RATE_LIMIT_PER_DAY", 200, 1, 1_000_000),
        global_per_minute=_int("RATE_LIMIT_GLOBAL_PER_MINUTE", 60, 1, 1_000_000),
        max_message_chars=_int("MAX_MESSAGE_CHARS", 1000, 1, 20_000),
        history_max_messages=_int("HISTORY_MAX_MESSAGES", 40, 0, 1000),
        history_max_chars=_int("HISTORY_MAX_CHARS", 16_000, 0, 1_000_000),
        max_chats=_int("MAX_CHATS_PER_PLAYER", 30, 1, 1000),
        personas_file=Path(personas) if personas else None,
    )
