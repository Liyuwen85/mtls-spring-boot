package com.lyw.mtls.server.ssl;

/**
 * SSL 证书提供者接口，不同环境实现不同的证书获取策略。
 *
 * @see StaticFileSslProvider
 * @see DevAutoGenSslProvider
 * @see AcmeStepCaSslProvider
 */
public interface SslCertificateProvider {

    /** 获取或生成证书包 */
    SslCertificateBundle provide() throws Exception;

    /** 是否支持证书热重载（ACME 模式支持） */
    default boolean supportsReload() {
        return false;
    }
}
