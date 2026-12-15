"""The short-lived process that holds the speech model: `python -m lekha_server.batch`.
It transcribes what is queued and exits, which frees all of its memory."""
import logging
import sys

from . import config as config_module
from . import db, worker


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s", stream=sys.stderr)
    config = config_module.load()
    worker.transcribe_queued(config, db.Jobs(config.data / "jobs.sqlite"))


if __name__ == "__main__":
    main()
