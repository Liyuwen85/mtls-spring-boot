package com.lyw.mtls.server.ssl;

import com.lyw.mtls.server.NettyServerConfig;
import lombok.extern.slf4j.Slf4j;

import java.io.File;

/**
 * 静态文件模式，从配置的文件路径读取证书。现有默认行为。
 */
@Slf4j
public class StaticFileSslProvider implements SslCertificateProvider {

    private final NettyServerConfig.Ssl ssl;

    public StaticFileSslProvider(NettyServerConfig.Ssl ssl) {
        this.ssl = ssl;
    }

    @Override
    public SslCertificateBundle provide() {
        log.info("Loading SSL certificates from static files");
        return new SslCertificateBundle(
                new File(ssl.getCertificate()),
                new File(ssl.getPrivateKey()),
                new File(ssl.getTrustCertificate()));
    }
}
