package com.lyw.mtls.server.ssl;

import com.lyw.mtls.server.NettyServerConfig;
import lombok.extern.slf4j.Slf4j;

import java.io.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

/**
 * Smallstep CA 证书提供者，通过 step CLI 申请和续期证书。
 *
 * <p>要求生产环境安装 step CLI 并完成 {@code step ca bootstrap}。
 * 启动时检查现有证书是否有效，过期或不存在时自动通过 step CLI 申请新证书。
 * 支持热重载（{@link #supportsReload()} 返回 true）。
 *
 * <p>配置示例：
 * <pre>
 * netty.server.ssl.provider=acme
 * netty.server.ssl.acme.ca-url=https://step-ca.internal
 * netty.server.ssl.acme.root-ca=certs/acme/root_ca.crt
 * netty.server.ssl.acme.subject=mtls-server.example.com
 * netty.server.ssl.acme.provisioner=acme
 * </pre>
 */
@Slf4j
public class AcmeStepCaSslProvider implements SslCertificateProvider {

    private final NettyServerConfig.Acme acmeConfig;
    private final File rootCaFile;
    private final File certDir;

    public AcmeStepCaSslProvider(NettyServerConfig config) {
        this.acmeConfig = config.getSsl().getAcme();
        this.rootCaFile = new File(acmeConfig.getRootCa());
        this.certDir = new File(acmeConfig.getCertDir());
    }

    public File getCertDir() {
        return certDir;
    }

    @Override
    public SslCertificateBundle provide() throws Exception {
        certDir.mkdirs();

        File certFile = new File(certDir, "server.crt");
        File keyFile = new File(certDir, "server.key");

        if (certFile.exists() && keyFile.exists() && !needsRenewal(certFile)) {
            log.info("Step CA: using existing certificate (still valid)");
            return new SslCertificateBundle(certFile, keyFile, rootCaFile);
        }

        log.info("Step CA: requesting certificate for {}", acmeConfig.getSubject());
        requestCertificate(certFile, keyFile);
        return new SslCertificateBundle(certFile, keyFile, rootCaFile);
    }

    @Override
    public boolean supportsReload() {
        return true;
    }

    public boolean needsRenewal(File certFile) {
        try (FileInputStream fis = new FileInputStream(certFile)) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            X509Certificate cert = (X509Certificate) cf.generateCertificate(fis);
            Instant expiry = cert.getNotAfter().toInstant();
            Instant renewAt = expiry.minus(acmeConfig.getRenewBeforeDays(), ChronoUnit.DAYS);
            boolean needsRenew = Instant.now().isAfter(renewAt);
            if (needsRenew) {
                log.info("Step CA: certificate expires at {}, renewal needed", expiry);
            }
            return needsRenew;
        } catch (Exception e) {
            log.warn("Step CA: failed to check certificate expiry, will renew", e);
            return true;
        }
    }

    private void requestCertificate(File certFile, File keyFile) throws Exception {
        // step ca certificate <subject> <crt-file> <key-file> --ca-url=<url> --root=<root-ca> --not-after=720h
        ProcessBuilder pb = new ProcessBuilder(
                "step", "ca", "certificate",
                acmeConfig.getSubject(),
                certFile.getAbsolutePath(),
                keyFile.getAbsolutePath(),
                "--ca-url=" + acmeConfig.getCaUrl(),
                "--root=" + rootCaFile.getAbsolutePath(),
                "--not-after=720h",
                "--force");

        String provisioner = acmeConfig.getProvisioner();
        if (provisioner != null && !provisioner.isBlank()) {
            pb.command().add("--provisioner=" + provisioner);
        }

        pb.redirectErrorStream(true);
        Process process = pb.start();

        String output;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            output = String.join("\n", reader.lines().toList());
        }

        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Step CA: certificate request timed out");
        }

        if (process.exitValue() != 0) {
            throw new IllegalStateException("Step CA: certificate request failed (exit=" +
                    process.exitValue() + "): " + output);
        }

        log.info("Step CA: certificate obtained for {}", acmeConfig.getSubject());
    }
}
