#!/usr/bin/env bash
# Daily copy of the friends database, run by violence-db-backup.timer as the postgres user.
# Keeps the last 14. Each file holds profile names, avatar ids, colours and who is friends with
# whom; no keys or passwords.
set -euo pipefail
umask 027
DIR=/var/backups/violence
FILE="$DIR/violence-$(date -u +%Y-%m-%d).dump"
pg_dump --format=custom --file="$FILE.part" violence
mv -f "$FILE.part" "$FILE"
ls -1t "$DIR"/violence-*.dump | tail -n +15 | xargs -r rm -f
