package com.lyw.mtls.server.ssl;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;

final class PemMaterialLoader {

    private static final JcaPEMKeyConverter KEY_CONVERTER = new JcaPEMKeyConverter();

    private PemMaterialLoader() {
    }

    static PrivateKey loadPrivateKey(File privateKeyFile) throws IOException {
        try (PEMParser parser = new PEMParser(Files.newBufferedReader(privateKeyFile.toPath(), StandardCharsets.US_ASCII))) {
            Object parsed;
            while ((parsed = parser.readObject()) != null) {
                if (parsed instanceof PEMKeyPair keyPair) {
                    return KEY_CONVERTER.getKeyPair(keyPair).getPrivate();
                }
                if (parsed instanceof PrivateKeyInfo keyInfo) {
                    return KEY_CONVERTER.getPrivateKey(keyInfo);
                }
            }
        }

        throw new IOException("Unsupported private key format: " + privateKeyFile.getAbsolutePath());
    }

    static X509Certificate[] loadCertificates(File certificateFile) throws Exception {
        try (InputStream input = Files.newInputStream(certificateFile.toPath())) {
            Collection<? extends Certificate> certificates =
                    CertificateFactory.getInstance("X.509").generateCertificates(input);

            if (certificates.isEmpty()) {
                throw new IOException("No X.509 certificate found: " + certificateFile.getAbsolutePath());
            }

            return certificates.stream()
                    .map(X509Certificate.class::cast)
                    .toArray(X509Certificate[]::new);
        }
    }
}
