package com.shopstack.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Actuator metrics stay reachable for Prometheus on the Compose network but not
 * for public peers.
 */
class InternalNetworkRequestMatcherTest {

    private final InternalNetworkRequestMatcher matcher = new InternalNetworkRequestMatcher();

    @Test
    void loopbackAndPrivateAddressesAreInternal() {
        assertTrue(matches("127.0.0.1"));
        assertTrue(matches("::1"));
        assertTrue(matches("10.1.2.3"));
        assertTrue(matches("172.18.0.5"));
        assertTrue(matches("192.168.1.10"));
        assertTrue(matches("fd00::1"));
    }

    @Test
    void publicAddressesAreNotInternal() {
        assertFalse(matches("203.0.113.10"));
        assertFalse(matches("8.8.8.8"));
        assertFalse(matches("2001:4860:4860::8888"));
    }

    @Test
    void missingOrMalformedPeerFailsClosed() {
        assertFalse(matches(""));
        assertFalse(matches("not-an-address"));
        MockHttpServletRequest empty = new MockHttpServletRequest();
        empty.setRemoteAddr("");
        assertFalse(matcher.matches(empty));
    }

    private boolean matches(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddress);
        return matcher.matches(request);
    }
}
