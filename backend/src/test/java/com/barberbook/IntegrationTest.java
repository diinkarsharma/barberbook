package com.barberbook;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Put this on every integration test class.
 * Identical configuration on every class means Spring reuses one application context,
 * so PostgreSQL and Redis containers start once for the whole test run.
 * RANDOM_PORT starts a real Tomcat on a free port (read it with @Value("${local.server.port}")),
 * so tests can send real HTTP requests; MockMvc keeps working alongside it.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public @interface IntegrationTest {
}
