"""Conversations, kept in one SQLite file. Every chat belongs to one player."""
from __future__ import annotations

import secrets
import sqlite3
import threading
import time
from dataclasses import dataclass
from pathlib import Path

USER = "user"
ASSISTANT = "assistant"


def now_ms() -> int:
    return int(time.time() * 1000)


@dataclass(frozen=True)
class Chat:
    id: str
    title: str
    persona: str
    updated: int
    count: int

    def public(self) -> dict:
        return {"id": self.id, "title": self.title, "persona": self.persona, "updated": self.updated, "count": self.count}


@dataclass(frozen=True)
class Message:
    id: int
    role: str
    text: str
    time: int
    """What the message holds. Only "text" today; pictures and voice would be other kinds."""
    kind: str = "text"

    def public(self) -> dict:
        return {"id": self.id, "role": self.role, "text": self.text, "time": self.time}


class Store:
    def __init__(self, path: Path | str):
        if isinstance(path, Path):
            path.parent.mkdir(parents=True, exist_ok=True)
        self._db = sqlite3.connect(str(path), check_same_thread=False, isolation_level=None)
        self._lock = threading.Lock()
        self._db.execute("PRAGMA foreign_keys = ON")
        self._db.execute("PRAGMA journal_mode = WAL")
        self._db.executescript(
            """
            CREATE TABLE IF NOT EXISTS chats (
                id TEXT PRIMARY KEY,
                owner TEXT NOT NULL,
                title TEXT NOT NULL,
                persona TEXT NOT NULL DEFAULT 'default',
                created INTEGER NOT NULL,
                updated INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS chats_owner ON chats (owner, updated);
            CREATE TABLE IF NOT EXISTS messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                chat_id TEXT NOT NULL REFERENCES chats (id) ON DELETE CASCADE,
                role TEXT NOT NULL,
                kind TEXT NOT NULL DEFAULT 'text',
                text TEXT NOT NULL,
                time INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS messages_chat ON messages (chat_id, id);
            -- One row per answered question, for the daily limit. It outlives the chat it was in.
            CREATE TABLE IF NOT EXISTS answered (
                owner TEXT NOT NULL,
                time INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS answered_time ON answered (time);
            """
        )

    def close(self) -> None:
        with self._lock:
            self._db.close()

    # ------------------------------------------------------------------ the daily count

    def note_answered(self, owner: str) -> None:
        with self._lock:
            self._db.execute("INSERT INTO answered (owner, time) VALUES (?, ?)", (owner, now_ms()))

    def answered_since(self, since_ms: int) -> list[tuple[str, int]]:
        """(owner, time in ms) of every answered question since then, oldest first. Forgets older ones."""
        with self._lock:
            self._db.execute("DELETE FROM answered WHERE time < ?", (since_ms,))
            return [(o, t) for o, t in self._db.execute("SELECT owner, time FROM answered ORDER BY time")]

    # ------------------------------------------------------------------ chats

    def _chat(self, row) -> Chat:
        return Chat(id=row[0], title=row[1], persona=row[2], updated=row[3], count=row[4])

    _SELECT = (
        "SELECT c.id, c.title, c.persona, c.updated, (SELECT COUNT(*) FROM messages m WHERE m.chat_id = c.id) "
        "FROM chats c "
    )

    def chats(self, owner: str) -> list[Chat]:
        with self._lock:
            rows = self._db.execute(self._SELECT + "WHERE c.owner = ? ORDER BY c.updated DESC, c.rowid DESC", (owner,)).fetchall()
        return [self._chat(r) for r in rows]

    def chat(self, owner: str, chat_id: str) -> Chat | None:
        """The chat, or None when there is none with this id that belongs to this player."""
        with self._lock:
            row = self._db.execute(self._SELECT + "WHERE c.owner = ? AND c.id = ?", (owner, chat_id)).fetchone()
        return self._chat(row) if row else None

    def create(self, owner: str, title: str, persona: str, keep: int) -> Chat:
        """Starts a chat. Keeps at most `keep` chats per player: the oldest go."""
        chat_id = secrets.token_urlsafe(9)
        t = now_ms()
        with self._lock:
            self._db.execute("BEGIN")
            try:
                self._db.execute(
                    "INSERT INTO chats (id, owner, title, persona, created, updated) VALUES (?, ?, ?, ?, ?, ?)",
                    (chat_id, owner, title, persona, t, t),
                )
                old = self._db.execute(
                    "SELECT id FROM chats WHERE owner = ? ORDER BY updated DESC, rowid DESC LIMIT -1 OFFSET ?", (owner, keep)
                ).fetchall()
                for (old_id,) in old:
                    self._db.execute("DELETE FROM chats WHERE id = ?", (old_id,))
                self._db.execute("COMMIT")
            except BaseException:
                self._db.execute("ROLLBACK")
                raise
        return Chat(id=chat_id, title=title, persona=persona, updated=t, count=0)

    def delete(self, owner: str, chat_id: str) -> bool:
        with self._lock:
            cur = self._db.execute("DELETE FROM chats WHERE owner = ? AND id = ?", (owner, chat_id))
            return cur.rowcount > 0

    def clear(self, owner: str, chat_id: str) -> bool:
        """Removes every message of a chat but keeps the chat."""
        with self._lock:
            row = self._db.execute("SELECT 1 FROM chats WHERE owner = ? AND id = ?", (owner, chat_id)).fetchone()
            if not row:
                return False
            self._db.execute("DELETE FROM messages WHERE chat_id = ?", (chat_id,))
            self._db.execute("UPDATE chats SET updated = ? WHERE id = ?", (now_ms(), chat_id))
            return True

    # ------------------------------------------------------------------ messages

    def messages(self, chat_id: str) -> list[Message]:
        with self._lock:
            rows = self._db.execute(
                "SELECT id, role, text, time, kind FROM messages WHERE chat_id = ? ORDER BY id", (chat_id,)
            ).fetchall()
        return [Message(id=r[0], role=r[1], text=r[2], time=r[3], kind=r[4]) for r in rows]

    def add_exchange(self, chat_id: str, question: str, answer: str, title: str | None = None) -> tuple[Message, Message]:
        """Stores a question together with its answer: both or neither, so a chat never ends on a question nobody answered."""
        t = now_ms()
        with self._lock:
            self._db.execute("BEGIN")
            try:
                a = self._db.execute(
                    "INSERT INTO messages (chat_id, role, text, time) VALUES (?, ?, ?, ?)", (chat_id, USER, question, t)
                ).lastrowid
                b = self._db.execute(
                    "INSERT INTO messages (chat_id, role, text, time) VALUES (?, ?, ?, ?)", (chat_id, ASSISTANT, answer, t + 1)
                ).lastrowid
                if title is None:
                    self._db.execute("UPDATE chats SET updated = ? WHERE id = ?", (t + 1, chat_id))
                else:
                    self._db.execute("UPDATE chats SET updated = ?, title = ? WHERE id = ?", (t + 1, title, chat_id))
                self._db.execute("COMMIT")
            except BaseException:
                self._db.execute("ROLLBACK")
                raise
        return Message(a, USER, question, t), Message(b, ASSISTANT, answer, t + 1)
