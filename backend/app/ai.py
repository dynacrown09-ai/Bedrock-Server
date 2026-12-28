"""The one place that talks to the model: sends a conversation, returns the answer.

Two ways of asking, chosen by OPENAI_API_STYLE: OpenAI's Responses API, or chat completions for
the services that offer an OpenAI-compatible address (Groq, Gemini, Ollama, OpenRouter, ...).
"""
from __future__ import annotations

import asyncio
import hashlib
import logging
import re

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
                # Retrying is done in _call: the client's own retries would sit out a "come back in
                # a minute" from a free plan in silence, and the player would only see a timeout.
                max_retries=0,
            )

    async def close(self) -> None:
        if self._client is not None:
            await self._client.close()

    async def answer(self, instructions: str, history: list[Message], question: str, player_id: str) -> str:
        """Asks the model. Returns its answer, or raises ApiError saying what went wrong."""
        s = self.settings
        if self._client is None:
            raise ApiError(503, "not_configured", s.key_advice)
        items = to_input(trim(history, s.history_max_messages, s.history_max_chars), question)
        if s.api_style == "chat":
            return await self._chat(instructions, items)
        return await self._responses(instructions, items, player_id)

    async def _responses(self, instructions: str, items: list[dict], player_id: str) -> str:
        """OpenAI's Responses API."""
        s = self.settings
        request: dict = {
            "model": s.openai_model,
            "instructions": instructions,
            "input": items,
            "max_output_tokens": s.max_output_tokens,
            # The conversation lives in our own database; OpenAI need not keep a copy.
            "store": False,
            # Lets OpenAI tell one player from another without learning who they are.
            "extra_body": {"safety_identifier": hashlib.sha256(player_id.encode()).hexdigest()[:32]},
        }
        if s.reasoning_effort:
            request["reasoning"] = {"effort": s.reasoning_effort}
        response = await self._call(lambda: self._client.responses.create(**request))
        text = (response.output_text or "").strip()
        if not text:
            text = _refusal(response)
        if not text:
            reason = getattr(getattr(response, "incomplete_details", None), "reason", None)
            raise self._no_text("length" if reason == "max_output_tokens" else reason)
        return text

    async def _chat(self, instructions: str, items: list[dict]) -> str:
        """Chat completions: the older interface, and the one every OpenAI-compatible service has."""
        s = self.settings
        request: dict = {
            "model": s.openai_model,
            "messages": [{"role": "system", "content": instructions}, *items],
            # OpenAI's newer models only take the new name; many other services only the old one.
            ("max_completion_tokens" if s.is_openai else "max_tokens"): s.max_output_tokens,
        }
        if s.reasoning_effort:
            request["reasoning_effort"] = s.reasoning_effort
        response = await self._call(lambda: self._client.chat.completions.create(**request))
        choices = getattr(response, "choices", None) or []
        if not choices:
            raise self._no_text(None)
        message = choices[0].message
        text = _without_thinking(getattr(message, "content", None) or "")
        if not text:
            text = (getattr(message, "refusal", None) or "").strip()
        if not text:
            raise self._no_text(getattr(choices[0], "finish_reason", None))
        return text

    def _no_text(self, reason: str | None) -> ApiError:
        who = self.settings.provider
        if reason == "length":
            return ApiError(502, "openai_cut_off", "The answer did not fit. The owner can raise OPENAI_MAX_OUTPUT_TOKENS.")
        if reason == "content_filter":
            return ApiError(502, "openai_filtered", f"{_cap(who)}'s filter stopped this answer. Try asking differently.")
        return ApiError(502, "openai_empty", "The answer came back empty. Try again.")

    async def _call(self, send):
        """Waits for the model's answer; turns everything that can go wrong into an ApiError.

        `send` starts the request. A hiccup on the other side (an error 500, a dropped connection)
        is tried once more; a refusal is not, and neither is "you are asking too fast".
        """
        s = self.settings
        who = s.provider

        async def attempts():
            try:
                return await send()
            except openai.APITimeoutError:
                raise
            except (openai.InternalServerError, openai.APIConnectionError) as e:
                log.warning("%s: %s; trying once more", who, e)
                await asyncio.sleep(0.4)
                return await send()

        try:
            return await asyncio.wait_for(attempts(), timeout=s.openai_timeout)
        except (asyncio.TimeoutError, openai.APITimeoutError):
            raise ApiError(504, "openai_timeout", "The answer took too long. Try again.") from None
        except openai.AuthenticationError:
            log.error("%s rejected the API key", who)
            raise ApiError(502, "openai_auth", f"{_cap(who)} rejected the server's API key. Its owner must check OPENAI_API_KEY.") from None
        except openai.PermissionDeniedError as e:
            log.error("%s denied the request: %s", who, e)
            raise ApiError(502, "openai_denied", f"{_cap(who)} does not allow this key to use the model.") from None
        except openai.NotFoundError as e:
            log.error("%s: not found: %s", who, e)
            raise ApiError(502, "openai_model", f"{_cap(who)} does not know the model \"{s.openai_model[:40]}\". The owner must check OPENAI_MODEL.") from None
        except openai.RateLimitError as e:
            if getattr(e, "code", None) == "insufficient_quota":
                log.error("The %s account has no credit left", who)
                raise ApiError(502, "openai_quota", f"The server's {who} account has no credit left.") from None
            # Free plans allow only so many questions a minute and a day; say when to come back.
            wait = _retry_after(e)
            log.warning("%s: rate limit reached (retry after %s s)", who, wait)
            if wait is None:
                raise ApiError(503, "openai_busy", f"{_cap(who)} is busy right now. Try again in a moment.", retry_after=20) from None
            raise ApiError(503, "openai_busy", f"{_cap(who)} is at its limit. Try again in {_span(wait)}.", retry_after=wait) from None
        except openai.BadRequestError as e:
            log.warning("%s refused the request: %s", who, e)
            raise ApiError(502, "openai_refused", f"{_cap(who)} could not take this message. Try other words or a new chat.") from None
        except openai.APIConnectionError as e:
            log.error("Cannot reach %s: %s", who, e)
            raise ApiError(502, "openai_unreachable", f"The server cannot reach {who}. Try again later.") from None
        except openai.APIStatusError as e:
            log.error("%s answered %s: %s", who, e.status_code, e)
            raise ApiError(502, "openai_error", f"{_cap(who)} had a problem (error {e.status_code}). Try again.") from None
        except openai.OpenAIError as e:
            log.error("Client error while asking %s: %s", who, e)
            raise ApiError(502, "openai_error", f"Something went wrong while asking {who}. Try again.") from None


