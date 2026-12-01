FROM python:3.12-slim
WORKDIR /app
COPY pyproject.toml README.md ./
COPY src ./src
RUN pip install --no-cache-dir .[server]
ENV KAMOU_DATABASE=/data/collection.sqlite3
EXPOSE 8080
CMD ["uvicorn", "kamou_vision.api:app", "--host", "0.0.0.0", "--port", "8080"]
