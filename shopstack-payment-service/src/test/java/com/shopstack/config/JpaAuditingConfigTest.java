package com.shopstack.config;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.AuditorAware;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for JpaAuditingConfig.
 */
class JpaAuditingConfigTest {

    @Test
    void testAuditorAwareReturnsSystemAuditor() {
        JpaAuditingConfig config = new JpaAuditingConfig();
        AuditorAware<String> auditorAware = config.auditorAware();

        Optional<String> currentAuditor = auditorAware.getCurrentAuditor();

        assertTrue(currentAuditor.isPresent());
        assertEquals("SYSTEM", currentAuditor.get());
    }
}
