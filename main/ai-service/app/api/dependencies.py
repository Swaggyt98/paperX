import hmac
from typing import Annotated

from fastapi import Header, HTTPException

from app.core.settings import Settings


def require_internal_token(
    supplied: Annotated[str | None, Header(alias="X-PaperX-Internal-Token")] = None,
) -> None:
    if supplied is None or not hmac.compare_digest(supplied, Settings().internal_token):
        raise HTTPException(status_code=401, detail="Invalid internal service token.")
