"""The web server the phone talks to.

    GET    /health                     is the server up (no access code needed)
    GET    /v1/status                  is it ready to answer, which model, the limits
    GET    /v1/chats                   the player's chats, newest first
    GET    /v1/chats/{id}              one chat with its messages
    DELETE /v1/chats/{id}              delete a chat
    DELETE /v1/chats/{id}/messages     clear a chat
    POST   /v1/messages                send a message, get ChatGPT's answer

Every /v1 request carries "Authorization: Bearer <access code>" and "X-Player-Id".
"""
from __future__ import annotations

import hmac
import logging
import re
from contextlib import asynccontextmanager
from dataclasses import dataclass

from fastapi import Depends, FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field
from starlette.exceptions import HTTPException as StarletteHTTPException

from . import config, personas
from .ai import Assistant
from .errors import ApiError
from .limits import Limits, span
from .store import Store, now_ms

log = logging.getLogger("pocketphone")

_PLAYER_ID = re.compile(r"[A-Za-z0-9_-]{1,64}")
_CHAT_ID = re.compile(r"[A-Za-z0-9_-]{1,32}")


@dataclass(frozen=True)
class Player:
    id: str
    name: str


class Send(BaseModel):
    text: str = Field(max_length=20_000)
    """The chat to continue; leave out to start a new one."""
    chat_id: str | None = Field(default=None, max_length=32)
    """Personality for a new chat. Ignored when continuing a chat."""
    persona: str | None = Field(default=None, max_length=24)
    """Game details from the phone (dimension, time, weather, health, monsters, inventory)."""
    context: dict | None = None


def title_of(text: str) -> str:
    line = " ".join(text.split())
    return line if len(line) <= 40 else line[:38].rstrip() + ".."


