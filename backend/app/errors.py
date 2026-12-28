"""One kind of error for everything the phone has to be told about."""
from __future__ import annotations


class ApiError(Exception):
    """Becomes the JSON answer {"error": {"code": ..., "message": ...}} with this HTTP status.

    The message is shown on a phone screen 20 characters wide: keep it short and say what to do.
    """

    def __init__(self, status: int, code: str, message: str, retry_after: int | None = None):
        super().__init__(message)
        self.status = status
        self.code = code
        self.message = message
        self.retry_after = retry_after
