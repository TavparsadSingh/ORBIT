<#
.SYNOPSIS
  ORBIT Phase 4 — PostgreSQL backup/restore smoke test.

.DESCRIPTION
  Exercises pg_dump / pg_restore against a disposable PostgreSQL 17 container
  that is completely isolated from the ORBIT development database.

  The script:
    1. Creates an ephemeral PostgreSQL 17 container on a random high port.
    2. Applies the committed Flyway migrations (V1–V4) to build the schema.
    3. Inserts a small set of synthetic rows into every application table.
    4. Records per-table row counts.
    5. Takes a pg_dump custom-format backup to a temporary file.
    6. Creates a second (restore-target) database inside the same container.
    7. Restores the backup with pg_restore.
    8. Compares per-table row counts between the original and restored databases.
    9. Cleans up the container and temporary files, even on failure.

  Safety guarantees:
    - Container name uses a unique suffix; never matches "orbit-postgres".
    - Uses an isolated Docker network that does not overlap orbit-network.
    - Never references orbit-postgres-data volume or any existing ORBIT volume.
    - Never prints credentials, dump file contents, or secret-bearing env vars.
    - Cleanup runs in a finally block so resources are removed on success or failure.

.NOTES
  Prerequisites: Docker Engine accessible from this shell.
  Usage: pwsh scripts/postgres-backup-restore-smoke.ps1
#>

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

# ── Constants ──────────────────────────────────────────────────────────────────
$SUFFIX          = (Get-Date -Format 'yyyyMMddHHmmss') + '-' + (Get-Random -Maximum 9999).ToString('D4')
$CONTAINER_NAME  = "orbit-backup-smoke-$SUFFIX"
$NETWORK_NAME    = "orbit-backup-smoke-net-$SUFFIX"
$DB_NAME         = 'orbit_smoke_src'
$DB_RESTORE_NAME = 'orbit_smoke_dst'
$DB_USER         = 'smoke_user'
# Password is used only inside the disposable container and is never printed.
$DB_PASSWORD     = "smoke_$(Get-Random -Maximum 999999)"
$HOST_PORT       = 0   # Will be assigned dynamically
$IMAGE           = 'postgres:17-alpine'
$DUMP_FILE       = ''
$MIGRATION_DIR   = ''

# ── Application tables (matches committed V1 schema) ──────────────────────────
$APP_TABLES = @(
    'users', 'projects', 'services', 'deployments',
    'incidents', 'diagnoses', 'actions', 'approvals', 'audit_logs'
)

# ── Helper: Run psql inside the container ──────────────────────────────────────
function Invoke-Psql {
    param(
        [Parameter(Mandatory)][string]$Database,
        [Parameter(Mandatory)][string]$Sql
    )
    $result = docker exec $CONTAINER_NAME psql -U $DB_USER -d $Database -t -A -c $Sql 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "psql command failed (exit $LASTEXITCODE): $result"
    }
    return $result
}

# ── Helper: Wait for PostgreSQL readiness ──────────────────────────────────────
function Wait-PgReady {
    param([int]$TimeoutSeconds = 30)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $check = docker exec $CONTAINER_NAME pg_isready -U $DB_USER -d $DB_NAME 2>&1
        if ($LASTEXITCODE -eq 0) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "PostgreSQL in $CONTAINER_NAME did not become ready within ${TimeoutSeconds}s"
}