def create_app(settings: config.Settings | None = None) -> FastAPI:
    settings = settings or config.load()
    store = Store(settings.data_dir / "chats.db")
    limits = Limits(settings.per_minute, settings.per_day, settings.global_per_minute)
    # The daily count is kept in the database too, so that restarting the server does not reset it.
    started = now_ms()
    for owner, at in store.answered_since(started - 86_400_000):
        limits.message_answered(owner, ago=max(0, started - at) / 1000)
    assistant = Assistant(settings)
    people = personas.load(settings.personas_file, None if settings.is_openai else (settings.openai_model, settings.provider))
    answering: set[str] = set()

    @asynccontextmanager
    async def lifespan(_: FastAPI):
        if settings.token_generated:
            log.warning("Access code for the phones: %s  (saved in %s)", settings.access_tokens[0], settings.data_dir / "access-code.txt")
        if not settings.ready:
            log.warning("OPENAI_API_KEY is not set: the server runs, but cannot answer yet.")
        else:
            log.info("Answering with the model %s from %s (%s)", settings.openai_model, settings.provider,
                     "Responses API" if settings.api_style == "responses" else "chat completions")
        yield
        await assistant.close()
        store.close()

    app = FastAPI(title="Pocket Phone ChatGPT server", version="1.0", lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
    app.state.settings = settings
    app.state.store = store
    app.state.limits = limits

    # ------------------------------------------------------------------ errors, all in one shape

    def failure(status: int, code: str, message: str, retry_after: int | None = None) -> JSONResponse:
        body: dict = {"error": {"code": code, "message": message}}
        headers = {}
        if retry_after:
            body["error"]["retry_after"] = retry_after
            headers["Retry-After"] = str(retry_after)
        return JSONResponse(body, status_code=status, headers=headers)

    @app.exception_handler(ApiError)
    async def _api_error(_: Request, e: ApiError):
        return failure(e.status, e.code, e.message, e.retry_after)

    @app.exception_handler(RequestValidationError)
    async def _invalid(_: Request, e: RequestValidationError):
        return failure(400, "bad_request", "The phone sent something the server did not understand.")

    @app.exception_handler(StarletteHTTPException)
    async def _http(_: Request, e: StarletteHTTPException):
        if e.status_code == 404:
            return failure(404, "not_found", "There is nothing at this address. Is the server address right?")
        return failure(e.status_code, "error", str(e.detail))

    @app.exception_handler(Exception)
    async def _crash(_: Request, e: Exception):
        log.exception("Unexpected error")
        return failure(500, "server_error", "The ChatGPT server ran into a problem. Try again.")

    # ------------------------------------------------------------------ who is asking

    def player(request: Request) -> Player:
        address = request.client.host if request.client else "?"
        wait = limits.bad_codes.wait(address)
        if wait:
            raise ApiError(429, "rate_limited", f"Too many wrong access codes. Wait {wait} s.", retry_after=wait)
        scheme, _, given = request.headers.get("authorization", "").partition(" ")
        given = given.strip()
        ok = False
        if scheme.lower() == "bearer" and given:
            for token in settings.access_tokens:
                ok |= hmac.compare_digest(given.encode(), token.encode())
        if not ok:
            limits.bad_codes.add(address)
            raise ApiError(401, "unauthorized", "Wrong access code. Check it in the app's server settings.")
        player_id = request.headers.get("x-player-id", "")
        if not _PLAYER_ID.fullmatch(player_id):
            raise ApiError(400, "bad_request", "The phone did not say which player it belongs to.")
        if limits.light.wait(player_id):
            raise ApiError(429, "rate_limited", "Too many requests. Wait a moment.", retry_after=5)
        limits.light.add(player_id)
        return Player(player_id, request.headers.get("x-player-name", "")[:32])

    def chat_of(who: Player, chat_id: str):
        chat = store.chat(who.id, chat_id) if _CHAT_ID.fullmatch(chat_id) else None
        if chat is None:
            raise ApiError(404, "no_such_chat", "This chat no longer exists.")
        return chat

    # ------------------------------------------------------------------ routes

    @app.get("/health")
    async def health():
        return {"ok": True}

    @app.get("/v1/status")
    async def status(who: Player = Depends(player)):
        return {
            "ok": True,
            "ready": settings.ready,
            "problem": None if settings.ready else settings.key_problem,
            "model": settings.openai_model,
            "provider": settings.provider,
            "timeout": settings.openai_timeout,
            "limits": {"per_minute": settings.per_minute, "per_day": settings.per_day, "max_chars": settings.max_message_chars},
            "personas": [{"id": p.id, "name": p.name} for p in people.values()],
        }

    @app.get("/v1/chats")
    async def chats(who: Player = Depends(player)):
        return {"chats": [c.public() for c in store.chats(who.id)]}

    @app.get("/v1/chats/{chat_id}")
    async def chat(chat_id: str, who: Player = Depends(player)):
        c = chat_of(who, chat_id)
        return {"chat": c.public(), "messages": [m.public() for m in store.messages(c.id)]}

    @app.delete("/v1/chats/{chat_id}")
    async def delete(chat_id: str, who: Player = Depends(player)):
        chat_of(who, chat_id)
        store.delete(who.id, chat_id)
        return {"ok": True}

    @app.delete("/v1/chats/{chat_id}/messages")
    async def clear(chat_id: str, who: Player = Depends(player)):
        chat_of(who, chat_id)
        store.clear(who.id, chat_id)
        return {"ok": True}

    @app.post("/v1/messages")
    async def send(body: Send, who: Player = Depends(player)):
        text = body.text.strip()
        if not text:
            raise ApiError(400, "empty", "Write a message first.")
        if len(text) > settings.max_message_chars:
            raise ApiError(413, "too_long", f"That message is too long: at most {settings.max_message_chars} characters.")
        existing = chat_of(who, body.chat_id) if body.chat_id else None
        history = store.messages(existing.id) if existing else []
        if len(history) + 2 > settings.max_messages_per_chat:
            raise ApiError(409, "chat_full", "This chat is full. Start a new chat.")
        persona_id = existing.persona if existing else (body.persona or personas.DEFAULT)
        persona = people.get(persona_id) or people[personas.DEFAULT]

        if not settings.ready:
            raise ApiError(503, "not_configured", settings.key_advice)
        if who.id in answering:
            raise ApiError(409, "busy", "ChatGPT is still answering your last message.")
        wait, which = limits.message_wait(who.id)
        if wait:
            if which == "day":
                message = f"That was today's {settings.per_day} question{'' if settings.per_day == 1 else 's'}. Try again in {span(wait)}."
            elif which == "everyone":
                message = f"ChatGPT is very busy on this server. Try again in {wait} s."
            else:
                message = f"Slow down a little: try again in {wait} s."
            raise ApiError(429, "rate_limited", message, retry_after=wait)

        answering.add(who.id)
        try:
            # Counted before asking, so that a failing request cannot be repeated without end.
            limits.message_sent(who.id)
            answer = await assistant.answer(personas.instructions(persona, who.name, body.context), history, text, who.id)
            # The day's share is only used up by questions that got an answer.
            limits.message_answered(who.id)
            store.note_answered(who.id)
            # Only now is anything stored: a question that got no answer leaves no trace.
            c = existing or store.create(who.id, title_of(text), persona.id, settings.max_chats)
            title = title_of(text) if existing and not history else None
            question, reply = store.add_exchange(c.id, text, answer, title)
        finally:
            answering.discard(who.id)
        return {"chat": store.chat(who.id, c.id).public(), "message": question.public(), "reply": reply.public()}

    return app
