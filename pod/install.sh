#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
MODE="user"

usage() {
    cat <<EOF
Usage: $(basename "$0") [--user | --system]

Install Podman Quadlet unit files from ./pod into the systemd Quadlet directory.

Options:
  --user    Install for rootless Podman in \${XDG_CONFIG_HOME:-\$HOME/.config}/containers/systemd (default)
  --system  Install for rootful Podman in /etc/containers/systemd (requires root)
  -h, --help Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --user)
            MODE="user"
            shift
            ;;
        --system)
            MODE="system"
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 1
            ;;
    esac
done

if [[ "$MODE" == "user" ]]; then
    TARGET_DIR="${XDG_CONFIG_HOME:-$HOME/.config}/containers/systemd"
    SYSTEMCTL_CMD="systemctl --user"
    QUADLET_ARGS=("-user" "-dryrun")
else
    TARGET_DIR="/etc/containers/systemd"
    SYSTEMCTL_CMD="sudo systemctl"
    QUADLET_ARGS=("-dryrun")
    if [[ $EUID -ne 0 ]]; then
        echo "Error: --system requires root privileges (re-run with sudo)." >&2
        exit 1
    fi
fi

shopt -s nullglob
UNIT_FILES=(
    "$SCRIPT_DIR"/*.pod
    "$SCRIPT_DIR"/*.container
    "$SCRIPT_DIR"/*.volume
    "$SCRIPT_DIR"/*.network
)
shopt -u nullglob

if [[ ${#UNIT_FILES[@]} -eq 0 ]]; then
    echo "Error: No Quadlet unit files found in $SCRIPT_DIR" >&2
    exit 1
fi

mkdir -p "$TARGET_DIR"

echo "Installing Quadlet unit files to $TARGET_DIR:"
for file in "${UNIT_FILES[@]}"; do
    install -m 0644 "$file" "$TARGET_DIR/$(basename "$file")"
    echo "  - $(basename "$file")"
done

if [[ -x /usr/libexec/podman/quadlet ]]; then
    echo ""
    echo "Validating installed Quadlet units..."
    QUADLET_UNIT_DIRS="$TARGET_DIR" /usr/libexec/podman/quadlet "${QUADLET_ARGS[@]}" >/dev/null
    echo "Validation passed."
fi

cat <<EOF

Done. Next steps:
  $SYSTEMCTL_CMD daemon-reload
  $SYSTEMCTL_CMD start task-manager-pod.service

Check status and logs:
  $SYSTEMCTL_CMD status task-manager-pod.service task-manager-postgres.service task-manager-spring.service
  journalctl $( [[ "$MODE" == "user" ]] && echo "--user " )-u task-manager-spring.service -f
EOF
