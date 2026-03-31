# Local SDK Integration

This guide explains how to run `mtls-spring-boot` together with the sibling C++ repository `../mtls-sdk-cpp`.

## Recommended Layout

```text
mtls-sdk/
|-- mtls-sdk-cpp/
`-- mtls-spring-boot/
```

## 1. Generate local certificates

From this repository root:

```powershell
.\generate-certs.ps1
```

This creates local development CA, server, and client certificates under `certs/`.

## 2. Start the Java demo backend

```powershell
.\start-demo-local.ps1
```

If `9444` or `18080` is already occupied, the script automatically moves to the next free port.

## 3. C++ SDK connection parameters

When you run demos or tests from the sibling `../mtls-sdk-cpp` repository, common parameters are:

```text
host=localhost
port=9444
ca_cert_path=../mtls-spring-boot/certs/ca.crt
client_cert_path=../mtls-spring-boot/certs/client.crt
client_key_path=../mtls-spring-boot/certs/client.key
enable_protocol_framing=true
```

## 4. Compatibility regression

From the `mtls-sdk-cpp` repository:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\windows_run_java_backend_compat_tests.ps1
```

The script first checks `MTLS_JAVA_BACKEND_ROOT`; otherwise it defaults to the sibling path `../mtls-spring-boot`.

## 5. Demo Security Notes

- certificates under `certs/` are for local development only
- demo tokens, admin tokens, and activation codes are not production values
- do not reuse these defaults in real deployments
