package com.evinfraspace.CapitalTracker;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.evinfraspace.CapitalTracker.support.PostgresTestcontainersConfiguration;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
class CapitalTrackerApplicationTests {

	@Test
	void contextLoads() {
	}
}
