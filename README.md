# mtls-spring-boot

Spring Boot backend workspace that forms the server-side part of a communication framework for building enterprise-grade zero-trust systems.

It contains:

- a reusable Spring Boot starter
- a reference demo backend for local interoperability testing
- local certificate generation scripts
- lightweight integration and release documentation

[简体中文 README](README.zh-CN.md)  
[Local SDK Integration Guide](LOCAL-SDK-INTEGRATION.md)  
[Release Guide](RELEASE.md)  
[Changelog](CHANGELOG.md)

[Related projects: mtls-sdk-cpp](https://github.com/Liyuwen85/mtls-sdk-cpp)

## Repository Layout

- `mtls-spring-boot-starter/`: reusable Spring Boot starter for an mTLS TCP server
- `mtls-spring-boot-demo/`: reference demo backend built on top of the starter
- `certs/`: local development certificate folder
- `start-demo-local.ps1` / `start-demo-local.cmd`: local launcher

## Positioning

This repository is the server-side reference implementation of a communication framework for building enterprise-grade zero-trust systems.

It is intended for:

- local integration with `mtls-sdk-c++`
- protocol verification
- application ACK interoperability testing
- managed credential enrollment experiments
- reference implementation learning

This repository is not a complete production zero-trust platform.

## Quick Start

```powershell
.\generate-certs.ps1
.\mvnw.cmd -q -DskipTests package
.\start-demo-local.ps1
```

The launcher auto-generates local certificates if they are missing.

## Default Ports

- TCP mTLS server: `9444`
- HTTPS management and enrollment endpoint: `18080` or the next free port

## SDK Integration

Recommended sibling layout:

```text
mtls-sdk/
|-- mtls-sdk-cpp/
`-- mtls-spring-boot/
```

The C++ repository's Java backend compatibility script defaults to this layout automatically.

## Demo-Only Security Notes

- demo enrollment tokens and activation codes are local-development defaults only
- generated certificates and keys under `certs/` must never be reused in production
- demo push APIs and admin issuance flows are reference features, not a hardened production control plane

## Module Docs

- [Starter README](mtls-spring-boot-starter/README.md)
- [Starter README in Chinese](mtls-spring-boot-starter/README_zh.md)
- [Demo README](mtls-spring-boot-demo/README.md)
- [Demo README in Chinese](mtls-spring-boot-demo/README_zh.md)
- [Local SDK Integration Guide](LOCAL-SDK-INTEGRATION.md)

## Contact

For collaboration or technical discussion: `doveyh@foxmail.com`

## License

Apache-2.0. See [LICENSE](LICENSE).
