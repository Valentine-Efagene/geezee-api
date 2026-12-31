#!/usr/bin/env bash
# npm run test:paystack: checks our payment code against the real Paystack, in test mode. No real money moves.
# Needs PAYSTACK_TEST_KEY=rk_test_... in api/.env.paystack-test, which git ignores.
set -euo pipefail
cd "$(dirname "$0")/.."
file=.env.paystack-test
if [[ -z "${PAYSTACK_TEST_KEY:-}" && -f "$file" ]]; then PAYSTACK_TEST_KEY="$(sed -n 's/^PAYSTACK_TEST_KEY=//p' "$file" | tr -d "\"'\r")"; fi
if [[ "${PAYSTACK_TEST_KEY:-}" != rk_test_?* ]]; then
  echo "❌ Put PAYSTACK_TEST_KEY=rk_test_... in api/$file. Only a restricted test key works here, never a live one." >&2
  exit 1
fi
export PAYSTACK_TEST_KEY
mvn -q test -Dtest=PaystackTestModeTest
