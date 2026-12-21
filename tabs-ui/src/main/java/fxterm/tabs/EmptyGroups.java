package fxterm.tabs;

import module java.base;
import javafx.application.Platform;

/** Groups that hold no tab, at any level: nothing under the label, or only labels with nothing under them. When the last tab
 *  leaves a group, Tabs asks in a row under the list, closes the label by itself or keeps it, as the setting says. A label
 *  just made by hand is left alone; closing every empty one at once is in the organize menu. */
final class EmptyGroups {

    /** Every label of this window with no tab in its group. */
    static List<TerminalTab> of(TabsWindow w) {
        return w.tabs.stream().filter(x -> x.separator && w.tabCount(x) == 0).toList();
    }

    /** Closes them all; how many labels went. */
    static int close(TabsWindow w, List<TerminalTab> which) {
        if (which.isEmpty()) return 0;
        Events.log("close-empty-groups", "labels", which.stream().map(TerminalTab::shown).toList());
        w.rearrange(() -> which.forEach(w::drop));
        w.fixLevels();
        w.sidebar.askEmpty(List.of());
        w.refresh();
        return which.size();
    }

    /** Labels a tab has just left, still to be looked at: several closed in one go make one question, after the last. */
    private static final Map<TabsWindow, Set<TerminalTab>> left = new HashMap<>();

    static void left(TabsWindow w, List<TerminalTab> labels) {
        if (labels.isEmpty() || "keep".equals(Settings.cur.emptyGroups)) return;
        if (left.isEmpty()) Platform.runLater(EmptyGroups::look);
        left.computeIfAbsent(w, k -> new LinkedHashSet<>()).addAll(labels);
    }

    private static void look() {
        var all = Map.copyOf(left);
        left.clear();
        all.forEach((w, labels) -> {
            if (!w.app.windows.contains(w)) return;
            var now = labels.stream().filter(x -> w.tabs.contains(x) && w.tabCount(x) == 0)
                    .flatMap(x -> w.group(x).stream()).distinct().toList();
            if (now.isEmpty()) return;
            if ("close".equals(Settings.cur.emptyGroups)) close(w, now);
            else w.sidebar.askEmpty(now);
        });
    }

    private EmptyGroups() { }
}
