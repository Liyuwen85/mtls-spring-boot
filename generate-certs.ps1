param(
    [string]$OutputDir = ".\\certs",
    [int]$ValidityDays = 365
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$targetDir = if ([System.IO.Path]::IsPathRooted($OutputDir)) {
    $OutputDir
} else {
    Join-Path $projectRoot $OutputDir
}

if (-not (Test-Path -LiteralPath $targetDir)) {
    New-Item -ItemType Directory -Path $targetDir -Force | Out-Null
}

$certDir = (Resolve-Path -LiteralPath $targetDir).Path

$reqConf = Join-Path $certDir "openssl-minimal.cnf"
$extFile = Join-Path $certDir "server.ext"

@"
[ req ]
distinguished_name = dn
prompt = no
[ dn ]
CN = placeholder
"@ | Set-Content -Path $reqConf -Encoding ascii

@"
subjectAltName=DNS:localhost,IP:127.0.0.1
keyUsage=digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
"@ | Set-Content -Path $extFile -Encoding ascii

$env:OPENSSL_CONF = $reqConf

openssl ecparam -genkey -name prime256v1 -noout -out (Join-Path $certDir "ca.key")
openssl req -new -x509 -key (Join-Path $certDir "ca.key") -sha256 -days $ValidityDays -subj "/CN=Dev CA" -config $reqConf -out (Join-Path $certDir "ca.crt")
openssl ecparam -genkey -name prime256v1 -noout -out (Join-Path $certDir "server.key.tmp")
openssl pkcs8 -topk8 -nocrypt -in (Join-Path $certDir "server.key.tmp") -out (Join-Path $certDir "server.key")
openssl req -new -key (Join-Path $certDir "server.key") -subj "/CN=localhost" -config $reqConf -out (Join-Path $certDir "server.csr")
openssl x509 -req -in (Join-Path $certDir "server.csr") -CA (Join-Path $certDir "ca.crt") -CAkey (Join-Path $certDir "ca.key") -CAcreateserial -days $ValidityDays -sha256 -extfile $extFile -out (Join-Path $certDir "server.crt")
openssl ecparam -genkey -name prime256v1 -noout -out (Join-Path $certDir "client.key.tmp")
openssl pkcs8 -topk8 -nocrypt -in (Join-Path $certDir "client.key.tmp") -out (Join-Path $certDir "client.key")
openssl req -new -key (Join-Path $certDir "client.key") -subj "/CN=dev-client" -config $reqConf -out (Join-Path $certDir "client.csr")
openssl x509 -req -in (Join-Path $certDir "client.csr") -CA (Join-Path $certDir "ca.crt") -CAkey (Join-Path $certDir "ca.key") -CAcreateserial -days $ValidityDays -sha256 -out (Join-Path $certDir "client.crt")

Remove-Item -Force -ErrorAction SilentlyContinue `
    (Join-Path $certDir "server.key.tmp"), `
    (Join-Path $certDir "client.key.tmp"), `
    (Join-Path $certDir "server.csr"), `
    (Join-Path $certDir "client.csr"), `
    (Join-Path $certDir "ca.srl"), `
    $reqConf, `
    $extFile

Write-Host "Certificates generated in $certDir"
