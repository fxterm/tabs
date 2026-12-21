package fxterm.tabs;

import module java.base;

/** The sorting behind the two-level choices of "▤ folders": a group per org (or workspace) with a sub-group per repo (or
 *  org) inside it. It knows only folder paths and what a Reader says about a folder (no window, no tabs, no files of its
 *  own), so it can be tested alone (test/folder-groups). */
final class TwoLevels {

    /** What is known about a folder beyond its path. */
    interface Reader {
        /** The workspace's short name when this folder is a workspace (it holds a wsinfo.json); null when it is not. */
        String workspace(Path folder);

        /** The project's name from this folder's own prp/proj.json; null when there is none. */
        String project(Path folder);
    }

    /** A group: its label, its sub-groups (none for a sub-group, or when everything belongs together), and the places (in
     *  the list given to plan) of the tabs directly under it. */
    record Group(String label, List<Integer> members, List<Group> subs, Path folder) { }

    /** Where one tab belongs: `bucket` keeps the groups of one workspace together, `top` is the group's folder, `sub` the
     *  sub-group's (null when the tab is exactly at the upper level). */
    private record Place(Path bucket, Path top, Path sub) { }

    private TwoLevels() { }

    /** The groups for tabs working in these places (null for a tab with no place on this computer). `workspaceTop`: the
     *  workspace is the group and the org the sub-group; else the org is the group and the repo the sub-group. A sub-group
     *  is made only in a group whose tabs are of more than one of them; the tabs directly at the upper level come first.
     *  Outside every workspace the parent folder is the group and the tab's own folder the sub-group. */
    static List<Group> plan(List<String> wheres, boolean workspaceTop, Reader reader) {
        var places = new ArrayList<Place>();
        for (var w : wheres) places.add(place(FolderGroups.folder(w, false), workspaceTop, reader));
        var buckets = new LinkedHashMap<String, LinkedHashMap<String, List<Integer>>>();
        for (var i = 0; i < places.size(); i++) {
            var p = places.get(i);
            buckets.computeIfAbsent(key(p.bucket), k -> new LinkedHashMap<>()).computeIfAbsent(key(p.top), k -> new ArrayList<>()).add(i);
        }
        var order = new ArrayList<List<Integer>>();
        buckets.values().forEach(b -> order.addAll(b.values()));
        var labels = labels(order.stream().map(m -> places.get(m.getFirst()).top).toList(), reader);
        var out = new ArrayList<Group>();
        for (var i = 0; i < order.size(); i++) out.add(group(labels.get(i), order.get(i), places, reader));
        return out;
    }

    private static Group group(String label, List<Integer> members, List<Place> places, Reader reader) {
        var top = places.get(members.getFirst()).top;
        var bySub = new LinkedHashMap<String, List<Integer>>();
        var direct = new ArrayList<Integer>();
        for (var i : members) {
            var sub = places.get(i).sub;
            if (sub == null) direct.add(i);
            else bySub.computeIfAbsent(key(sub), k -> new ArrayList<>()).add(i);
        }
        if (bySub.size() < 2) return new Group(label, members, List.of(), top);
        var lists = List.copyOf(bySub.values());
        var names = labels(lists.stream().map(m -> places.get(m.getFirst()).sub).toList(), reader);
        var subs = new ArrayList<Group>();
        for (var i = 0; i < lists.size(); i++) subs.add(new Group(names.get(i), lists.get(i), List.of(), places.get(lists.get(i).getFirst()).sub));
        return new Group(label, direct, subs, top);
    }

    private static Place place(Path f, boolean workspaceTop, Reader reader) {
        if (f == null) return new Place(null, null, null);
        var ws = FolderTree.workspace(f, reader);
        if (ws == null) {
            var up = f.getParent();
            // a folder directly under a drive root (a container such as a drive's top folder) is never a group of its own
            // for what is in it: the tab's own folder is the group, with nothing below
            return up == null || up.getNameCount() < 2 ? new Place(null, f, null) : new Place(null, up, f);
        }
        var depth = f.getNameCount() - ws.getNameCount();
        var org = depth < 1 ? null : ws.resolve(f.getName(ws.getNameCount()));
        var repo = depth < 2 ? null : org.resolve(f.getName(ws.getNameCount() + 1));
        if (workspaceTop) return new Place(ws, ws, org);
        return org == null ? new Place(ws, ws, null) : new Place(ws, org, repo);
    }

    private static String key(Path p) {
        return p == null ? "" : FolderGroups.same(p.toString());
    }

    /** A label for each folder, all different: its name; for names that are the same, the folder under its parent; for
     *  any still the same, the whole path. */
    private static List<String> labels(List<Path> folders, Reader reader) {
        var out = new ArrayList<String>();
        for (var f : folders) out.add(name(f, reader));
        for (var withParent : new boolean[] {true, false}) {
            var count = new HashMap<String, Integer>();
            out.forEach(l -> count.merge(FolderGroups.same(l), 1, Integer::sum));
            for (var i = 0; i < out.size(); i++) {
                var f = folders.get(i);
                if (f == null || count.get(FolderGroups.same(out.get(i))) < 2) continue;
                var up = f.getParent() == null ? null : f.getParent().getFileName();
                out.set(i, withParent && up != null ? up + "\\" + f.getFileName() : f.toString());
            }
        }
        return out;
    }

    static String name(Path f, Reader reader) {
        if (f == null) return "(no folder)";
        var ws = reader.workspace(f);
        if (ws != null && !ws.isBlank()) return ws;
        var project = reader.project(f);
        if (project != null && !project.isBlank()) return project;
        return f.getFileName() == null ? f.toString() : f.getFileName().toString();
    }
}
