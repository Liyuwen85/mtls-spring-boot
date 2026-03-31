package com.example.demo;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
@Slf4j
public class AsyncMDCService {

    @Async
    public CompletableFuture<String> asyncProcess(String data){
        // 这里会自动继承调用线程的MDC
        log.info("异步处理数据: {}", data);  // 自动携带父线程MDC

        // 可以添加子线程特有的MDC
        MDC.put("asyncTaskId", UUID.randomUUID().toString());
        log.info("异步任务处理中");

        return CompletableFuture.completedFuture("处理完成");
    }

}
