# Security Policy

## Scope

This repository contains a reusable Spring Boot starter and a reference backend for local interoperability testing. The demo module includes intentionally simplified local-development features.

## Reporting a Vulnerability

Do not disclose vulnerabilities through public issues first.

Use a private reporting path with the maintainer. If the hosting platform supports private security advisories, prefer that path. Include:

- affected module and version
- reproduction steps
- impact assessment
- whether certificate, enrollment, or token handling is involved

## High-Priority Review Areas

- TLS and trust-store configuration
- certificate enrollment and renewal endpoints
- activation-code and admin issuance flows
- application ACK timeout, resend, and deduplication
- any feature that could accidentally expose demo-only defaults in a production deployment

## Demo Boundary

The following are demo-oriented and must not be treated as production-ready defaults:

- local generated certificates under `certs/`
- default local development enrollment tokens and activation codes
- demo push APIs and local admin issuance helpers
