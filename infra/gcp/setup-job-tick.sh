#!/usr/bin/env bash
# One-time (idempotent) setup for running the API's @Scheduled jobs from Cloud Scheduler (2026-12-06).
# Usage (Git Bash):  bash infra/gcp/setup-job-tick.sh
#
# - service account sb-scheduler: Cloud Scheduler signs a Google ID token as it; the API accepts
#   POST /internal/jobs/tick only with that token (SB_JOBS_OIDC_AUDIENCE / SB_JOBS_OIDC_EMAIL).
# - job sb-jobs-tick: every minute -> API runs the due jobs (and stays warm).
# - job sb-moriah-warm: every 10 minutes -> Moriah's home page, so the site rarely starts cold.
# Each job beyond the billing account's 3 free ones costs about Rs 9 / month.
set -euo pipefail

P=${PROJECT:-project-87cd233e-951b-43e4-886}
R=${REGION:-asia-south1}
N=$(gcloud projects describe "$P" --format='value(projectNumber)')
SA="sb-scheduler@$P.iam.gserviceaccount.com"
API_URL="https://shikshablox-api-$N.$R.run.app"
MORIAH_URL="https://moriah-$N.$R.run.app/"

gcloud services enable cloudscheduler.googleapis.com --project "$P"
gcloud iam service-accounts describe "$SA" --project "$P" >/dev/null 2>&1 ||
  gcloud iam service-accounts create sb-scheduler --project "$P" \
    --display-name "Cloud Scheduler: API job tick"
# Cloud Scheduler's service agent mints the ID token for this account.
gcloud iam service-accounts add-iam-policy-binding "$SA" --project "$P" \
  --member "serviceAccount:service-$N@gcp-sa-cloudscheduler.iam.gserviceaccount.com" \
  --role roles/iam.serviceAccountTokenCreator --quiet >/dev/null

upsert() { # name schedule uri [extra args...]
  local name=$1 schedule=$2 uri=$3
  shift 3
  local verb=create
  gcloud scheduler jobs describe "$name" --location "$R" --project "$P" >/dev/null 2>&1 && verb=update
  gcloud scheduler jobs "$verb" http "$name" --location "$R" --project "$P" \
    --schedule "$schedule" --time-zone "Asia/Kolkata" --uri "$uri" \
    --attempt-deadline 300s "$@" --quiet
}

upsert sb-jobs-tick "* * * * *" "$API_URL/internal/jobs/tick" \
  --http-method POST --oidc-service-account-email "$SA" --oidc-token-audience "$API_URL"
upsert sb-moriah-warm "*/10 * * * *" "$MORIAH_URL" --http-method GET

gcloud scheduler jobs list --location "$R" --project "$P"
