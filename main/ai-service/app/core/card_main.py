"""Standalone entry point for the structured-reading-card consumer."""

import logging

from app.core.card_consumer import RabbitMqCardConsumer
from app.core.settings import Settings


def main() -> None:
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    logging.getLogger(__name__).info("starting paperx card generation worker")
    RabbitMqCardConsumer(Settings()).start()


if __name__ == "__main__":
    main()
