package fxterm.tabs;

import module java.base;
import static fxterm.tabs.TwoLevelWindowTest.*;

/** The colours of a group and of a tab, chosen with the keyboard in a real (offscreen) window through ctl.
 *  Exit 0 passed, 1 a check failed, 2 Tabs did not start. Usage: ColoursTest <the jar under test> [folder for pictures] */
public class ColoursTest {

    static void key(String k) throws IOException { ctl("{\"cmd\":\"colours-key\",\"spec\":\"" + k + "\"}"); }

    static String colour(String title) throws IOException {
        for (var t : tabs(0)) if (t.path("title").asText().equals(title)) return t.path("color").asText("null");
        return "no such row";
    }

    static void shot(String cmd, String[] a, String name) throws Exception {
        if (a.length < 2) return;
        Thread.sleep(700);
        ctl("{\"cmd\":\"" + cmd + "\",\"file\":\"" + Path.of(a[1], name).toString().replace("\\", "\\\\") + "\"}");
    }

    public static void main(String[] a) throws Exception {
        jar = Path.of(a[0]).toAbsolutePath().toString();
        home = Files.createTempDirectory("fxc").toRealPath();
        state = home.resolve("state.json");
        file("code/wsinfo.json", "{\"name\":\"code\",\"kind\":\"coding\"}");
        file("code/studio/prp/proj.json", "{\"name\":\"studio\"}");
        file("code/shop/prp/proj.json", "{\"name\":\"shop\"}");
        var app = start(false);
        try {
            for (var t : List.of("one:studio", "two:studio", "three:shop")) {
                var p = t.split(":");
                ctl("{\"cmd\":\"new\",\"title\":\"" + p[0] + "\",\"dir\":\"" + home.resolve("code", p[1]).toString().replace("\\", "\\\\") + "\",\"command\":\"cmd /k rem\"}");
            }
            on("colours", "studio", "");
            for (var k : List.of("down", "down", "right")) key(k);
            shot("colours-shot", a, "picker.png");
            key("enter");
            on("select", "one", "");
            shot("shot", a, "group.png");
            Thread.sleep(300);
            Thread.sleep(300);
            is("null", colour("one"), "the tabs in the group have no colour of their own");
            on("colours", "three", "");
            ctl("{\"cmd\":\"colours-type\",\"text\":\"nonsense\"}");
            key("enter");
            is("null", colour("three"), "what is not a colour is not taken");
            ctl("{\"cmd\":\"colours-type\",\"text\":\"4AB\"}");
            key("enter");
            is("#44aabb", colour("three"), "a typed colour, short form");
            on("colours", "two", "");
            for (var i = 0; i < 4; i++) key("down");
            key("enter");
            is("#44aabb", colour("two"), "a typed colour is offered again");
            on("colours", "two", "");
            for (var i = 0; i < 6; i++) key("up");
            key("enter");
            is("null", colour("two"), "none takes it away");
            on("colours", "three", "");
            key("down");
            key("escape");
            is("#44aabb", colour("three"), "Esc changes nothing");
            shot("shot", a, "tab.png");
        } catch (Exception e) {
            check(false, "stopped early: " + e);
            e.printStackTrace(System.out);
        } finally {
            app.destroyForcibly();
            Thread.sleep(300);
            try (var s = Files.walk(home)) { s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (IOException ignored) { }
        }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
