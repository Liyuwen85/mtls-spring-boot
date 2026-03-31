package com.lyw.mtls.server;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

/**
 * Netty 服务器健康检查指示器，暴露给 Spring Boot Actuator。
 *
 * <p>LB 通过 {@code /actuator/health} 端点探测节点状态，
 * 返回 TCP 端口和当前活跃连接数。
 */
public class NettyServerHealthIndicator implements HealthIndicator {

    private final NettyTcpServer nettyTcpServer;

    public NettyServerHealthIndicator(NettyTcpServer nettyTcpServer) {
        this.nettyTcpServer = nettyTcpServer;
    }

    @Override
    public Health health() {
        if (nettyTcpServer.isRunning()) {
            return Health.up()
                    .withDetail("tcpPort", nettyTcpServer.getPort())
                    .withDetail("activeConnections", nettyTcpServer.getActiveConnections())
                    .build();
        }
        return Health.down().withDetail("reason", "Netty server is not running").build();
    }
}
