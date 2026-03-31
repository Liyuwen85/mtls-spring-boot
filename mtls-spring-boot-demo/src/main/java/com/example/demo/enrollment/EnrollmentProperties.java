package com.example.demo.enrollment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
@ConfigurationProperties(prefix = "demo.enrollment")
public class EnrollmentProperties {

    private boolean enabled = false;
    private String token = "";
    private String activationCode = "";
    private boolean adminIssuanceEnabled = false;
    private String adminToken = "";
    private int activationCodeValiditySeconds = 300;
    private String caCertificate = "certs/ca.crt";
    private String caPrivateKey = "certs/ca.key";
    private int validityDays = 1;
    private boolean requireRenewProof = true;
    private int recoveryTokenValidityDays = 30;
    private String activationCodeStoreFile =
            Path.of(System.getProperty("java.io.tmpdir"), "mtls-demo-activation-codes.json").toString();
    private String registryFile =
            Path.of(System.getProperty("java.io.tmpdir"), "mtls-demo-enrollment-registry.json").toString();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getActivationCode() {
        return activationCode;
    }

    public void setActivationCode(String activationCode) {
        this.activationCode = activationCode;
    }

    public boolean isAdminIssuanceEnabled() {
        return adminIssuanceEnabled;
    }

    public void setAdminIssuanceEnabled(boolean adminIssuanceEnabled) {
        this.adminIssuanceEnabled = adminIssuanceEnabled;
    }

    public String getAdminToken() {
        return adminToken;
    }

    public void setAdminToken(String adminToken) {
        this.adminToken = adminToken;
    }

    public int getActivationCodeValiditySeconds() {
        return activationCodeValiditySeconds;
    }

    public void setActivationCodeValiditySeconds(int activationCodeValiditySeconds) {
        this.activationCodeValiditySeconds = activationCodeValiditySeconds;
    }

    public String getCaCertificate() {
        return caCertificate;
    }

    public void setCaCertificate(String caCertificate) {
        this.caCertificate = caCertificate;
    }

    public String getCaPrivateKey() {
        return caPrivateKey;
    }

    public void setCaPrivateKey(String caPrivateKey) {
        this.caPrivateKey = caPrivateKey;
    }

    public int getValidityDays() {
        return validityDays;
    }

    public void setValidityDays(int validityDays) {
        this.validityDays = validityDays;
    }

    public boolean isRequireRenewProof() {
        return requireRenewProof;
    }

    public void setRequireRenewProof(boolean requireRenewProof) {
        this.requireRenewProof = requireRenewProof;
    }

    public int getRecoveryTokenValidityDays() {
        return recoveryTokenValidityDays;
    }

    public void setRecoveryTokenValidityDays(int recoveryTokenValidityDays) {
        this.recoveryTokenValidityDays = recoveryTokenValidityDays;
    }

    public String getActivationCodeStoreFile() {
        return activationCodeStoreFile;
    }

    public void setActivationCodeStoreFile(String activationCodeStoreFile) {
        this.activationCodeStoreFile = activationCodeStoreFile;
    }

    public String getRegistryFile() {
        return registryFile;
    }

    public void setRegistryFile(String registryFile) {
        this.registryFile = registryFile;
    }
}
