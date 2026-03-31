# Contributing

## Ground Rules

- keep starter and demo responsibilities clearly separated
- do not commit generated certificates, private keys, or real secrets
- document behavior changes that affect the SDK integration path
- keep local interoperability with `mtls-sdk-c++` working when changing protocol behavior

## Build

```powershell
.\mvnw.cmd -q -DskipTests package
```

## Local Run

```powershell
.\generate-certs.ps1
.\start-demo-local.ps1
```

## Before Opening a Pull Request

- run the relevant Maven build
- mention starter-facing property changes explicitly
- update English entry docs when setup or behavior changes
- add or update the Chinese counterpart for onboarding-facing documentation

## Large Changes

For protocol framing, ACK semantics, or enrollment lifecycle changes, update the design docs together with the code or before the code lands.
