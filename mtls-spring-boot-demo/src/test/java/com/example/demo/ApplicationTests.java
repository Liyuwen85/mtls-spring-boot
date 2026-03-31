package com.example.demo;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "netty.server.port=0",
        "server.port=0"
})
class ApplicationTests {

	@Test
	void contextLoads() {
	}

}
