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

    /** One undo: the rows before, the rows now, the labels the grouping made and the ones it dropped; the rows after. */
    static void undo(List<String> before, List<String> now, Set<String> made, Set<String> dropped, String expected, String what) {
        var got = new FolderGroups.Undo<>(before, made, dropped, Map.<String, boolean[]>of()).restore(now).toString();
        check(got.equals(expected), what + (got.equals(expected) ? "" : "   expected " + expected + " got " + got));
    }

    static void undoing() {
        undo(List.of("t1", "t2", "t3"), List.of("S:x", "t1", "t3", "S:y", "t2"), Set.of("S:x", "S:y"), Set.of(), "[t1, t2, t3]", "the tabs go back to their old order and the labels the grouping made go");
        undo(List.of("S:old", "t1", "t2"), List.of("S:x", "t1", "t2"), Set.of("S:x"), Set.of("S:old"), "[S:old, t1, t2]", "a label the grouping dropped comes back");
        undo(List.of("S:a", "t1", "S:b", "t2"), List.of("S:x", "t1", "S:y", "t2"), Set.of("S:x", "S:y"), Set.of("S:a", "S:b"), "[S:a, t1, S:b, t2]", "the dropped labels come back each in its place");
        undo(List.of("S:cdpai", "t1", "t2", "t3"), List.of("S:cdpai", "t2", "t1", "S:x", "t3"), Set.of("S:x"), Set.of(), "[S:cdpai, t1, t2, t3]", "a label the grouping reused stays once, where it was");
        undo(List.of("t1", "t2", "t3"), List.of("S:x", "t1", "t3"), Set.of("S:x"), Set.of(), "[t1, t3]", "a tab closed (or sent to another window) since stays gone");
        undo(List.of("t1", "t2"), List.of("S:x", "t1", "t2", "t9", "S:mine"), Set.of("S:x"), Set.of(), "[t1, t2, t9, S:mine]", "a tab or label that came since goes at the end, in its order");
        undo(List.of(), List.of("S:x", "t1"), Set.of("S:x"), Set.of(), "[t1]", "nothing from before: only what came since");
        undo(List.of("t1"), List.of(), Set.of(), Set.of(), "[]", "an empty window stays empty");
        undo(List.of("S:old", "t1"), List.of("S:x"), Set.of("S:x"), Set.of("S:old"), "[S:old]", "a dropped label comes back even when every tab has gone");
        // a label that was reused and then closed, or sent to another window, must not come back
        undo(List.of("S:cdpai", "t1", "t2"), List.of("t1", "t2"), Set.of(), Set.of(), "[t1, t2]", "a reused label closed or sent to another window since does not come back");
        undo(List.of("S:cdpai", "S:old", "t1"), List.of("S:x", "t1"), Set.of("S:x"), Set.of("S:old"), "[S:old, t1]", "only the dropped label returns, not the reused one that left");

        // grouped twice: one undo goes back to before the first grouping
        var first = new FolderGroups.Undo<>(List.of("S:old", "t1", "t2"), Set.of("S:x"), Set.of("S:old"), Map.of("S:old", new boolean[] {true, false}));
        var second = new FolderGroups.Undo<>(List.of("S:x", "t1", "t2"), Set.of("S:y"), Set.of("S:x"), Map.of("S:x", new boolean[] {false, false}));
        var both = first.then(second);
        check(both.restore(List.of("S:y", "t1", "t2")).equals(List.of("S:old", "t1", "t2")), "grouped twice: one undo gives the rows from before the first grouping, the labels of both groupings gone");
        check(both.flags().get("S:old")[0] && !both.flags().containsKey("S:x") && both.dropped().equals(Set.of("S:old")), "grouped twice: the first label's settings are kept, a label the first grouping made is not brought back");
        var reuse = first.then(new FolderGroups.Undo<>(List.of("S:x", "t1", "t2"), Set.of(), Set.of(), Map.of()));
        check(reuse.restore(List.of("S:x", "t1", "t2")).equals(List.of("S:old", "t1", "t2")), "grouped twice, the second reusing the first's label: it is still gone after undo");

        // forgetting a row that has gone
        var u = new FolderGroups.Undo<>(List.of("S:old", "t1", "t2"), Set.of("S:x"), Set.of("S:old"), Map.of("S:old", new boolean[] {true, false}));
        var v = u.without("t1");
        check(v.before().equals(List.of("S:old", "t2")), "without: the tab that went is no longer held in the rows before: " + v.before());
        check(v.restore(List.of("S:x", "t2")).equals(List.of("S:old", "t2")), "without: undo after it still restores the rest");
        check(u.without("S:old").dropped().isEmpty() && u.without("S:old").flags().isEmpty() && u.without("S:x").made().isEmpty(),
                "without: a label that went is dropped from the dropped, made and settings too");
        check(u.before().size() == 3 && u.dropped().size() == 1, "without: the original is not changed");
        check(u.without("nobody").before().equals(u.before()), "without: a row that was never there changes nothing");
    }

    public static void main(String[] a) {
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")) windowsPaths();
        else System.out.println("SKIP the checks on Windows paths");
        undoing();
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** The checks that use Windows paths. */
    static void windowsPaths() {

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

        // places that are not a folder on this computer: a tab on another machine (no place), no text, an incomplete path
        is("(no folder)=0 x=1", Arrays.asList("/home/x", "C:\\home\\x"), false, "/home/x (a remote tab) is not taken for C:\\home\\x");
        is("(no folder)=0 x=1", Arrays.asList(null, "C:\\home\\x"), false, "a tab with no place (remote) is not grouped with a folder");
        is("(no folder)=0,1,2", Arrays.asList("", "   ", null), true, "empty, blank and missing places share the one group");
        is("(no folder)=0", List.of("code\\a"), false, "a relative path is no folder");
        // a relative path would otherwise be completed from the folder this program runs in, and be labelled with it
        var here = Path.of("").toAbsolutePath().getFileName();
        check(here == null || !show(List.of(".", "a"), false).toLowerCase(Locale.ROOT).contains(here.toString().toLowerCase(Locale.ROOT)),
                "relative paths are never labelled with the folder the program runs in");
        is("(no folder)=0", List.of("C:code"), false, "a drive-relative path (C:code) is not complete: no folder");
        is("(no folder)=0 proj=1", Arrays.asList("\\home\\x", "\\\\server\\share\\proj"), false, "a path with no drive is no folder; a network share path is one");

        // for any input: every tab once, every label different
        var many = Arrays.asList("C:\\a\\x", "D:\\a\\x", "C:\\b\\x", "C:\\A\\X", "C:\\", "E:\\", "bad|1", "C:\\q\\r\\x", "C:\\z\\r\\x", "/home/x", "rel\\x", "", "\\\\srv\\share\\x");
        for (var parent : new boolean[] {false, true}) {
            var groups = FolderGroups.plan(many, parent);
            var seen = groups.stream().flatMap(g -> g.members().stream()).sorted().toList();
            check(seen.equals(IntStream.range(0, many.size()).boxed().toList()), (parent ? "parent" : "own") + " mode: every tab is in exactly one group");
            var labels = groups.stream().map(g -> g.label().toLowerCase(Locale.ROOT)).toList();
            check(labels.size() == new HashSet<>(labels).size(), (parent ? "parent" : "own") + " mode: no two groups have the same label: " + labels);
        }
    }
}
