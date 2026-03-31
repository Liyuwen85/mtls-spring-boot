package com.example.demo.enrollment;

public record EnrollmentRequest(
        String enrollmentToken,
        String deviceId,
        String commonName,
        String csrPem) {
}
