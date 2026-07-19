import logging

from app.core.rabbitmq_consumer import RabbitMqParseConsumer
from app.core.settings import Settings

logger = logging.getLogger(__name__)


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    logger.info("starting paperx parse worker")
    consumer = RabbitMqParseConsumer(Settings())
    consumer.start()


if __name__ == "__main__":
    main()
