package com.example.demo;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.RecursiveTask;
import java.util.function.Supplier;

@Slf4j
@Service
public class ForkJoinMDCDemo {

    static class MdcAwareRecursiveTask<T> extends RecursiveTask<T> {
        private final Map<String, String> parentMdcContext;
        private final Supplier<T> task;

        public MdcAwareRecursiveTask(Supplier<T> task) {
            this.parentMdcContext = MDC.getCopyOfContextMap();
            this.task = task;
        }

        @Override
        protected T compute() {
            Map<String, String> previousContext = null;
            if (parentMdcContext != null) {
                previousContext = MDC.getCopyOfContextMap();
                MDC.setContextMap(parentMdcContext);
            }

            try {
                return task.get();
            } finally {
                if (previousContext != null) {
                    MDC.setContextMap(previousContext);
                } else {
                    MDC.clear();
                }
            }
        }
    }

    public void testForkJoin() {
        MDC.put("traceId", "forkjoin-456");

        ForkJoinPool pool = new ForkJoinPool();
        ForkJoinTask<String> task = new MdcAwareRecursiveTask<>(() -> {
            log.info("Task");
            // 子任务中MDC被正确传递
            return "结果";
        });

        pool.invoke(task);
    }
}
