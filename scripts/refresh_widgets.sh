#!/usr/bin/env bash
# Refresh MIUI / HyperOS AppWidget provider metadata after upgrading FlymeLinkKeeper
set -euo pipefail
exec "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/install.sh" --refresh-widgets "$@"
