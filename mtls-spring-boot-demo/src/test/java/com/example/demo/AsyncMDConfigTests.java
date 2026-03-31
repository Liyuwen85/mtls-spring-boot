package com.example.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "netty.server.port=0",
        "server.port=0"
})
public class AsyncMDConfigTests {

    @Autowired
    private AsyncMDCService asyncMDCService;

    @Test
    public void testAsync(){
        asyncMDCService.asyncProcess("test mdc");
    }

    @Autowired
    private ForkJoinMDCDemo forkJoinMDCDemo;

    @Test
    public void testForkJoin(){
        forkJoinMDCDemo.testForkJoin();
    }
}
