#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

APP_DIR="${APP_DIR:-/opt/task-manager}"
ENV_DIR="${ENV_DIR:-/etc/task-manager}"
QUADLET_DIR="${QUADLET_DIR:-/etc/containers/systemd}"

JAR_PATH=""
DB_PASSWORD=""
START_POD=true

usage() {
    cat <<EOF
Usage: $(basename "$0") [OPTIONS]

Install Task Manager JAR and Podman Quadlet units inside an LXC container,
reload systemd, and start the pod.

Options:
  --jar PATH          Path to the Spring Boot fat JAR (default: auto-detected from deploy/app.jar, ../app.jar, or ../target/*.jar)
  --password SECRET   PostgreSQL password to write if $ENV_DIR/env does not exist yet (default: random 48-char hex)
  --no-start          Install files and validate Quadlets without running systemctl daemon-reload / start
  -h, --help          Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --jar)
            JAR_PATH="${2:?Missing value for --jar}"
            shift 2
            ;;
        --password)
            DB_PASSWORD="${2:?Missing value for --password}"
            shift 2
            ;;
        --no-start)
            START_POD=false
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

if [[ "$START_POD" == true && $EUID -ne 0 ]]; then
    echo "Error: run this script as root inside the LXC container (e.g. sudo ./deploy/setup.sh)." >&2
    exit 1
fi

if [[ "$START_POD" == true ]]; then
    for cmd in podman systemctl; do
        if ! command -v "$cmd" >/dev/null 2>&1; then
            echo "Error: required command '$cmd' not found. Install Podman first:" >&2
            echo "  apt-get update && apt-get install -y podman fuse-overlayfs slirp4netns uidmap netavark aardvark-dns" >&2
            exit 1
        fi
    done
fi

find_jar() {
    if [[ -n "$JAR_PATH" ]]; then
        [[ -f "$JAR_PATH" ]] || { echo "Error: JAR not found at '$JAR_PATH'" >&2; exit 1; }
        echo "$JAR_PATH"
        return 0
    fi

    if [[ -f "$SCRIPT_DIR/app.jar" ]]; then
        echo "$SCRIPT_DIR/app.jar"
        return 0
    fi

    if [[ -f "$SCRIPT_DIR/../app.jar" ]]; then
        echo "$SCRIPT_DIR/../app.jar"
        return 0
    fi

    shopt -s nullglob
    local candidates=("$SCRIPT_DIR"/../target/*.jar)
    shopt -u nullglob
    for candidate in "${candidates[@]}"; do
        if [[ "$candidate" != *.original ]]; then
            echo "$candidate"
            return 0
        fi
    done

    echo "Error: could not find app.jar in $SCRIPT_DIR, $SCRIPT_DIR/.., or $SCRIPT_DIR/../target/." >&2
    echo "Build it first with './mvnw clean package -DskipTests' or pass '--jar PATH'." >&2
    exit 1
}

generate_password() {
    if command -v openssl >/dev/null 2>&1; then
        openssl rand -hex 24
    else
        LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 32
    fi
}

RESOLVED_JAR="$(find_jar)"

shopt -s nullglob
UNIT_FILES=(
    "$SCRIPT_DIR"/*.pod
    "$SCRIPT_DIR"/*.container
    "$SCRIPT_DIR"/*.volume
    "$SCRIPT_DIR"/*.network
)
shopt -u nullglob

if [[ ${#UNIT_FILES[@]} -eq 0 ]]; then
    echo "Error: no Quadlet unit files found in $SCRIPT_DIR" >&2
    exit 1
fi

mkdir -p "$APP_DIR" "$ENV_DIR" "$QUADLET_DIR"

echo "Installing application JAR to $APP_DIR/app.jar..."
install -m 0644 "$RESOLVED_JAR" "$APP_DIR/app.jar"

echo "Installing Quadlet unit files to $QUADLET_DIR:"
for file in "${UNIT_FILES[@]}"; do
    install -m 0644 "$file" "$QUADLET_DIR/$(basename "$file")"
    echo "  - $(basename "$file")"
done

ENV_FILE="$ENV_DIR/env"
if [[ ! -f "$ENV_FILE" ]]; then
    if [[ -z "$DB_PASSWORD" ]]; then
        DB_PASSWORD="$(generate_password)"
    fi
    umask 077
    cat >"$ENV_FILE" <<EOF
POSTGRES_DB=app_db
POSTGRES_USER=postgres
POSTGRES_PASSWORD=$DB_PASSWORD
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/app_db
SPRING_DATASOURCE_USERNAME=postgres
SPRING_DATASOURCE_PASSWORD=$DB_PASSWORD
EOF
    chmod 0600 "$ENV_FILE"
    echo "Created environment file at $ENV_FILE (mode 0600)."
else
    echo "Keeping existing environment file at $ENV_FILE."
fi

if [[ -x /usr/libexec/podman/quadlet ]]; then
    echo "Validating installed Quadlet units..."
    QUADLET_UNIT_DIRS="$QUADLET_DIR" /usr/libexec/podman/quadlet -dryrun >/dev/null
    echo "Quadlet validation passed."
fi

if [[ "$START_POD" == true ]]; then
    echo "Reloading systemd daemon..."
    systemctl daemon-reload

    echo "Starting task-manager-pod.service (first run may take a minute while images pull)..."
    systemctl restart task-manager-pod.service

    echo ""
    systemctl --no-pager status \
        task-manager-pod.service \
        task-manager-postgres.service \
        task-manager-spring.service || true

    echo ""
    echo "Task Manager pod started. View logs with:"
    echo "  journalctl -u task-manager-spring.service -u task-manager-postgres.service -f"
else
    echo ""
    echo "Files installed (--no-start). Run on the LXC container to start:"
    echo "  systemctl daemon-reload"
    echo "  systemctl start task-manager-pod.service"
fi
