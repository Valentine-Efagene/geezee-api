#!/usr/bin/env bash
# Regenerate V14__seed_ng_localities.sql from GeoNames admin2Codes.txt (NG LGAs).
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${API_ROOT}/src/main/resources/db/migration/V14__seed_ng_localities.sql"
TMP="$(mktemp)"

curl -sSf -o "${TMP}" "https://download.geonames.org/export/dump/admin2Codes.txt"

python3 - "${TMP}" "${OUT}" <<'PY'
import sys

src, out_path = sys.argv[1], sys.argv[2]
rows = []
for line in open(src, encoding="utf-8"):
    if not line.startswith("NG."):
        continue
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 4:
        continue
    code, name, geoname_id = parts[0], parts[1].strip(), int(parts[3])
    _, admin1, _ = code.split(".")
    admin1 = admin1.zfill(2)
    safe = name.replace("'", "''")
    rows.append((admin1, safe, geoname_id))

rows.sort(key=lambda r: (r[0], r[1]))
lines = [
    f"-- {len(rows)} Nigeria LGAs from GeoNames admin2Codes.txt",
    "INSERT INTO geo_localities (id, subdivision_id, name, geoname_id, latitude, longitude)",
    "SELECT",
    "  'ng-loc-' || v.geoname_id::text,",
    "  s.id,",
    "  v.name,",
    "  v.geoname_id,",
    "  NULL,",
    "  NULL",
    "FROM (VALUES",
    ",\n".join(f"  ('{a}', '{n}', {gid})" for a, n, gid in rows),
    ") AS v(admin1_code, name, geoname_id)",
    "JOIN geo_subdivisions s",
    "  ON s.country_code = 'NG'",
    " AND lpad(s.geonames_admin_code, 2, '0') = v.admin1_code",
    "ON CONFLICT (subdivision_id, name) DO NOTHING;",
]
open(out_path, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(f"Wrote {len(rows)} LGAs -> {out_path}")
PY

rm -f "${TMP}"