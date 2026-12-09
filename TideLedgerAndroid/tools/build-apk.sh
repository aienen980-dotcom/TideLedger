#!/usr/bin/env bash
# Use the same reproducible packaging/signing path on desktop and proot.
set -euo pipefail
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
exec bash "$root/build.sh" "$@"
