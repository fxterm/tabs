package fxterm.tabs;

import module java.base;

/** The two-level sorting (TwoLevels): no window, no files, only folder paths and what a made-up Reader says about them.
 *  Windows paths. Exit 0: all passed, 1: a check failed. */
public class TwoLevelsTest {

    static int failed = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static final Map<String, String> SPACES = Map.of("C:\\code", "code", "G:\\docs", "docs", "C:\\code\\org2\\notes", "notes");
    static final Map<String, String> PROJECTS = Map.of("C:\\code\\org1", "Org One", "C:\\code\\org1\\beta", "Beta", "C:\\code\\org1\\beta\\mods\\inner", "Inner");

    static final TwoLevels.Reader READER = new TwoLevels.Reader() {
        public String workspace(Path f) { return SPACES.get(f.toString()); }
        public String project(Path f) { return PROJECTS.get(f.toString()); }
    };

    /** "label=0,1{sub=2 sub2=3} label2=4". */
    static String show(List<TwoLevels.Group> groups) {
        var s = new StringJoiner(" ");
        for (var g : groups) {
            var subs = g.subs().isEmpty() ? "" : "{" + show(g.subs()) + "}";
            s.add(g.label() + "=" + g.members().stream().map(String::valueOf).collect(Collectors.joining(",")) + subs);
        }
        return s.toString();
    }

    static void is(String expected, boolean workspaceTop, List<String> wheres, String what) {
        var got = show(TwoLevels.plan(wheres, workspaceTop, READER));
        check(got.equals(expected), what + (got.equals(expected) ? "" : "   expected [" + expected + "] got [" + got + "]"));
    }

    public static void main(String[] a) {
        var w = Arrays.asList("C:\\code\\org1\\alpha", "G:\\docs\\matter\\part", "C:\\code\\org1", "C:\\code\\org1\\beta\\src\\main",
                "C:\\code", "C:\\code\\org2\\gamma", "C:\\code\\org1\\alpha", "G:\\docs", null);
        is("Org One=2{alpha=0,6 Beta=3} code=4 org2=5 matter=1 docs=7 (no folder)=8", false, w,
                "org then repo: direct tabs first, one repo gets no sub-heading, groups of one workspace together");
        is("code=4{Org One=0,2,3,6 org2=5} docs=7{matter=1} (no folder)=8".replace("docs=7{matter=1}", "docs=1,7"), true, w,
                "workspace then org: one org gets no sub-heading");
        is("org=0,1", false, List.of("C:\\code\\org2\\notes\\org\\a", "C:\\code\\org2\\notes\\org\\a\\deep"), "the nearest workspace wins; deeper folders belong to their repo");
        is("org={a=0 b=1}", false, List.of("D:\\x\\org\\a", "D:\\x\\org\\b"), "outside every workspace: parent folder, then own folder");
        is("x\\org=0 other\\org=1", false, List.of("D:\\x\\org\\a", "D:\\other\\org\\b"), "labels that are the same are widened");
        is("D:\\=0", false, List.of("D:\\"), "a drive root stands for itself");
        is("top=0 x=1", false, List.of("D:\\top", "D:\\top\\x\\sub"), "a folder directly under a drive root is a group only for what is in it");
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
