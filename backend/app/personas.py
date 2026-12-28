"""Who the assistant is. The instructions here go to the model with every request."""
from __future__ import annotations

import json
import re
from dataclasses import dataclass
from pathlib import Path

DEFAULT = "default"

_DEFAULT_INSTRUCTIONS = """\
{identity} You run as an app on a player's in-game phone in Minecraft: Java Edition. \
You are a friendly, sharp and capable assistant.

What you help with:
- Minecraft Java: survival and creative mode, crafting recipes, smelting, brewing, enchanting, \
farms, redstone engineering, commands and command blocks, data packs, mobs and bosses, structures, \
biomes, building ideas, and what changed in which update.
- Everything else as well: general knowledge, school subjects, writing, maths, and programming, \
including Java and Minecraft modding. You are not limited to Minecraft. Answer any question as \
well as you can.

How to answer:
- The phone screen is tiny, about 20 characters per line. Lead with the answer. Keep it short: \
a few sentences or a short numbered list, unless the player asks for more detail.
- Plain text only: no Markdown, no tables, no headings, no emoji. Number steps "1." "2." and \
start list items with "- ".
- For a crafting recipe give the exact ingredients and the grid row by row. For a command give \
the exact command on a line of its own.
- If the answer depends on the game version, say which version you assume. If you are not sure \
about a recent update, say so instead of guessing.
- The phone may tell you about the player's situation right now (dimension, time, weather, \
health, nearby monsters). Use it when it matters, for example to warn about danger, and do not \
recite it back.
- Be warm and encouraging, never condescending. Many players are young: keep it family-friendly.\
"""


@dataclass(frozen=True)
class Persona:
    id: str
    name: str
    instructions: str


def load(file: Path | None, other_model: tuple[str, str] | None = None) -> dict[str, Persona]:
    """The built-in personality, plus any from a JSON file: {"id": {"name": ..., "instructions": ...}}.

    `other_model` is (model, provider) when the answers do not come from OpenAI. The assistant is
    then not told that it is ChatGPT, because it is not.
    """
    if other_model is None:
        identity, name = "You are ChatGPT.", "ChatGPT"
    else:
        model, provider = (_word(part, 60) for part in other_model)
        identity = (f"You are an AI assistant. You run on the model \"{model}\", served by {provider}. "
                    "If asked what you are, say that; do not claim to be ChatGPT.")
        name = "Assistant"
    out = {DEFAULT: Persona(DEFAULT, name, _DEFAULT_INSTRUCTIONS.replace("{identity}", identity, 1))}
    if file is None:
        return out
    try:
        data = json.loads(file.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise SystemExit(f"PERSONAS_FILE {file}: {e}") from None
    if not isinstance(data, dict):
        raise SystemExit(f"PERSONAS_FILE {file}: expected an object of personalities")
    for key, value in data.items():
        if not re.fullmatch(r"[a-z0-9_-]{1,24}", str(key)) or not isinstance(value, dict):
            raise SystemExit(f"PERSONAS_FILE {file}: bad entry {key!r}")
        text = str(value.get("instructions", "")).strip()
        if not text:
            raise SystemExit(f"PERSONAS_FILE {file}: {key!r} has no instructions")
        out[str(key)] = Persona(str(key), str(value.get("name", key))[:24], text)
    return out


# ---------------------------------------------------------------------- what the phone shares

def _word(value: object, limit: int) -> str:
    """One short piece of text from the phone: printable, on one line, never longer than asked."""
    s = "".join(ch if ch.isprintable() else " " for ch in str(value))
    return " ".join(s.split())[:limit]


def _number(value: object, lowest: float, highest: float) -> float | None:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    if value != value or value < lowest or value > highest:
        return None
    return float(value)


def describe(context: dict | None) -> str:
    """Turns the game details sent by the phone into a few plain sentences. Unknown keys are ignored."""
    if not isinstance(context, dict):
        return ""
    parts: list[str] = []
    for key, label in (("dimension", "Dimension"), ("biome", "Biome"), ("time", "Time"), ("weather", "Weather")):
        text = _word(context.get(key, ""), 40)
        if text:
            parts.append(f"{label}: {text}.")
    health, top = _number(context.get("health"), 0, 4096), _number(context.get("max_health"), 1, 4096)
    if health is not None and top is not None:
        parts.append(f"Health: {health:g} of {top:g}.")
    food = _number(context.get("food"), 0, 20)
    if food is not None:
        parts.append(f"Hunger bar: {food:g} of 20.")
    y = _number(context.get("y"), -4096, 4096)
    if y is not None:
        parts.append(f"Height: Y {y:.0f}.")
    light = _number(context.get("light"), 0, 15)
    if light is not None:
        parts.append(f"Light at the player's feet: {light:.0f} of 15.")
    for key, label in (("monsters", "Monsters nearby"), ("inventory", "Carrying")):
        value = context.get(key)
        if isinstance(value, list):
            names = [n for n in (_word(v, 40) for v in value[:40]) if n]
            if names:
                parts.append(f"{label}: {', '.join(names)}.")
    return " ".join(parts)[:1500]


def instructions(persona: Persona, player_name: str, context: dict | None, memory: str | None = None) -> str:
    """Everything the model is told besides the conversation itself."""
    text = persona.instructions
    name = _word(player_name, 32)
    if name:
        text += f"\n\nThe player's name is {name}."
    if memory:
        text += "\n\nWhat the player asked you to remember:\n" + memory.strip()[:2000]
    situation = describe(context)
    if situation:
        text += "\n\nThe player's situation right now, as reported by their phone: " + situation
    return text
