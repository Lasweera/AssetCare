#!/usr/bin/env bash
# Replaces the database with a backup and puts its files back: ops/restore.sh <stamp> [directory]
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
: "${BACKUP_PASSPHRASE:?set BACKUP_PASSPHRASE}"
[ "${CONFIRM:-}" = restore ] || { echo "This overwrites the database and files. Rerun with CONFIRM=restore."; exit 1; }
compose=(docker compose -f compose.prod.yml --env-file "${ENV_FILE:-.env.prod}")
stamp=${1:?which backup stamp}
dir=${2:-backups}
open() { openssl enc -d -aes-256-cbc -pbkdf2 -pass env:BACKUP_PASSPHRASE < "$1"; }
# Fail on a wrong passphrase or damaged file before anything is destroyed.
open "$dir/db-$stamp.enc" > /dev/null
open "$dir/files-$stamp.enc" | tar -tf - > /dev/null
"${compose[@]}" stop api proxy
"${compose[@]}" up -d --wait postgres
"${compose[@]}" exec -T postgres dropdb -U assetcare --force assetcare
"${compose[@]}" exec -T postgres createdb -U assetcare assetcare
open "$dir/db-$stamp.enc" | "${compose[@]}" exec -T postgres pg_restore -U assetcare -d assetcare --exit-on-error
# Files added since the backup are left in place: no record points at them any more.
open "$dir/files-$stamp.enc" | "${compose[@]}" run --rm -T --no-deps --entrypoint tar api -C /data/uploads -xf -
"${compose[@]}" up -d --wait
