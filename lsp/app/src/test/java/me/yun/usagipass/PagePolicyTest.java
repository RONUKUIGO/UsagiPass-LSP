package me.yun.usagipass;

import org.junit.Test;
import static org.junit.Assert.*;

public class PagePolicyTest {
    private static final String BASE = "https://up.turou.fun";

    private static void blocked(String... urls) {
        for (String url : urls) assertFalse(url, PagePolicy.allowsCopy(url));
    }

    @Test public void exactOriginAllowed() {
        assertTrue(PagePolicy.allowsCopy(BASE + "/?test=1"));
        assertTrue(PagePolicy.allowsCopy("https://UP.TUROU.FUN:443/?test=1"));
    }

    @Test public void requiresHttpsAndDefaultPort() {
        blocked("http://up.turou.fun/?test", BASE + ":8443/?test", "//up.turou.fun/?test");
    }

    @Test public void otherOriginsBlocked() {
        blocked(BASE + ".invalid/?test", BASE + "@example.invalid/?test",
                "https://example.invalid@up.turou.fun/?test", "https://sub.up.turou.fun/?test");
    }

    @Test public void unrelatedRoutesBlocked() {
        blocked(BASE + "/wechat/callback?test", BASE + "/?test#route", BASE + "/", BASE + "/../?test");
    }

    @Test public void malformedInputBlocked() {
        blocked(null, "", "not a URL", BASE + "/?%", BASE + "/?test\n");
    }

    @Test public void longInputBlocked() {
        blocked(BASE + "/?" + new String(new char[4096]).replace('\0', 'a'));
    }

    @Test public void encodedAuthorityAndDelimitersBlocked() {
        blocked("https://up%2Eturou.fun/?test", "https://up.turou.fun./?test",
                "https://up.turou.fun\\@example.invalid/?test", BASE + "/%2f?test");
    }

    @Test public void ambiguousPortsAndUserInfoBlocked() {
        blocked(BASE + ":/?test", BASE + ":0443/?test", "https://@up.turou.fun/?test");
    }
}
