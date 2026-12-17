package fxterm.tabs;

import module java.base;

/** The sorting behind the sidebar's "group by folder": which tabs go under which label, and what each label says.
 *  It knows only folder paths (no window, no tabs), so it can be tested alone (test/folder-groups). */
final class FolderGroups {

    /** One group: its label, and the places (in the list given to plan) of the tabs under it, in their order. */
    record Group(String label, List<Integer> members) { }

    private FolderGroups() { }

    /** The folder a tab is grouped under: the folder it works in, or (parent) the one above it, so that the tabs of
     *  C:\code\org\a and C:\code\org\b share "org". A drive root has no parent and stands for itself. Null when the
     *  text is not a path at all. */
    static Path folder(String where, boolean parent) {
        Path p;
        try {
            p = Path.of(where).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return null;
        }
        return parent && p.getParent() != null ? p.getParent() : p;
    }

    /** The groups for tabs working in these places: one per folder (Windows paths ignore case), in the order the
     *  folders first appear, each holding its tabs in their order. Every label is different: the folder's name; for
     *  names that are the same, the name under its parent folder; for any still the same, the whole path. */
    static List<Group> plan(List<String> wheres, boolean parent) {
        var members = new LinkedHashMap<String, List<Integer>>();
        var folders = new HashMap<String, Path>();
        for (var i = 0; i < wheres.size(); i++) {
            var f = folder(wheres.get(i), parent);
            var key = f == null ? "" : f.toString().toLowerCase(Locale.ROOT);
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

    /** Gives every label that another one also has a longer text: its name under its parent, or its whole path. */
    private static void widen(List<String> labels, List<String> keys, Map<String, Path> folders, boolean withParent) {
        var count = new HashMap<String, Integer>();
        labels.forEach(l -> count.merge(l.toLowerCase(Locale.ROOT), 1, Integer::sum));
        for (var i = 0; i < labels.size(); i++) {
            var f = folders.get(keys.get(i));
            if (f == null || count.get(labels.get(i).toLowerCase(Locale.ROOT)) < 2) continue;
            labels.set(i, withParent ? underParent(f) : f.toString());
        }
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