def _cap(name: str) -> str:
    """A provider's name at the start of a sentence."""
    return name[:1].upper() + name[1:]


def _retry_after(error: openai.APIStatusError) -> int | None:
    """Seconds the service asks us to wait, when it says so."""
    try:
        value = float(error.response.headers.get("retry-after", ""))
    except (AttributeError, TypeError, ValueError):
        return None
    return max(1, min(86_400, int(value + 0.999))) if value == value else None


def _span(seconds: int) -> str:
    if seconds < 90:
        return f"{seconds} s"
    if seconds < 5400:
        return f"{round(seconds / 60)} min"
    return f"{round(seconds / 3600)} h"


_THINKING = re.compile(r"^\s*<think(?:ing)?>.*?</think(?:ing)?>\s*", re.DOTALL | re.IGNORECASE)


def _without_thinking(text: str) -> str:
    """Some open models write their reasoning in front of the answer, in <think> tags. Players get the answer."""
    return _THINKING.sub("", text).strip()


def _refusal(response) -> str:
    """When the model declines to answer it says so in a "refusal" part instead of text."""
    for item in getattr(response, "output", None) or []:
        for part in getattr(item, "content", None) or []:
            if getattr(part, "type", "") == "refusal":
                return (getattr(part, "refusal", "") or "").strip()
    return ""
