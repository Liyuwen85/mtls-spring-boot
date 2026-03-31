package com.lyw.mtls.server.protocol;

import com.lyw.mtls.server.NettyServerConfig;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 消息分发器，将解码后的 {@link Packet} 分发给所有注册的 {@link PacketListener}。
 *
 * <p>根据监听器的 {@link PacketListener#async()} 返回值分为两组：
 * <ul>
 *   <li>同步监听器 — 在 Netty IO 线程直接回调</li>
 *   <li>异步监听器 — 提交到独立业务线程池（{@code biz-worker-*}）执行</li>
 * </ul>
 *
 * <p>单个监听器抛出的异常不会影响其他监听器的执行。
 * 业务线程池满时丢弃消息并记录警告日志，不会阻塞 IO 线程。
 *
 * @see PacketListener
 * @see PacketContext
 */
@Slf4j
public class PacketDispatcher {

    private final List<PacketListener> syncListeners;
    private final List<PacketListener> asyncListeners;
    private final ExecutorService asyncExecutor;
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    public PacketDispatcher(List<PacketListener> listeners, NettyServerConfig config) {
        this.syncListeners = listeners.stream().filter(l -> !l.async()).toList();
        this.asyncListeners = listeners.stream().filter(PacketListener::async).toList();

        int threads = config.getBusinessThreads();
        this.asyncExecutor = new ThreadPoolExecutor(
                threads, threads, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(8192),
                new ThreadFactory() {
                    private final AtomicInteger counter = new AtomicInteger();
                    @Override
                    public Thread newThread(Runnable r) {
                        Thread t = new Thread(r, "biz-worker-" + counter.getAndIncrement());
                        t.setDaemon(true);
                        return t;
                    }
                },
                new ThreadPoolExecutor.AbortPolicy());

        log.info("PacketDispatcher initialized: syncListeners={}, asyncListeners={}, businessThreads={}",
                syncListeners.size(), asyncListeners.size(), threads);
    }

    public CompletionStage<Void> dispatch(PacketContext ctx) {
        for (PacketListener listener : syncListeners) {
            try {
                listener.onPacket(ctx);
            } catch (Exception e) {
                log.error("Sync listener {} error: {}", listener.getClass().getSimpleName(),
                        e.getMessage(), e);
            }
        }

        if (!asyncListeners.isEmpty() && !shuttingDown.get()) {
            CompletableFuture<Void> completion = new CompletableFuture<>();
            try {
                asyncExecutor.execute(() -> {
                    try {
                        for (PacketListener listener : asyncListeners) {
                            try {
                                listener.onPacket(ctx);
                            } catch (Exception e) {
                                log.error("Async listener {} error: {}", listener.getClass().getSimpleName(),
                                        e.getMessage(), e);
                            }
                        }
                    } finally {
                        completion.complete(null);
                    }
                });
            } catch (RejectedExecutionException e) {
                log.warn("Async dispatch rejected (pool full or shutting down), dropping message from {}",
                        ctx.remoteAddress());
                completion.complete(null);
            }
            return completion;
        }

        return CompletableFuture.completedFuture(null);
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down business thread pool...");
        shuttingDown.set(true);
        asyncExecutor.shutdown();
        try {
            if (!asyncExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                asyncExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            asyncExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
