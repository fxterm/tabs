package fxterm.tabs;

import module java.base;

/** The sorting behind the sidebar's "group by folder": which tabs go under which label, and what each label says.
 *  It knows only folder paths (no window, no tabs), so it can be tested alone (test/folder-groups). */
final class FolderGroups {

    /** One group: its label, and the places (in the list given to plan) of the tabs under it, in their order. */
    record Group(String label, List<Integer> members) { }

    private FolderGroups() { }

    /** Paths that differ only in case are one folder on Windows (and nowhere else). */
    static final boolean IGNORE_CASE = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");

    /** The folder a tab is grouped under: the folder it works in, or (parent) the one above it, so that the tabs of
     *  C:\code\org\a and C:\code\org\b share "org". A drive root has no parent and stands for itself. Null (no folder)
     *  for what is not a place on this computer: no text, text that is not a path, or a path that is not complete
     *  (a relative one would be taken for a folder of this program's own, and /home/x on Windows for C:\home\x). */
    static Path folder(String where, boolean parent) {
        if (where == null || where.isBlank()) return null;
        Path p;
        try {
            p = Path.of(where);
        } catch (RuntimeException e) {
            return null;
        }
        if (!p.isAbsolute()) return null;
        p = p.normalize();
        return parent && p.getParent() != null ? p.getParent() : p;
    }

    /** The groups for tabs working in these places (null for a tab with no place on this computer, such as one on
     *  another machine): one per folder, in the order the folders first appear, each holding its tabs in their order.
     *  Every label is different: the folder's name; for names that are the same, the name under its parent folder;
     *  for any still the same, the whole path. The tabs with no folder share one group, "(no folder)". */
    static List<Group> plan(List<String> wheres, boolean parent) {
        var members = new LinkedHashMap<String, List<Integer>>();
        var folders = new HashMap<String, Path>();
        for (var i = 0; i < wheres.size(); i++) {
            var f = folder(wheres.get(i), parent);
            var key = f == null ? "" : IGNORE_CASE ? f.toString().toLowerCase(Locale.ROOT) : f.toString();
            members.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
            if (f != null) folders.putIfAbsent(key, f);
        }
        var keys = List.copyOf(members.keySet());
        var labels = new ArrayList<String>();
        for (var k : keys) labels.add(name(folders.get(k)));
        widen(labels, keys, folders, true);
        widen(labels, keys, folders, false);
        var out = new ArrayList<Group>();
        for (var i = 0; i < keys.size(); i++) out.add(new Group(labels.get(i), members.get(keys.get(i))));
        return out;
    }

    /** What a grouping changed, kept for undoing it: the rows as they were (`before`), the labels the grouping made
     *  (`made`), the old labels it took out and did not reuse (`dropped`), and the settings of the old labels (`flags`:
     *  folded, hides asleep) it changed. */
    record Undo<T>(List<T> before, Set<T> made, Set<T> dropped, Map<T, boolean[]> flags) {

        /** The rows after undoing, given the rows now: each row of `before` that is still here, in its old place, and the
         *  labels the grouping dropped (nothing else could have closed or moved them); then the rows that came since (not
         *  in `before`, not a label the grouping made), in their present order. A tab or label closed or sent to another
         *  window since stays gone. */
        List<T> restore(List<T> now) {
            var here = new HashSet<>(now);
            var out = new LinkedHashSet<T>();
            for (var x : before) if (here.contains(x) || dropped.contains(x)) out.add(x);
            for (var x : now) if (!made.contains(x)) out.add(x);
            return List.copyOf(out);
        }

        /** This snapshot followed by the one of a later grouping: it still goes back to `before`. A label the first grouping made
         *  stays one of ours; a label the later one dropped comes back only if it was not made by the first. */
        Undo<T> then(Undo<T> next) {
            var m = new HashSet<>(made);
            m.addAll(next.made);
            var d = new HashSet<>(dropped);
            next.dropped.stream().filter(x -> !made.contains(x)).forEach(d::add);
            var settings = new HashMap<>(flags);
            next.flags.forEach((k, v) -> { if (!made.contains(k)) settings.putIfAbsent(k, v); });
            return new Undo<>(before, m, d, settings);
        }

        /** The same without a row that has gone (closed, or sent to another window), so it is not held on to. */
        Undo<T> without(T gone) {
            var rows = new ArrayList<>(before);
            rows.remove(gone);
            var settings = new HashMap<>(flags);
            settings.remove(gone);
            var m = new HashSet<>(made);
            m.remove(gone);
            var d = new HashSet<>(dropped);
            d.remove(gone);
            return new Undo<>(List.copyOf(rows), m, d, settings);
        }
    }

    /** Gives every label that another one also has a longer text: its name under its parent, or its whole path. */
    private static void widen(List<String> labels, List<String> keys, Map<String, Path> folders, boolean withParent) {
        var count = new HashMap<String, Integer>();
        labels.forEach(l -> count.merge(same(l), 1, Integer::sum));
        for (var i = 0; i < labels.size(); i++) {
            var f = folders.get(keys.get(i));
            if (f == null || count.get(same(labels.get(i))) < 2) continue;
            labels.set(i, withParent ? underParent(f) : f.toString());
        }
    }

    /** What makes two labels the same text: on Windows, the letters without their case. */
    static String same(String label) {
        return IGNORE_CASE ? label.toLowerCase(Locale.ROOT) : label;
    }

    /** A folder's name; the whole path for a drive root; a note for a place that is not a path. */
    private static String name(Path f) {
        if (f == null) return "(no folder)";
        return f.getFileName() == null ? f.toString() : f.getFileName().toString();
    }

    private static String underParent(Path f) {
        var up = f.getParent() == null ? null : f.getParent().getFileName();
        return up != null && f.getFileName() != null ? up + "\\" + f.getFileName() : name(f);
    }
}
