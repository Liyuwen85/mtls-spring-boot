package com.example.demo.enrollment;

public record EnrollmentRecord(
        String enrollmentId,
        String clientId,
        String deviceInstanceId,
        String clientIdSha256,
        String recoveryTokenHash,
        String recoveryTokenIssuedAt,
        String recoveryTokenExpiresAt,
        String firstIssuedAt,
        String lastIssuedAt,
        String lastCertificateNotBefore,
        String lastCertificateNotAfter,
        String lastSubject) {
}
