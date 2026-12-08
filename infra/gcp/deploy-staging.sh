#!/usr/bin/env bash
# Deploys the staging stack to Cloud Run (images built by infra/gcp/cloudbuild.yaml).
# Usage (Git Bash):  TAG=v1 bash infra/gcp/deploy-staging.sh
#                    TAG=v1 ONLY=www bash infra/gcp/deploy-staging.sh   (one service: api|site|demo|studio|www)
# One-time setup (already done for project-87cd...): Cloud SQL sb-staging-pg, GCS buckets,
# service accounts sb-api / sb-web, Secret Manager secrets, Artifact Registry "shikshablox".
set -euo pipefail

P=${PROJECT:-project-87cd233e-951b-43e4-886}
R=${REGION:-asia-south1}
TAG=${TAG:-v1}
ONLY=${ONLY:-}
want() { [ -z "$ONLY" ] || [ "$ONLY" = "$1" ]; }
N=$(gcloud projects describe "$P" --format='value(projectNumber)')
IMG="$R-docker.pkg.dev/$P/shikshablox"
API_SA="sb-api@$P.iam.gserviceaccount.com"
WEB_SA="sb-web@$P.iam.gserviceaccount.com"
SQL="$P:$R:sb-staging-pg"

# Cloud Run URLs are deterministic: https://<service>-<project number>.<region>.run.app
API_URL="https://shikshablox-api-$N.$R.run.app"
SITE_HOST="moriah-$N.$R.run.app"
DEMO_HOST="greenfield-$N.$R.run.app"
ADMIN_URL="https://shikshablox-studio-$N.$R.run.app"
WWW_URL="https://shikshablox-www-$N.$R.run.app"
SITE_URL="https://$SITE_HOST"
# Moriah's own domain (Hostinger DNS -> Firebase Hosting site moriah-school -> Cloud Run "moriah").
# Firebase passes the domain in X-Forwarded-Host, so the API must know it as Moriah's domain.
MORIAH_DOMAIN=${MORIAH_DOMAIN:-moriaheducation.in}
MORIAH_URL="https://$MORIAH_DOMAIN"
DEMO_URL="https://$DEMO_HOST"
JDBC="jdbc:postgresql:///shikshablox?cloudSqlInstance=$SQL&socketFactory=com.google.cloud.sql.postgres.SocketFactory&sslmode=disable"
# The web servers send this secret so that the API believes the visitor address they name. It reuses an
# existing secret so that nothing new is billed; set PROXY_SECRET to give it a secret of its own.
PROXY_SECRET=${PROXY_SECRET:-site-revalidate-secret}
# Websites still on a release that does not send it: Moriah, and the live product website (tenant
# sb-sales). Their public forms keep the old behaviour. Remove each once it is redeployed.
UNSIGNED_HOSTS=${UNSIGNED_HOSTS-$SITE_HOST,$MORIAH_DOMAIN,sb-sales.shikshablox.app}

# API: one instance and a small pool fit the db-f1-micro connection limit (~25).
# Cost (2026-12-06): CPU only during requests, no always-on instance (was ~Rs 4,600/month with
# --no-cpu-throttling --min-instances 1). So the @Scheduled jobs run from Cloud Scheduler: job
# "sb-jobs-tick" calls POST /internal/jobs/tick every minute with a Google ID token for $SCHED_SA,
# which also keeps the instance warm. One-time setup: infra/gcp/setup-job-tick.sh.
SCHED_SA="sb-scheduler@$P.iam.gserviceaccount.com"
# Outgoing email: Gmail SMTP with an app password (Secret Manager "smtp-app-password"). Sent from
# MAIL_USERNAME (Gmail only sends from the signed-in account or its verified aliases). Leave
# MAIL_USERNAME empty to keep email off. The API env list uses "|" as its delimiter (gcloud ^|^
# syntax) because e-mail addresses contain "@". Demo records' reserved test domains are never sent to.
MAIL_USERNAME=${MAIL_USERNAME-}
MAIL_ENV=""
MAIL_SECRETS=""
if [ -n "$MAIL_USERNAME" ]; then
  MAIL_ENV="|SPRING_MAIL_HOST=smtp.gmail.com|SPRING_MAIL_PORT=587|SPRING_MAIL_USERNAME=$MAIL_USERNAME|SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true|SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=true|MAIL_FROM=ShikshaBlox <$MAIL_USERNAME>|MAIL_SKIP_TEST_ADDRESSES=true"
  MAIL_SECRETS=",SPRING_MAIL_PASSWORD=smtp-app-password:latest"
