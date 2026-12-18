#!/usr/bin/env bash
# Encrypted copy of the database and uploaded files. Schedule daily, and copy the
# output to another machine: a backup on the same disk is not a backup.
# Keep BACKUP_PASSPHRASE and DATA_KEY somewhere else than the backups.
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
: "${BACKUP_PASSPHRASE:?set BACKUP_PASSPHRASE}"
compose=(docker compose -f compose.prod.yml --env-file "${ENV_FILE:-.env.prod}")
dir=${1:-backups}
stamp=$(date -u +%Y%m%dT%H%M%SZ)
seal() { openssl enc -aes-256-cbc -pbkdf2 -salt -pass env:BACKUP_PASSPHRASE; }
mkdir -p "$dir"
# Database first, so every document it lists is already among the files.
"${compose[@]}" exec -T postgres pg_dump -U assetcare -Fc assetcare | seal > "$dir/db-$stamp.enc.part"
"${compose[@]}" exec -T api tar -C /data/uploads -cf - . | seal > "$dir/files-$stamp.enc.part"
mv "$dir/db-$stamp.enc.part" "$dir/db-$stamp.enc"
mv "$dir/files-$stamp.enc.part" "$dir/files-$stamp.enc"
find "$dir" -name '*.enc' -mtime +"${KEEP_DAYS:-30}" -delete
echo "$stamp"
