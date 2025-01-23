package com.shopstack.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the Nginx header inheritance bug: a {@code location} that declares any
 * {@code add_header} no longer inherits the server-level headers. Every location
 * with its own header must therefore repeat the security set.
 */
class NginxSecurityHeadersTest {

    private static final List<String> SECURITY_HEADERS = List.of(
            "X-Content-Type-Options",
            "X-Frame-Options",
            "Referrer-Policy",
            "Permissions-Policy",
            "Strict-Transport-Security",
            "Content-Security-Policy"
    );

    @Test
    void authLocationKeepsEveryServerSecurityHeader() throws IOException {
        String config = readRepositoryFile("development/nginx/nginx.conf");
        String authLocation = extractBlock(config, "location /api/auth/");

        assertTrue(authLocation.contains("add_header Cache-Control"),
                "auth responses must stay uncached");
        for (String header : SECURITY_HEADERS) {
            assertTrue(authLocation.contains("add_header " + header),
                    "location /api/auth/ lost " + header + " because it declares add_header");
        }
    }

    @Test
    void storefrontAssetLocationKeepsTheSecurityHeaders() throws IOException {
        String config = readRepositoryFile("shopstack-ui/nginx.conf");
        String assetsLocation = extractBlock(config, "location /assets/");

        assertTrue(assetsLocation.contains("add_header Cache-Control"),
                "fingerprinted assets should keep their cache policy");
        for (String header : SECURITY_HEADERS) {
            assertTrue(assetsLocation.contains("add_header " + header),
                    "location /assets/ lost " + header + " because it declares add_header");
        }
    }


    @Test
    void productionStorefrontImageRoutesApiAndWebhookToTheBackends() throws IOException {
        String config = readRepositoryFile("shopstack-ui/nginx.conf");

        assertTrue(config.contains("server ${CORE_UPSTREAM};"),
                "the core upstream must be configurable for Compose and Helm");
        assertTrue(config.contains("server ${PAYMENT_UPSTREAM};"),
                "the payment upstream must be configurable for Compose and Helm");

        String webhook = extractBlock(config, "location = /api/webhooks/stripe");
        assertTrue(webhook.contains("proxy_pass http://shopstack_payment/api/webhooks/stripe;"),
                "Stripe webhooks must reach the payment service, not the core");
        assertTrue(webhook.contains("Stripe-Signature"),
                "the webhook signature header must be forwarded");

        String api = extractBlock(config, "location /api/");
        assertTrue(api.contains("proxy_pass http://shopstack_core;"),
                "/api/ must be proxied to the core service");
        assertTrue(api.contains("proxy_set_header Authorization"),
                "the access token must be forwarded to the core service");

        String paymentApi = extractBlock(config, "location /payment-api/");
        assertTrue(paymentApi.contains("proxy_pass http://shopstack_payment/api/;"),
                "/payment-api/ must be proxied to the payment service");

        String spa = extractBlock(config, "location / {");
        assertTrue(spa.contains("try_files $uri $uri/ /index.html;"),
                "client-side routes need the SPA fallback");
    }

    @Test
    void productionUiImageIsSelfContainedAndHasAHealthcheck() throws IOException {
        String dockerfile = readRepositoryFile("shopstack-ui/Dockerfile");

        assertTrue(dockerfile.contains("/etc/nginx/templates/default.conf.template"),
                "the Nginx config must be rendered at container start");
        assertTrue(dockerfile.contains("nginx -t"),
                "the image build must validate the Nginx configuration");
        assertTrue(dockerfile.contains("HEALTHCHECK"),
                "the production image needs a healthcheck");
        assertTrue(dockerfile.contains("ARG VITE_API_BASE_URL="),
                "same-origin must be the default API base URL");
        assertFalse(dockerfile.contains("VITE_API_BASE_URL=http://localhost"),
                "the production build must not default to localhost");
    }

    @Test
    void healthEndpointsAvoidLocationLevelAddHeader() throws IOException {
        assertFalse(extractBlock(readRepositoryFile("development/nginx/nginx.conf"),
                "location /health").contains("add_header"),
                "use default_type instead of add_header so /health inherits the security headers");
        assertFalse(extractBlock(readRepositoryFile("shopstack-ui/nginx.conf"),
                "location = /health").contains("add_header"),
                "use default_type instead of add_header so /health inherits the security headers");
    }

    private String readRepositoryFile(String relativePath) throws IOException {
        Path direct = Path.of("..", relativePath);
        Path fromRoot = Path.of(relativePath);
        Path path = Files.exists(direct) ? direct : fromRoot;
        return Files.readString(path);
    }

    /**
     * Returns the brace-delimited block that starts at the first occurrence of the
     * marker. Nginx configuration is simple enough for this small parser.
     */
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
