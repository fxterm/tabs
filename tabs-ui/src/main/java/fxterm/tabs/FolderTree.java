package fxterm.tabs;

import module java.base;

/** The full tree of "Organize": workspace, then org, then repo, then any project nested deeper. It knows only folder paths and
 *  what a Reader says about a folder, so it can be tested alone (test/folder-groups). */
final class FolderTree {

    /** One step of a tab's way down the tree: the folder it stands for (null for a label the user made) and its name. `always`:
     *  its heading is shown even when all of its parent's tabs are under it (workspace and org; one further down only where it
     *  tells tabs apart). */
    record Node(Path folder, String name, boolean always) {
        String key() {
            return folder == null ? "\0" + FolderGroups.same(name) : FolderGroups.same(folder.toString());
        }
    }

    private FolderTree() { }

    /** The steps from the outermost place to the innermost one of a folder: the workspace (the nearest folder with a
     *  wsinfo.json), the first folder below it, the second, and further down each folder that is a project of its own.
     *  Outside every workspace: the parent folder, then the folder. Empty for no folder. */
    static List<Node> chain(Path f, TwoLevels.Reader reader) {
        if (f == null) return List.of();
        f = work(f);
        var ws = workspace(f, reader);
        if (ws == null) {
            var up = f.getParent();
            // what stands directly under a drive's root or top folder is a group of its own, as in TwoLevels
            return up == null || up.getNameCount() < 2 ? List.of(node(f, reader, true)) : List.of(node(up, reader, true), node(f, reader, false));
        }
        var out = new ArrayList<Node>();
        out.add(node(ws, reader, true));
        var at = ws;
        for (var i = ws.getNameCount(); i < f.getNameCount(); i++) {
            at = at.resolve(f.getName(i));
            var below = i - ws.getNameCount();
            if (below < 2 || reader.project(at) != null) out.add(node(at, reader, below == 0));
        }
        return out;
    }

    /** The nearest folder at or above this one that is a workspace; for a place in the home folder nothing above that counts. */
    static Path workspace(Path f, TwoLevels.Reader reader) {
        var home = Path.of(System.getProperty("user.home"));
        for (var d = f; d != null; d = d.equals(home) ? null : d.getParent()) if (reader.workspace(d) != null) return d;
        return null;
    }

    /** The folder worked on: a tab in a project's prp folder, or in a hidden one (.git, .claude), belongs to the project. */
    private static Path work(Path f) {
        for (var i = 1; i < f.getNameCount(); i++) {
            var n = f.getName(i).toString();
            if (n.equals("prp") || n.startsWith(".")) return f.getRoot().resolve(f.subpath(0, i));
        }
        return f;
    }

    private static Node node(Path f, TwoLevels.Reader reader, boolean always) {
        return new Node(f, TwoLevels.name(f, reader), always);
    }

    /** The nested groups for tabs with these ways down (an empty way: a tab with no folder, "(no folder)"). Groups, and tabs
     *  in a group, keep the order in which they first appear; a group's own tabs come before its sub-groups. */
    static List<TwoLevels.Group> plan(List<List<Node>> chains) {
        var all = new ArrayList<Integer>();
        for (var i = 0; i < chains.size(); i++) all.add(i);
        var none = List.of(new Node(null, "(no folder)", true));
        return level(chains.stream().map(c -> c.isEmpty() ? none : c).toList(), all, 0, new ArrayList<>());
    }

    /** The groups among `members` at this depth; the tabs whose way ends above it are put in `direct`. */
    private static List<TwoLevels.Group> level(List<List<Node>> chains, List<Integer> members, int depth, List<Integer> direct) {
        var byNode = new LinkedHashMap<String, List<Integer>>();
        for (var i : members) {
            if (chains.get(i).size() <= depth) direct.add(i);
            else byNode.computeIfAbsent(chains.get(i).get(depth).key(), k -> new ArrayList<>()).add(i);
        }
        var nodes = byNode.values().stream().map(m -> chains.get(m.getFirst()).get(depth)).toList();
        // one place only: the heading over them already says it
        if (nodes.size() == 1 && direct.isEmpty() && !nodes.getFirst().always) return level(chains, members, depth + 1, direct);
        var names = distinct(nodes);
        var out = new ArrayList<TwoLevels.Group>();
        var n = 0;
        for (var m : byNode.values()) {
            var own = new ArrayList<Integer>();
            var subs = level(chains, m, depth + 1, own);
            out.add(new TwoLevels.Group(names.get(n), own, subs, nodes.get(n++).folder));
        }
        return out;
    }

    /** The names, made different from each other: a name two folders share gets the folder's own name, then its whole path. */
    private static List<String> distinct(List<Node> nodes) {
        var out = new ArrayList<>(nodes.stream().map(Node::name).toList());
        for (var whole : new boolean[] {false, true}) {
            var count = new HashMap<String, Integer>();
            out.forEach(l -> count.merge(FolderGroups.same(l), 1, Integer::sum));
            for (var i = 0; i < out.size(); i++) {
                var f = nodes.get(i).folder;
                if (f != null && count.get(FolderGroups.same(out.get(i))) > 1)
                    out.set(i, whole || f.getFileName() == null || f.getParent() == null || f.getParent().getFileName() == null ? f.toString() : f.getParent().getFileName() + "\\" + f.getFileName());
            }
        }
        return out;
    }
}
