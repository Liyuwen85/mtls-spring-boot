package com.lyw.mtls.server.ssl;

import io.netty.handler.ssl.*;
import io.netty.internal.tcnative.SSLContext;
import lombok.extern.slf4j.Slf4j;

import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.concurrent.atomic.AtomicReference;

/**
 * mTLS SSL 上下文工厂，基于 {@link SslCertificateProvider} 获取证书，
 * 支持热重载（ACME 续期后调用 {@link #reload()} 重建 SslContext）。
 *
 * @see SslCertificateProvider
 */
@Slf4j
public class SslContextFactory {

    private final SslCertificateProvider provider;
    private final AtomicReference<SslContext> sslContextRef = new AtomicReference<>();

    public SslContextFactory(SslCertificateProvider provider) {
        this.provider = provider;
    }

    public SslContext createSslContext() throws Exception {
        SslContext ctx = buildSslContext();
        sslContextRef.set(ctx);
        return ctx;
    }

    /** 热重载：重建 SslContext，新连接使用新证书 */
    public SslContext reload() throws Exception {
        log.info("Reloading SSL context...");
        SslContext ctx = buildSslContext();
        sslContextRef.set(ctx);
        log.info("SSL context reloaded successfully");
        return ctx;
    }

    public SslContext current() {
        return sslContextRef.get();
    }

    private SslContext buildSslContext() throws Exception {
        if (!OpenSsl.isAvailable()) {
            throw new IllegalStateException(
                "BoringSSL/tcnative not available: " + OpenSsl.unavailabilityCause(),
                OpenSsl.unavailabilityCause());
        }

        log.info("OpenSSL version: {}", OpenSsl.versionString());

        SslCertificateBundle bundle = provider.provide();
        validateBundle(bundle);
        X509Certificate[] certificateChain = PemMaterialLoader.loadCertificates(bundle.certificate());
        PrivateKey privateKey = PemMaterialLoader.loadPrivateKey(bundle.privateKey());
        log.info("Loaded {} certificate(s) and private key from {}", certificateChain.length, bundle.privateKey());

        SslContext sslContext = SslContextBuilder
                .forServer(privateKey, certificateChain)
                .sslProvider(SslProvider.OPENSSL)
                .protocols("TLSv1.3")
                .trustManager(bundle.trustCertificate())
                .clientAuth(ClientAuth.REQUIRE)
                .sessionCacheSize(1024)
                .sessionTimeout(3600)
                .build();

        if (sslContext instanceof ReferenceCountedOpenSslContext refCountedCtx) {
            long ctxAddr = refCountedCtx.sslCtxPointer();
            SSLContext.setNumTickets(ctxAddr, 2);
            log.info("Session tickets configured (2 tickets per connection)");
            // Current Netty/tcnative APIs wire up TLS 1.3 resumption/tickets, but do not expose the
            // server-side max-early-data configuration and early-data read path required for 0-RTT.
            log.info("TLS 1.3 session resumption enabled; 0-RTT early data is not enabled in the current Netty/tcnative server stack");
        }

        return sslContext;
    }

    private void validateBundle(SslCertificateBundle bundle) {
        requireFile(bundle.certificate(), "certificate");
        requireFile(bundle.privateKey(), "privateKey");
        requireFile(bundle.trustCertificate(), "trustCertificate");
    }

    private void requireFile(java.io.File file, String name) {
        if (file == null || !file.exists()) {
            throw new IllegalStateException("SSL " + name + " file not found: " + file);
        }
    }
}
