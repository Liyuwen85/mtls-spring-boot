package com.example.demo.enrollment;

public record ActivationCodeIssueResponse(
        String activationCode,
        String expiresAt) {
}
