"""Starts the Pocket Phone preview on your own computer, on Windows, macOS and Linux alike.

    python preview/start.py            (python3 on macOS and Linux)

It compiles the phone when something changed and opens it in your browser. Stop it with Ctrl+C.

The ChatGPT app is "coming soon" in the phone's store for now, so its server is not started; see
CHATGPT_READY below for the day it is released.

Needs Python 3.10 or newer and a Java 25 JDK (https://adoptium.net).
"""
from __future__ import annotations

import importlib.util
import os
import shlex
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import webbrowser
from functools import partial
from pathlib import Path

print = partial(print, flush=True)      # so our lines and the servers' come out in order
ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"
OUT = ROOT / "preview" / "out"
CLASSES = OUT / "classes"
SOURCES = ("src/main/java/com/dynacrown/pocketphone/core", "src/client/java/com/dynacrown/pocketphone/phone", "preview/src")
PAGE = "com/dynacrown/pocketphone/preview/page.html"
JAVA_VERSION = 25


def stop(message: str) -> None:
    print("\n" + message + "\n")
    sys.exit(1)


# ---------------------------------------------------------------------- Java

def tool(name: str) -> list[str]:
    """The command for "java" or "javac": from JAVA / JAVAC, else JAVA_HOME, else the PATH."""
    given = os.environ.get(name.upper(), "").strip()
    if given:
        return shlex.split(given, posix=os.name != "nt")
    home = os.environ.get("JAVA_HOME", "").strip().strip('"')
    if home:
        inside = Path(home) / "bin" / (name + (".exe" if os.name == "nt" else ""))
        if inside.is_file():
            return [str(inside)]
    found = shutil.which(name)
    return [found] if found else []


def need_java() -> tuple[list[str], list[str]]:
    get = f"Install the Java {JAVA_VERSION} JDK from https://adoptium.net (on Windows keep \"Add to PATH\" ticked),\nthen close this window, open a new one and start again."
    java, javac = tool("java"), tool("javac")
    if not java or not javac:
        stop(("Java is not installed." if not java else "Only the small Java (JRE) is installed; compiling needs the JDK.") + "\n" + get)
    if not os.environ.get("JAVAC"):
        said = subprocess.run(javac + ["-version"], capture_output=True, text=True)
        words = (said.stdout + said.stderr).split()
        number = words[1].split(".")[0] if len(words) > 1 else ""
        if not number.isdigit() or int(number) < JAVA_VERSION:
            stop(f"Your Java is version {words[1] if len(words) > 1 else 'unknown'}; this needs {JAVA_VERSION} or newer.\n" + get)
    return java, javac


def compile_phone(javac: list[str]) -> None:
    files = sorted(p for d in SOURCES for p in (ROOT / d).rglob("*.java"))
    page = ROOT / "preview" / "src" / PAGE
    stamp = CLASSES / ".built"
    newest = max(p.stat().st_mtime for p in files + [page])
    if stamp.is_file() and stamp.stat().st_mtime >= newest:
        return
    print("Compiling the phone...")
    shutil.rmtree(CLASSES, ignore_errors=True)
    CLASSES.mkdir(parents=True)
    # The list goes through a file: the Windows command line is too short for it.
    listing = OUT / "sources.txt"
    listing.write_text("".join('"' + p.as_posix() + '"\n' for p in files), encoding="utf-8")
    done = subprocess.run(javac + ["--release", str(JAVA_VERSION), "-nowarn", "-encoding", "UTF-8", "-d", str(CLASSES), "@" + str(listing)], cwd=ROOT)
    if done.returncode != 0:
        shutil.rmtree(CLASSES, ignore_errors=True)
        stop("Compiling failed; the messages above say where.")
    (CLASSES / PAGE).write_bytes(page.read_bytes())
    stamp.write_text("built\n", encoding="utf-8")


# ---------------------------------------------------------------------- the ChatGPT server

def setting(name: str, default: str) -> str:
    """A setting of the ChatGPT server: from the environment, else backend/.env, else the default."""
    value = os.environ.get(name, "").strip()
    env = BACKEND / ".env"
    if not value and env.is_file():
        for line in env.read_text(encoding="utf-8-sig").splitlines():
            line = line.strip()
            if line.startswith(name + "="):
                value = line.split("=", 1)[1].strip().strip("\"'")
    return value or default


