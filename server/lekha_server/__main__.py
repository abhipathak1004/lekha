"""    python -m lekha_server    (the web side; the worker is `python -m lekha_server.worker`)"""
import logging
import sys

import uvicorn

from . import config as config_module
from . import db
from .app import create_app


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s", stream=sys.stderr)
    config = config_module.load()
    jobs = db.Jobs(config.data / "jobs.sqlite")
    # Access logs would hold paths only, but keep them quiet anyway.
    uvicorn.run(create_app(config, jobs), host=config.bind, port=config.port, access_log=False)


if __name__ == "__main__":
    main()
