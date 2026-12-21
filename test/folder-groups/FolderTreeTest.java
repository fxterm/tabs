package fxterm.tabs;

import module java.base;

/** The full tree (FolderTree): workspace, org, repo and deeper projects. No window, no files, only folder paths and what a
 *  made-up Reader says about them. Windows paths. Exit 0: all passed, 1: a check failed. */
public class FolderTreeTest {

    static final TwoLevels.Reader READER = TwoLevelsTest.READER;

    static void check(boolean ok, String what) { TwoLevelsTest.check(ok, what); }

    static void is(String expected, List<String> wheres, String what) {
        var got = TwoLevelsTest.show(FolderTree.plan(wheres.stream().map(w -> FolderTree.chain(FolderGroups.folder(w, false), READER)).toList()));
        check(got.equals(expected), what + (got.equals(expected) ? "" : "   expected [" + expected + "] got [" + got + "]"));
    }

    static String chain(String where) {
        return FolderTree.chain(FolderGroups.folder(where, false), READER).stream().map(FolderTree.Node::name).collect(Collectors.joining(" > "));
    }

    public static void main(String[] a) {
        check(chain("C:\\code\\org1\\beta\\src\\main").equals("code > Org One > Beta"), "a way: workspace, org, repo; deeper folders belong to the repo");
        check(chain("C:\\code\\org1\\beta\\mods\\inner\\src").equals("code > Org One > Beta > Inner"), "a project nested deeper is a fourth step: " + chain("C:\\code\\org1\\beta\\mods\\inner\\src"));
        check(chain("C:\\code\\org1\\prp").equals("code > Org One"), "a prp folder is its project");
        check(chain("C:\\code\\org1\\alpha\\.git\\hooks").equals("code > Org One > alpha"), "a hidden folder is its project");
        check(chain("C:\\code\\org2\\notes\\x").equals("notes > x"), "the nearest workspace wins");
        check(chain("D:\\x\\org\\a").equals("org > a"), "outside every workspace: the parent, then the folder");
        is("code=4{Org One=2{alpha=0,6 Beta=3} org2=5} docs=7{matter=1} (no folder)=8", Arrays.asList("C:\\code\\org1\\alpha", "G:\\docs\\matter\\part", "C:\\code\\org1",
                "C:\\code\\org1\\beta\\src\\main", "C:\\code", "C:\\code\\org2\\gamma", "C:\\code\\org1\\alpha", "G:\\docs", null),
                "three levels: workspace and org always, a repo where the org holds more than one place");
        is("code={Org One=0,1}", List.of("C:\\code\\org1\\alpha", "C:\\code\\org1\\alpha\\src"), "one repo only: no heading for it");
        is("code={Org One=0{alpha=1}}", List.of("C:\\code\\org1", "C:\\code\\org1\\alpha"), "a tab at the org and one repo: the repo has its heading");
        is("code={Org One={alpha=0 Beta=1{Inner=2}}}", List.of("C:\\code\\org1\\alpha", "C:\\code\\org1\\beta", "C:\\code\\org1\\beta\\mods\\inner"), "four levels");
        is("code={Org One=0{Inner=1}}", List.of("C:\\code\\org1\\beta", "C:\\code\\org1\\beta\\mods\\inner"), "a project and one nested in it: only the inner one needs a heading");
        is("x\\org=0 other\\org=1", List.of("D:\\x\\org\\a", "D:\\other\\org\\a"), "names that are the same are widened");
        System.out.println(TwoLevelsTest.failed == 0 ? "ALL PASSED" : TwoLevelsTest.failed + " FAILED");
        System.exit(TwoLevelsTest.failed == 0 ? 0 : 1);
    }
}
