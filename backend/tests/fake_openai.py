"""A stand-in for api.openai.com, for the tests only. The server itself never uses it.

It speaks just enough of the Responses API (POST /v1/responses) to check what the backend
sends and how it copes with every kind of failure. Its "answers" repeat back what it was sent,
so a test can see that the conversation so far really went along. Words in the question that
start with "!" make it misbehave on purpose: !401 !403 !404 !429 !quota !500 !400 !slow !empty
!refuse !cutoff !markdown.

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


@app.post("/v1/responses")
async def responses(request: Request):
    body = await request.json()
    seen.append(body)
    headers.clear()
    headers.update({k.lower(): v for k, v in request.headers.items()})
    if not request.headers.get("authorization", "").startswith("Bearer sk-test"):
        return _error(401, "invalid_api_key", "Incorrect API key provided.")
    items = body.get("input") or []
    question = items[-1]["content"] if items else ""
    model = body.get("model", "")
    if model == "no-such-model":
        return _error(404, "model_not_found", "The model does not exist.")
    if flaky["left"] > 0:
        flaky["left"] -= 1
        return _error(500, "server_error", "The server had an error.")
    if "!401" in question:
        return _error(401, "invalid_api_key", "Incorrect API key provided.")
    if "!403" in question:
        return _error(403, "forbidden", "Not allowed.")
    if "!404" in question:
        return _error(404, "model_not_found", "The model does not exist.")
    if "!429" in question:
        return _error(429, "rate_limit_exceeded", "Rate limit reached.")
    if "!quota" in question:
        return _error(429, "insufficient_quota", "You exceeded your current quota.")
    if "!500" in question:
        return _error(500, "server_error", "The server had an error.")
    if "!400" in question:
        return _error(400, "invalid_request", "Bad request.")
    if "!slow" in question:
        await asyncio.sleep(30)
    if "!empty" in question:
        return _response(model, None)
    if "!refuse" in question:
        return _response(model, None, refusal="I can't help with that.")
    if "!cutoff" in question:
        return _response(model, None, incomplete="max_output_tokens")
    if "!markdown" in question:
        return _response(model, "**Bold** and `code`\n\n# Heading\n- item \u2014 with \u201cquotes\u201d\u2026")
    earlier = [f"{i['role']}: {i['content']}" for i in items[:-1]]
    text = f"stand-in answer to [{question}] after {len(earlier)} earlier messages"
    if earlier:
        text += " (" + " / ".join(earlier) + ")"
    return _response(model, text)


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
