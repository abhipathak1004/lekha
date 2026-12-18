"""The worker: one process, run by launchd. It loads the speech model only while there is work,
frees it afterwards, then writes notes (which need no model in memory).

    python -m lekha_server.worker
"""
import datetime
import gc
import json
import logging
import os
import sqlite3
import subprocess
import sys
import time

from . import config as config_module
from . import audio, db, notes, speech

log = logging.getLogger("lekha.worker")
POLL_SECONDS = 5


def day_of(job_id: str, today: str) -> str:
    head = job_id[:10]
    try:
        datetime.date.fromisoformat(head)
        return head
    except ValueError:
        return today


def transcribe_queued(config, jobs: db.Jobs, loader=speech.load, transcribe=speech.transcribe_file) -> int:
    """Load the model, transcribe everything queued, free the model. Does nothing if the queue is empty."""
    queued = jobs.with_status(db.QUEUED)
    if not queued:
        return 0
    model = loader(config)
    try:
        for job in queued:
            jobs.update(job["id"], status=db.TRANSCRIBING)
            tidy = job["audio_path"]
            try:
                # The speech model hears a tidied copy; the original stays as it was.
                if config.clean_audio:
                    tidy = audio.prepare(job["audio_path"])
                text = transcribe(model, tidy)
                jobs.update(job["id"], status=db.TRANSCRIBED, transcript=text, error="")
                if config.delete_audio_after:
                    _remove(job["audio_path"])
                    _remove(tidy)
            except Exception as error:  # noqa: BLE001 - a bad file must not stop the queue
                log.warning("transcription failed for %s: %s", job["id"], type(error).__name__)
                jobs.update(job["id"], status=db.FAILED, error=f"transcription: {type(error).__name__}")
                if tidy != job["audio_path"]:
                    _remove(tidy)
    finally:
        # Free the model before anything else runs.
        model.close()
        del model
        gc.collect()
    return len(queued)


def write_notes(config, jobs: db.Jobs, writer=notes.write) -> int:
    today = datetime.date.today().isoformat()
    ready = jobs.with_status(db.TRANSCRIBED)
    for job in ready:
        jobs.update(job["id"], status=db.WRITING)
        try:
            project, context = jobs.context_of(job["id"])
            extra = {"project": project, "context": context} if context else {}
            found = writer(job["transcript"], day_of(job["id"], today), today, config.claude_model, **extra)
            jobs.update(job["id"], status=db.DONE, notes_json=json.dumps(found, ensure_ascii=False),
                        notes_text=notes.render(found), error="")
        except Exception as error:  # noqa: BLE001
            log.warning("notes failed for %s: %s", job["id"], type(error).__name__)
            jobs.update(job["id"], status=db.FAILED, error=f"notes: {type(error).__name__}")
    return len(ready)


def run_once(config, jobs: db.Jobs, loader=speech.load, writer=notes.write, transcribe=speech.transcribe_file) -> int:
    """All the work there is, in this process (used by tests). Returns how many jobs moved forward."""
    return transcribe_queued(config, jobs, loader, transcribe) + write_notes(config, jobs, writer)


def run_isolated(config, jobs: db.Jobs) -> int:
    """The same, but the model lives in a child process that exits when it is done, so every
    byte of its memory goes back to the Mac. This process never imports the model libraries."""
    queued = len(jobs.with_status(db.QUEUED))
    if queued:
        done = subprocess.run([sys.executable, "-m", "lekha_server.batch"])
        if done.returncode != 0:
            log.error("the speech process exited with %d", done.returncode)
            jobs.recover()
    return queued + write_notes(config, jobs)


def _remove(path: str):
    try:
        os.remove(path)
    except FileNotFoundError:
        pass


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s", stream=sys.stderr)
    config = config_module.load()
    jobs = db.Jobs(config.data / "jobs.sqlite")
    jobs.recover()
    log.info("worker started, speech model %s", config.speech_model)
    while True:
        try:
            run_isolated(config, jobs)
        except sqlite3.Error as error:
            # The message names a database problem, never anything from a recording. Open the file again.
            log.error("worker database error: %s", error)
            jobs = db.Jobs(config.data / "jobs.sqlite")
        except Exception as error:  # noqa: BLE001
            log.error("worker error: %s", type(error).__name__)
        time.sleep(POLL_SECONDS)


if __name__ == "__main__":
    main()
