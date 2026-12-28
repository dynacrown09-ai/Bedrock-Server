"""The one place that talks to OpenAI: sends a conversation to the Responses API, returns the answer."""
from __future__ import annotations

import asyncio
import hashlib
import logging

import openai

from .config import Settings
from .errors import ApiError
from .store import Message

log = logging.getLogger("pocketphone.ai")


def to_input(history: list[Message], question: str) -> list[dict]:
    """The conversation as input items for the Responses API, oldest first, ending with the new question.

    Messages are plain text today. A picture or a voice message would become another kind of
    content part here; nothing else in the server has to know.
    """
    items: list[dict] = [{"role": m.role, "content": m.text} for m in history if m.kind == "text"]
    items.append({"role": "user", "content": question})
    return items


def trim(history: list[Message], max_messages: int, max_chars: int) -> list[Message]:
    """The newest part of a conversation that fits the limits, starting with a question."""
    kept: list[Message] = []
    chars = 0
    for m in reversed(history):
        if len(kept) >= max_messages or chars + len(m.text) > max_chars:
            break
        kept.append(m)
        chars += len(m.text)
    kept.reverse()
    while kept and kept[0].role != "user":
        kept.pop(0)
    return kept


class Assistant:
    def __init__(self, settings: Settings):
        self.settings = settings
        self._client: openai.AsyncOpenAI | None = None
        if settings.ready:
            self._client = openai.AsyncOpenAI(
                api_key=settings.openai_api_key,
                base_url=settings.openai_base_url,
                timeout=settings.openai_timeout,
                max_retries=1,
            )

    async def close(self) -> None:
        if self._client is not None:
            await self._client.close()

    async def answer(self, instructions: str, history: list[Message], question: str, player_id: str) -> str:
        """Asks the model. Returns its answer, or raises ApiError saying what went wrong."""
        s = self.settings
        if self._client is None:
            raise ApiError(503, "not_configured", "The ChatGPT server has no OpenAI key yet. Its owner must set OPENAI_API_KEY.")
        request: dict = {
            "model": s.openai_model,
            "instructions": instructions,
            "input": to_input(trim(history, s.history_max_messages, s.history_max_chars), question),
            "max_output_tokens": s.max_output_tokens,
            # The conversation lives in our own database; OpenAI need not keep a copy.
            "store": False,
            # Lets OpenAI tell one player from another without learning who they are.
            "extra_body": {"safety_identifier": hashlib.sha256(player_id.encode()).hexdigest()[:32]},
        }
        if s.reasoning_effort:
            request["reasoning"] = {"effort": s.reasoning_effort}
        try:
            response = await asyncio.wait_for(self._client.responses.create(**request), timeout=s.openai_timeout)
        except (asyncio.TimeoutError, openai.APITimeoutError):
            raise ApiError(504, "openai_timeout", "ChatGPT took too long to answer. Try again.") from None
        except openai.AuthenticationError:
            log.error("OpenAI rejected the API key")
            raise ApiError(502, "openai_auth", "OpenAI rejected the server's API key. Its owner must check OPENAI_API_KEY.") from None
        except openai.PermissionDeniedError as e:
            log.error("OpenAI denied the request: %s", e)
            raise ApiError(502, "openai_denied", "OpenAI does not allow this key to use the model.") from None
        except openai.NotFoundError as e:
            log.error("OpenAI: not found: %s", e)
            raise ApiError(502, "openai_model", f"OpenAI does not know the model \"{s.openai_model}\". The owner must check OPENAI_MODEL.") from None
        except openai.RateLimitError as e:
            if getattr(e, "code", None) == "insufficient_quota":
                log.error("The OpenAI account has no credit left")
                raise ApiError(502, "openai_quota", "The server's OpenAI account has no credit left.") from None
            raise ApiError(503, "openai_busy", "OpenAI is busy right now. Try again in a moment.", retry_after=20) from None
        except openai.BadRequestError as e:
            log.warning("OpenAI refused the request: %s", e)
            raise ApiError(502, "openai_refused", "OpenAI could not take this message. Try wording it differently or start a new chat.") from None
        except openai.APIConnectionError as e:
            log.error("Cannot reach OpenAI: %s", e)
            raise ApiError(502, "openai_unreachable", "The server cannot reach OpenAI. Try again later.") from None
        except openai.APIStatusError as e:
            log.error("OpenAI answered %s: %s", e.status_code, e)
            raise ApiError(502, "openai_error", f"OpenAI had a problem (error {e.status_code}). Try again.") from None
        except openai.OpenAIError as e:
            log.error("OpenAI client error: %s", e)
            raise ApiError(502, "openai_error", "Something went wrong while asking OpenAI. Try again.") from None

        text = (response.output_text or "").strip()
        if not text:
            text = _refusal(response)
        if not text:
            reason = getattr(getattr(response, "incomplete_details", None), "reason", None)
            if reason == "max_output_tokens":
                raise ApiError(502, "openai_cut_off", "The answer did not fit. The owner can raise OPENAI_MAX_OUTPUT_TOKENS.")
            if reason == "content_filter":
                raise ApiError(502, "openai_filtered", "OpenAI's filter stopped this answer. Try asking differently.")
            raise ApiError(502, "openai_empty", "ChatGPT sent back an empty answer. Try again.")
        return text


def _refusal(response) -> str:
    """When the model declines to answer it says so in a "refusal" part instead of text."""
    for item in getattr(response, "output", None) or []:
        for part in getattr(item, "content", None) or []:
            if getattr(part, "type", "") == "refusal":
                return (getattr(part, "refusal", "") or "").strip()
    return ""