def answers(url: str) -> bool:
    try:
        with urllib.request.urlopen(url, timeout=2) as reply:
            return reply.status == 200
    except (urllib.error.URLError, OSError, ValueError):
        return False


def access_code() -> str:
    given = setting("PHONE_ACCESS_TOKEN", "").split(",")[0].strip()
    if given:
        return given
    data = Path(setting("DATA_DIR", "data"))
    file = (data if data.is_absolute() else BACKEND / data) / "access-code.txt"
    return file.read_text(encoding="utf-8").strip() if file.is_file() else ""


# The store lists ChatGPT as "coming soon" for now (Catalog.SOON in the phone's code), so there is
# nothing on the phone that could use the server. Set this to True on the day the app is released.
CHATGPT_READY = False


def chat_server() -> tuple[subprocess.Popen | None, str, str]:
    """(the server we started or None, its address, the access code). Address "" = the phone runs without it."""
    if os.environ.get("POCKETPHONE_AI_URL"):           # the user points the phone somewhere else
        return None, os.environ["POCKETPHONE_AI_URL"], os.environ.get("POCKETPHONE_AI_CODE", "")
    address = f"http://127.0.0.1:{setting('PORT', '8000')}"
    if answers(address + "/health"):
        print(f"The ChatGPT server is already running at {address}.")
        return None, address, access_code()
    if not (BACKEND / ".env").is_file():
        print("\nNo backend/.env yet, so the ChatGPT app will have no server. To set one up, run\n"
              "\"python start.py\" in the folder backend once; it makes that file and says what to put in it.\n")
        return None, "", ""
    # backend/start.py knows how to set the server up; we run the server itself, so that we can stop it.
    spec = importlib.util.spec_from_file_location("backend_start", BACKEND / "start.py")
    backend_start = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(backend_start)
    command = backend_start.prepare()
    print("Starting the ChatGPT server...")
    server = subprocess.Popen(command, cwd=BACKEND)
    waited = 0.0
    while not answers(address + "/health"):
        if server.poll() is not None:
            stop("The ChatGPT server did not start; the messages above say why.")
        if waited > 600:
            server.terminate()
            stop("The ChatGPT server took too long to start.")
        time.sleep(0.5)
        waited += 0.5
    return server, address, access_code()


# ---------------------------------------------------------------------- everything together

def main() -> None:
    if sys.version_info < (3, 10):
        stop(f"This needs Python 3.10 or newer; you have {sys.version.split()[0]}. Get a newer one from https://www.python.org/downloads/")
    port = sys.argv[1] if len(sys.argv) > 1 else "8080"
    if not port.isdigit():
        stop("Usage: python preview/start.py [port]")
    page = f"http://localhost:{port}/"
    if answers(page):
        stop(f"Something is already running at {page}; the preview may be open in another window.\nClose that one first, or pick another port: python preview/start.py 8081")
    java, javac = need_java()
    compile_phone(javac)
    server, address, code = chat_server() if CHATGPT_READY else (None, "", "")

    env = dict(os.environ)
    if address:
        env["POCKETPHONE_AI_URL"], env["POCKETPHONE_AI_CODE"] = address, code
    phone = subprocess.Popen(java + ["-Djava.awt.headless=true", "-Dpocketphone.preview.host=127.0.0.1", "-cp", str(CLASSES),
                                     "com.dynacrown.pocketphone.preview.PreviewServer", port, str(OUT / "data-live")], cwd=ROOT, env=env)

    def show() -> None:
        for _ in range(100):
            if phone.poll() is not None:
                return
            if answers(page):
                print(f"\nThe phone is at {page}  (Ctrl+C here stops it)")
                if address:
                    print("ChatGPT: get it from the DynaAPP Store on the phone; it finds the server by itself.")
                if not os.environ.get("POCKETPHONE_NO_BROWSER"):
                    webbrowser.open(page)
                return
            time.sleep(0.2)

    threading.Thread(target=show, daemon=True).start()
    try:
        code_out = phone.wait()
    except KeyboardInterrupt:
        code_out = 0
    finally:
        for running in (phone, server):
            if running is not None and running.poll() is None:
                running.terminate()
                try:
                    running.wait(timeout=10)
                except (subprocess.TimeoutExpired, KeyboardInterrupt):
                    running.kill()
    sys.exit(code_out)


if __name__ == "__main__":
    main()
