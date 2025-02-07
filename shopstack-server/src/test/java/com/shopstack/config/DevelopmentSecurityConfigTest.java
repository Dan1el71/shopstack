package com.shopstack.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The local Compose stack must not publish an unauthenticated Redis or hide the
 * password from the core service.
 */
class DevelopmentSecurityConfigTest {

    @Test
    void redisIsPasswordProtectedAndBoundToLoopback() throws IOException {
        String compose = read("development/docker-compose.yml");

        assertTrue(compose.contains("127.0.0.1:6379:6379"),
                "Redis must not be published on every interface");
        assertTrue(compose.contains("--requirepass"),
                "Redis must require a password even on the Compose network");
        assertTrue(compose.contains("SPRING_DATA_REDIS_PASSWORD"),
                "the core service must receive the Redis password");
        assertTrue(read("development/.env.example").contains("REDIS_PASSWORD="),
                "the required password must be documented in .env.example");
    }

    private String read(String relativePath) throws IOException {
        Path direct = Path.of("..", relativePath);
        Path fromRoot = Path.of(relativePath);
        return Files.readString(Files.exists(direct) ? direct : fromRoot);
    }
}
