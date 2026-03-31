package com.example.demo.enrollment;

public record EnrollmentResponse(
        String certificatePem,
        String certificateChainPem,
        String caCertificatePem,
        String subject,
        String notBefore,
        String notAfter,
        String enrollmentId,
        String recoveryToken,
        String recoveryTokenExpiresAt) {
}
