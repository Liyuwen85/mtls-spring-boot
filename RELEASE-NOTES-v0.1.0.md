# mtls-spring-boot v0.1.0

Release date: March 31, 2026

## Summary

This is the first public release of `mtls-spring-boot`, the server-side part of a communication framework for building enterprise-grade zero-trust systems.

## Highlights

- Reusable Spring Boot starter for an mTLS TCP server
- Reference demo backend for local interoperability testing
- TLS 1.3 mutual authentication support
- Application ACK, resend, deduplication, and optional business receipt semantics
- Packet framing, compression, heartbeat, and server-push support
- Managed credential enrollment, renewal, recovery, and activation-code demo flows
- Local certificate generation and local launcher scripts
- Companion integration path for `mtls-sdk-c++`

## Included In This Release

- `mtls-spring-boot-starter`
- `mtls-spring-boot-demo`
- local SDK integration guides
- release and repository policy files
- helper scripts for local development and validation

## Compatibility Notes

- Intended companion client repository: `mtls-sdk-c++`
- Recommended local layout uses sibling repositories:
  `../mtls-sdk-cpp` and `../mtls-spring-boot`
- The demo module is meant for interoperability verification and reference usage
- Local certificates are generated on demand and are not committed as release assets

## Known Limitations

- This repository is a starter plus reference backend, not a hardened production zero-trust server
- Demo enrollment tokens, activation codes, and admin issuance features are local-development defaults
- Production deployments still require independent hardening, secret management, and operational controls

## Upgrade Notes

- This is the initial public release, so there is no previous public version to upgrade from
- Recommended first tag: `spring/v0.1.0`
