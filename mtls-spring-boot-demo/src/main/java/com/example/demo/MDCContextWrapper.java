package com.example.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Supplier;

public class MDCContextWrapper {

    /**
     * 包装Supplier，传递MDC上下文
     */
    public static <T> Supplier<T> wrap(Supplier<T> supplier) {
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        return () -> {
            if (mdcContext != null) {
                MDC.setContextMap(mdcContext);
            }
            try {
                return supplier.get();
            } finally {
                MDC.clear();
            }
        };
    }

    /**
     * 包装Runnable，传递MDC上下文
     */
    public static Runnable wrap(Runnable runnable) {
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        return () -> {
            if (mdcContext != null) {
                MDC.setContextMap(mdcContext);
            }
            try {
                runnable.run();
            } finally {
                MDC.clear();
            }
        };
    }

    /**
     * 包装CompletableFuture.supplyAsync
     */
    public static <T> CompletableFuture<T> supplyAsyncWithContext(
            Supplier<T> supplier, Executor executor) {
        return CompletableFuture.supplyAsync(wrap(supplier), executor);
    }

    /**
     * 包装CompletableFuture.runAsync
     */
    public static CompletableFuture<Void> runAsyncWithContext(
            Runnable runnable, Executor executor) {
        return CompletableFuture.runAsync(wrap(runnable), executor);
    }

    private static final Logger log = LoggerFactory.getLogger(MDCContextWrapper.class);

    public static void main(String[] args) {
        // 设置父线程MDC
        MDC.put("traceId", "future-123");
        MDC.put("userId", "user002");

        log.info("开始异步任务");

        // 使用包装器
        CompletableFuture<String> future = MDCContextWrapper.supplyAsyncWithContext(() -> {
            log.info("异步任务执行中");  // 输出: [future-123] [user002] 异步任务执行中
            return "异步结果";
        }, ForkJoinPool.commonPool());

        // 继续处理
        log.info("父线程继续执行");  // 输出: [future-123] [user002] 父线程继续执行

        future.thenAccept(result -> {
            log.info("异步结果: {}", result);  // 输出: [future-123] [user002] 异步结果: 异步结果
        });

        MDC.clear();
    }

}