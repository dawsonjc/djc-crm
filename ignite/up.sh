#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
export CRM_IGNITE_VOLUME="${CRM_IGNITE_VOLUME:-djc-crm-ignite-data}"
for volume in "$CRM_IGNITE_VOLUME" "$CRM_IGNITE_VOLUME-admin" "$CRM_IGNITE_VOLUME-app"; do
  docker volume create "$volume" >/dev/null
done
exec docker compose -f docker-compose.yml -f docker-compose.ignite.yml up -d --build "$@"
