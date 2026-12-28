"""Starts the ChatGPT server for Pocket Phone, on Windows, macOS and Linux alike.

    python start.py

The first time, it sets up what the server needs in the folder ".venv" (this takes a minute and
needs the internet). After that it only starts the server. Stop it with Ctrl+C.
"""
from __future__ import annotations

import hashlib
import os
import shutil
import subprocess
import sys
from functools import partial
from pathlib import Path

print = partial(print, flush=True)      # so our lines and the server's come out in order
HERE = Path(__file__).resolve().parent
VENV = HERE / ".venv"
PYTHON = VENV / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
REQUIREMENTS = HERE / "requirements.txt"
INSTALLED = VENV / "installed.txt"


def stop(message: str) -> None:
    print("\n" + message + "\n")
    sys.exit(1)


def setting(name: str, default: str) -> str:
    """A setting from the environment, else from .env, else the default."""
    value = os.environ.get(name, "").strip()
    env = HERE / ".env"
    if not value and env.is_file():
        for line in env.read_text(encoding="utf-8-sig").splitlines():
            line = line.strip()
            if line.startswith(name + "="):
                value = line.split("=", 1)[1].strip().strip("\"'")
    return value or default


def check_env_file() -> None:
    env = HERE / ".env"
    if env.is_file():
        return
    # Windows editors like to save ".env" as ".env.txt", and then nothing is read.
    for wrong in (HERE / ".env.txt", HERE / "env", HERE / "env.txt"):
        if wrong.is_file():
            stop(f"Found \"{wrong.name}\", but the file must be named \".env\" exactly. Rename it and start again.")
    shutil.copyfile(HERE / ".env.example", env)
    stop("I made the settings file for you:\n\n    " + str(env) + "\n\n"
         "Open it in a text editor, put your key after OPENAI_API_KEY= (for a free service, see the\n"
         "\"without paying\" part in that file), save it, and run this again.")


def set_up() -> None:
    """Makes the folder .venv with everything from requirements.txt, when it is missing or out of date."""
    wanted = hashlib.sha256(REQUIREMENTS.read_bytes()).hexdigest()
    if PYTHON.is_file() and INSTALLED.is_file() and INSTALLED.read_text(encoding="utf-8").strip() == wanted:
        return
    print("Setting up (only needed the first time, about a minute)...")
    if not PYTHON.is_file():
        import venv
        try:
            venv.EnvBuilder(with_pip=True).create(VENV)
        except Exception as e:  # for example: Debian without the python3-venv package
            stop(f"Could not set up Python's private folder: {e}\nOn Debian or Ubuntu: sudo apt install python3-venv")
    done = subprocess.run([str(PYTHON), "-m", "pip", "install", "--disable-pip-version-check", "-q", "-r", str(REQUIREMENTS)])
    if done.returncode != 0:
        stop("Installing failed. Check your internet connection and run this again.")
    INSTALLED.write_text(wanted + "\n", encoding="utf-8")
    print("Set up.")


def prepare() -> list[str]:
    """Makes sure everything is there and returns the command that runs the server (in this folder)."""
    if sys.version_info < (3, 10):
        stop(f"This needs Python 3.10 or newer; you have {sys.version.split()[0]}. Get a newer one from https://www.python.org/downloads/")
    check_env_file()
    set_up()
    if not setting("OPENAI_API_KEY", ""):
        print("\nNote: OPENAI_API_KEY is empty in .env. The server will start, but it cannot answer.\n")
    return [str(PYTHON), "-m", "uvicorn", "app.server:app", "--host", setting("HOST", "127.0.0.1"), "--port", setting("PORT", "8000")]


def main() -> None:
    command = prepare()
    host, port = setting("HOST", "127.0.0.1"), setting("PORT", "8000")
    print(f"Starting the ChatGPT server on http://{'localhost' if host in ('127.0.0.1', '0.0.0.0') else host}:{port}  (Ctrl+C stops it)")
    try:
        code = subprocess.call(command, cwd=HERE)
    except KeyboardInterrupt:
        code = 0
    sys.exit(code)


if __name__ == "__main__":
    main()
