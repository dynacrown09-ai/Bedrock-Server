"""Asks the running ChatGPT server one question, the way the phone does. For checking your setup.

    python ask.py How do I find diamonds?

Start the server first (python start.py), then run this in a second window.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent


def setting(name: str, default: str) -> str:
    value = os.environ.get(name, "").strip()
    env = HERE / ".env"
    if not value and env.is_file():
        for line in env.read_text(encoding="utf-8-sig").splitlines():
            line = line.strip()
            if line.startswith(name + "="):
                value = line.split("=", 1)[1].strip().strip("\"'")
    return value or default


def access_code() -> str:
    given = setting("PHONE_ACCESS_TOKEN", "").split(",")[0].strip()
    if given:
        return given
    data = Path(setting("DATA_DIR", "data"))
    file = (data if data.is_absolute() else HERE / data) / "access-code.txt"
    return file.read_text(encoding="utf-8").strip() if file.is_file() else ""


def call(method: str, url: str, code: str, body: dict | None = None) -> tuple[int, dict]:
    request = urllib.request.Request(url, method=method, data=None if body is None else json.dumps(body).encode("utf-8"))
    request.add_header("Authorization", "Bearer " + code)
    request.add_header("X-Player-Id", "ask-script")
    request.add_header("X-Player-Name", "Tester")
    request.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(request, timeout=300) as answer:
            return answer.status, json.loads(answer.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode("utf-8"))
        except ValueError:
            return e.code, {}


def main() -> int:
    question = " ".join(sys.argv[1:]).strip() or "Say hello in one short sentence."
    base = f"http://127.0.0.1:{setting('PORT', '8000')}"
    code = access_code()
    if not code:
        print("No access code yet. Start the server once (python start.py); it makes one.")
        return 1
    try:
        status, info = call("GET", base + "/v1/status", code)
    except (urllib.error.URLError, OSError):
        print(f"The server is not running at {base}. Start it in another window: python start.py")
        return 1
    if status != 200:
        print("The server refused:", info.get("error", {}).get("message", f"error {status}"))
        return 1
    print(f"Server: ok.  Answers come from: {info.get('provider', '?')}, model {info.get('model', '?')}")
    print(f"Access code for the phone: {code}")
    if not info.get("ready"):
        print("But:", info.get("problem") or "it is not ready.", "Put your key in .env and restart the server.")
        return 1
    print(f"\nYou: {question}\n")
    status, answer = call("POST", base + "/v1/messages", code, {"text": question})
    if status != 200:
        print("No answer:", answer.get("error", {}).get("message", f"error {status}"))
        return 1
    print("Answer:", answer["reply"]["text"])
    call("DELETE", f"{base}/v1/chats/{answer['chat']['id']}", code)       # leave no test chat behind
    print("\nIt works. In the ChatGPT app enter this computer's address and the access code above.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
