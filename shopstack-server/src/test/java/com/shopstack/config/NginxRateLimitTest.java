package com.shopstack.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Nginx must rate limit the whole API, not only the login endpoint. The README
 * and development guide both claim that API routes are limited, so this test
 * keeps the configuration and the documentation aligned.
 */
class NginxRateLimitTest {

    @Test
    void everyApiRouteUsesARateLimitZone() throws IOException {
        String config = read("development/nginx/nginx.conf");

        assertTrue(config.contains("limit_req_zone $binary_remote_addr zone=auth_limit"),
                "the login endpoint needs its strict zone");
        assertTrue(config.contains("limit_req_zone $binary_remote_addr zone=api_limit"),
                "the generic API zone must be declared");

        assertTrue(extractBlock(config, "location /api/auth/").contains("limit_req zone=auth_limit"),
                "/api/auth/ must keep the strict login limit");
        assertTrue(extractBlock(config, "location /api/ {").contains("limit_req zone=api_limit"),
                "/api/ must use the generic API limit");
        assertTrue(extractBlock(config, "location /payment-api/").contains("limit_req zone=api_limit"),
                "the payment API route must be limited too");
        assertTrue(extractBlock(config, "location /notification-api/").contains("limit_req zone=api_limit"),
                "the notification API route must be limited too");
    }

    private String read(String relativePath) throws IOException {
        Path direct = Path.of("..", relativePath);
        Path fromRoot = Path.of(relativePath);
        return Files.readString(Files.exists(direct) ? direct : fromRoot);
    }

    private String extractBlock(String config, String marker) {
        int start = config.indexOf(marker);
        assertTrue(start >= 0, "missing block: " + marker);

        int firstBrace = config.indexOf('{', start);
        int depth = 0;
        for (int index = firstBrace; index < config.length(); index++) {
            char current = config.charAt(index);
            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;
                if (depth == 0) {
                    return config.substring(start, index + 1);
                }
            }
        }
        throw new AssertionError("unterminated block: " + marker);
    }
}
