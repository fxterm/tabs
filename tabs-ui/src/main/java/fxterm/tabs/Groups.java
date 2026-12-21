package fxterm.tabs;

import module java.base;
import fxterm.tabs.FolderTree.Node;

/** The labels of a window as a tree: finding one by its folder, its name or its way down ("code/org/repo"), and making one. */
final class Groups {

    /** A label that stands for step `depth` of a way. */
    record Spot(TerminalTab head, int depth) { }

    /** The label standing for the innermost possible step of this way, or null. One that remembers its folder comes before one
     *  that only has the name, and one under the right parent before one elsewhere. */
    static Spot find(TabsWindow w, List<Node> way) {
        var labels = w.tabs.stream().filter(x -> x.separator).toList();
        for (var k = way.size() - 1; k >= 0; k--) {
            var node = way.get(k);
            var over = way.subList(0, k);
            var best = labels.stream().filter(x -> stands(x, node)).max(Comparator.comparingInt(x -> (x.folder != null ? 2 : 0)
                    + (w.headOf(x) instanceof TerminalTab up && over.stream().anyMatch(n -> stands(up, n)) ? 1 : 0)));
            // max keeps the last of equals: the first in the list is wanted
            if (best.isPresent()) return new Spot(labels.stream().filter(x -> stands(x, node) && (x.folder != null) == (best.get().folder != null)
                    && Objects.equals(x.folder, best.get().folder)).findFirst().orElse(best.get()), k);
        }
        return null;
    }

    /** True when the label is this step's: by its folder when it remembers one, else by the step's name or its folder's. */
    static boolean stands(TerminalTab label, Node node) {
        if (label.folder != null) return node.folder() != null && FolderGroups.same(label.folder).equals(FolderGroups.same(node.folder().toString()));
        var shown = FolderGroups.same(label.shown());
        return shown.equals(FolderGroups.same(node.name())) || node.folder() != null && node.folder().getFileName() != null
                && shown.equals(FolderGroups.same(node.folder().getFileName().toString()));
    }

    static boolean inside(String where, Path folder) {
        var p = FolderGroups.folder(where, false);
        return p != null && folder != null && Path.of(FolderGroups.same(p.toString())).startsWith(Path.of(FolderGroups.same(folder.toString())));
    }

    /** A new label at the end of the group of `up` (at the end of the window without one), one level below it. The group's own
     *  loose tabs of the same folder go under it; `not` is left alone. */
    static TerminalTab make(TabsWindow w, TerminalTab up, String name, Path folder, TerminalTab not) {
        var head = TerminalTab.separator(w.options, w.theme, name);
        head.owner = w;
        head.folder = folder == null ? null : folder.toString();
        head.level = up == null ? 0 : up.level + 1;
        var loose = up == null || folder == null ? List.<TerminalTab>of()
                : w.tabs.subList(w.tabs.indexOf(up) + 1, Placement.end(w, up)).stream().filter(x -> x != not && !x.byHand && inside(TabsWindow.place(x), folder)).toList();
        w.rearrange(() -> {
            w.tabs.removeAll(loose);
            var at = up == null ? w.tabs.size() : w.tabs.indexOf(up) + w.group(up).size();
            w.tabs.add(at, head);
            w.tabs.addAll(at + 1, loose);
        });
        return head;
    }

    /** The way down to a label, "code › org › repo". */
    static String way(TabsWindow w, TerminalTab head) {
        if (head == null) return "";
        return Stream.concat(w.heads(head).reversed().stream(), Stream.of(head)).map(TerminalTab::shown).collect(Collectors.joining(" › "));
    }

    /** The label with this name (a group before a sub-group), or at the end of this way ("code/org/repo"); null when there is none. */
    static TerminalTab named(TabsWindow w, String label) {
        var whole = w.tabs.stream().filter(x -> x.separator && x.shown().equals(label)).min(Comparator.comparingInt(x -> x.level));
        if (whole.isPresent()) return whole.get();
        TerminalTab at = null;
        for (var step : steps(label)) if ((at = step(w, at, step)) == null) return null;
        return at;
    }

    /** The same, with whatever is missing made: a way's labels one inside the other. */
    static TerminalTab namedOrMade(TabsWindow w, String label) {
        if (named(w, label) instanceof TerminalTab head) return head;
        TerminalTab at = null;
        for (var step : steps(label)) at = step(w, at, step) instanceof TerminalTab next ? next : make(w, at, step, null, null);
        return at;
    }

    private static List<String> steps(String way) {
        var out = Arrays.stream(way.split("[/\\\\›]")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        return out.isEmpty() ? List.of(way) : out;
    }

    /** The label of this name inside the group of `up` (anywhere without one), the outermost first; the last folder's name of a
     *  label counts as its name too, so a renamed label is still found by its folder. */
    private static TerminalTab step(TabsWindow w, TerminalTab up, String name) {
        var n = name.toLowerCase(Locale.ROOT);
        return (up == null ? w.tabs : w.group(up)).stream().filter(x -> x.separator && x != up)
                .filter(x -> x.shown().toLowerCase(Locale.ROOT).equals(n) || x.folder != null && Path.of(x.folder).getFileName() instanceof Path f && f.toString().toLowerCase(Locale.ROOT).equals(n))
                .min(Comparator.comparingInt(x -> x.level)).orElse(null);
    }

    /** Moves a whole group inside another one, to its end, its inner levels kept. */
    static void into(TabsWindow w, TerminalTab up, TerminalTab head) {
        var block = head.owner.group(head);
        if (block.contains(up)) throw new IllegalArgumentException("a group cannot go inside itself");
        if (head.owner != w) throw new IllegalArgumentException("the group is in another window: move id= window= first");
        var by = up.level + 1 - head.level;
        w.rearrange(() -> {
            w.tabs.removeAll(block);
            block.stream().filter(x -> x.separator).forEach(x -> x.level += by);
            w.tabs.addAll(w.tabs.indexOf(up) + w.group(up).size(), block);
        });
        w.fixLevels();
        w.refresh();
    }

    private Groups() { }
}
