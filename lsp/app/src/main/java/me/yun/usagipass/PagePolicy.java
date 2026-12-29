package me.yun.usagipass;

import java.net.URI;
import java.net.URISyntaxException;

final class PagePolicy {
    private PagePolicy() {}

    static boolean allowsCopy(String url) {
        if (url == null || url.length() > 4096) return false;
        try {
            URI page = new URI(url);
            String authority = page.getRawAuthority();
            return "https".equalsIgnoreCase(page.getScheme())
                    && ("up.turou.fun".equalsIgnoreCase(authority)
                    || "up.turou.fun:443".equalsIgnoreCase(authority))
                    && "/".equals(page.getRawPath())
                    && page.getRawFragment() == null
                    && page.getRawQuery() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
