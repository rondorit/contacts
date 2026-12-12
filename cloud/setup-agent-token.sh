#!/usr/bin/env bash
# One-time setup (run in Google Cloud Shell): lets the Cloud Functions sign the sign-in tokens of
# monitoring agents that connect with a code (function agentJoin -> createCustomToken).
# Grants the functions' own service account the "Service Account Token Creator" role on itself only.
set -euo pipefail
PROJECT=bekis-e82cd
gcloud config set project "$PROJECT" >/dev/null
NUM=$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')
# the account agentJoin runs as (2nd gen functions: the Cloud Run service's account)
SA=$(gcloud run services describe agentjoin --region=europe-west1 --format='value(spec.template.spec.serviceAccountName)' 2>/dev/null || true)
SA=${SA:-$NUM-compute@developer.gserviceaccount.com}
echo "Service account: $SA"
gcloud services enable iamcredentials.googleapis.com >/dev/null
gcloud iam service-accounts add-iam-policy-binding "$SA" \
  --member="serviceAccount:$SA" --role=roles/iam.serviceAccountTokenCreator --quiet >/dev/null
echo "Done. Agents can now connect with a code (it may take a minute or two to take effect)."
