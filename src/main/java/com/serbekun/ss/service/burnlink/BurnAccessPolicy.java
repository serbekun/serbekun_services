package com.serbekun.ss.service.burnlink;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Normalized and validated access rules shared by the self-destructing tools
 * (burn link and burn image): allowed device types, browsers, IP whitelist and
 * IP blacklist. Empty lists mean "no restriction"; the IP blacklist always wins
 * over the whitelist.
 */
public final class BurnAccessPolicy {

    private final List<String> devices;
    private final List<String> browsers;
    private final List<String> ipWhitelist;
    private final List<String> ipBlacklist;

    private BurnAccessPolicy(List<String> devices, List<String> browsers,
            List<String> ipWhitelist, List<String> ipBlacklist) {
        this.devices = devices;
        this.browsers = browsers;
        this.ipWhitelist = ipWhitelist;
        this.ipBlacklist = ipBlacklist;
    }

    /**
     * Validates and normalizes caller-supplied rules.
     *
     * @throws IllegalArgumentException on unknown device/browser values or
     *         invalid IP/CIDR entries
     */
    public static BurnAccessPolicy of(List<String> devices, List<String> browsers,
            List<String> ipWhitelist, List<String> ipBlacklist) {
        return new BurnAccessPolicy(
                normalizeDevices(devices),
                normalizeBrowsers(browsers),
                normalizeIps(ipWhitelist, "ipWhitelist"),
                normalizeIps(ipBlacklist, "ipBlacklist"));
    }

    /**
     * Wraps rules that were already validated and stored (e.g. loaded from
     * disk), without re-validating them.
     */
    public static BurnAccessPolicy fromStored(List<String> devices, List<String> browsers,
            List<String> ipWhitelist, List<String> ipBlacklist) {
        return new BurnAccessPolicy(
                devices == null ? List.of() : List.copyOf(devices),
                browsers == null ? List.of() : List.copyOf(browsers),
                ipWhitelist == null ? List.of() : List.copyOf(ipWhitelist),
                ipBlacklist == null ? List.of() : List.copyOf(ipBlacklist));
    }

    /** @return true when the visitor satisfies device, browser and IP rules */
    public boolean allows(String userAgent, String clientIp) {
        if (!UserAgentClassifier.allowed(UserAgentClassifier.device(userAgent), devices)) {
            return false;
        }
        if (!UserAgentClassifier.allowed(UserAgentClassifier.browser(userAgent), browsers)) {
            return false;
        }
        return IpAccessList.isAllowed(clientIp, ipWhitelist, ipBlacklist);
    }

    public List<String> devices() { return devices; }

    public List<String> browsers() { return browsers; }

    public List<String> ipWhitelist() { return ipWhitelist; }

    public List<String> ipBlacklist() { return ipBlacklist; }

    private static List<String> normalizeDevices(List<String> devices) {
        List<String> result = normalizeList(devices);
        for (String device : result) {
            if (!UserAgentClassifier.DEVICES.contains(device)) {
                throw new IllegalArgumentException("unknown device: " + device
                        + " (supported: " + String.join(", ", UserAgentClassifier.DEVICES) + ")");
            }
        }
        return result;
    }

    private static List<String> normalizeBrowsers(List<String> browsers) {
        List<String> result = normalizeList(browsers);
        for (String browser : result) {
            if (!UserAgentClassifier.BROWSERS.contains(browser)) {
                throw new IllegalArgumentException("unknown browser: " + browser
                        + " (supported: " + String.join(", ", UserAgentClassifier.BROWSERS) + ")");
            }
        }
        return result;
    }

    private static List<String> normalizeIps(List<String> ips, String field) {
        List<String> result = new ArrayList<>(normalizeList(ips));
        for (String ip : result) {
            if (!IpAccessList.isValidEntry(ip)) {
                throw new IllegalArgumentException(field + " contains an invalid IP or CIDR: " + ip);
            }
        }
        return List.copyOf(result);
    }

    private static List<String> normalizeList(List<String> values) {
        if (values == null) {
            return List.of();
        }
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                distinct.add(value.trim().toLowerCase());
            }
        }
        return List.copyOf(distinct);
    }
}
