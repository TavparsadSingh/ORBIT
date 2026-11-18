# ============================================================
#  start-orbit.ps1  —  ORBIT One-Command Launcher
#  Starts all 3 services and health-checks before printing the
#  ready URL. Run from the ORBIT repo root.
# ============================================================
#  Services:
#    AI Service   → http://localhost:8000  (Python FastAPI + LangGraph)
#    Backend      → http://localhost:8080  (Spring Boot + H2)
#    Frontend     → http://localhost:5173  (React Vite dev server)
# ============================================================

param(
    [switch]$NoOpen   # Pass -NoOpen to skip browser launch
)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot

function Write-Step([string]$msg) {
    Write-Host ""
    Write-Host "▶  $msg" -ForegroundColor Cyan
}

function Write-Ok([string]$msg) {
    Write-Host "✓  $msg" -ForegroundColor Green
}

function Write-Fail([string]$msg) {
    Write-Host "✗  $msg" -ForegroundColor Red
}

function Wait-ForHealth([string]$url, [string]$name, [int]$TimeoutSec = 60) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    Write-Host "   Waiting for $name at $url ..." -NoNewline
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 5 -ErrorAction SilentlyContinue
            if ($r.StatusCode -eq 200) {
                Write-Host " ready!" -ForegroundColor Green
                return $true
            }
        } catch {}
        Write-Host "." -NoNewline
        Start-Sleep -Seconds 2
    }
    Write-Host " TIMED OUT" -ForegroundColor Red
    return $false
}

# ------------------------------------------------------------------
# 0. Prerequisite checks
# ------------------------------------------------------------------
Write-Step "Checking prerequisites..."

$aiServiceDir = Join-Path $Root "ai-service"
$venvPython   = Join-Path $aiServiceDir ".venv\Scripts\python.exe"
if (Test-Path $venvPython) {
    $pythonExe = $venvPython
} else {
    $pythonExe = "python"
}

# Prerequisite version checks — temporarily relax error preference so that
# tools like `java -version` (which write to stderr) don't throw NativeCommandError
$savedEAP = $ErrorActionPreference
$ErrorActionPreference = "SilentlyContinue"

# Python (prefer the project venv so the demo does not depend on manual activation)
$pyOut = & $pythonExe --version 2>&1
if ($LASTEXITCODE -eq 0) {
    if (Test-Path $venvPython) {
        Write-Ok "Python: $pyOut (project venv: ai-service\.venv)"
    } else {
        Write-Ok "Python: $pyOut (system python — no ai-service\.venv found)"
    }
} else {
    $ErrorActionPreference = $savedEAP
    Write-Fail "Python not found. Install Python 3.10+, or create ai-service\.venv with dependencies installed."
    exit 1
}

# Java — `java -version` writes to stderr; route through cmd to capture it cleanly
$javaOut = cmd /c "java -version 2>&1"
if ($LASTEXITCODE -eq 0) {
    $javaVer = ($javaOut -split "`n")[0].Trim()
    Write-Ok "Java: $javaVer"
} else {
    $ErrorActionPreference = $savedEAP
    Write-Fail "Java not found. Install Java 21+ and ensure it is on PATH."
    exit 1
}

# Node
$nodeOut = & node --version 2>&1
if ($LASTEXITCODE -eq 0) {
    Write-Ok "Node: $nodeOut"
} else {
    $ErrorActionPreference = $savedEAP
    Write-Fail "Node.js not found. Install Node 18+ and ensure it is on PATH."
    exit 1
}

$ErrorActionPreference = $savedEAP

# Ollama Local LLM (Non-blocking pre-flight)
$ollamaReady = $false
try {
    $ollamaTags = Invoke-RestMethod -Uri "http://127.0.0.1:11434/api/tags" -TimeoutSec 3 -ErrorAction Stop
    $modelNames = $ollamaTags.models | ForEach-Object { $_.name }
    if ($modelNames -contains "qwen2.5-coder:7b" -or ($modelNames | Where-Object { $_ -like "qwen2.5-coder:7b*" })) {
        Write-Ok "Ollama: 127.0.0.1:11434 reachable (model: qwen2.5-coder:7b loaded)"
        $ollamaReady = $true
    } else {
        Write-Host "⚠  Ollama reachable on :11434, but 'qwen2.5-coder:7b' not listed. Run: ollama pull qwen2.5-coder:7b" -ForegroundColor Yellow
    }
} catch {
    Write-Host "ℹ  Ollama not detected on :11434. AI service will operate using deterministic fallback rules." -ForegroundColor DarkGray
}

# ------------------------------------------------------------------
# 1. Start AI Service (Python FastAPI + LangGraph) on :8000
# ------------------------------------------------------------------
Write-Step "Starting AI Service (FastAPI + LangGraph) on :8000 ..."

