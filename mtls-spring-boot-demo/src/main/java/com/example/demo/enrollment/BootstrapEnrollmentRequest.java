package com.example.demo.enrollment;

public record BootstrapEnrollmentRequest(
        String activationCode,
        String clientId,
        String deviceInstanceId,
        String commonName,
        String csrPem) {
}
