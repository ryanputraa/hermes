package io.github.ryanputraa.hermes.forward;

/** Builds the URL a forwarded request goes to: the base, then whatever followed the inbox slug, then the query. */
public final class Targets {

    private Targets() {}

    public static String join(String base, String path, String query) {
        StringBuilder url = new StringBuilder(base);
        String extraQuery = null;
        int q = base.indexOf('?');
        if (q >= 0) {
            extraQuery = base.substring(q + 1);
            url.setLength(q);
        }
        if (path != null && !path.isEmpty()) {
            if (url.charAt(url.length() - 1) == '/' && path.startsWith("/")) {
                url.setLength(url.length() - 1);
            }
            url.append(path);
        }
        String joined = join(extraQuery, query);
        if (joined != null) {
            url.append('?').append(joined);
        }
        return url.toString();
    }

    private static String join(String a, String b) {
        boolean hasA = a != null && !a.isEmpty();
        boolean hasB = b != null && !b.isEmpty();
        if (hasA && hasB) return a + "&" + b;
        if (hasA) return a;
        if (hasB) return b;
        return null;
    }
}
