package com.example.demo.enrollment;

public record ActivationCodeRecord(
        String activationCodeHash,
        String clientId,
        String deviceInstanceId,
        String issuedAt,
        String expiresAt,
        String consumedAt) {
}
