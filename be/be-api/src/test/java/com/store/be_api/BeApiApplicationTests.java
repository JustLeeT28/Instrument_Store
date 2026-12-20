package com.store.be_api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:context;MODE=PostgreSQL")
class BeApiApplicationTests {

	@Test
	void contextLoads() {
	}

}
