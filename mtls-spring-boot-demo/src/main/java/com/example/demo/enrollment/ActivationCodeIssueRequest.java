package com.example.demo.enrollment;

public record ActivationCodeIssueRequest(
        String adminToken,
        String clientId,
        String deviceInstanceId,
        Integer ttlSeconds) {
}
