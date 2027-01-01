# python:3.12-slim (3.12.16-slim-trixie), multi-arch index digest as of 2026-10-28.
# To move to a newer build: docker buildx imagetools inspect python:3.12-slim
FROM python:3.12-slim@sha256:aa943ce411423c7582288f18707ff66eddcbaeb510502d747a72aeb34f30d159

WORKDIR /app

# requirements.lock pins every transitive dependency with its sha256; see
# docs/push-relay.md, "Dependencies", to regenerate it.
COPY requirements.lock ./
RUN pip install --no-cache-dir --require-hashes -r requirements.lock

COPY *.py ./

EXPOSE 8088
# No access log: every line would carry a device token in the request path.
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8088", "--no-access-log"]
