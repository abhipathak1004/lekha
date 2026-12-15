"""The web side: phone uploads, status, finished notes. Only reachable with the token."""
import hmac
import logging
import os
import re
import time

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse

from . import db

log = logging.getLogger("lekha.app")
ID = re.compile(r"^[0-9A-Za-z_-]{1,64}$")


def create_app(config, jobs: db.Jobs) -> FastAPI:
    app = FastAPI(title="Lekha server", docs_url=None, redoc_url=None, openapi_url=None)
    audio_dir = config.data / "audio"
    audio_dir.mkdir(mode=0o700, parents=True, exist_ok=True)

    def authorised(request: Request):
        given = request.headers.get("authorization", "")
        if not hmac.compare_digest(given.encode(), f"Bearer {config.token}".encode()):
            raise HTTPException(status_code=401)

    @app.get("/v1/health", dependencies=[Depends(authorised)])
    def health():
        return {"ok": True, "speech_model": config.speech_model}

    @app.put("/v1/recordings/{job_id}", dependencies=[Depends(authorised)], status_code=202)
    async def upload(job_id: str, request: Request, title: str = ""):
        if not ID.match(job_id):
            raise HTTPException(status_code=400, detail="bad id")
        existing = jobs.get(job_id)
        if existing is not None:
            # A retry of an upload that already arrived.
            return {"id": job_id, "status": existing["status"]}
        limit = config.max_upload_mb * 1024 * 1024
        target = audio_dir / f"{job_id}.wav"
        partial = target.with_suffix(".part")
        size = 0
        try:
            with open(partial, "wb") as out:
                async for chunk in request.stream():
                    size += len(chunk)
                    if size > limit:
                        raise HTTPException(status_code=413)
                    out.write(chunk)
            with open(partial, "rb") as check:
                if check.read(4) != b"RIFF":
                    raise HTTPException(status_code=400, detail="not a WAV file")
            os.replace(partial, target)
        finally:
            if partial.exists():
                partial.unlink()
        jobs.add(job_id, title[:200], str(target))
        log.info("received %s (%d bytes)", job_id, size)
        return {"id": job_id, "status": db.QUEUED}

    @app.get("/v1/recordings/{job_id}", dependencies=[Depends(authorised)])
    def status(job_id: str):
        row = jobs.get(job_id)
        if row is None:
            raise HTTPException(status_code=404)
        return {"id": job_id, "status": row["status"], "error": row["error"], "updated": row["updated"]}

    @app.get("/v1/results", dependencies=[Depends(authorised)])
    def results(since: float = 0):
        rows = jobs.finished_since(since)
        return JSONResponse({"now": time.time(), "results": [db.result_json(r) for r in rows]})

    return app
