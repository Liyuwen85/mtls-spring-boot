package com.lyw.mtls.server.ssl;

import java.io.File;

/**
 * 证书包，封装 mTLS 所需的三个证书文件路径。
 *
 * @param certificate     服务端证书
 * @param privateKey      服务端私钥
 * @param trustCertificate CA 证书（用于验证客户端）
 */
public record SslCertificateBundle(File certificate, File privateKey, File trustCertificate) {
}
