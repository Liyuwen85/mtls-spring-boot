package com.lyw.mtls.server.guard;

import com.lyw.mtls.server.NettyServerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionGuardTest {

    private ConnectionGuard guard;

    @BeforeEach
    void setUp() {
        NettyServerConfig config = new NettyServerConfig();
        NettyServerConfig.Guard guardConfig = new NettyServerConfig.Guard();
        guardConfig.setRateLimit(3);
        guardConfig.setRateWindowSeconds(10);
        guardConfig.setMaxConnectionsPerIp(2);
        guardConfig.setTlsFailureBanThreshold(2);
        guardConfig.setBanMinutes(1);
        config.setGuard(guardConfig);
        guard = new ConnectionGuard(config);
    }

    @Test
    void allowsNormalConnection() {
        assertNull(guard.checkConnection("10.0.0.1"));
    }

    @Test
    void blacklistRejectsConnection() {
        guard.addToBlacklist("10.0.0.1");
        String reason = guard.checkConnection("10.0.0.1");
        assertNotNull(reason);
        assertTrue(reason.contains("blacklisted"));
    }

    @Test
    void removeFromBlacklistAllowsConnection() {
        guard.addToBlacklist("10.0.0.1");
        guard.removeFromBlacklist("10.0.0.1");
        assertNull(guard.checkConnection("10.0.0.1"));
    }

    @Test
    void rateLimitRejectsExcessiveConnections() {
        String ip = "10.0.0.2";
        // rateLimit = 3
        assertNull(guard.checkConnection(ip)); // 1
        guard.onDisconnect(ip);
        assertNull(guard.checkConnection(ip)); // 2
        guard.onDisconnect(ip);
        assertNull(guard.checkConnection(ip)); // 3
        guard.onDisconnect(ip);

        // 4th should be rejected
        String reason = guard.checkConnection(ip);
        assertNotNull(reason);
        assertTrue(reason.contains("rate limit"));
    }

    @Test
    void perIpConcurrencyLimitRejectsExcess() {
        // Use a separate guard with high rate limit to isolate concurrency test
        NettyServerConfig config = new NettyServerConfig();
        NettyServerConfig.Guard g = new NettyServerConfig.Guard();
        g.setRateLimit(100);
        g.setRateWindowSeconds(10);
        g.setMaxConnectionsPerIp(2);
        g.setTlsFailureBanThreshold(100);
        g.setBanMinutes(1);
        config.setGuard(g);
        ConnectionGuard concurrencyGuard = new ConnectionGuard(config);

        String ip = "10.0.0.3";
        // maxConnectionsPerIp = 2
        assertNull(concurrencyGuard.checkConnection(ip)); // 1 active
        assertNull(concurrencyGuard.checkConnection(ip)); // 2 active

        // 3rd concurrent should be rejected
        String reason = concurrencyGuard.checkConnection(ip);
        assertNotNull(reason);
        assertTrue(reason.contains("max connections"));

        // After disconnect, should allow again
        concurrencyGuard.onDisconnect(ip);
        assertNull(concurrencyGuard.checkConnection(ip));
    }

    @Test
    void tlsFailureAutoBan() {
        String ip = "10.0.0.4";
        // tlsFailureBanThreshold = 2
        guard.onTlsFailure(ip);
        assertNull(guard.checkConnection(ip)); // still allowed after 1 failure
        guard.onDisconnect(ip);

        guard.onTlsFailure(ip);
        // Now should be auto-banned
        String reason = guard.checkConnection(ip);
        assertNotNull(reason);
        assertTrue(reason.contains("auto-banned"));
    }

    @Test
    void differentIpsAreIndependent() {
        guard.addToBlacklist("10.0.0.1");
        assertNotNull(guard.checkConnection("10.0.0.1"));
        assertNull(guard.checkConnection("10.0.0.2"));
    }
}
