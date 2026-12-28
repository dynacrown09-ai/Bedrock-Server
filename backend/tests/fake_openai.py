"""A stand-in for api.openai.com, for the tests only. The server itself never uses it.

It speaks just enough of the Responses API (POST /v1/responses) and of chat completions
(POST /v1/chat/completions, the interface of the OpenAI-compatible services) to check what the backend
sends and how it copes with every kind of failure. Its "answers" repeat back what it was sent,
so a test can see that the conversation so far really went along. Words in the question that
start with "!" make it misbehave on purpose: !401 !403 !404 !429 !429wait !quota !500 !400 !slow
!empty !refuse !cutoff !markdown !think.

Run it by hand:  python -m uvicorn tests.fake_openai:app --port 8999
"""
from __future__ import annotations

import asyncio
import threading
import time

import uvicorn
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

app = FastAPI()
seen: list[dict] = []
"""Every request body received, oldest first; `headers` holds the last request's headers."""
headers: dict[str, str] = {}
flaky = {"left": 0}


def _error(status: int, code: str, message: str) -> JSONResponse:
    return JSONResponse({"error": {"message": message, "type": "invalid_request_error", "code": code}}, status_code=status)


def _response(model: str, text: str | None, *, refusal: str | None = None, incomplete: str | None = None) -> dict:
    content = []
    if text is not None:
        content.append({"type": "output_text", "text": text, "annotations": []})
    if refusal is not None:
        content.append({"type": "refusal", "refusal": refusal})
    output = [{"type": "message", "id": "msg_test", "status": "completed", "role": "assistant", "content": content}] if content else []
    return {
        "id": "resp_test",
        "object": "response",
        "created_at": int(time.time()),
        "status": "incomplete" if incomplete else "completed",
        "incomplete_details": {"reason": incomplete} if incomplete else None,
        "error": None,
        "model": model,
        "output": output,
        "parallel_tool_calls": True,
        "tool_choice": "auto",
        "tools": [],
        "usage": {"input_tokens": 1, "output_tokens": 1, "total_tokens": 2},
    }


def _decide(question: str, model: str, earlier_items: list[dict]):
    """What the stand-in does with a question: ("error", response) or ("answer", text, refusal, incomplete)."""
    if model == "no-such-model":
        return "error", _error(404, "model_not_found", "The model does not exist.")
    if flaky["left"] > 0:
        flaky["left"] -= 1
        return "error", _error(500, "server_error", "The server had an error.")
    if "!401" in question:
        return "error", _error(401, "invalid_api_key", "Incorrect API key provided.")
    if "!403" in question:
        return "error", _error(403, "forbidden", "Not allowed.")
    if "!404" in question:
        return "error", _error(404, "model_not_found", "The model does not exist.")
    if "!429wait" in question:
        response = _error(429, "rate_limit_exceeded", "Rate limit reached.")
        response.headers["retry-after"] = "42"
        return "error", response
    if "!429" in question:
        return "error", _error(429, "rate_limit_exceeded", "Rate limit reached.")
    if "!quota" in question:
        return "error", _error(429, "insufficient_quota", "You exceeded your current quota.")
    if "!500" in question:
        return "error", _error(500, "server_error", "The server had an error.")
    if "!400" in question:
        return "error", _error(400, "invalid_request", "Bad request.")
    if "!empty" in question:
        return "answer", None, None, None
    if "!refuse" in question:
        return "answer", None, "I can't help with that.", None
    if "!cutoff" in question:
        return "answer", None, None, "max_output_tokens"
    if "!markdown" in question:
        return "answer", "**Bold** and `code`\n\n# Heading\n- item \u2014 with \u201cquotes\u201d\u2026", None, None
    if "!think" in question:
        return "answer", "<think>\nThe player wants X.\nSo I say Y.\n</think>\n\nthe answer itself", None, None
    earlier = [f"{i['role']}: {i['content']}" for i in earlier_items]
    text = f"stand-in answer to [{question}] after {len(earlier)} earlier messages"
    if earlier:
        text += " (" + " / ".join(earlier) + ")"
    return "answer", text, None, None


async def _receive(request: Request) -> tuple[dict, JSONResponse | None]:
    body = await request.json()
    seen.append(body)
    headers.clear()
    headers.update({k.lower(): v for k, v in request.headers.items()})
    if not request.headers.get("authorization", "").startswith("Bearer sk-test"):
        return body, _error(401, "invalid_api_key", "Incorrect API key provided.")
    return body, None


@app.post("/v1/responses")
async def responses(request: Request):
    body, refused = await _receive(request)
    if refused is not None:
        return refused
    items = body.get("input") or []
    question = items[-1]["content"] if items else ""
    model = body.get("model", "")
    if "!slow" in question:
        await asyncio.sleep(30)
    kind, *rest = _decide(question, model, items[:-1])
    if kind == "error":
        return rest[0]
    text, refusal, incomplete = rest
    return _response(model, text, refusal=refusal, incomplete=incomplete)


@app.post("/v1/chat/completions")
async def chat_completions(request: Request):
    """The older interface, as Groq, Gemini, Ollama and the rest offer it."""
    body, refused = await _receive(request)
    if refused is not None:
        return refused
    messages = [m for m in body.get("messages") or [] if m.get("role") != "system"]
    question = messages[-1]["content"] if messages else ""
    model = body.get("model", "")
    if "!slow" in question:
        await asyncio.sleep(30)
    kind, *rest = _decide(question, model, messages[:-1])
    if kind == "error":
        return rest[0]
    text, refusal, incomplete = rest
    return {
        "id": "chatcmpl_test",
        "object": "chat.completion",
        "created": int(time.time()),
        "model": model,
        "choices": [{
            "index": 0,
            "message": {"role": "assistant", "content": text, "refusal": refusal},
            "finish_reason": "length" if incomplete else "stop",
        }],
        "usage": {"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2},
    }


class Running:
    """The stand-in, listening on a free port of this computer for as long as the object lives."""

    def __init__(self):
        self.server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=0, log_level="warning"))
        self.thread = threading.Thread(target=self.server.run, daemon=True)
        self.thread.start()
        deadline = time.time() + 10
        while not self.server.started:
            if time.time() > deadline:
                raise RuntimeError("the stand-in did not start")
            time.sleep(0.02)
        self.port = self.server.servers[0].sockets[0].getsockname()[1]
        self.url = f"http://127.0.0.1:{self.port}/v1"

    def stop(self) -> None:
        self.server.should_exit = True
        self.thread.join(timeout=5)
