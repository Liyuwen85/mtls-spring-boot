package com.lyw.mtls.server.guard;

import com.lyw.mtls.server.NettyServerConfig;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 连接防护核心组件，提供四层防护机制：
 *
 * <ol>
 *   <li>IP 黑名单 — 手动管理，永久拒绝</li>
 *   <li>自动封禁 — TLS 握手失败次数超过阈值后自动封禁，带过期时间</li>
 *   <li>连接频率限制 — 滑动窗口内单 IP 最大连接次数</li>
 *   <li>单 IP 并发上限 — 限制同一 IP 的同时活跃连接数</li>
 * </ol>
 *
 * <p>线程安全，所有状态使用 {@link ConcurrentHashMap} 和原子类管理。
 * 可通过 {@link #addToBlacklist(String)} / {@link #removeFromBlacklist(String)} 运行时动态管理黑名单。
 *
 * @see ConnectionGuardHandler
 * @see NettyServerConfig.Guard
 */
@Slf4j
public class ConnectionGuard {

    private final NettyServerConfig.Guard config;

    /** Manually added permanent blacklist */
    private final Set<String> blacklist = new CopyOnWriteArraySet<>();

    /** Auto-banned IPs with expiry time */
    private final ConcurrentHashMap<String, Instant> autoBanned = new ConcurrentHashMap<>();

    /** Per-IP connection timestamps for rate limiting */
    private final ConcurrentHashMap<String, ConcurrentLinkedDeque<Long>> connectTimestamps = new ConcurrentHashMap<>();

    /** Per-IP active connection count */
    private final ConcurrentHashMap<String, AtomicInteger> activeConnections = new ConcurrentHashMap<>();

    /** Per-IP TLS handshake failure count */
    private final ConcurrentHashMap<String, AtomicInteger> tlsFailures = new ConcurrentHashMap<>();

    public ConnectionGuard(NettyServerConfig serverConfig) {
        this.config = serverConfig.getGuard();
    }

    /**
     * Check if a new connection from this IP should be accepted.
     * Returns null if allowed, or a rejection reason string.
     */
    public String checkConnection(String ip) {
        // 1. Permanent blacklist
        if (blacklist.contains(ip)) {
            return "blacklisted";
        }

        // 2. Auto-ban check (with lazy expiry)
        Instant banExpiry = autoBanned.get(ip);
        if (banExpiry != null) {
            if (Instant.now().isBefore(banExpiry)) {
                return "auto-banned until " + banExpiry;
            }
            autoBanned.remove(ip);
            tlsFailures.remove(ip);
        }

        // 3. Rate limiting
        long now = System.currentTimeMillis();
        long windowStart = now - config.getRateWindowSeconds() * 1000L;
        ConcurrentLinkedDeque<Long> timestamps = connectTimestamps
                .computeIfAbsent(ip, k -> new ConcurrentLinkedDeque<>());
        // Evict old entries
        while (!timestamps.isEmpty() && timestamps.peekFirst() < windowStart) {
            timestamps.pollFirst();
        }
        if (timestamps.size() >= config.getRateLimit()) {
            return "rate limit exceeded (" + config.getRateLimit() + "/" + config.getRateWindowSeconds() + "s)";
        }
        timestamps.addLast(now);

        // 4. Per-IP concurrency limit
        int current = activeConnections
                .computeIfAbsent(ip, k -> new AtomicInteger(0))
                .incrementAndGet();
        if (current > config.getMaxConnectionsPerIp()) {
            activeConnections.get(ip).decrementAndGet();
            return "max connections per IP exceeded (" + config.getMaxConnectionsPerIp() + ")";
        }

        return null; // allowed
    }

    /** Called when a connection is closed to decrement the active count. */
    public void onDisconnect(String ip) {
        AtomicInteger count = activeConnections.get(ip);
        if (count != null && count.decrementAndGet() <= 0) {
            activeConnections.remove(ip);
        }
        // Clean up empty rate-limit entries to prevent unbounded map growth
        ConcurrentLinkedDeque<Long> timestamps = connectTimestamps.get(ip);
        if (timestamps != null) {
            long windowStart = System.currentTimeMillis() - config.getRateWindowSeconds() * 1000L;
            while (!timestamps.isEmpty() && timestamps.peekFirst() < windowStart) {
                timestamps.pollFirst();
            }
            if (timestamps.isEmpty()) {
                connectTimestamps.remove(ip);
            }
        }
    }

    /** Called when a TLS handshake fails. May trigger auto-ban. */
    public void onTlsFailure(String ip) {
        int failures = tlsFailures
                .computeIfAbsent(ip, k -> new AtomicInteger(0))
                .incrementAndGet();
        if (failures >= config.getTlsFailureBanThreshold()) {
            Instant expiry = Instant.now().plusSeconds(config.getBanMinutes() * 60L);
            autoBanned.put(ip, expiry);
            log.warn("Auto-banned IP {} for {} minutes after {} TLS failures",
                    ip, config.getBanMinutes(), failures);
        }
    }

    // --- Manual blacklist management ---

    public void addToBlacklist(String ip) {
        blacklist.add(ip);
        log.info("IP {} added to blacklist", ip);
    }

    public void removeFromBlacklist(String ip) {
        blacklist.remove(ip);
        log.info("IP {} removed from blacklist", ip);
    }

    public Set<String> getBlacklist() {
        return Set.copyOf(blacklist);
    }
}
