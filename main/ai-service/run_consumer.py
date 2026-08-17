import argparse
import logging
import sys
from app.core.settings import Settings
CONSUMERS = {
    'parse': ('app.core.rabbitmq_consumer', 'RabbitMqParseConsumer'),
    'embedding': ('app.core.embedding_consumer', 'RabbitMqEmbeddingConsumer'),
    'card': ('app.core.card_consumer', 'RabbitMqCardConsumer'),
    'delete': ('app.deletion.consumer', 'RabbitMqDeleteConsumer'),
}
def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('consumer', choices=sorted(CONSUMERS.keys()))
    parser.add_argument('--log-level', default='INFO')
    args = parser.parse_args()
    logging.basicConfig(level=getattr(logging, args.log_level.upper(), logging.INFO), format='%(asctime)s %(levelname)s %(name)s %(message)s')
    module_name, class_name = CONSUMERS[args.consumer]
    __import__(module_name)
    consumer_module = sys.modules[module_name]
    consumer_cls = getattr(consumer_module, class_name)
    consumer_cls(Settings()).start()
if __name__ == '__main__':
    main()