if (-not (Test-Path $aiServiceDir)) {
    Write-Fail "ai-service/ directory not found at $aiServiceDir"
    exit 1
}

$aiJob = Start-Job -Name "orbit-ai" -ScriptBlock {
    param($dir, $python)
    Set-Location $dir
    & $python -m uvicorn app.main:app --host 0.0.0.0 --port 8000 2>&1
} -ArgumentList $aiServiceDir, $pythonExe

Write-Ok "AI service process started (Job ID: $($aiJob.Id), interpreter: $pythonExe)"

# ------------------------------------------------------------------
# 2. Start Spring Boot Backend on :8080
# ------------------------------------------------------------------
Write-Step "Starting Spring Boot Backend on :8080 ..."

$backendDir = Join-Path $Root "backend"
if (-not (Test-Path $backendDir)) {
    Write-Fail "backend/ directory not found at $backendDir"
    exit 1
}

$backendJob = Start-Job -Name "orbit-backend" -ScriptBlock {
    param($dir)
    Set-Location $dir
    & mvn spring-boot:run -q 2>&1
} -ArgumentList $backendDir

Write-Ok "Backend process started (Job ID: $($backendJob.Id))"

# ------------------------------------------------------------------
# 3. Start React Frontend (Vite dev server) on :5173
# ------------------------------------------------------------------
Write-Step "Starting React Frontend (Vite) on :5173 ..."

$frontendDir = Join-Path $Root "frontend"
if (-not (Test-Path $frontendDir)) {
    Write-Fail "frontend/ directory not found at $frontendDir"
    exit 1
}

$frontendJob = Start-Job -Name "orbit-frontend" -ScriptBlock {
    param($dir)
    Set-Location $dir
    & npm run dev 2>&1
} -ArgumentList $frontendDir

Write-Ok "Frontend process started (Job ID: $($frontendJob.Id))"

# ------------------------------------------------------------------
# 4. Health-check all 3 services
# ------------------------------------------------------------------
Write-Step "Health-checking all services (up to 90 seconds each) ..."

$aiOk       = Wait-ForHealth "http://127.0.0.1:8000/ai/v1/health"       "AI Service"  90
$backendOk  = Wait-ForHealth "http://127.0.0.1:8080/api/v1/health"      "Backend"     120
$frontendOk = Wait-ForHealth "http://127.0.0.1:5173"                     "Frontend"    60

# ------------------------------------------------------------------
# 5. Summary
# ------------------------------------------------------------------
Write-Host ""
Write-Host "============================================================" -ForegroundColor DarkGray
Write-Host "  ORBIT SYSTEM STATUS" -ForegroundColor White
Write-Host "============================================================" -ForegroundColor DarkGray

function Show-Status([bool]$ok, [string]$name, [string]$url) {
    $icon   = if ($ok) { "✓" } else { "✗" }
    $colour = if ($ok) { "Green" } else { "Red" }
    Write-Host "  $icon  $name  →  $url" -ForegroundColor $colour
}

Show-Status $aiOk      "AI Service (FastAPI + LangGraph)" "http://localhost:8000/ai/v1/health"
Show-Status $backendOk "Backend    (Spring Boot + H2)    " "http://localhost:8080/api/v1/health"
Show-Status $frontendOk "Frontend   (React + Vite)       " "http://localhost:5173"
if ($ollamaReady) {
    Show-Status $true "Ollama LLM (qwen2.5-coder:7b)    " "http://localhost:11434"
} else {
    Write-Host "  ℹ  Ollama LLM (qwen2.5-coder:7b)     →  Offline (using rule fallback)" -ForegroundColor DarkGray
}

Write-Host "============================================================" -ForegroundColor DarkGray

if ($aiOk -and $backendOk -and $frontendOk) {
    Write-Host ""
    Write-Host "  🚀  ORBIT is ready!  Open: http://localhost:5173" -ForegroundColor Yellow
    Write-Host "  Default credentials:  operator / orbit" -ForegroundColor DarkGray
    Write-Host "  (You will be prompted to rotate credentials on first login)" -ForegroundColor DarkGray
    Write-Host ""
    if (-not $NoOpen) {
        Start-Process "http://localhost:5173"
    }
} else {
    Write-Host ""
    Write-Host "  ⚠  One or more services failed to start." -ForegroundColor Yellow
    Write-Host "  Check job output: Receive-Job -Name 'orbit-ai','orbit-backend','orbit-frontend'" -ForegroundColor DarkGray
    Write-Host ""
}

Write-Host "  To stop all services, run:  stop-orbit.ps1" -ForegroundColor DarkGray
Write-Host "  Job names: orbit-ai, orbit-backend, orbit-frontend" -ForegroundColor DarkGray
Write-Host ""
