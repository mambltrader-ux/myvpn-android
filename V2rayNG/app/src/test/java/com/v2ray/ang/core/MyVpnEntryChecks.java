package com.v2ray.ang.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;
import com.v2ray.ang.core.MyVpnEntryRules.Node;

/** The deterministic tests also run on a plain JVM with no Android SDK or network. */
public final class MyVpnEntryChecks {
    private static final String TITLE = "🇳🇱 Нидерланды";
    private static final String BACKUP = TITLE + " · Резерв";
    private static final String GROUP = "same-group";
    private static final String SECOND = "secondary.example.org";

    private MyVpnEntryChecks() {}

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Unexpected routing decision");
    }

    private static Node node(String guid, String group, String title, String host, int port, Object profile) {
        return new Node(guid, group, title, host, port, profile);
    }

    public static void runChecks() {
        Node main = node("a", GROUP, TITLE, "primary.example.org", 443, "one");
        Node backup = node("b", GROUP, BACKUP, SECOND, 8443, "one");
        equal("b", MyVpnEntryRules.reserve(main, Arrays.asList(main, backup)));
        equal("b", MyVpnEntryRules.reserve(main, Arrays.asList(backup, main)));
        equal(null, MyVpnEntryRules.reserve(backup, Collections.singletonList(main)));
        equal(null, MyVpnEntryRules.reserve(main, Collections.emptyList()));
        equal(null, MyVpnEntryRules.reserve(main, Arrays.asList(
                backup, node("c", GROUP, BACKUP, "third.example.org", 443, "one"))));
        equal("b", MyVpnEntryRules.reserve(
                node("a", GROUP, TITLE + " · техработы", "primary.example.org",443,"one"),
                Collections.singletonList(backup)));
        for (Node rejected : Arrays.asList(
                node("a",GROUP,BACKUP,SECOND,443,"one"),
                node("b","other",BACKUP,SECOND,443,"one"),
                node("b",GROUP,BACKUP,SECOND,443,"different"),
                node("b",GROUP,BACKUP,SECOND,443,null),
                node("b",GROUP,BACKUP,"PRIMARY.EXAMPLE.ORG.",1234,"one"),
                node("b",GROUP,BACKUP,"",443,"one"),
                node("b",GROUP,BACKUP,SECOND,0,"one"),
                node("b",GROUP,BACKUP,SECOND,65536,"one"),
                node("b",GROUP,"🇩🇪 Германия · Резерв",SECOND,443,"one"),
                node("b",GROUP,TITLE+" · белый список",SECOND,443,"one"),
                node("b",GROUP,TITLE+" · антиглушилка",SECOND,443,"one"),
                node("b",GROUP,BACKUP+" 2",SECOND,443,"one"))) {
            equal(null, MyVpnEntryRules.reserve(main,Collections.singletonList(rejected)));
        }
        equal(true, MyVpnEntryRules.ownsSubscription("https://mysvyaz05.ru/s/demo?reserve=1&d=phone"));
        equal(true, MyVpnEntryRules.ownsSubscription("http://185.237.186.21/s/demo"));
        equal(false, MyVpnEntryRules.ownsSubscription("https://other.example.org/s/demo"));
        equal(false, MyVpnEntryRules.ownsSubscription("https://mysvyaz05.ru/ios/demo?auto=1"));
        equal(false, MyVpnEntryRules.ownsSubscription("https://mysvyaz05.ru/s/"));
        equal(false, MyVpnEntryRules.ownsSubscription(null));
        String old = "http://185.237.186.21/s/demo?d=old&m=My%20Phone#one";
        String upgraded = "https://mysvyaz05.ru/s/demo?d=old&m=My%20Phone#one";
        equal(upgraded, MyVpnEntryRules.deviceSubscription(old, "new", "Model"));
        equal(upgraded, MyVpnEntryRules.deviceSubscription(upgraded, "new", "Model"));
        equal("https://mysvyaz05.ru/s/demo?sid=5&d=abc&m=My+Phone#x",
                MyVpnEntryRules.deviceSubscription("http://mysvyaz05.ru/s/demo?sid=5#x", "abc", "My+Phone"));
        equal("https://mysvyaz05.ru/s/demo", MyVpnEntryRules.deviceSubscription(
                "http://mysvyaz05.ru:80/s/demo", "", "model"));
        for (String link : Arrays.asList("http://example.org/s/demo", "http://mysvyaz05.ru.example.org/s/demo",
                "http://mysvyaz05.ru/ios/demo", "http://mysvyaz05.ru:9999/s/demo",
                "http://user@mysvyaz05.ru/s/demo", "not a url")) {
            equal(link, MyVpnEntryRules.deviceSubscription(link, "abc", "model"));
        }
        equal(true, MyVpnEntryRules.isVariant(TITLE, TITLE+" · белый список", "белый список"));
        equal(false, MyVpnEntryRules.isVariant(TITLE, "🇩🇪 Германия · белый список", "белый список"));
        equal(true, MyVpnEntryRules.sameVariant(TITLE + " · техработы · Резерв",BACKUP));
        equal(false, MyVpnEntryRules.sameVariant(TITLE,BACKUP));
        equal(true, MyVpnEntryRules.sameVariant(BACKUP, "нидерланды · Резерв"));
        equal(true, MyVpnEntryRules.sameVariant(TITLE, "🇳🇱  Нидерланды  "));
        equal(false, MyVpnEntryRules.sameVariant(TITLE, "🇩🇪 Нидерланды"));
        equal(false, MyVpnEntryRules.sameVariant(TITLE, "🇳🇱 Другая страна"));
        equal(false, MyVpnEntryRules.sameVariant("🇳🇱", "🇳🇱"));
        equal(null, MyVpnEntryRules.reserve(main, Collections.singletonList(
            node("b", GROUP, "нидерланды · Резерв", SECOND, 443, "one"))));
        equal(true, MyVpnEntryRules.manualReserve(BACKUP));
        equal(true, MyVpnEntryRules.checkSucceeded(204,true));
        equal(false, MyVpnEntryRules.checkSucceeded(200,true));
        equal(false, MyVpnEntryRules.checkSucceeded(302,true));
        equal(false, MyVpnEntryRules.checkSucceeded(403,false));
        equal(false, MyVpnEntryRules.checkSucceeded(451,false));
        equal(false, MyVpnEntryRules.checkSucceeded(403,true));
        equal(false, MyVpnEntryRules.checkSucceeded(503,false));
        equal(true, MyVpnEntryRules.checkSucceeded(200,false));
    }

    public static void main(String[] args) {
        runChecks();
        System.out.println("MyVPN JVM checks passed");
    }
}
