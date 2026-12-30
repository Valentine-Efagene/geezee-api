#!/usr/bin/env bash
# Runs SQL from standard input in one test database: sql.sh geezee_uat_1 <<< 'select 1'
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
[[ "${1:-}" =~ ^geezee_(uat(_[0-9]+)?|e2e)$ ]] || die "Not a test database: ${1:-none}"
psql_in "$1"
