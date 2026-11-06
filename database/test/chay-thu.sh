#!/usr/bin/env bash
# Tạo lại 6 database, chạy migration V1, V2 của từng service rồi chạy kiểm thử ràng buộc.
# Dùng với PostgreSQL 15+ (đã thử trên 16). Ví dụ:
#   PGHOST=localhost PGPORT=5432 PGPASSWORD=... ./test/chay-thu.sh
set -euo pipefail
cd "$(dirname "$0")/.."
DBS=(identity restaurant order payment flashsale notification)
for s in "${DBS[@]}"; do psql -U postgres -qc "DROP DATABASE IF EXISTS ${s}_db" >/dev/null; done
for s in "${DBS[@]}"; do psql -U postgres -qc "DROP ROLE IF EXISTS ${s}_svc" >/dev/null; done
psql -U postgres -v ON_ERROR_STOP=1 -q -f postgres-init/00-create-databases.sql
for s in "${DBS[@]}"; do
  for f in "${s}-service"/V*.sql; do
    PGPASSWORD="${s}_dev_pwd" psql -U "${s}_svc" -d "${s}_db" -v ON_ERROR_STOP=1 -q -f "$f" 2>&1 | grep -v "already exists, skipping" || true
  done
  echo "${s}_db: đã chạy migration"
done
psql -U postgres -v ON_ERROR_STOP=1 -q -f test/kiem-thu-rang-buoc.sql 2>&1 | sed -E 's/^psql:[^ ]+ NOTICE:  //'
