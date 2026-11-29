package net.ooder.chatnext.service.tool;

import java.net.InetAddress;
import java.util.List;
import java.util.Locale;

/** 出站 HTTP 工具的域名校验。 */
public final class HostGuard {

    private HostGuard() {
    }

    /** 拒绝回环、私网、链路本地等地址，防止 SSRF。 */
    public static void rejectPrivate(String host) throws Exception {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.equals("localhost") || normalized.endsWith(".local") || normalized.endsWith(".internal")) {
            throw new IllegalArgumentException("private host is not allowed");
        }
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress()
                    || address.isMulticastAddress()) {
                throw new IllegalArgumentException("private address is not allowed: " + address.getHostAddress());
            }
        }
    }

    /** 域名白名单匹配：精确匹配或后缀匹配（`example.com` 允许 `api.example.com`）。 */
    public static void requireAllowed(String host, List<String> allowedHosts) {
        if (allowedHosts == null || allowedHosts.isEmpty()) {
            throw new IllegalArgumentException("http.post is not configured; add chatnext.tools.http.allowed-hosts");
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        for (String allowed : allowedHosts) {
            if (allowed == null || allowed.isBlank()) {
                continue;
            }
            String candidate = allowed.toLowerCase(Locale.ROOT).trim();
            if (normalized.equals(candidate) || normalized.endsWith("." + candidate)) {
                return;
            }
        }
        throw new IllegalArgumentException("host is not in the allow list: " + host);
    }
}
