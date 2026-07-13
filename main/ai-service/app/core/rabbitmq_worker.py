from app.core.rabbitmq_consumer import RabbitMqParseConsumer
from app.core.settings import Settings


def main() -> None:
    consumer = RabbitMqParseConsumer(Settings())
    consumer.start()


if __name__ == "__main__":
    main()
