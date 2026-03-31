package com.lyw.mtls.server.ssl;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * SSL 证书热重载调度器，定期检查证书是否需要续期。
 *
 * <p>仅在 ACME 模式下激活，每小时检查一次证书有效期，
 * 到期前自动续期并重建 SslContext。
 */
@Slf4j
public class SslContextReloader {

    private final SslContextFactory sslContextFactory;
    private final AcmeStepCaSslProvider acmeProvider;
    private final ScheduledExecutorService scheduler;

    public SslContextReloader(SslContextFactory sslContextFactory,
                              AcmeStepCaSslProvider acmeProvider) {
        this.sslContextFactory = sslContextFactory;
        this.acmeProvider = acmeProvider;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ssl-cert-reloader");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() {
        scheduler.scheduleAtFixedRate(this::checkAndReload, 1, 1, TimeUnit.HOURS);
        log.info("SSL certificate reloader started (check interval: 1 hour)");
    }

    public void stop() {
        scheduler.shutdown();
        log.info("SSL certificate reloader stopped");
    }

    private void checkAndReload() {
        try {
            java.io.File certFile = new java.io.File(acmeProvider.getCertDir(), "server.crt");
            if (acmeProvider.needsRenewal(certFile)) {
                log.info("Certificate renewal triggered");
                sslContextFactory.reload();
            }
        } catch (Exception e) {
            log.error("Certificate renewal check failed: {}", e.getMessage(), e);
        }
    }
}
