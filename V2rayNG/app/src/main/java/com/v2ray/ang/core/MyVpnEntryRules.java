package com.v2ray.ang.core;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;

/**
 * Stateless matching rules for the two records returned in a MyVPN subscription.
 * No disk, network or Android dependencies. Only the matching GUID leaves the matcher.
 */
public final class MyVpnEntryRules {
    private static final String RESERVE = " · Резерв";
    private static final String MAINTENANCE = " · техработы";
    private static final String XHTTP = " · антиглушилка";
    private static final String WL = " · белый список";

    private MyVpnEntryRules() {}

    public static boolean ownsSubscription(String url) {
        if (url == null) return false;
        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme();
            if ((!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))
                    || uri.getRawUserInfo() != null || uri.getHost() == null) return false;
            if (!"mysvyaz05.ru".equalsIgnoreCase(uri.getHost())
                    && !"185.237.186.21".equals(uri.getHost())) return false;
            return uri.getRawPath() != null && uri.getRawPath().matches("/s/[A-Za-z0-9_-]+/?");
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    /** Preserve opaque query parameters, including an already registered device ID. */
    public static String secureSubscription(String url) {
        if (!ownsSubscription(url)) return url;
        URI uri = URI.create(url.trim());
        int port = uri.getPort();
        if (port != -1 && port != ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80)) return url;
        return "https://mysvyaz05.ru" + uri.getRawPath()
                + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
    }

    public static String deviceSubscription(String url, String device, String encodedModel) {
        String secure = secureSubscription(url);
        if (device == null || device.isEmpty() || !ownsSubscription(secure)
                || !secure.startsWith("https://mysvyaz05.ru/s/")) return secure;
        URI uri = URI.create(secure);
        String query = uri.getRawQuery();
        if (query != null) {
            for (String part : query.split("&")) {
                if (part.startsWith("d=") || part.startsWith("%64=")) return secure;
            }
        }
        int index = secure.indexOf('#');
        String base = index < 0 ? secure : secure.substring(0, index);
        String suffix = index < 0 ? "" : secure.substring(index);
        return base + (query == null ? "?" : query.isEmpty() ? "" : "&")
                + "d=" + device + "&m=" + encodedModel + suffix;
    }

    /** The panel may add or remove a maintenance notice without changing the route. */
    public static String label(String value) {
        return value == null ? "" : value.trim().replace(MAINTENANCE, "").trim();
    }

    private static String hostKey(String host) {
        if (host == null) return "";
        String result = host.trim().toLowerCase(Locale.ROOT);
        if (result.startsWith("[") && result.endsWith("]"))
            result = result.substring(1, result.length() - 1);
        return result.endsWith(".") ? result.substring(0, result.length() - 1) : result;
    }

    public static boolean warned(String title) {
        return title != null && title.contains(MAINTENANCE);
    }

    /** Alternate exits must be a known pair in exactly the same mode, never a manual backup. */
    public static boolean alternate(String title, String candidate) {
        String a = label(title), b = label(candidate);
        if (!base(a) && !legacyVariant(a)) return false;
        String nl = "🇳🇱 Нидерланды", de = "🇩🇪 Германия";
        for (String mode : new String[] {"", XHTTP, WL}) {
            if ((nl + mode).equals(a)) return (de + mode).equals(b);
            if ((de + mode).equals(a)) return (nl + mode).equals(b);
        }
        return false;
    }

    public static boolean manualReserve(String title) {
        return label(title).endsWith(RESERVE);
    }

    public static boolean base(String title) {
        String name = label(title);
        return !name.isEmpty() && !name.contains(" · ");
    }

    public static boolean directNetherlands(String title) {
        return !warned(title) && "🇳🇱 Нидерланды · Напрямую".equals(label(title));
    }

    public static boolean legacyVariant(String title) {
        String name = label(title);
        return name.endsWith(XHTTP) || name.endsWith(WL);
    }

    private static int flagLength(String name) {
        if (name.length() < 4) return 0;
        int first = name.codePointAt(0);
        int second = name.codePointAt(2);
        return first >= 0x1F1E6 && first <= 0x1F1FF &&
                second >= 0x1F1E6 && second <= 0x1F1FF ? 4 : 0;
    }

    /** For selection only. Pair construction still requires an exact title and transport match. */
    public static boolean sameCountry(String a, String b) {
        String x = label(a).split(" · ", 2)[0].trim();
        String y = label(b).split(" · ", 2)[0].trim();
        int xf = flagLength(x), yf = flagLength(y);
        if (xf != 0 && yf != 0 && !x.regionMatches(0, y, 0, xf)) return false;
        String country = x.substring(xf).trim();
        return !country.isEmpty() && country.equalsIgnoreCase(y.substring(yf).trim());
    }

    public static boolean isVariant(String baseTitle, String candidate, String variant) {
        String suffix = " · " + variant;
        return base(baseTitle) && (suffix.equals(WL) || suffix.equals(XHTTP))
                && label(candidate).equals(label(baseTitle) + suffix);
    }

    public static boolean sameVariant(String a, String b) {
        String[] x = label(a).split(" · ", 2);
        String[] y = label(b).split(" · ", 2);
        return sameCountry(a, b) && x.length == y.length && (x.length == 1 || x[1].equals(y[1]));
    }

    public static final class Node {
        private final String guid;
        private final String group;
        private final String title;
        private final String host;
        private final int port;
        // An in-memory connection identity without metadata, host and port. Never logged or stored.
        private final Object transport;

        public Node(String guid, String group, String title, String host, int port, Object transport) {
            this.guid = guid;
            this.group = group;
            this.title = label(title);
            this.host = hostKey(host);
            this.port = port;
            this.transport = transport;
        }

        private boolean valid() {
            return guid != null && !guid.isEmpty() && group != null && !group.isEmpty()
                    && !host.isEmpty() && port > 0 && port <= 65535 && transport != null;
        }
    }

    public static String reserve(Node main, Iterable<Node> candidates) {
        if (main == null || !main.valid() || !base(main.title)) return null;
        String found = null;
        for (Node node : candidates) {
            if (node == null || !node.valid() || main.guid.equals(node.guid)
                    || !main.group.equals(node.group) || main.host.equals(node.host)
                    || !(main.title + RESERVE).equals(node.title)
                    || !Objects.equals(main.transport, node.transport)) continue;
            if (found != null && !found.equals(node.guid)) return null;
            found = node.guid;
        }
        return found;
    }

    public static boolean checkSucceeded(int status, boolean expectNoContent) {
        return expectNoContent ? status == 204 : status >= 200 && status < 400;
    }
}
