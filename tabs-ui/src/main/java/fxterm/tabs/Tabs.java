package fxterm.tabs;

import module java.base;
import javafx.scene.Node;
import javafx.scene.control.MenuItem;
import javafx.stage.Stage;
import com.techsenger.jeditermfx.core.TtyConnector;

/** The Tabs window inside another JavaFX application (see docs/embedding.md). Every call is on the JavaFX thread.
 *  The embedding app has its own settings folder: its session, window places, font size and history never mix with
 *  Tabs' own (~/fxterm/tabs). Themes are Tabs' themes, chosen by name. */
public final class Tabs {

    final TabsApp app = new TabsApp();

    private Tabs() { }

    /** Opens the window on the given stage, keeping its settings in `home` (for example ~/&lt;org&gt;/&lt;app&gt;/tabs).
     *  `options` are Tabs' command line options (`--theme vscode`, `--tabs 0` for no shell tab at first, `--restore false`).
     *  Call once per process: Tabs keeps its settings folder in one place. */
    public static Tabs start(Stage stage, Path home, String... options) {
        Home.dir = home;
        var t = new Tabs();
        t.app.embedded = true;
        t.app.start(stage, Options.parse(List.of(options)));
        return t;
    }

    /** A tab whose terminal is fed by the caller's connector (a remote shell, for instance), in the group of that label
     *  (made if missing, at the end; null for none), selected. `colour` (#rrggbb or null) marks the tab as the user's
     *  own colour choice does. Such a tab is never saved, slept or restored: when its connector ends, close it. */
    public Tab open(TtyConnector connector, String title, String group, String colour) {
        var w = window();
        var t = new TerminalTab(app.options, app.theme, List.of(), null);
        t.remote = connector;
        t.custom.set(title);
        t.color.set(colour);
        app.wire(t);
        w.put(t, at(w, group));
        w.start(t);
        w.show(t);
        return new Tab(this, t);
    }

    /** An ordinary local shell tab, as Tabs' own + button opens: in `cwd` (null for the default folder). */
    public Tab openShell(String cwd, String group) {
        var w = window();
        var t = cwd == null ? TerminalTab.fresh(app.options, app.theme) : new TerminalTab(app.options, app.theme, ClaudeProbe.tokens(app.options.shell), cwd);
        app.wire(t);
        w.put(t, at(w, group));
        w.start(t);
        w.show(t);
        return new Tab(this, t);
    }

    /** Adds an entry to the end of every window's gear menu. The supplier makes a fresh item each time the menu opens. */
    public void addMenuItem(Supplier<MenuItem> item) {
        app.extraMenu.add(item);
    }

    /** Puts the caller's panel to the right of the terminal, in the first window, with a divider the user can drag. */
    public void addSidePanel(Node panel) {
        var w = app.windows.getFirst();
        w.split.getItems().add(panel);
        javafx.scene.control.SplitPane.setResizableWithParent(panel, false);
    }

    /** The stage of the first window (to set its title, icon, or listen for it closing). */
    public Stage stage() {
        return app.windows.getFirst().stage;
    }

    /** Saves the tabs and closes every window, asking first if a claude in one is mid-reply. The process goes on. */
    public void close() {
        app.quit();
    }

    TabsWindow window() {
        var w = app.windows.contains(app.lastFocused) ? app.lastFocused : app.windows.getFirst();
        w.stage.show();
        return w;
    }

    /** Where a tab of this group goes: after its last tab; a group not there yet gets its label at the end. */
    static int at(TabsWindow w, String group) {
        if (group == null) return w.tabs.size();
        var head = w.tabs.stream().filter(x -> x.separator && group.equals(x.shown())).findFirst().orElse(null);
        if (head == null) {
            head = TerminalTab.separator(w.options, w.theme, group);
            w.adopt(head);
            return w.tabs.size();
        }
        var block = w.group(head);
        return w.tabs.indexOf(block.getLast()) + 1;
    }
}
