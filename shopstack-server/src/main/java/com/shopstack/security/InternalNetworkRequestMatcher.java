package com.shopstack.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Matches requests whose socket peer is on a loopback, link-local, site-local or
 * IPv6 unique-local address.
 *
 * <p>Management endpoints other than {@code health} and {@code info} expose
 * operational data (JVM, HTTP, Kafka and database metrics). They are not meant
 * for the public internet, but Prometheus still needs to scrape them from the
 * private Compose network. This matcher implements that boundary without
 * trusting {@code X-Forwarded-For}, which a caller can spoof when the service is
 * exposed directly.</p>
 */
public final class InternalNetworkRequestMatcher implements RequestMatcher {

    /**
     * IPv6 unique-local prefix ({@code fc00::/7}).
     */
    private static final int IPV6_UNIQUE_LOCAL_MASK = 0xfe;

    /**
     * IPv6 unique-local marker.
     */
    private static final int IPV6_UNIQUE_LOCAL_PREFIX = 0xfc;

    @Override
    public boolean matches(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();
        if (!StringUtils.hasText(remoteAddress)
                || !remoteAddress.matches("[0-9a-fA-F:.]+")
                || (!remoteAddress.contains(".") && !remoteAddress.contains(":"))) {
            // Reject hostnames before getByName() can trigger a DNS lookup.
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(remoteAddress);
            if (address.isLoopbackAddress()
                    || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress()) {
                return true;
            }
            byte[] raw = address.getAddress();
            return raw.length == 16
                    && (raw[0] & IPV6_UNIQUE_LOCAL_MASK) == IPV6_UNIQUE_LOCAL_PREFIX;
        } catch (UnknownHostException exception) {
            return false;
        }
    }
}
