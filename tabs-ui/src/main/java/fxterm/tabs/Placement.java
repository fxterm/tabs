package fxterm.tabs;

import module java.base;
import fxterm.tabs.FolderTree.Node;
import javafx.application.Platform;

/** Where a tab goes in the list. A group is a label and the tabs under it; a tab goes to the END of its group's own tabs, so tabs
 *  launched one after another stay in launch order. Which group: the one named; else the one of its folder (workspace, org,
 *  repo), whose labels are made where they are missing; else, for a folder in no workspace, the one of the tab the launch came
 *  from; with none of these the end of the window. A folded group opens, so the new tab is in sight. */
final class Placement {

    /** How long after a launch a tab may still move to the folder its program goes to: a launcher often starts the tab in its
     *  own folder and a script changes to the real one. */
    static final long SETTLE_MS = 120_000;

    /** Adds `t` and returns the window it landed in; the caller selects it. `fallback` is where it goes when nothing says otherwise.
     *  `pinned`: the window was named by the caller, so only it is looked at. */
    static TabsWindow add(TabsApp app, TerminalTab t, String group, String from, TabsWindow fallback, boolean pinned) {
        var starter = from == null || pinned ? null : app.allTabs().stream().filter(x -> !x.separator && x.id.equals(from)).findFirst().orElse(null);
        var label = group == null || group.isBlank() ? null : group.strip();
        var w = fallback;
        var head = (TerminalTab) null;
        if (label != null) {
            w = pinned ? fallback
                : starter != null && Groups.named(starter.owner, label) != null ? starter.owner
                : app.windows.stream().filter(x -> Groups.named(x, label) != null).findFirst().orElse(starter != null ? starter.owner : fallback);
            head = Groups.namedOrMade(w, label);
        } else {
            var way = known(t) ? way(t) : List.<Node>of();
            if (below(way)) {
                w = pinned ? fallback : best(app, way, starter != null ? starter.owner : fallback);
                head = headFor(w, way, t);
            } else if (starter != null && starter.owner.headOf(starter) != null) {
                w = starter.owner;
                head = w.headOf(starter);
            } else if (!way.isEmpty() && Groups.find(w, way) instanceof Groups.Spot s) head = s.head();
        }
        w.tabs.add(head == null ? w.tabs.size() : end(w, head), t);
        t.owner = w;
        t.placedAt = t.where();
        Events.log("launch-into", "tab", Events.tab(t), "group", head == null ? null : Groups.way(w, head), "from", from);
        for (var h : w.heads(t)) if (h.collapsed) w.toggleGroup(h);
        w.refresh();
        if (label == null) {
            t.settleUntil = System.currentTimeMillis() + SETTLE_MS;
            if (!known(t)) learn(t, () -> byItself(t));
        }
        return w;
    }

    /** True when what the disk says about the tab's folder and those above it has been read. */
    private static boolean known(TerminalTab t) {
        return !Settings.cur.placeByFolder || WsInfo.knows(TabsWindow.place(t));
    }

    /** The way down the tree for a tab, as far as the disk has been read (empty when it is not to be placed by folder). */
    private static List<Node> way(TerminalTab t) {
        return Settings.cur.placeByFolder ? FolderTree.chain(FolderGroups.folder(TabsWindow.place(t), false), WsInfo.known()) : List.of();
    }

    /** True for a place inside a workspace: at the workspace itself, or outside of any, the folder does not tell the group. */
    private static boolean below(List<Node> way) {
        return way.size() > 1 && WsInfo.known().workspace(way.getFirst().folder()) != null;
    }

    /** Reads the disk for this tab's folder off the FX thread, then does the rest on it. */
    private static void learn(TerminalTab t, Runnable then) {
        var where = TabsWindow.place(t);
        if (where == null) return;
        Thread.ofPlatform().daemon().name("place-by-folder").start(() -> {
            WsInfo.read(List.of(where));
            Platform.runLater(then);
        });
    }

