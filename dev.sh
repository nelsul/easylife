#!/bin/sh
# Runs the API against the local Postgres (docker compose -f docker-compose.dev.yml up -d)
# and the local account service (docker compose -f accounts.dev.yml up -d --build), which
# handles login, profiles and friends. Test people Ana to Lia have fixed sessions:
#   curl -H 'Authorization: Bearer tok-ana' http://localhost:8102/api/houses
# Login codes are printed in the account service's logs:
#   docker compose -f accounts.dev.yml logs -f accounts
cd "$(dirname "$0")/api"
export DATABASE_URL=postgres://easylife:easylife@127.0.0.1:5439/easylife
export ACCOUNTS_INTERNAL_URL=http://127.0.0.1:8093 ACCOUNTS_TOKEN=dev-internal-token
# SeaweedFS from docker-compose.dev.yml, standing in for R2.
export S3_ENDPOINT=127.0.0.1:8339 S3_ACCESS_KEY=easylife S3_SECRET_KEY=easylife-dev-secret
export S3_BUCKET=easylife S3_USE_SSL=false S3_REGION=us-east-1 S3_CREATE_BUCKET=true
# Reading receipts needs GEMINI_API_KEY in your environment (never in this file); without it the
# API runs and answers that receipts can't be read.
export ADDR=0.0.0.0:8102 PUBLIC_URL=http://localhost:8102
# Locally, Ana (a test person) reviews recipes.
export RECIPE_ADMINS="${RECIPE_ADMINS:-ana}"
exec go run ./cmd/easylife
