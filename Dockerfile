FROM python:3.12-slim
WORKDIR /app
COPY pyproject.toml README.md ./
COPY src ./src
RUN pip install --no-cache-dir ".[server]"
ENV KAMOU_DATABASE=/data/collection.sqlite3
ENV KAMOU_EMPLOYER_DATABASE=/data/employers.sqlite3
VOLUME ["/data"]
EXPOSE 8080
CMD ["sh", "-c", "python -c \"import os; from kamou_vision.collection.store import CollectionStore; CollectionStore(os.environ['KAMOU_DATABASE']); from kamou_vision.api import employer_connect; employer_connect().close()\" && exec uvicorn kamou_vision.api:app --host 0.0.0.0 --port ${PORT:-8080}"]
