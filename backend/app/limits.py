"""Rate limiting, kept in memory: counts per key inside a sliding window of time."""
from __future__ import annotations

import math
import threading
import time
from collections import defaultdict, deque
from typing import Callable


def span(seconds: int) -> str:
    """A waiting time in words a player can read: "42 s", "12 min", "5 h"."""
    if seconds < 90:
        return f"{seconds} s"
    if seconds < 5400:
        return f"{round(seconds / 60)} min"
    return f"{round(seconds / 3600)} h"


class Window:
    """At most `limit` events per `seconds` for each key."""

    def __init__(self, limit: int, seconds: float, clock: Callable[[], float] = time.monotonic):
        self.limit = limit
        self.seconds = seconds
        self._clock = clock
        self._events: dict[str, deque[float]] = defaultdict(deque)
        self._lock = threading.Lock()

    def _trim(self, key: str, now: float) -> deque[float]:
        q = self._events[key]
        while q and now - q[0] >= self.seconds:
            q.popleft()
        return q

    def wait(self, key: str) -> int:
        """Seconds until one more event is allowed for this key; 0 when it is allowed now."""
        with self._lock:
            now = self._clock()
            q = self._trim(key, now)
            if len(q) < self.limit:
                if not q:
                    self._events.pop(key, None)
                return 0
            return max(1, math.ceil(self.seconds - (now - q[0])))

    def add(self, key: str, ago: float = 0) -> None:
        """Counts one event for this key: now, or `ago` seconds in the past (oldest first)."""
        with self._lock:
            now = self._clock()
            self._trim(key, now).append(now - ago)

    def sweep(self) -> None:
        """Forgets keys that have nothing left in their window."""
        with self._lock:
            now = self._clock()
            for key in list(self._events):
                if not self._trim(key, now):
                    del self._events[key]


class Limits:
    def __init__(self, per_minute: int, per_day: int, global_per_minute: int, clock: Callable[[], float] = time.monotonic):
        self.minute = Window(per_minute, 60, clock)
        self.day = Window(per_day, 86_400, clock)
        self.everyone = Window(global_per_minute, 60, clock)
        # Wrong access codes from one address: slows down guessing.
        self.bad_codes = Window(10, 300, clock)
        # Cheap requests (lists, opening a chat): generous, but not endless.
        self.light = Window(240, 60, clock)

    def message_wait(self, player: str) -> tuple[int, str]:
        """(seconds to wait, which limit) before this player may send another message."""
        w = self.minute.wait(player)
        if w:
            return w, "minute"
        w = self.day.wait(player)
        if w:
            return w, "day"
        w = self.everyone.wait("*")
        if w:
            return w, "everyone"
        return 0, ""

    def message_sent(self, player: str) -> None:
        """A question is on its way to the model, whatever comes of it."""
        self.minute.add(player)
        self.everyone.add("*")

    def message_answered(self, player: str, ago: float = 0) -> None:
        """A question got its answer; only these use up the player's day."""
        self.day.add(player, ago)
