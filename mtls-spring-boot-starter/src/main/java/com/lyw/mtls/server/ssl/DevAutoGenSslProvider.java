package com.lyw.mtls.server.ssl;

import com.lyw.mtls.server.NettyServerConfig;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.File;
import java.io.FileWriter;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * 开发模式证书提供者，启动时自动生成自签名 CA + 服务端/客户端证书。
 *
 * <p>零配置即可使用，生成的证书写入 {@code netty.server.ssl.dev.cert-dir}（默认 certs/dev）。
 * 依赖 Bouncy Castle。
 */
@Slf4j
public class DevAutoGenSslProvider implements SslCertificateProvider {

    private final NettyServerConfig.Dev devConfig;
    private final File certDir;

    public DevAutoGenSslProvider(NettyServerConfig config) {
        this.devConfig = config.getSsl().getDev();
        this.certDir = new File(devConfig.getCertDir());
    }

    @Override
    public SslCertificateBundle provide() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        certDir.mkdirs();

        log.info("Dev mode: auto-generating mTLS certificates in {}", certDir.getAbsolutePath());

        // Generate CA
        KeyPair caKeyPair = generateEcKeyPair();
        X509Certificate caCert = generateCaCertificate(caKeyPair);

        // Generate server cert
        KeyPair serverKeyPair = generateEcKeyPair();
        X509Certificate serverCert = generateEndEntityCertificate(
                "CN=dev-server", serverKeyPair, caKeyPair, caCert, devConfig.getSans());

        // Generate client cert (for testing)
        KeyPair clientKeyPair = generateEcKeyPair();
        X509Certificate clientCert = generateEndEntityCertificate(
                "CN=dev-client", clientKeyPair, caKeyPair, caCert, null);

        // Write to files
        File caCertFile = writePem(certDir, "ca.crt", caCert);
        writePem(certDir, "ca.key", caKeyPair.getPrivate());
        File serverCertFile = writePem(certDir, "server.crt", serverCert);
        File serverKeyFile = writePem(certDir, "server.key", serverKeyPair.getPrivate());
        writePem(certDir, "client.crt", clientCert);
        writePem(certDir, "client.key", clientKeyPair.getPrivate());

        log.info("Dev certificates generated: CA={}, server SAN={}, validity={}d",
                "CN=Dev-Auto-CA", String.join(",", devConfig.getSans()), devConfig.getValidityDays());

        return new SslCertificateBundle(serverCertFile, serverKeyFile, caCertFile);
    }

    private KeyPair generateEcKeyPair() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC", "BC");
        kpg.initialize(new ECGenParameterSpec("prime256v1"));
        return kpg.generateKeyPair();
    }

    private X509Certificate generateCaCertificate(KeyPair caKeyPair) throws Exception {
        Instant now = Instant.now();
        X500Name issuer = new X500Name("CN=Dev-Auto-CA");

        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                issuer,
                BigInteger.valueOf(now.toEpochMilli()),
                Date.from(now),
                Date.from(now.plus(devConfig.getValidityDays(), ChronoUnit.DAYS)),
                issuer,
                caKeyPair.getPublic());

        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));

        ContentSigner signer = new JcaContentSignerBuilder("SHA256withECDSA")
                .setProvider("BC").build(caKeyPair.getPrivate());
        X509CertificateHolder holder = builder.build(signer);
        return new JcaX509CertificateConverter().setProvider("BC").getCertificate(holder);
    }

    private X509Certificate generateEndEntityCertificate(
            String subjectCn, KeyPair entityKeyPair, KeyPair caKeyPair,
            X509Certificate caCert, String[] sans) throws Exception {
        Instant now = Instant.now();
        X500Name issuer = new X500Name(caCert.getSubjectX500Principal().getName());
        X500Name subject = new X500Name(subjectCn);

        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                issuer,
                BigInteger.valueOf(now.toEpochMilli() + subjectCn.hashCode()),
                Date.from(now),
                Date.from(now.plus(devConfig.getValidityDays(), ChronoUnit.DAYS)),
                subject,
                entityKeyPair.getPublic());

        builder.addExtension(Extension.basicConstraints, false, new BasicConstraints(false));

        if (sans != null && sans.length > 0) {
            GeneralName[] names = new GeneralName[sans.length];
            for (int i = 0; i < sans.length; i++) {
                String san = sans[i];
                if (san.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                    names[i] = new GeneralName(GeneralName.iPAddress, san);
                } else {
                    names[i] = new GeneralName(GeneralName.dNSName, san);
                }
            }
            builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(names));
        }

        ContentSigner signer = new JcaContentSignerBuilder("SHA256withECDSA")
                .setProvider("BC").build(caKeyPair.getPrivate());
        X509CertificateHolder holder = builder.build(signer);
        return new JcaX509CertificateConverter().setProvider("BC").getCertificate(holder);
    }

    private File writePem(File dir, String filename, Object obj) throws Exception {
        File file = new File(dir, filename);
        try (JcaPEMWriter writer = new JcaPEMWriter(new FileWriter(file))) {
            writer.writeObject(obj);
        }
        return file;
    }
}
