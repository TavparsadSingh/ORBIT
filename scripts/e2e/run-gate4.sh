#!/usr/bin/env bash
# ORBIT Gate 4 End-to-End Acceptance Runner (Bash wrapper)

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
RUNNER_SCRIPT="$SCRIPT_DIR/gate4_acceptance.py"
REQUIREMENTS="$SCRIPT_DIR/requirements.txt"
VENV_DIR="$SCRIPT_DIR/.venv"

APPLY=false
NAMESPACE=""
VERBOSE=false

usage() {
    cat <<EOF
Usage: $0 [OPTIONS]

ORBIT Gate 4 End-to-End Acceptance Runner

OPTIONS:
    --apply         Run with real mutations (default: dry-run)
    --namespace NS  Custom test namespace (must not exist)
    -v, --verbose   Verbose output
    -h, --help      Show this help

EXAMPLES:
    $0                    # Dry run
    $0 --apply            # Full live execution
    $0 --apply -v         # Live with verbose output
EOF
}

while [[ $# -gt 0 ]]; do
    case $1 in
        --apply) APPLY=true; shift ;;
        --namespace) NAMESPACE="$2"; shift 2 ;;
        -v|--verbose) VERBOSE=true; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "Unknown option: $1"; usage; exit 1 ;;
    esac
done

# Check prerequisites
for cmd in python3 kubectl kind; do
    if ! command -v "$cmd" &>/dev/null; then
        echo "ERROR: Required command '$cmd' not found on PATH"
        exit 1
    fi
done

# Check Kind cluster
if ! kind get clusters 2>/dev/null | grep -qE '^(kind-orbit-cluster|orbit-cluster)$'; then
    echo "WARNING: Kind cluster 'kind-orbit-cluster' or 'orbit-cluster' not found"
    echo "Run scripts/setup-kind.ps1 first to create the cluster"
    exit 1
fi

# Create virtual environment if needed
if [[ ! -d "$VENV_DIR" ]]; then
    echo "Creating Python virtual environment..."
    python3 -m venv "$VENV_DIR"
fi

# Install dependencies
echo "Installing dependencies..."
"$VENV_DIR/bin/pip" install -q -r "$REQUIREMENTS"

# Build arguments
PY_ARGS=()
[[ "$APPLY" == true ]] && PY_ARGS+=(--apply)
[[ -n "$NAMESPACE" ]] && PY_ARGS+=(--namespace "$NAMESPACE")
[[ "$VERBOSE" == true ]] && PY_ARGS+=(-v)

echo "Running Gate 4 Acceptance Test..."
echo "Arguments: ${PY_ARGS[*]}"
echo

# Run the acceptance test
"$VENV_DIR/bin/python" "$RUNNER_SCRIPT" "${PY_ARGS[@]}"
EXIT_CODE=$?

if [[ $EXIT_CODE -eq 0 ]]; then
    echo -e "\n\033[32mGate 4 Acceptance: PASSED\033[0m"
else
    echo -e "\n\033[31mGate 4 Acceptance: FAILED (exit code $EXIT_CODE)\033[0m"
fi

exit $EXIT_CODE