"""AI service card_generator module.

Owns the structured-reading-card extraction pipeline: receive
paperx.card.generate RabbitMQ messages from the Backend, build a
prompt from the paper parsed paragraphs, call the LLM with a fixed
nine-field schema, parse the structured output, then report back to
the Backend via POST /api/v1/internal/papers/{paperId}/structured-card.
"""
