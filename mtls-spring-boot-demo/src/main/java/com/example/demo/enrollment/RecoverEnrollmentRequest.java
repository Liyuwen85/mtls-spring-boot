package com.example.demo.enrollment;

public record RecoverEnrollmentRequest(
        String clientId,
        String deviceInstanceId,
        String enrollmentId,
        String recoveryToken,
        String commonName,
        String csrPem) {
}