fi
if want api; then
  echo "== API"
  gcloud run deploy shikshablox-api --project "$P" --region "$R" --image "$IMG/api:$TAG" \
    --service-account "$API_SA" --allow-unauthenticated --port 8080 \
    --cpu 1 --memory 1Gi --min-instances 0 --max-instances 1 --cpu-throttling \
    --add-cloudsql-instances "$SQL" \
    --set-env-vars "^|^SPRING_PROFILES_ACTIVE=staging,docker|DB_URL=$JDBC|DB_APP_USER=sb_app|DB_OWNER_USER=sb_owner|DB_POOL_SIZE=4\
|STORAGE_PROVIDER=gcs|S3_PUBLIC_BUCKET=sb-stg-$N-public|S3_PRIVATE_BUCKET=sb-stg-$N-private\
|MEDIA_PUBLIC_BASE_URL=https://storage.googleapis.com/sb-stg-$N-public\
|SITE_REVALIDATE_URL=$SITE_URL/api/revalidate|ADMIN_BASE_URL=$ADMIN_URL\
|SEED_ENABLED=true|SEED_EXTRA_DOMAINS=moriah=$SITE_HOST,moriah=$MORIAH_DOMAIN,greenfield=$DEMO_HOST|SB_BASE_DOMAIN=shikshablox.app\
|SITE_PUBLIC_URLS=moriah=$MORIAH_URL,greenfield=$DEMO_URL\
|SB_UNSIGNED_CLIENT_IP_HOSTS=$UNSIGNED_HOSTS\
|SB_JOBS_IN_PROCESS=false|SB_JOBS_OIDC_AUDIENCE=$API_URL|SB_JOBS_OIDC_EMAIL=$SCHED_SA$MAIL_ENV" \
    --set-secrets "DB_APP_PASSWORD=db-app-password:latest,DB_OWNER_PASSWORD=db-owner-password:latest,JWT_SECRET=jwt-secret:latest,SB_DATA_KEY=sb-data-key:latest,SITE_REVALIDATE_SECRET=site-revalidate-secret:latest,SEED_PASSWORD=seed-password:latest,SB_PROXY_SECRET=$PROXY_SECRET:latest$MAIL_SECRETS" \
    --timeout 300 \
    --quiet
fi

# Moriah and Studio scale to zero when idle (min 1 cost ~Rs 1,150/month each, 2026-12-06).
# Cloud Scheduler job "sb-moriah-warm" opens Moriah's home page every 5 minutes so visitors rarely
# meet a cold start; idle time between requests is not billed.
if want site; then
  echo "== Site (Moriah)"
  gcloud run deploy moriah --project "$P" --region "$R" --image "$IMG/site:$TAG" \
    --service-account "$WEB_SA" --allow-unauthenticated --port 3000 \
    --cpu 1 --memory 1Gi --min-instances 0 --max-instances 3 \
    --set-env-vars "API_INTERNAL_URL=$API_URL,SB_BASE_DOMAIN=shikshablox.app,SB_SITE_PROTOCOL=https" \
    --set-secrets "SITE_REVALIDATE_SECRET=site-revalidate-secret:latest,SB_PROXY_SECRET=$PROXY_SECRET:latest" \
    --quiet
fi

# Greenfield Demo School (fictional) shown on shikshablox.com. Same site image; scales to zero when idle.
if want demo; then
  echo "== Site (Greenfield Demo School)"
  gcloud run deploy greenfield --project "$P" --region "$R" --image "$IMG/site:$TAG"     --service-account "$WEB_SA" --allow-unauthenticated --port 3000     --cpu 1 --memory 1Gi --min-instances 0 --max-instances 2     --set-env-vars "API_INTERNAL_URL=$API_URL,SB_BASE_DOMAIN=shikshablox.app,SB_SITE_PROTOCOL=https"     --set-secrets "SITE_REVALIDATE_SECRET=site-revalidate-secret:latest,SB_PROXY_SECRET=$PROXY_SECRET:latest"     --quiet
fi

# SB_SITE_URLS contains commas, so this env list uses "@" as its delimiter (gcloud ^@^ syntax).
if want studio; then
  echo "== Studio"
  gcloud run deploy shikshablox-studio --project "$P" --region "$R" --image "$IMG/admin:$TAG" \
    --service-account "$WEB_SA" --allow-unauthenticated --port 3000 \
    --cpu 1 --memory 1Gi --min-instances 0 --max-instances 3 \
    --set-env-vars "^@^API_INTERNAL_URL=$API_URL@SB_BASE_DOMAIN=shikshablox.app@SB_SITE_URLS=moriah=$MORIAH_URL,greenfield=$DEMO_URL" \
    --set-secrets "SB_PROXY_SECRET=$PROXY_SECRET:latest" \
    --quiet
fi

# Product website (apps/www): static pages, scales to zero when idle. Demo requests are forwarded
# to the API as the internal sb-sales tenant, so they land in that tenant's Studio enquiry inbox.
if want www; then
  echo "== Product website (www)"
  gcloud run deploy shikshablox-www --project "$P" --region "$R" --image "$IMG/www:$TAG" \
    --service-account "$WEB_SA" --allow-unauthenticated --port 3000 \
    --cpu 1 --memory 512Mi --min-instances 0 --max-instances 2 \
    --set-env-vars "API_INTERNAL_URL=$API_URL,SB_SALES_HOST=sb-sales.shikshablox.app" \
    --set-secrets "SB_PROXY_SECRET=$PROXY_SECRET:latest" \
    --quiet
fi

echo
echo "Website: $MORIAH_URL ($SITE_URL)"
echo "Demo:    $DEMO_URL"
echo "Studio:  $ADMIN_URL"
echo "API:     $API_URL"
echo "WWW:     $WWW_URL"
