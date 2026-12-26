#!/usr/bin/env bash
set -euo pipefail

# OddShot multi-agent sync briefing helper for [Antigravity] & [Claude Code].
# Usage:
#   ./.ai/sync.sh status   # Show git state, latest commits, active owner & OPEN handoff messages
#   ./.ai/sync.sh pull     # Safely fetch & check if origin/main has new commits from the other agent
#   ./.ai/sync.sh verify   # Run unit tests + debug APK build

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

cmd="${1:-status}"

case "$cmd" in
  status)
    echo "=== GIT STATUS ==="
    git branch --show-current
    git status -s || true
    echo
    echo "=== RECENT COMMITS ==="
    git log -n 6 --oneline
    echo
    echo "=== ACTIVE STATE (.ai/STATE.md) ==="
    sed -n '1,30p' .ai/STATE.md
    echo
    echo "=== OPEN HANDOFF MESSAGES (.ai/HANDOFF.md) ==="
    awk '/^## \[MSG-/{hdr=$0; buf=$0"\n"; in_msg=1; next} in_msg{buf=buf$0"\n"; if ($0 ~ /^\- \*\*Status:\*\* OPEN/) {print hdr; print $0; in_msg=0}}' .ai/HANDOFF.md || true
    echo
    echo "Next: read .ai/HANDOFF.md (full) & .ai/DECISIONS.md before editing."
    ;;
  pull)
    git fetch origin
    LOCAL="$(git rev-parse HEAD)"
    REMOTE="$(git rev-parse origin/main 2>/dev/null || echo "$LOCAL")"
    if [ "$LOCAL" != "$REMOTE" ]; then
      echo "Updates available on origin/main:"
      git log --oneline "$LOCAL..$REMOTE"
      echo "Run: git pull --rebase origin main"
    else
      echo "Already up to date with origin/main ($LOCAL)."
    fi
    ;;
  verify)
    gradle --no-daemon testDebugUnitTest assembleDebug
    ;;
  *)
    echo "Usage: ./.ai/sync.sh [status|pull|verify]"
    exit 1
    ;;
esac
