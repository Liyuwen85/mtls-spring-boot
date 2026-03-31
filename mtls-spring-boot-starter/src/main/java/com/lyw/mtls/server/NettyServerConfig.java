package com.lyw.mtls.server;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "netty.server")
public class NettyServerConfig {

    private int port = 8443;
    private int businessThreads = 8;
    private int shutdownTimeoutSeconds = 30;
    private boolean enableApplicationAck = true;
    private boolean enableApplicationBusinessAck = false;
    private boolean enableApplicationBusinessAckDetails = false;
    private boolean assumePeerSupportsApplicationAck = false;
    private int applicationAckTimeoutMillis = 1500;
    private int applicationAckMaxRetries = 3;
    private int applicationAckWindowSize = 0;
    private int applicationDedupCacheSize = 4096;
    private int applicationDedupTtlSeconds = 300;
    private Ssl ssl = new Ssl();
    private Guard guard = new Guard();
    private Mq mq = new Mq();

    @Data
    public static class Ssl {
        /** SSL 证书提供模式：static（文件）、dev-auto（自动生成）、acme（Smallstep CA） */
        private String provider = "static";
        private String certificate;
        private String privateKey;
        private String trustCertificate;
        private Dev dev = new Dev();
        private Acme acme = new Acme();
    }

    @Data
    public static class Dev {
        /** 自动生成的证书输出目录 */
        private String certDir = "certs/dev";
        /** 证书有效期（天） */
        private int validityDays = 90;
        /** 服务端证书 SAN */
        private String[] sans = {"localhost", "127.0.0.1"};
    }

    @Data
    public static class Acme {
        /** step-ca URL */
        private String caUrl;
        /** step-ca root CA 证书路径，用作 trustCertificate */
        private String rootCa;
        /** 证书 Subject（域名） */
        private String subject;
        /** step-ca provisioner 名称 */
        private String provisioner;
        /** 到期前多少天自动续期 */
        private int renewBeforeDays = 7;
        /** 证书存储目录 */
        private String certDir = "certs/acme";
    }

    @Data
    public static class Guard {
        /** Max new connections per IP within the rate window */
        private int rateLimit = 20;
        /** Rate limit sliding window in seconds */
        private int rateWindowSeconds = 10;
        /** Max concurrent connections per IP */
        private int maxConnectionsPerIp = 100;
        /** TLS handshake failures before auto-ban */
        private int tlsFailureBanThreshold = 5;
        /** Auto-ban duration in minutes */
        private int banMinutes = 30;
    }

    @Data
    public static class Mq {
        /** 是否启用 RabbitMQ 桥接 */
        private boolean enabled = false;
        /** 当前节点 ID，用于生成独立的 outbound 队列。为空时自动生成 UUID */
        private String nodeId;
        /** 入站队列名（Netty → 业务），所有节点共享 */
        private String inboundQueue = "packet.inbound";
        /** 出站队列名前缀（业务 → Netty），实际队列为 {outboundQueuePrefix}.{nodeId} */
        private String outboundQueuePrefix = "packet.outbound";
        /** 交换机名 */
        private String exchange = "packet.exchange";
        /** outbound 队列消息 TTL（秒），超时未消费的响应自动丢弃 */
        private int responseTtlSeconds = 30;
    }
}
