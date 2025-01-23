package com.shopstack.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The monitoring profile must provide real dashboards and alert rules, not only
 * an empty Grafana provider.
 */
class MonitoringConfigTest {

    @Test
    void prometheusLoadsCheckoutPaymentAndOutboxAlerts() throws IOException {
        String rules = read("development/prometheus/alerts.yml");

        assertTrue(rules.contains("CheckoutServerErrorRate"));
        assertTrue(rules.contains("PaymentServerErrorRate"));
        assertTrue(rules.contains("OutboxBacklogGrowing"));
        assertTrue(rules.contains("OutboxDeliveryStalled"));
        assertTrue(rules.contains("shopstack_outbox_pending_events"));
        assertTrue(rules.contains("OrderExpiryBacklog"));
        assertTrue(rules.contains("shopstack_orders_stale"));
        assertTrue(rules.contains("RefundReconciliationBacklog"));
        assertTrue(rules.contains("shopstack_refunds_pending"));
        assertTrue(read("development/prometheus/prometheus.yml").contains("alerts.yml"));
    }

    @Test
    void grafanaProvisioningContainsTheShopstackDashboard() throws IOException {
        JsonNode dashboard = new ObjectMapper()
                .readTree(read("development/grafana/provisioning/dashboards/shopstack-overview.json"));

        assertTrue(dashboard.path("title").asText().contains("Shopstack"));
        assertTrue(dashboard.path("panels").size() >= 7, "dashboard must cover HTTP, checkout, payments and outbox");
        assertTrue(dashboard.path("panels").toString().contains("shopstack_outbox_pending_events"));
        assertTrue(dashboard.path("panels").toString().contains("/api/order"));
    }

    private String read(String relativePath) throws IOException {
        Path direct = Path.of("..", relativePath);
        Path fromRoot = Path.of(relativePath);
        return Files.readString(Files.exists(direct) ? direct : fromRoot);
    }
}
