#!/usr/bin/env pwsh
<#
.SYNOPSIS
    Runs the ORBIT Gate 4 End-to-End Acceptance test.

.DESCRIPTION
    This script sets up the Python environment and runs the gate4_acceptance.py runner.
    It handles virtual environment creation, dependency installation, and execution.

.PARAMETER Apply
    Run with real mutations (default is dry-run).

.PARAMETER Namespace
    Custom test namespace (must not exist).

.PARAMETER Verbose
    Enable verbose output.

.EXAMPLE
    pwsh scripts/e2e/run-gate4.ps1
    # Dry run

.EXAMPLE
    pwsh scripts/e2e/run-gate4.ps1 -Apply
    # Full live execution

.EXAMPLE
    pwsh scripts/e2e/run-gate4.ps1 -Apply -Namespace orbit-gate4-test -Verbose
    # Custom namespace with verbose output
#>

[CmdletBinding()]
param(
    [switch]$Apply,
    [string]$Namespace,
    [switch]$Verbose
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ScriptDir = Join-Path $RepoRoot "scripts/e2e"
$RunnerScript = Join-Path $ScriptDir "gate4_acceptance.py"
$Requirements = Join-Path $ScriptDir "requirements.txt"
$VenvDir = Join-Path $ScriptDir ".venv"

function Assert-Command {
    param([string]$Name)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "Required command '$Name' was not found on PATH."
    }
}

Assert-Command "python"
Assert-Command "kubectl"
Assert-Command "kind"

# Check Kind cluster
$clusters = @(& kind get clusters 2>$null)
if ($clusters -notcontains "kind-orbit-cluster" -and $clusters -notcontains "orbit-cluster") {
    Write-Warning "Kind cluster 'kind-orbit-cluster' or 'orbit-cluster' not found."
    Write-Host "Run scripts/setup-kind.ps1 first to create the cluster."
    exit 1
}

# Create virtual environment if needed
if (-not (Test-Path $VenvDir)) {
    Write-Host "Creating Python virtual environment..."
    python -m venv $VenvDir
}

# Install dependencies
Write-Host "Installing dependencies..."
& "$VenvDir/Scripts/pip" install -q -r $Requirements

# Build arguments
$pyArgs = @()
if ($Apply) { $pyArgs += "--apply" }
if ($Namespace) { $pyArgs += "--namespace", $Namespace }
if ($Verbose) { $pyArgs += "-v" }

# Run the acceptance test
Write-Host "Running Gate 4 Acceptance Test..."
Write-Host "Arguments: $pyArgs"
Write-Host ""

$exitCode = 0
try {
    & "$VenvDir/Scripts/python" $RunnerScript @pyArgs
    $exitCode = $LASTEXITCODE
} catch {
    Write-Error "Runner failed: $_"
    $exitCode = 1
}

# Report result
if ($exitCode -eq 0) {
    Write-Host "`n${Green}Gate 4 Acceptance: PASSED${Reset}"
} else {
    Write-Host "`n${Red}Gate 4 Acceptance: FAILED (exit code $exitCode)${Reset}"
}

exit $exitCode