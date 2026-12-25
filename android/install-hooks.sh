#!/usr/bin/env bash
# Installs the pre-push hook that runs check-all.sh. Run once per clone: bash android/install-hooks.sh
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
hook="$root/.git/hooks/pre-push"
cat > "$hook" <<'HOOK'
#!/usr/bin/env bash
exec bash "$(git rev-parse --show-toplevel)/android/check-all.sh"
HOOK
chmod +x "$hook"
echo "installed $hook"
