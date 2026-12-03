package fxterm.tabs;

/** One tab an embedding app opened (Tabs.open, Tabs.openShell). Every call is on the JavaFX thread. */
public final class Tab {

    final Tabs tabs;
    final TerminalTab t;

    Tab(Tabs tabs, TerminalTab t) {
        this.tabs = tabs;
        this.t = t;
    }

    /** The name shown in the tab list (the program's own title stays underneath, as when the user renames a tab). */
    public void title(String title) {
        t.custom.set(title);
        refresh();
    }

    /** The tab's colour mark, #rrggbb, or null for none. */
    public void colour(String hex) {
        t.color.set(hex);
        refresh();
    }

    /** The attention bell, as `fxterm-tabs ctl attention on|off`: on rings once and asks the user whether to switch
     *  to this tab (switching by itself after 20 seconds); off clears it. */
    public void attention(boolean on) {
        t.asking = on;
        tabs.app.attention.update(t);
        refresh();
    }

    /** Shows this tab, brings its window to the front and gives the terminal the keyboard. */
    public void focus() {
        if (t.owner == null) return;
        t.owner.stage.show();
        t.owner.stage.toFront();
        t.owner.list.getSelectionModel().select(t);
        t.owner.focusSoon();
    }

    /** Closes the tab (and its connector). */
    public void close() {
        if (t.owner != null) t.owner.close(t);
    }

    /** False once the tab is closed. */
    public boolean open() {
        return t.owner != null && t.owner.tabs.contains(t);
    }

    void refresh() {
        if (t.owner != null) t.owner.refresh();
    }
}
