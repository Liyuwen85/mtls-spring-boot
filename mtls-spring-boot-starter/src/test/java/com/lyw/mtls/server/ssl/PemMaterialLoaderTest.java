package com.lyw.mtls.server.ssl;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PemMaterialLoaderTest {

    @Test
    void loadsExistingEcPrivateKeyAndCertificate() throws Exception {
        File repoRoot = new File(System.getProperty("user.dir")).getParentFile();
        File privateKeyFile = new File(repoRoot, "certs/server.key");
        File certificateFile = new File(repoRoot, "certs/server.crt");

        PrivateKey privateKey = PemMaterialLoader.loadPrivateKey(privateKeyFile);
        X509Certificate[] certificates = PemMaterialLoader.loadCertificates(certificateFile);

        assertNotNull(privateKey);
        assertEquals("EC", privateKey.getAlgorithm());
        assertTrue(certificates.length >= 1);
        assertEquals("CN=localhost", certificates[0].getSubjectX500Principal().getName());
    }
}