# ── Main ───────────────────────────────────────────────────────────────────────
$exitCode = 0
try {
    Write-Host '╔══════════════════════════════════════════════════════════════╗'
    Write-Host '║  ORBIT — PostgreSQL Backup/Restore Smoke Test              ║'
    Write-Host '╚══════════════════════════════════════════════════════════════╝'
    Write-Host ''

    # ── 0. Safety pre-checks ──────────────────────────────────────────────────
    Write-Host '[0/8] Safety pre-checks ...'

    # Refuse to run if the container name accidentally matches the dev DB.
    if ($CONTAINER_NAME -eq 'orbit-postgres') {
        throw 'SAFETY: Container name must never be orbit-postgres.'
    }
    # Verify Docker is available.
    docker info *>$null
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker Engine is not running or not accessible.'
    }

    # ── 1. Create isolated network and container ──────────────────────────────
    Write-Host "[1/8] Creating disposable container '$CONTAINER_NAME' ..."

    docker network create $NETWORK_NAME *>$null

    docker run -d `
        --name $CONTAINER_NAME `
        --network $NETWORK_NAME `
        -e POSTGRES_DB=$DB_NAME `
        -e POSTGRES_USER=$DB_USER `
        -e POSTGRES_PASSWORD=$DB_PASSWORD `
        -p "0:5432" `
        $IMAGE *>$null

    if ($LASTEXITCODE -ne 0) {
        throw "Failed to start container $CONTAINER_NAME"
    }

    # Discover the dynamically assigned host port.
    $HOST_PORT = docker port $CONTAINER_NAME 5432/tcp
    $HOST_PORT = ($HOST_PORT -split ':')[-1]
    Write-Host "  Container up on host port $HOST_PORT (name: $CONTAINER_NAME)"

    # Verify this container is NOT the ORBIT dev container.
    $containerId = (docker inspect --format '{{.Id}}' $CONTAINER_NAME 2>$null)
    $devContainerId = (docker inspect --format '{{.Id}}' 'orbit-postgres' 2>$null)
    if ($containerId -and $devContainerId -and ($containerId -eq $devContainerId)) {
        throw 'SAFETY: This container resolved to the same ID as orbit-postgres. Aborting.'
    }

    Wait-PgReady

    # ── 2. Apply migrations ───────────────────────────────────────────────────
    Write-Host '[2/8] Applying Flyway migrations (V1, V2, V4) ...'

    # Locate migration files relative to the script's directory.
    $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition
    $repoRoot  = Split-Path -Parent $scriptDir
    $MIGRATION_DIR = Join-Path $repoRoot 'backend/src/main/resources/db/migration'

    if (-not (Test-Path $MIGRATION_DIR)) {
        throw "Migration directory not found: $MIGRATION_DIR"
    }

    # Apply each committed migration in order.
    $migrations = @('V1__initial_schema.sql', 'V2__reconcile_entities.sql', 'V4__approval_action_fingerprint.sql')
    foreach ($mig in $migrations) {
        $migPath = Join-Path $MIGRATION_DIR $mig
        if (-not (Test-Path $migPath)) {
            throw "Migration file not found: $migPath"
        }
        $sql = Get-Content -Path $migPath -Raw
        # Copy to container and execute to avoid shell-escaping issues.
        docker cp $migPath "${CONTAINER_NAME}:/tmp/$mig" *>$null
        docker exec $CONTAINER_NAME psql -U $DB_USER -d $DB_NAME -f "/tmp/$mig" *>$null
        if ($LASTEXITCODE -ne 0) {
            throw "Migration $mig failed"
        }
        Write-Host "  Applied $mig"
    }

    # ── 3. Insert synthetic test data ─────────────────────────────────────────
    Write-Host '[3/8] Inserting synthetic test data ...'

    # UUIDs generated ahead of time for FK relationships.
    $insertSql = @"
-- Users
INSERT INTO users (id, username, password_hash, role, created_at, updated_at, active, must_change_credentials)
VALUES
  ('a0000000-0000-0000-0000-000000000001', 'smoketest_admin', 'hash_placeholder', 'ADMIN', NOW(), NOW(), true, false),
  ('a0000000-0000-0000-0000-000000000002', 'smoketest_op',    'hash_placeholder', 'OPERATOR', NOW(), NOW(), true, false);

-- Projects
INSERT INTO projects (id, name, description, created_at, updated_at)
VALUES
  ('b0000000-0000-0000-0000-000000000001', 'smoke-project', 'Smoke test project', NOW(), NOW());

-- Services
INSERT INTO services (id, project_id, name, namespace, workload_name, workload_kind, created_at, updated_at, status)
VALUES
  ('c0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001', 'smoke-svc-1', 'smoke-ns', 'smoke-deploy-1', 'Deployment', NOW(), NOW(), 'HEALTHY'),
  ('c0000000-0000-0000-0000-000000000002', 'b0000000-0000-0000-0000-000000000001', 'smoke-svc-2', 'smoke-ns', 'smoke-deploy-2', 'Deployment', NOW(), NOW(), 'DEGRADED');

-- Deployments
INSERT INTO deployments (id, service_id, revision, image, status, deployed_at, replicas, available_replicas)
VALUES
  ('d0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001', 1, 'smoke/app:v1', 'ACTIVE', NOW(), 2, 2);

-- Incidents
INSERT INTO incidents (id, project_id, service_id, source, description, status, detected_at, created_by, created_at, updated_at, incident_number)
VALUES
  ('e0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001', 'c0000000-0000-0000-0000-000000000001', 'MANUAL', 'Smoke test incident', 'INVESTIGATING', NOW(), 'a0000000-0000-0000-0000-000000000001', NOW(), NOW(), 'INC-SMOKE-001');

-- Diagnoses
INSERT INTO diagnoses (id, incident_id, category, summary, confidence, evidence_references, created_at)
VALUES
  ('f0000000-0000-0000-0000-000000000001', 'e0000000-0000-0000-0000-000000000001', 'CrashLoop', 'Pod crash loop detected', 0.92, '{"refs":["pod/status"]}', NOW());

-- Actions
INSERT INTO actions (id, incident_id, diagnosis_id, action_type, target_service_id, parameters, reason, risk_level, approval_required, status, created_at, policy_status)
VALUES
  ('10000000-0000-0000-0000-000000000001', 'e0000000-0000-0000-0000-000000000001', 'f0000000-0000-0000-0000-000000000001', 'RESTART', 'c0000000-0000-0000-0000-000000000001', '{}', 'Pod crash loop', 'LOW', true, 'PENDING_APPROVAL', NOW(), 'PASSED');

-- Approvals
INSERT INTO approvals (id, action_id, incident_id, requested_at, decision)
VALUES
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000001', 'e0000000-0000-0000-0000-000000000001', NOW(), 'PENDING');

-- Audit logs
INSERT INTO audit_logs (id, incident_id, action_id, user_id, event_type, event_data, created_at, label)
VALUES
  ('30000000-0000-0000-0000-000000000001', 'e0000000-0000-0000-0000-000000000001', NULL, 'a0000000-0000-0000-0000-000000000001', 'INCIDENT_CREATED', '{}', NOW(), 'Incident created'),
  ('30000000-0000-0000-0000-000000000002', 'e0000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000001', 'a0000000-0000-0000-0000-000000000001', 'RECOMMENDATION_CREATED', '{}', NOW(), 'Action recommended');
"@

    $insertFile = [System.IO.Path]::Combine([System.IO.Path]::GetTempPath(), "orbit-smoke-insert-$SUFFIX.sql")
    Set-Content -Path $insertFile -Value $insertSql -Encoding UTF8

    docker cp $insertFile "${CONTAINER_NAME}:/tmp/insert.sql" *>$null
    $insertResult = docker exec $CONTAINER_NAME psql -U $DB_USER -d $DB_NAME -f "/tmp/insert.sql" 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Insert failed: $insertResult"
    }
    Remove-Item -Path $insertFile -ErrorAction SilentlyContinue
    Write-Host '  Synthetic data inserted into all 9 application tables.'

    # ── 4. Record pre-backup row counts ───────────────────────────────────────
    Write-Host '[4/8] Recording pre-backup row counts ...'

    $preCounts = @{}
    foreach ($tbl in $APP_TABLES) {
        $count = Invoke-Psql -Database $DB_NAME -Sql "SELECT COUNT(*) FROM $tbl;"
        $preCounts[$tbl] = [int]($count.Trim())
        Write-Host "  $tbl : $($preCounts[$tbl])"
    }

    # ── 5. pg_dump ────────────────────────────────────────────────────────────
    Write-Host '[5/8] Running pg_dump (custom format) ...'

    $DUMP_FILE = [System.IO.Path]::Combine([System.IO.Path]::GetTempPath(), "orbit-smoke-dump-$SUFFIX.pgdump")
    # Dump inside the container to avoid needing a host pg_dump binary.
    $dumpResult = docker exec $CONTAINER_NAME pg_dump -U $DB_USER -d $DB_NAME -Fc -f "/tmp/backup.pgdump" 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "pg_dump failed: $dumpResult"
    }
    # Copy the dump file out for safety/cleanup tracking.
    docker cp "${CONTAINER_NAME}:/tmp/backup.pgdump" $DUMP_FILE *>$null
    $dumpSizeKB = [math]::Round((Get-Item $DUMP_FILE).Length / 1024, 1)
    Write-Host "  Backup created: $dumpSizeKB KB"

    # ── 6. Create restore-target database ─────────────────────────────────────
    Write-Host '[6/8] Creating restore-target database ...'

    Invoke-Psql -Database 'postgres' -Sql "CREATE DATABASE $DB_RESTORE_NAME OWNER $DB_USER;" | Out-Null
    Write-Host "  Database '$DB_RESTORE_NAME' created."

    # ── 7. pg_restore ─────────────────────────────────────────────────────────
    Write-Host '[7/8] Running pg_restore ...'

    $restoreResult = docker exec $CONTAINER_NAME pg_restore -U $DB_USER -d $DB_RESTORE_NAME "/tmp/backup.pgdump" 2>&1
    if ($LASTEXITCODE -ne 0) {
        # pg_restore exits non-zero for warnings (e.g., "role does not own").
        # Check if schema actually came through.
        $checkTable = Invoke-Psql -Database $DB_RESTORE_NAME -Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE';"
        $tableCount = [int]($checkTable.Trim())
        if ($tableCount -lt $APP_TABLES.Count) {
            throw "pg_restore failed and schema is incomplete ($tableCount tables found): $restoreResult"
        }
        Write-Host "  pg_restore completed with warnings (schema verified, $tableCount tables present)."
    } else {
        Write-Host '  pg_restore completed successfully.'
    }

    # ── 8. Compare row counts ─────────────────────────────────────────────────
    Write-Host '[8/8] Comparing row counts (source vs restored) ...'

    $allMatch = $true
    $postCounts = @{}
    foreach ($tbl in $APP_TABLES) {
        $count = Invoke-Psql -Database $DB_RESTORE_NAME -Sql "SELECT COUNT(*) FROM $tbl;"
        $postCounts[$tbl] = [int]($count.Trim())

        $status = if ($preCounts[$tbl] -eq $postCounts[$tbl]) { 'OK' } else { 'MISMATCH'; $allMatch = $false }
        Write-Host ("  {0,-20} source={1,-4} restored={2,-4} [{3}]" -f $tbl, $preCounts[$tbl], $postCounts[$tbl], $status)
    }

    Write-Host ''
    if ($allMatch) {
        Write-Host '  ✅ All row counts match. Backup/restore integrity verified.' -ForegroundColor Green
    } else {
        Write-Host '  ❌ Row count mismatch detected!' -ForegroundColor Red
        $exitCode = 1
    }

} catch {
    Write-Host ''
    Write-Host "  ❌ FATAL: $($_.Exception.Message)" -ForegroundColor Red
    $exitCode = 1
} finally {
    # ── Cleanup ───────────────────────────────────────────────────────────────
    Write-Host ''
    Write-Host '[Cleanup] Removing disposable resources ...'

    # Remove the container.
    if ($CONTAINER_NAME -and ($CONTAINER_NAME -ne 'orbit-postgres')) {
        docker rm -f $CONTAINER_NAME *>$null 2>$null
        Write-Host "  Container '$CONTAINER_NAME' removed."
    }

    # Remove the isolated network.
    if ($NETWORK_NAME) {
        docker network rm $NETWORK_NAME *>$null 2>$null
        Write-Host "  Network '$NETWORK_NAME' removed."
    }

    # Remove the dump file.
    if ($DUMP_FILE -and (Test-Path $DUMP_FILE)) {
        Remove-Item -Path $DUMP_FILE -Force -ErrorAction SilentlyContinue
        Write-Host '  Dump file removed.'
    }

    # Remove any leftover insert SQL file.
    $leftoverInsert = [System.IO.Path]::Combine([System.IO.Path]::GetTempPath(), "orbit-smoke-insert-$SUFFIX.sql")
    if (Test-Path $leftoverInsert) {
        Remove-Item -Path $leftoverInsert -Force -ErrorAction SilentlyContinue
    }

    Write-Host ''
    if ($exitCode -eq 0) {
        Write-Host '══ SMOKE TEST PASSED ══' -ForegroundColor Green
    } else {
        Write-Host '══ SMOKE TEST FAILED ══' -ForegroundColor Red
    }
}

exit $exitCode
