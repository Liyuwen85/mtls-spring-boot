# Release Guide

## Versioning

Use semantic versioning for public releases:

- major: incompatible starter or protocol changes
- minor: backward-compatible features
- patch: backward-compatible fixes and documentation corrections

## Suggested Tag Format

- `spring/v0.1.0`
- `spring/v0.1.1`

## Release Checklist

1. verify Maven build and relevant tests
2. verify `README`, `LOCAL-SDK-INTEGRATION`, and `CHANGELOG` are current
3. verify starter properties and defaults are documented
4. verify demo-only defaults are still clearly marked
5. create an annotated tag
6. publish release notes from `CHANGELOG.md`

## Current Positioning

Release this repository as a starter plus reference demo backend, not as a hardened production zero-trust server.
