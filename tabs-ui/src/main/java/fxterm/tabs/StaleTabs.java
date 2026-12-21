package fxterm.tabs;

import module java.base;

/** Sleeping tabs that nobody woke for a long time: listed for the Asleep now view and `ctl stale`, closed by it and by
 *  `ctl close-stale`. Pinned tabs are listed and never closed. Closing is one plain loop through TabsWindow.close, so a tab
 *  stays in History, and one window is never emptied by it (that would quit Tabs). */
final class StaleTabs {

    static final long DAY = 24L * 3600 * 1000;

    /** Every sleeping tab of every window, asleep longest first; with `days` > 0 only those asleep at least that long. */
    static List<TerminalTab> asleep(TabsApp app, int days) {
        var cutoff = System.currentTimeMillis() - days * DAY;
        return app.allTabs().stream().filter(t -> !t.separator && t.remote == null && !t.live() && t.sleeping != null)
                .filter(t -> days <= 0 || t.sleeping.savedAt <= cutoff)
                .sorted(Comparator.comparingLong(t -> t.sleeping.savedAt)).toList();
    }

    /** Of these, the ones that may be closed: not pinned, and leaving each window at least one tab (the newest is kept). */
    static List<TerminalTab> closable(List<TerminalTab> which) {
        var out = new ArrayList<TerminalTab>(which.stream().filter(t -> !t.pinned).toList());
        for (var w : which.stream().map(t -> t.owner).filter(Objects::nonNull).distinct().toList()) {
            var left = w.tabs.stream().filter(t -> !t.separator && !out.contains(t)).count();
            var mine = out.stream().filter(t -> t.owner == w).toList();
            if (left == 0 && !mine.isEmpty()) out.remove(mine.getLast());
        }
        return out;
    }

    /** Closes them in one go, on the FX thread. */
    static void close(List<TerminalTab> which) {
        for (var t : which) if (t.owner != null) t.owner.close(t);
    }

    private StaleTabs() { }
}
