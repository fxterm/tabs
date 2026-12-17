package fxterm.tabs;

import module java.base;

/** The sorting behind the sidebar's "group by folder" (FolderGroups): no window, no tabs, only folder paths.
 *  Windows paths. Exit 0: all passed, 1: a check failed. */
public class FolderGroupsTest {

    static int failed = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    /** The groups as text: "label=0,2 label2=1", so one comparison shows the labels, the order and the members. */
    static String show(List<String> wheres, boolean parent) {
        var s = new StringJoiner(" ");
        for (var g : FolderGroups.plan(wheres, parent)) s.add(g.label() + "=" + g.members().stream().map(String::valueOf).collect(Collectors.joining(",")));
        return s.toString();
    }

    static void is(String expected, List<String> wheres, boolean parent, String what) {
        var got = show(wheres, parent);
        check(got.equals(expected), what + (got.equals(expected) ? "" : "   expected [" + expected + "] got [" + got + "]"));
    }

    public static void main(String[] a) {
        if (!System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")) { System.out.println("SKIP Windows paths"); return; }

        is("a=0 b=1", List.of("C:\\code\\org\\a", "C:\\code\\org\\b"), false, "own folder: one group per folder, named after it");
        is("org=0,1 other=2", List.of("C:\\code\\org\\a", "C:\\code\\org\\b", "C:\\code\\other\\c"), true,
                "parent folder: the tabs of org\\a and org\\b share \"org\"");
        is("x=0,2 y=1", List.of("C:\\x\\a", "C:\\y\\b", "C:\\x\\c"), true, "groups in the order their first tab had; each group's tabs in their order");
        is("a=0,2 b=1", List.of("C:\\p\\a", "C:\\p\\b", "C:\\p\\a"), false, "two tabs in one folder share a group, with a tab between them in the list");
        is("", List.of(), false, "no tabs, no groups");

        // names that are the same
        is("one\\app=0 two\\app=1", List.of("C:\\one\\app", "C:\\two\\app"), false, "the same folder name twice: shown under the parent's name");
        is("C:\\a\\x=0 D:\\a\\x=1", List.of("C:\\a\\x", "D:\\a\\x"), false, "still the same under the parent: the whole path");
        is("one\\app=0 two\\app=1 solo=2", List.of("C:\\one\\app", "C:\\two\\app", "C:\\solo"), false, "only the folders that share a name are widened");

        // case, roots, odd input
        is("Org=0,1", List.of("C:\\Code\\Org\\a", "c:\\code\\org\\b"), true, "Windows paths ignore case: one group, named as the first tab spells it");
        is("C:\\=0", List.of("C:\\code"), true, "the parent of a folder on the drive's root is the root, named by its path");
        is("C:\\=0", List.of("C:\\"), true, "a drive root has no parent and stands for itself");
        is("C:\\=0", List.of("C:\\"), false, "a drive root in own-folder mode");
        is("a=0", List.of("C:\\code\\.\\x\\..\\a"), false, "dots in a path are resolved");
        is("(no folder)=0", List.of("not|a<path>"), false, "text that is not a path is grouped under a note, not lost");
        is("(no folder)=0,2 a=1", List.of("?*", "C:\\a", "<>"), false, "all the unusable places share one group");

        // for any input: every tab once, every label different
        var many = List.of("C:\\a\\x", "D:\\a\\x", "C:\\b\\x", "C:\\A\\X", "C:\\", "E:\\", "bad|1", "C:\\q\\r\\x", "C:\\z\\r\\x");
        for (var parent : new boolean[] {false, true}) {
            var groups = FolderGroups.plan(many, parent);
            var seen = groups.stream().flatMap(g -> g.members().stream()).sorted().toList();
            check(seen.equals(IntStream.range(0, many.size()).boxed().toList()), (parent ? "parent" : "own") + " mode: every tab is in exactly one group");
            var labels = groups.stream().map(g -> g.label().toLowerCase(Locale.ROOT)).toList();
            check(labels.size() == new HashSet<>(labels).size(), (parent ? "parent" : "own") + " mode: no two groups have the same label: " + labels);
        }

        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