    /** The window that already has the most of this way; the first choice when none has more. */
    private static TabsWindow best(TabsApp app, List<Node> way, TabsWindow first) {
        var best = first;
        var depth = depth(first, way);
        for (var w : app.windows) if (depth(w, way) > depth) { best = w; depth = depth(w, way); }
        return best;
    }

    private static int depth(TabsWindow w, List<Node> way) {
        return Groups.find(w, way) instanceof Groups.Spot s ? s.depth() : -1;
    }

    /** The label this way ends under. Missing ones are made: the workspace and the org always, one further down only when the
     *  group over it holds tabs of another place too. */
    static TerminalTab headFor(TabsWindow w, List<Node> way, TerminalTab t) {
        var spot = Groups.find(w, way);
        var head = spot == null ? null : spot.head();
        for (var i = spot == null ? 0 : spot.depth() + 1; i < way.size(); i++) {
            var node = way.get(i);
            if (!node.always() && !tells(w, head, node, t)) continue;
            head = Groups.make(w, head, node.name(), node.folder(), t);
        }
        return head;
    }

    private static boolean tells(TabsWindow w, TerminalTab head, Node node, TerminalTab t) {
        return head != null && w.group(head).stream().anyMatch(x -> !x.separator && x != t && !Groups.inside(TabsWindow.place(x), node.folder()));
    }

    /** Puts the tab in the group of its folder, in its window; asked for by the user or a script, so also outside a workspace. */
    static void toItsPlace(TabsWindow w, TerminalTab t) {
        t.byHand = false;
        if (!WsInfo.knows(TabsWindow.place(t))) {
            learn(t, () -> { if (t.owner != null && WsInfo.knows(TabsWindow.place(t))) toItsPlace(t.owner, t); });
            return;
        }
        var way = FolderTree.chain(FolderGroups.folder(TabsWindow.place(t), false), WsInfo.known());
        if (!way.isEmpty()) into(w, headFor(w, way, t), t);
    }

    /** The tab's folder changed (RamWatch): a launch on its way to its real folder goes to that folder's group; later on only
     *  a plain shell does, and only when the user turned that on. Never a tab the user placed by hand. */
    static void moved(TerminalTab t) {
        if (t.owner == null || t.byHand) return;
        var settling = System.currentTimeMillis() < t.settleUntil;
        if (!settling && !(Settings.cur.followFolder && t.liveCwd == null)) return;
        if (known(t)) byItself(t); else learn(t, () -> byItself(t));
    }

    private static void byItself(TerminalTab t) {
        if (t.owner == null || t.byHand || !known(t)) return;
        var way = way(t);
        if (!below(way)) return;
        var w = t.owner;
        var head = headFor(w, way, t);
        if (w.headOf(t) != head) into(w, head, t);
    }

    /** Moves a tab to the end of a group's own tabs, here or in another window. */
    static void into(TabsWindow w, TerminalTab head, TerminalTab t) {
        if (t.owner != w) w.app.moveTo(t, w, end(w, head));
        else {
            var at = end(w, head);
            if (w.tabs.indexOf(t) < at) at--;
            if (w.tabs.indexOf(t) != at) w.move(t, at);
        }
        t.placedAt = t.where();
        Events.log("into-group", "tab", Events.tab(t), "group", Groups.way(w, head));
        w.refresh();
    }

    /** The label row of that name in the window (a group before a sub-group), or null. */
    static TerminalTab head(TabsWindow w, String label) {
        return Groups.named(w, label);
    }

    /** The row after the label's own tabs: a group's sub-groups come after them, and a launch does not join one. */
    static int end(TabsWindow w, TerminalTab head) {
        var i = w.tabs.indexOf(head) + 1;
        while (i < w.tabs.size() && !w.tabs.get(i).separator) i++;
        return i;
    }

    private Placement() { }
}
