#!/usr/bin/env bash
set -euo pipefail

MODE="user"
RUN_SMOKE=true
RUN_JUNIT=false
BASE_URL="http://127.0.0.1:8080"
WAIT_SECONDS=90

POD_NAME="task-manager"
PG_CONTAINER="task-manager-postgres"
SPRING_CONTAINER="task-manager-spring"
DB_NAME="app_db"
DB_USER="postgres"

usage() {
    cat <<EOF
Usage: $(basename "$0") [OPTIONS]

Test the running Task Manager Podman pod.

Modes:
  (default)        Run live end-to-end HTTP + PostgreSQL smoke tests against the pod
  --junit          Run only the Maven/JUnit test suite inside the Spring container
  --all            Run both the live pod smoke tests and the in-container JUnit suite

Options:
  --user           Use rootless Podman (default)
  --system         Use rootful Podman via sudo
  --base-url URL   Base URL of the Spring app (default: $BASE_URL)
  --wait SECONDS   Max seconds to wait for Postgres/Spring readiness (default: $WAIT_SECONDS)
  -h, --help       Show this help message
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
        --junit)
            RUN_SMOKE=false
            RUN_JUNIT=true
            shift
            ;;
        --all)
            RUN_SMOKE=true
            RUN_JUNIT=true
            shift
            ;;
        --base-url)
            BASE_URL="${2:?Missing value for --base-url}"
            shift 2
            ;;
        --wait)
            WAIT_SECONDS="${2:?Missing value for --wait}"
            shift 2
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

for cmd in podman curl; do
    if ! command -v "$cmd" >/dev/null 2>&1; then
        echo "Error: required command '$cmd' not found in PATH." >&2
        exit 1
    fi
done

PODMAN=(podman)
if [[ "$MODE" == "system" ]]; then
    PODMAN=(sudo podman)
fi

pass() { echo "[PASS] $*"; }
info() { echo "[INFO] $*"; }
fail() { echo "[FAIL] $*" >&2; exit 1; }

require_container_running() {
    local name="$1"
    local state
    state="$("${PODMAN[@]}" inspect --format '{{.State.Running}}' "$name" 2>/dev/null || true)"
    if [[ "$state" != "true" ]]; then
        fail "Container '$name' is not running (state: ${state:-missing}). Start the pod first."
    fi
    pass "Container '$name' is running"
}

psql_query() {
    local sql="$1"
    "${PODMAN[@]}" exec "$PG_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc "$sql"
}

wait_for_postgres() {
    info "Waiting up to ${WAIT_SECONDS}s for PostgreSQL ($DB_NAME)..."
    local deadline=$((SECONDS + WAIT_SECONDS))
    while (( SECONDS < deadline )); do
        if "${PODMAN[@]}" exec "$PG_CONTAINER" pg_isready -h 127.0.0.1 -U "$DB_USER" -d "$DB_NAME" >/dev/null 2>&1; then
            pass "PostgreSQL is accepting TCP connections on 127.0.0.1:5432"
            return 0
        fi
        sleep 2
    done
    fail "Timed out waiting for PostgreSQL in container '$PG_CONTAINER'"
}

wait_for_spring() {
    info "Waiting up to ${WAIT_SECONDS}s for Spring Boot at $BASE_URL/tasks..."
    local deadline=$((SECONDS + WAIT_SECONDS))
    while (( SECONDS < deadline )); do
        local code
        code="$(curl -s -o /dev/null -w '%{http_code}' "$BASE_URL/tasks" || true)"
        if [[ "$code" == "200" ]]; then
            pass "Spring Boot responded with HTTP 200 at $BASE_URL/tasks"
            return 0
        fi
        sleep 2
    done
    fail "Timed out waiting for Spring Boot at $BASE_URL/tasks (check logs: journalctl --user -u task-manager-spring.service -n 50)"
}

TEST_PREFIX="pod-smoke-test-$$-$(date +%s)"
cleanup() {
    if [[ "$RUN_SMOKE" == true ]]; then
        "${PODMAN[@]}" exec "$PG_CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -q -c \
            "DELETE FROM tasks WHERE title LIKE '${TEST_PREFIX}%';" >/dev/null 2>&1 || true
    fi
}
trap cleanup EXIT

