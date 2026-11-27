#!/usr/bin/env pwsh
<#
.SYNOPSIS
    One-command ORBIT live Kubernetes bring-up on Kind.

.DESCRIPTION
    1. Creates the "orbit-cluster" Kind cluster from infrastructure/kind/kind-config.yaml
       (idempotent: reuses an existing cluster).
    2. Builds and loads the four ORBIT demo microservice images.
    3. Applies the orbit-demo namespace, least-privilege RBAC, and workloads.
    4. Seeds a second deployment revision on orders-service so
       `kubectl rollout history deployment/orders-service` has >= 2 revisions
       for the rollback_deployment controlled tool.

.PARAMETER SkipBuild
    Reuse images already loaded into the Kind cluster.

.PARAMETER ClusterName
    Kind cluster name. Defaults to orbit-cluster.

.EXAMPLE
    pwsh ./scripts/setup-kind.ps1
#>
[CmdletBinding()]
param(
    [string]$ClusterName = "orbit-cluster",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"

$RepoRoot = Split-Path -Parent $PSScriptRoot
$KindConfig = Join-Path $RepoRoot "infrastructure/kind/kind-config.yaml"
$NamespaceManifest = Join-Path $RepoRoot "infrastructure/k8s/namespace.yaml"
$RbacManifest = Join-Path $RepoRoot "infrastructure/k8s/rbac.yaml"
$DeploymentsManifest = Join-Path $RepoRoot "infrastructure/k8s/deployments.yaml"

$Images = [ordered]@{
    "orders-service"    = "orbit/orders-service:v1.0.0"
    "payments-service"  = "orbit/payments-service:v1.0.0"
    "inventory-service" = "orbit/inventory-service:v1.0.0"
    "weather-service"   = "orbit/weather-service:v1.0.0"
}

function Assert-Command {
    param([string]$Name)
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        throw "Required command '$Name' was not found on PATH."
    }
}

function Invoke-Checked {
    param(
        [string]$Label,
        [scriptblock]$Command
    )
    Write-Host "==> $Label"
    & $Command
    if ($LASTEXITCODE -ne 0) {
        throw "$Label failed with exit code $LASTEXITCODE."
    }
}

Assert-Command "docker"
Assert-Command "kind"
Assert-Command "kubectl"

if (-not (Test-Path $KindConfig)) {
    throw "Kind config not found: $KindConfig"
}
foreach ($manifest in @($NamespaceManifest, $RbacManifest, $DeploymentsManifest)) {
    if (-not (Test-Path $manifest)) {
        throw "Manifest not found: $manifest"
    }
}

$prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"; $existingClusters = @(& kind get clusters 2>$null); $ErrorActionPreference = $prevEap
if ($LASTEXITCODE -ne 0) {
    throw "Unable to list Kind clusters. Is Docker running?"
}

if ($existingClusters -contains $ClusterName) {
    Write-Host "==> Kind cluster '$ClusterName' already exists; reusing it."
} else {
    Invoke-Checked "Creating Kind cluster '$ClusterName'" {
        kind create cluster --name $ClusterName --config $KindConfig --wait 120s
    }
}

if (-not $SkipBuild) {
    foreach ($service in $Images.Keys) {
        $image = $Images[$service]
        $context = Join-Path $RepoRoot "services/$service"
        Invoke-Checked "Building $image" {
            docker build --tag $image $context
        }
        Invoke-Checked "Loading $image into '$ClusterName'" {
            kind load docker-image $image --name $ClusterName
        }
    }
} else {
    Write-Host "==> -SkipBuild set; reusing images already present in the cluster."
}

Invoke-Checked "Applying orbit-demo namespace" {
    kubectl apply -f $NamespaceManifest
}
Invoke-Checked "Applying least-privilege RBAC" {
    kubectl apply -f $RbacManifest
}
Invoke-Checked "Applying demo workloads" {
    kubectl apply -f $DeploymentsManifest
}

foreach ($deployment in $Images.Keys) {
    Invoke-Checked "Waiting for deployment/$deployment" {
        kubectl -n orbit-demo rollout status "deployment/$deployment" --timeout=180s
    }
}

# Revision 2: a real spec change so rollout undo has a target.
Invoke-Checked "Seeding orders-service revision v1.0.1" {
    kubectl -n orbit-demo set env deployment/orders-service RELEASE_TAG=v1.0.1
}
Invoke-Checked "Waiting for orders-service v1.0.1 rollout" {
    kubectl -n orbit-demo rollout status deployment/orders-service --timeout=180s
}

Write-Host ""
Write-Host "ORBIT Kind cluster is ready."
Write-Host "  kubectl -n orbit-demo get pods,svc"
Write-Host "  kubectl -n orbit-demo rollout history deployment/orders-service"
Write-Host ""
Write-Host "Local access examples:"
Write-Host "  kubectl -n orbit-demo port-forward svc/orders-service 8000:80"
Write-Host "  kubectl -n orbit-demo port-forward svc/weather-service 8003:80"
Write-Host "  python scripts/load_test.py --url http://localhost:8003/api/weather/Delhi --requests 300 --concurrency 20 --trigger-orbit-incident"
