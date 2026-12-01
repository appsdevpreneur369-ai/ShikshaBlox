#!/usr/bin/env bash
# Deploys the production product website (image built by infra/gcp/cloudbuild-www.yaml) to Cloud Run.
# Usage (Git Bash):  TAG=prod1 bash infra/gcp/deploy-www-prod.sh
# Then:              python infra/gcp/publish-www.py   (releases it on shikshablox.com)
# Demo requests go to the same API as staging, into the internal sb-sales tenant's Studio inbox.
set -euo pipefail

P=${PROJECT:-project-87cd233e-951b-43e4-886}
R=${REGION:-asia-south1}
TAG=${TAG:?set TAG to the image tag, e.g. TAG=prod1}
N=$(gcloud projects describe "$P" --format='value(projectNumber)')

# Scales to zero when idle, so it costs nothing without traffic.
# Requests arrive through Firebase Hosting, which may add its own address after the visitor's in
# X-Forwarded-For. Check that before releasing, and set TRUSTED_PROXY_HOPS to the number of entries
# that follow the visitor's, or visitors will share the per-visitor limit.
gcloud run deploy shikshablox-web --project "$P" --region "$R" \
  --image "$R-docker.pkg.dev/$P/shikshablox/www-prod:$TAG" \
  --service-account "sb-web@$P.iam.gserviceaccount.com" --allow-unauthenticated --port 3000 \
  --cpu 1 --memory 512Mi --min-instances 0 --max-instances 3 \
  --set-env-vars "API_INTERNAL_URL=https://shikshablox-api-$N.$R.run.app,SB_SALES_HOST=sb-sales.shikshablox.app,TRUSTED_PROXY_HOPS=${TRUSTED_PROXY_HOPS:-0}" \
  --set-secrets "SB_PROXY_SECRET=${PROXY_SECRET:-site-revalidate-secret}:latest" \
  --quiet
