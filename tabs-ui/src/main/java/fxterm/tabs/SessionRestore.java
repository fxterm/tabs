package fxterm.tabs;

import module java.base;

/** Bringing a saved session back: an asleep tab of this Tabs is started where it stands, a missing one is opened as a new
 *  tab in the background. Never both at once: callers go one at a time. Used by the views and by `ctl restore`. */
final class SessionRestore {

    /** The tab that now runs it, or null when it was open already (nothing was done). */
    static TerminalTab one(TabsWindow win, SessionIndex index, SavedTab s) {
        var t = index.tab(s);
        if (t == null) return win.reopen(s);
        if (t.live() || t.owner == null) return null;
        t.owner.start(t);
        win.app.refreshAll();
        return t;
    }

    private SessionRestore() { }
}
