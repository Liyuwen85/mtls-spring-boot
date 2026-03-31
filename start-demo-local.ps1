param(
    [int]$TcpPort = 9444,
    [int]$HttpPort = 18080,
    [switch]$SkipBuild
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Test-PortAvailable {
    param([int]$Port)

    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $Port)
    try {
        $listener.Start()
        return $true
    } catch {
        return $false
    } finally {
        try { $listener.Stop() } catch {}
    }
}

function Resolve-FreePort {
    param([int]$PreferredPort)

    $port = $PreferredPort
    while (-not (Test-PortAvailable -Port $port)) {
        $port++
    }
    return $port
}

function Ensure-DemoCertificates {
    param([string]$ProjectRoot)

    $certDir = Join-Path $ProjectRoot "certs"
    $requiredFiles = @(
        "ca.crt",
        "ca.key",
        "server.crt",
        "server.key",
        "client.crt",
        "client.key"
    )

    $missingFiles = @()
    foreach ($fileName in $requiredFiles) {
        $filePath = Join-Path $certDir $fileName
        if (-not (Test-Path $filePath)) {
            $missingFiles += $fileName
        }
    }

    if ($missingFiles.Count -eq 0) {
        return
    }

    Write-Host "[0/3] Demo certificates missing. Generating local development certificates..."
    & (Join-Path $ProjectRoot "generate-certs.ps1") -OutputDir $certDir
}

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$tcpPort = Resolve-FreePort -PreferredPort $TcpPort
$httpPort = Resolve-FreePort -PreferredPort $HttpPort
if ($httpPort -eq $tcpPort) {
    $httpPort = Resolve-FreePort -PreferredPort ($httpPort + 1)
}

Ensure-DemoCertificates -ProjectRoot $projectRoot

if (-not $SkipBuild) {
    Write-Host "[1/3] Building demo project..."
    & (Join-Path $projectRoot "mvnw.cmd") -q -DskipTests package
}

$jarPath = Join-Path $projectRoot "mtls-spring-boot-demo\target\mtls-spring-boot-demo-0.0.1-SNAPSHOT.jar"
if (-not (Test-Path $jarPath)) {
    throw "Jar not found: $jarPath"
}

$certificatePath = Join-Path $projectRoot "certs\server.crt"
$privateKeyPath = Join-Path $projectRoot "certs\server.key"
$trustPath = Join-Path $projectRoot "certs\ca.crt"
$demoEnrollmentToken = if ($env:DEMO_ENROLLMENT_TOKEN) { $env:DEMO_ENROLLMENT_TOKEN } else { "local-dev-enrollment-token" }
$demoEnrollmentAdminToken = if ($env:DEMO_ENROLLMENT_ADMIN_TOKEN) { $env:DEMO_ENROLLMENT_ADMIN_TOKEN } else { "local-dev-enrollment-admin-token" }
$demoActivationCode = if ($env:DEMO_ACTIVATION_CODE) { $env:DEMO_ACTIVATION_CODE } else { "local-dev-activation-code" }

Write-Host "[2/3] Starting Java backend..."
Write-Host "TCP  : localhost:$tcpPort"
Write-Host "HTTPS: https://localhost:$httpPort"
Write-Host "CA   : $trustPath"
Write-Host "CERT : $certificatePath"
Write-Host "KEY  : $privateKeyPath"
Write-Host "ENROLLMENT V1: https://localhost:$httpPort/api/enrollment/csr"
Write-Host "BOOTSTRAP V2 : https://localhost:$httpPort/api/enrollment/bootstrap"
Write-Host "RENEW V2     : https://localhost:$httpPort/api/enrollment/renew"
Write-Host "RECOVER V2   : https://localhost:$httpPort/api/enrollment/recover"
Write-Host "ISSUE CODE   : https://localhost:$httpPort/api/enrollment/activation-codes/issue"
Write-Host "DEMO TOKEN   : $demoEnrollmentToken"
Write-Host "ADMIN TOKEN  : $demoEnrollmentAdminToken"
Write-Host "SEED CODE    : $demoActivationCode (demo-only one-time seed)"
Write-Host "RENEW PROOF  : required"
Write-Host "RECOVERY TTL : 30 days"
Write-Host ""
Write-Host "[3/3] Suggested SDK connection:"
Write-Host "  host=localhost port=$tcpPort enable_protocol_framing=true"
Write-Host ""

Push-Location $projectRoot
try {
    & java `
        -jar $jarPath `
        "--netty.server.port=$tcpPort" `
        "--server.port=$httpPort" `
        "--demo.testing.enabled=true" `
        "--demo.enrollment.enabled=true" `
        "--demo.enrollment.admin-issuance-enabled=true" `
        "--demo.enrollment.token=$demoEnrollmentToken" `
        "--demo.enrollment.activation-code=$demoActivationCode" `
        "--demo.enrollment.admin-token=$demoEnrollmentAdminToken" `
        "--netty.server.ssl.certificate=$certificatePath" `
        "--netty.server.ssl.private-key=$privateKeyPath" `
        "--netty.server.ssl.trust-certificate=$trustPath" `
        "--server.ssl.certificate=$certificatePath" `
        "--server.ssl.certificate-private-key=$privateKeyPath" `
        "--server.ssl.trust-certificate=$trustPath" `
        "--server.ssl.client-auth=WANT"
} finally {
    Pop-Location
}