run_smoke_tests() {
    info "Checking pod '$POD_NAME' and containers..."
    local pod_status
    pod_status="$("${PODMAN[@]}" pod inspect --format '{{.State}}' "$POD_NAME" 2>/dev/null || true)"
    if [[ "$pod_status" != "Running" ]]; then
        fail "Pod '$POD_NAME' is not running (state: ${pod_status:-missing})."
    fi
    pass "Pod '$POD_NAME' is Running"

    require_container_running "$PG_CONTAINER"
    require_container_running "$SPRING_CONTAINER"

    wait_for_postgres
    wait_for_spring

    # 1. Verify schema exists in Postgres
    local tasks_table
    tasks_table="$(psql_query "SELECT to_regclass('public.tasks');")"
    if [[ "$tasks_table" != "tasks" ]]; then
        fail "Expected table 'tasks' in database '$DB_NAME', got '${tasks_table:-none}'."
    fi
    pass "Database table 'tasks' exists in '$DB_NAME'"

    local flyway_table
    flyway_table="$(psql_query "SELECT to_regclass('public.flyway_schema_history');")"
    if [[ "$flyway_table" == "flyway_schema_history" ]]; then
        local applied
        applied="$(psql_query "SELECT count(*) FROM flyway_schema_history WHERE success = true;")"
        pass "Flyway schema history found ($applied successful migration(s))"
    else
        info "Note: flyway_schema_history table not found (schema was not created by Flyway)"
    fi

    # 2. GET /tasks/new
    local new_form_body new_form_code
    new_form_body="$(mktemp)"
    new_form_code="$(curl -s -o "$new_form_body" -w '%{http_code}' "$BASE_URL/tasks/new")"
    [[ "$new_form_code" == "200" ]] || fail "GET /tasks/new returned HTTP $new_form_code"
    grep -q "New Task" "$new_form_body" || fail "GET /tasks/new did not render 'New Task'"
    rm -f "$new_form_body"
    pass "GET /tasks/new rendered form (HTTP 200)"

    # 3. POST /tasks (Create)
    local title_created="${TEST_PREFIX}-initial"
    local desc_created="Created by pod smoke test"
    local headers_file create_code
    headers_file="$(mktemp)"
    create_code="$(curl -s -D "$headers_file" -o /dev/null -w '%{http_code}' \
        -X POST "$BASE_URL/tasks" \
        --data-urlencode "title=$title_created" \
        --data-urlencode "description=$desc_created" \
        --data-urlencode "status=TODO")"
    [[ "$create_code" == "302" ]] || fail "POST /tasks returned HTTP $create_code (expected 302)"
    grep -iq '^location: .*/tasks' "$headers_file" || fail "POST /tasks did not redirect to /tasks"
    rm -f "$headers_file"
    pass "POST /tasks created task and redirected to /tasks (HTTP 302)"

    # 4. Verify persistence in Postgres and capture ID
    local task_id
    task_id="$(psql_query "SELECT id FROM tasks WHERE title = '$title_created' ORDER BY id DESC LIMIT 1;")"
    [[ -n "$task_id" ]] || fail "Created task '$title_created' was not found in PostgreSQL"
    pass "Created task persisted in PostgreSQL (id=$task_id)"

    # 5. GET /tasks shows the created task
    local list_body
    list_body="$(curl -fsS "$BASE_URL/tasks")"
    grep -q "$title_created" <<<"$list_body" || fail "GET /tasks did not render created task title"
    grep -q "$desc_created" <<<"$list_body" || fail "GET /tasks did not render created task description"
    pass "GET /tasks renders the created task"

    # 6. GET /tasks/{id}/edit
    local edit_body edit_code
    edit_body="$(mktemp)"
    edit_code="$(curl -s -o "$edit_body" -w '%{http_code}' "$BASE_URL/tasks/$task_id/edit")"
    [[ "$edit_code" == "200" ]] || fail "GET /tasks/$task_id/edit returned HTTP $edit_code"
    grep -q "Edit Task" "$edit_body" || fail "GET /tasks/$task_id/edit did not render 'Edit Task'"
    grep -q "$title_created" "$edit_body" || fail "GET /tasks/$task_id/edit did not pre-fill task title"
    rm -f "$edit_body"
    pass "GET /tasks/$task_id/edit rendered pre-filled edit form (HTTP 200)"

    # 7. POST /tasks/{id} (Update with blank description -> NULL, status -> DONE)
    local title_updated="${TEST_PREFIX}-updated"
    local update_code
    update_code="$(curl -s -o /dev/null -w '%{http_code}' \
        -X POST "$BASE_URL/tasks/$task_id" \
        --data-urlencode "title=$title_updated" \
        --data-urlencode "description=   " \
        --data-urlencode "status=DONE")"
    [[ "$update_code" == "302" ]] || fail "POST /tasks/$task_id returned HTTP $update_code (expected 302)"

    local db_row
    db_row="$(psql_query "SELECT title || '|' || coalesce(description, '<NULL>') || '|' || status FROM tasks WHERE id = $task_id;")"
    [[ "$db_row" == "${title_updated}|<NULL>|DONE" ]] || fail "Unexpected updated row in Postgres: '$db_row'"
    pass "POST /tasks/$task_id updated row in PostgreSQL (status=DONE, blank description -> NULL)"

    list_body="$(curl -fsS "$BASE_URL/tasks?status=DONE")"
    grep -q "$title_updated" <<<"$list_body" || fail "GET /tasks?status=DONE did not render updated task title"
    pass "GET /tasks?status=DONE renders the updated task"

    # 8. POST /tasks/{id}/delete
    local delete_code
    delete_code="$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/tasks/$task_id/delete")"
    [[ "$delete_code" == "302" ]] || fail "POST /tasks/$task_id/delete returned HTTP $delete_code (expected 302)"

    local remaining
    remaining="$(psql_query "SELECT count(*) FROM tasks WHERE id = $task_id;")"
    [[ "$remaining" == "0" ]] || fail "Task id=$task_id still exists in PostgreSQL after delete"
    pass "POST /tasks/$task_id/delete removed task from PostgreSQL"
}

run_junit_in_pod() {
    require_container_running "$SPRING_CONTAINER"
    info "Running Maven JUnit test suite inside container '$SPRING_CONTAINER'..."
    "${PODMAN[@]}" exec "$SPRING_CONTAINER" mvn test
    pass "In-container JUnit test suite passed"
}

if [[ "$RUN_SMOKE" == true ]]; then
    run_smoke_tests
fi

if [[ "$RUN_JUNIT" == true ]]; then
    run_junit_in_pod
fi

echo ""
echo "All requested pod tests passed."
