package com.example.demo.enrollment;

import jakarta.servlet.http.HttpServletRequest;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.pkcs.Attribute;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.Extensions;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class EnrollmentService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String BC_PROVIDER = "BC";

    static {
        if (Security.getProvider(BC_PROVIDER) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private final EnrollmentProperties properties;
    private final ActivationCodeStore activationCodeStore;
    private final EnrollmentRegistryStore registryStore;

    public EnrollmentService(
            EnrollmentProperties properties,
            ActivationCodeStore activationCodeStore,
            EnrollmentRegistryStore registryStore) {
        this.properties = properties;
        this.activationCodeStore = activationCodeStore;
        this.registryStore = registryStore;
        seedStaticActivationCodeIfConfigured();
    }

    public EnrollmentResponse issueCertificate(EnrollmentRequest request) {
        validateLegacyRequest(request);

        if (!Objects.equals(properties.getToken(), request.enrollmentToken())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid enrollment token");
        }

        try {
            PKCS10CertificationRequest csr = readCsr(request.csrPem());
            String effectiveCommonName = hasText(request.commonName())
                    ? request.commonName().trim()
                    : request.deviceId().trim();
            return issueCertificateFromCsr(csr, effectiveCommonName, null, null, null);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    public EnrollmentResponse bootstrapCertificate(BootstrapEnrollmentRequest request) {
        validateBootstrapRequest(request);

        final String clientId = request.clientId().trim();
        final String deviceInstanceId = request.deviceInstanceId().trim();
        consumeActivationCode(request.activationCode().trim(), clientId, deviceInstanceId);

        try {
            PKCS10CertificationRequest csr = readCsr(request.csrPem());
            Optional<EnrollmentRecord> existingRecord = registryStore.findByClientAndDevice(clientId, deviceInstanceId);
            String enrollmentId = existingRecord.map(EnrollmentRecord::enrollmentId)
                    .orElseGet(() -> UUID.randomUUID().toString());
            EnrollmentBinding binding = buildBinding(clientId, deviceInstanceId, enrollmentId);
            RecoveryTokenState recoveryTokenState = newRecoveryTokenState();

            String effectiveCommonName = hasText(request.commonName())
                    ? request.commonName().trim()
                    : clientId;
            EnrollmentResponse response =
                    issueCertificateFromCsr(csr, effectiveCommonName, binding, enrollmentId, recoveryTokenState);

            String firstIssuedAt = existingRecord.map(EnrollmentRecord::firstIssuedAt)
                    .orElse(response.notBefore());
            registryStore.save(new EnrollmentRecord(
                    enrollmentId,
                    clientId,
                    deviceInstanceId,
                    binding.clientIdSha256(),
                    recoveryTokenState.hash(),
                    recoveryTokenState.issuedAt(),
                    recoveryTokenState.expiresAt(),
                    firstIssuedAt,
                    Instant.now().toString(),
                    response.notBefore(),
                    response.notAfter(),
                    response.subject()));

            return response;
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    public EnrollmentResponse renewCertificate(RenewEnrollmentRequest request, HttpServletRequest servletRequest) {
        validateRenewRequest(request);
        X509Certificate presentedClientCertificate = resolvePresentedClientCertificate(servletRequest);
        if (presentedClientCertificate == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "mTLS client certificate is required for renew");
        }

        final String clientId = request.clientId().trim();
        final String deviceInstanceId = request.deviceInstanceId().trim();
        final String enrollmentId = request.enrollmentId().trim();

        EnrollmentRecord record = registryStore.findByEnrollmentId(enrollmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "enrollmentId not found"));

        if (!Objects.equals(record.clientId(), clientId) || !Objects.equals(record.deviceInstanceId(), deviceInstanceId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "client identity does not match enrollment");
        }

        try {
            if (properties.isRequireRenewProof() || hasAnyRenewProofField(request)) {
                verifyRenewProof(request, record, presentedClientCertificate);
            } else {
                presentedClientCertificate.checkValidity(new Date());
                validateCertificateBinding(presentedClientCertificate, record);
            }

            PKCS10CertificationRequest csr = readCsr(request.csrPem());
            EnrollmentBinding binding = buildBinding(clientId, deviceInstanceId, enrollmentId);
            RecoveryTokenState recoveryTokenState = newRecoveryTokenState();
            String effectiveCommonName = hasText(request.commonName())
                    ? request.commonName().trim()
                    : clientId;
            EnrollmentResponse response =
                    issueCertificateFromCsr(csr, effectiveCommonName, binding, enrollmentId, recoveryTokenState);

            registryStore.save(new EnrollmentRecord(
                    record.enrollmentId(),
                    record.clientId(),
                    record.deviceInstanceId(),
                    record.clientIdSha256(),
                    recoveryTokenState.hash(),
                    recoveryTokenState.issuedAt(),
                    recoveryTokenState.expiresAt(),
                    record.firstIssuedAt(),
                    Instant.now().toString(),
                    response.notBefore(),
                    response.notAfter(),
                    response.subject()));

            return response;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (GeneralSecurityException ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "failed to validate renew client certificate: " + ex.getMessage(),
                    ex);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    public EnrollmentResponse recoverCertificate(RecoverEnrollmentRequest request) {
        validateRecoverRequest(request);

        final String clientId = request.clientId().trim();
        final String deviceInstanceId = request.deviceInstanceId().trim();
        final String enrollmentId = request.enrollmentId().trim();
        final String recoveryToken = request.recoveryToken().trim();

        EnrollmentRecord record = registryStore.findByEnrollmentId(enrollmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "enrollmentId not found"));

        if (!Objects.equals(record.clientId(), clientId) || !Objects.equals(record.deviceInstanceId(), deviceInstanceId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "client identity does not match enrollment");
        }

        if (!hasText(record.recoveryTokenHash()) || !hasText(record.recoveryTokenExpiresAt())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "recovery token is not available for enrollment");
        }

        if (Instant.parse(record.recoveryTokenExpiresAt()).isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "recovery token has expired");
        }

        String recoveryTokenHash = sha256Hex(recoveryToken);
        if (!MessageDigest.isEqual(
                recoveryTokenHash.getBytes(StandardCharsets.UTF_8),
                record.recoveryTokenHash().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "recovery token is invalid");
        }

        try {
            PKCS10CertificationRequest csr = readCsr(request.csrPem());
            EnrollmentBinding binding = buildBinding(clientId, deviceInstanceId, enrollmentId);
            RecoveryTokenState recoveryTokenState = newRecoveryTokenState();
            String effectiveCommonName = hasText(request.commonName())
                    ? request.commonName().trim()
                    : clientId;
            EnrollmentResponse response =
                    issueCertificateFromCsr(csr, effectiveCommonName, binding, enrollmentId, recoveryTokenState);

            registryStore.save(new EnrollmentRecord(
                    record.enrollmentId(),
                    record.clientId(),
                    record.deviceInstanceId(),
                    record.clientIdSha256(),
                    recoveryTokenState.hash(),
                    recoveryTokenState.issuedAt(),
                    recoveryTokenState.expiresAt(),
                    record.firstIssuedAt(),
                    Instant.now().toString(),
                    response.notBefore(),
                    response.notAfter(),
                    response.subject()));

            return response;
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    public ActivationCodeIssueResponse issueActivationCode(ActivationCodeIssueRequest request) {
        validateActivationCodeIssueRequest(request);

        if (!properties.isAdminIssuanceEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "activation code issuance is disabled");
        }

        if (!MessageDigest.isEqual(
                properties.getAdminToken().trim().getBytes(StandardCharsets.UTF_8),
                request.adminToken().trim().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid activation code admin token");
        }

        final String clientId = request.clientId().trim();
        final String deviceInstanceId = hasText(request.deviceInstanceId()) ? request.deviceInstanceId().trim() : null;
        final int ttlSeconds = request.ttlSeconds() != null && request.ttlSeconds() > 0
                ? request.ttlSeconds()
                : properties.getActivationCodeValiditySeconds();

        if (ttlSeconds <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "demo.enrollment.activation-code-validity-seconds must be positive");
        }

        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder activationCodeBuilder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            activationCodeBuilder.append(String.format("%02x", value));
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(ttlSeconds, ChronoUnit.SECONDS);
        String activationCode = activationCodeBuilder.toString();
        activationCodeStore.save(new ActivationCodeRecord(
                sha256Hex(activationCode),
                clientId,
                deviceInstanceId,
                issuedAt.toString(),
                expiresAt.toString(),
                null));
        return new ActivationCodeIssueResponse(activationCode, expiresAt.toString());
    }

    private boolean hasAnyRenewProofField(RenewEnrollmentRequest request) {
        return hasText(request.previousCertificatePem()) ||
                hasText(request.renewProofAlgorithm()) ||
                hasText(request.renewProofPayloadBase64()) ||
                hasText(request.renewProofSignatureBase64());
    }

    private void verifyRenewProof(
            RenewEnrollmentRequest request,
            EnrollmentRecord record,
            X509Certificate presentedClientCertificate) {
        if (!hasText(request.previousCertificatePem()) ||
                !hasText(request.renewProofPayloadBase64()) ||
                !hasText(request.renewProofSignatureBase64())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "previous certificate proof is required");
        }

        if (presentedClientCertificate == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "mTLS client certificate is required for renew");
        }

        if (hasText(request.renewProofAlgorithm()) &&
                !Objects.equals("sha256-with-previous-client-key", request.renewProofAlgorithm().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unsupported renewProofAlgorithm");
        }

        try {
            X509Certificate previousCertificate = readJavaCertificate(request.previousCertificatePem());
            previousCertificate.checkValidity(new Date());
            presentedClientCertificate.checkValidity(new Date());

            validateCertificateBinding(previousCertificate, record);
            validateCertificateBinding(presentedClientCertificate, record);
            ensureSameCertificate(previousCertificate, presentedClientCertificate);

            byte[] providedPayload = Base64.getDecoder().decode(request.renewProofPayloadBase64().trim());
            byte[] expectedPayload = buildRenewProofPayload(
                    record.clientId(),
                    record.deviceInstanceId(),
                    record.enrollmentId(),
                    request.csrPem()).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(providedPayload, expectedPayload)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "renew proof payload does not match request");
            }

            byte[] signatureBytes = Base64.getDecoder().decode(request.renewProofSignatureBase64().trim());
            PublicKey publicKey = presentedClientCertificate.getPublicKey();
            Signature signature = Signature.getInstance(resolveSignatureAlgorithm(publicKey.getAlgorithm()));
            signature.initVerify(publicKey);
            signature.update(providedPayload);
            if (!signature.verify(signatureBytes)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "renew proof signature is invalid");
            }
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "renew proof is not valid base64", ex);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (GeneralSecurityException | IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "failed to verify renew proof: " + ex.getMessage(),
                    ex);
        }
    }

    private EnrollmentResponse issueCertificateFromCsr(
            PKCS10CertificationRequest csr,
            String commonName,
            EnrollmentBinding binding,
            String enrollmentId,
            RecoveryTokenState recoveryTokenState) {
        try {
            X509CertificateHolder caCertificate = readCertificate(Path.of(properties.getCaCertificate()));
            PrivateKey caPrivateKey = readPrivateKey(Path.of(properties.getCaPrivateKey()));

            X500Name subject = buildSubject(commonName);
            Date notBefore = Date.from(Instant.now().minus(5, ChronoUnit.MINUTES));
            Date notAfter = Date.from(Instant.now().plus(properties.getValidityDays(), ChronoUnit.DAYS));

            BigInteger serialNumber = new BigInteger(128, SECURE_RANDOM).abs();
            if (serialNumber.signum() <= 0) {
                serialNumber = BigInteger.ONE;
            }

            X509v3CertificateBuilder certificateBuilder = new X509v3CertificateBuilder(
                    caCertificate.getSubject(),
                    serialNumber,
                    notBefore,
                    notAfter,
                    subject,
                    csr.getSubjectPublicKeyInfo());

            JcaX509ExtensionUtils extensionUtils = new JcaX509ExtensionUtils();
            certificateBuilder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            certificateBuilder.addExtension(
                    Extension.keyUsage,
                    true,
                    new KeyUsage(KeyUsage.digitalSignature));
            certificateBuilder.addExtension(
                    Extension.extendedKeyUsage,
                    false,
                    new ExtendedKeyUsage(KeyPurposeId.id_kp_clientAuth));
            certificateBuilder.addExtension(
                    Extension.subjectKeyIdentifier,
                    false,
                    extensionUtils.createSubjectKeyIdentifier(csr.getSubjectPublicKeyInfo()));
            certificateBuilder.addExtension(
                    Extension.authorityKeyIdentifier,
                    false,
                    extensionUtils.createAuthorityKeyIdentifier(caCertificate));

            Extension requestedSan = findRequestedExtension(csr, Extension.subjectAlternativeName);
            GeneralNames effectiveSubjectAlternativeNames = buildSubjectAlternativeNames(requestedSan, binding);
            if (effectiveSubjectAlternativeNames != null) {
                certificateBuilder.addExtension(
                        Extension.subjectAlternativeName,
                        false,
                        effectiveSubjectAlternativeNames);
            }

            ContentSigner signer = new JcaContentSignerBuilder(resolveSignatureAlgorithm(caPrivateKey))
                    .setProvider(BC_PROVIDER)
                    .build(caPrivateKey);

            X509CertificateHolder issuedCertificate = certificateBuilder.build(signer);
            String certificatePem = writePem(issuedCertificate);
            String caCertificatePem = readTextFile(Path.of(properties.getCaCertificate()));
            return new EnrollmentResponse(
                    certificatePem,
                    certificatePem + caCertificatePem,
                    caCertificatePem,
                    subject.toString(),
                    notBefore.toInstant().toString(),
                    notAfter.toInstant().toString(),
                    enrollmentId,
                    recoveryTokenState != null ? recoveryTokenState.token() : null,
                    recoveryTokenState != null ? recoveryTokenState.expiresAt() : null);
        } catch (IOException | GeneralSecurityException | OperatorCreationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "failed to issue client certificate: " + ex.getMessage(),
                    ex);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    private GeneralNames buildSubjectAlternativeNames(Extension requestedSan, EnrollmentBinding binding) {
        ArrayList<GeneralName> names = new ArrayList<>();
        Set<String> existingUris = new LinkedHashSet<>();

        if (requestedSan != null) {
            GeneralNames requestedNames = GeneralNames.getInstance(requestedSan.getParsedValue());
            if (requestedNames != null) {
                for (GeneralName name : requestedNames.getNames()) {
                    names.add(name);
                    if (name.getTagNo() == GeneralName.uniformResourceIdentifier) {
                        existingUris.add(name.getName().toString());
                    }
                }
            }
        }

        if (binding != null) {
            addUriSanIfMissing(
                    names,
                    existingUris,
                    "urn:mtls-sdk:client-id-sha256:" + binding.clientIdSha256());
            addUriSanIfMissing(
                    names,
                    existingUris,
                    "urn:mtls-sdk:enrollment-id:" + binding.enrollmentId());
        }

        if (names.isEmpty()) {
            return null;
        }

        return new GeneralNames(names.toArray(GeneralName[]::new));
    }

    private void addUriSanIfMissing(ArrayList<GeneralName> names, Set<String> existingUris, String uri) {
        if (existingUris.add(uri)) {
            names.add(new GeneralName(GeneralName.uniformResourceIdentifier, uri));
        }
    }

    private EnrollmentBinding buildBinding(String clientId, String deviceInstanceId, String enrollmentId) {
        return new EnrollmentBinding(clientId, deviceInstanceId, enrollmentId, sha256Hex(clientId));
    }

    private X509Certificate readJavaCertificate(String certificatePem) throws IOException, CertificateException {
        try (Reader reader = new StringReader(certificatePem); PEMParser parser = new PEMParser(reader)) {
            Object parsed = parser.readObject();
            if (!(parsed instanceof X509CertificateHolder certificateHolder)) {
                throw new IllegalArgumentException("previousCertificatePem must contain a PEM certificate");
            }
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new java.io.ByteArrayInputStream(certificateHolder.getEncoded()));
        }
    }

    private void validateCertificateBinding(X509Certificate previousCertificate, EnrollmentRecord record)
            throws GeneralSecurityException {
        String enrollmentUri = "urn:mtls-sdk:enrollment-id:" + record.enrollmentId();
        String clientBindingUri = "urn:mtls-sdk:client-id-sha256:" + record.clientIdSha256();

        if (!hasUriSan(previousCertificate, enrollmentUri)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "previous certificate enrollment binding is missing");
        }
        if (!hasUriSan(previousCertificate, clientBindingUri)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "previous certificate client binding is missing");
        }
    }

    private boolean hasUriSan(X509Certificate certificate, String expectedUri) throws java.security.cert.CertificateParsingException {
        Collection<List<?>> subjectAlternativeNames = certificate.getSubjectAlternativeNames();
        if (subjectAlternativeNames == null) {
            return false;
        }

        for (List<?> entry : subjectAlternativeNames) {
            if (entry == null || entry.size() < 2) {
                continue;
            }

            Object type = entry.get(0);
            Object value = entry.get(1);
            if (!(type instanceof Integer tagNo) || tagNo != 6 || !(value instanceof String uriValue)) {
                continue;
            }

            if (Objects.equals(expectedUri, uriValue)) {
                return true;
            }
        }

        return false;
    }

    private String buildRenewProofPayload(
            String clientId,
            String deviceInstanceId,
            String enrollmentId,
            String csrPem) {
        String csrSha256 = sha256Hex(csrPem);
        return "mtls-sdk-renew-proof-v1\n" +
                clientId + "\n" +
                deviceInstanceId + "\n" +
                enrollmentId + "\n" +
                csrSha256 + "\n";
    }

    private RecoveryTokenState newRecoveryTokenState() {
        if (properties.getRecoveryTokenValidityDays() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "demo.enrollment.recovery-token-validity-days must be positive");
        }

        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);

        StringBuilder tokenBuilder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            tokenBuilder.append(String.format("%02x", value));
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.getRecoveryTokenValidityDays(), ChronoUnit.DAYS);
        String token = tokenBuilder.toString();
        return new RecoveryTokenState(token, sha256Hex(token), issuedAt.toString(), expiresAt.toString());
    }

    private void validateLegacyRequest(EnrollmentRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }

        if (!hasText(request.enrollmentToken())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enrollmentToken is required");
        }

        if (!hasText(request.deviceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceId is required");
        }

        if (!hasText(request.csrPem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "csrPem is required");
        }

        validateServerConfig();
    }

    private void validateBootstrapRequest(BootstrapEnrollmentRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }
        if (!hasText(request.activationCode())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "activationCode is required");
        }
        if (!hasText(request.clientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "clientId is required");
        }
        if (!hasText(request.deviceInstanceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceInstanceId is required");
        }
        if (!hasText(request.csrPem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "csrPem is required");
        }

        validateServerConfig();
    }

    private void validateRenewRequest(RenewEnrollmentRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }
        if (!hasText(request.clientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "clientId is required");
        }
        if (!hasText(request.deviceInstanceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceInstanceId is required");
        }
        if (!hasText(request.enrollmentId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enrollmentId is required");
        }
        if (!hasText(request.csrPem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "csrPem is required");
        }

        validateServerConfig();
    }

    private void validateRecoverRequest(RecoverEnrollmentRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }
        if (!hasText(request.clientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "clientId is required");
        }
        if (!hasText(request.deviceInstanceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceInstanceId is required");
        }
        if (!hasText(request.enrollmentId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enrollmentId is required");
        }
        if (!hasText(request.recoveryToken())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "recoveryToken is required");
        }
        if (!hasText(request.csrPem())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "csrPem is required");
        }

        validateServerConfig();
    }

    private void validateServerConfig() {
        if (properties.getValidityDays() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "demo.enrollment.validity-days must be positive");
        }

        if (properties.getActivationCodeValiditySeconds() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "demo.enrollment.activation-code-validity-seconds must be positive");
        }
    }

    private void validateActivationCodeIssueRequest(ActivationCodeIssueRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body is required");
        }
        if (!hasText(request.adminToken())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "adminToken is required");
        }
        if (!hasText(request.clientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "clientId is required");
        }
    }

    private void seedStaticActivationCodeIfConfigured() {
        if (!hasText(properties.getActivationCode())) {
            return;
        }

        String activationCode = properties.getActivationCode().trim();
        String activationCodeHash = sha256Hex(activationCode);
        Optional<ActivationCodeRecord> existing = activationCodeStore.findFirst(record ->
                MessageDigest.isEqual(
                        activationCodeHash.getBytes(StandardCharsets.UTF_8),
                        record.activationCodeHash().getBytes(StandardCharsets.UTF_8)));
        if (existing.isPresent()) {
            return;
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.getActivationCodeValiditySeconds(), ChronoUnit.SECONDS);
        activationCodeStore.save(new ActivationCodeRecord(
                activationCodeHash,
                null,
                null,
                issuedAt.toString(),
                expiresAt.toString(),
                null));
    }

    private void consumeActivationCode(String activationCode, String clientId, String deviceInstanceId) {
        String activationCodeHash = sha256Hex(activationCode);
        Optional<ActivationCodeRecord> consumed = activationCodeStore.consumeFirst(record -> {
            if (!MessageDigest.isEqual(
                    activationCodeHash.getBytes(StandardCharsets.UTF_8),
                    record.activationCodeHash().getBytes(StandardCharsets.UTF_8))) {
                return false;
            }
            if (hasText(record.consumedAt())) {
                return false;
            }
            if (Instant.parse(record.expiresAt()).isBefore(Instant.now())) {
                return false;
            }
            if (hasText(record.clientId()) && !Objects.equals(record.clientId(), clientId)) {
                return false;
            }
            return !hasText(record.deviceInstanceId()) || Objects.equals(record.deviceInstanceId(), deviceInstanceId);
        }, Instant.now().toString());

        if (consumed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid or expired activation code");
        }
    }

    private X509Certificate resolvePresentedClientCertificate(HttpServletRequest servletRequest) {
        if (servletRequest == null) {
            return null;
        }

        Object attribute = servletRequest.getAttribute("jakarta.servlet.request.X509Certificate");
        if (attribute instanceof X509Certificate[] certificates && certificates.length > 0) {
            return certificates[0];
        }

        attribute = servletRequest.getAttribute("javax.servlet.request.X509Certificate");
        if (attribute instanceof X509Certificate[] certificates && certificates.length > 0) {
            return certificates[0];
        }

        return null;
    }

    private void ensureSameCertificate(X509Certificate expected, X509Certificate actual) throws GeneralSecurityException {
        if (!MessageDigest.isEqual(expected.getEncoded(), actual.getEncoded())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "mTLS client certificate does not match previousCertificatePem");
        }
    }

    private PKCS10CertificationRequest readCsr(String csrPem) throws IOException {
        try (Reader reader = new StringReader(csrPem); PEMParser parser = new PEMParser(reader)) {
            Object parsed = parser.readObject();
            if (!(parsed instanceof PKCS10CertificationRequest request)) {
                throw new IllegalArgumentException("csrPem must contain a PEM CSR");
            }
            return request;
        }
    }

    private X509CertificateHolder readCertificate(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path); PEMParser parser = new PEMParser(reader)) {
            Object parsed = parser.readObject();
            if (!(parsed instanceof X509CertificateHolder certificateHolder)) {
                throw new IllegalArgumentException("CA certificate PEM is invalid: " + path);
            }
            return certificateHolder;
        }
    }

    private PrivateKey readPrivateKey(Path path) throws IOException {
        JcaPEMKeyConverter converter = new JcaPEMKeyConverter().setProvider(BC_PROVIDER);
        try (Reader reader = Files.newBufferedReader(path); PEMParser parser = new PEMParser(reader)) {
            Object parsed = parser.readObject();
            if (parsed instanceof PEMKeyPair keyPair) {
                return converter.getKeyPair(keyPair).getPrivate();
            }
            if (parsed instanceof PrivateKeyInfo privateKeyInfo) {
                return converter.getPrivateKey(privateKeyInfo);
            }
            throw new IllegalArgumentException("CA private key PEM is invalid: " + path);
        }
    }

    private X500Name buildSubject(String commonName) {
        X500NameBuilder builder = new X500NameBuilder(BCStyle.INSTANCE);
        builder.addRDN(BCStyle.CN, commonName);
        return builder.build();
    }

    private Extension findRequestedExtension(PKCS10CertificationRequest csr, ASN1ObjectIdentifier oid) {
        Attribute[] attributes = csr.getAttributes(PKCSObjectIdentifiers.pkcs_9_at_extensionRequest);
        for (Attribute attribute : attributes) {
            if (attribute.getAttrValues().size() == 0) {
                continue;
            }

            Extensions extensions = Extensions.getInstance(attribute.getAttrValues().getObjectAt(0));
            if (extensions == null) {
                continue;
            }

            Extension extension = extensions.getExtension(oid);
            if (extension != null) {
                return extension;
            }
        }

        return null;
    }

    private String writePem(Object value) throws IOException {
        StringWriter writer = new StringWriter();
        try (JcaPEMWriter pemWriter = new JcaPEMWriter(writer)) {
            pemWriter.writeObject(value);
        }
        return writer.toString();
    }

    private String readTextFile(Path path) throws IOException {
        return Files.readString(path);
    }

    private String resolveSignatureAlgorithm(PrivateKey privateKey) {
        return resolveSignatureAlgorithm(privateKey.getAlgorithm());
    }

    private String resolveSignatureAlgorithm(String keyAlgorithm) {
        return switch (keyAlgorithm) {
            case "EC", "ECDSA" -> "SHA256withECDSA";
            case "RSA" -> "SHA256withRSA";
            default -> throw new IllegalArgumentException("unsupported key algorithm: " + keyAlgorithm);
        };
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte item : bytes) {
                builder.append(String.format("%02x", item));
            }
            return builder.toString();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("failed to hash clientId", ex);
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private record EnrollmentBinding(
            String clientId,
            String deviceInstanceId,
            String enrollmentId,
            String clientIdSha256) {
    }

    private record RecoveryTokenState(
            String token,
            String hash,
            String issuedAt,
            String expiresAt) {
    }
}
