package com.example.demo.enrollment;

public record RenewEnrollmentRequest(
        String clientId,
        String deviceInstanceId,
        String enrollmentId,
        String commonName,
        String csrPem,
        String previousCertificatePem,
        String renewProofAlgorithm,
        String renewProofPayloadBase64,
        String renewProofSignatureBase64) {
}
