package fxterm.tabs;

import module java.base;
import javafx.application.*;
import javafx.stage.*;

/** The process: one or more windows (TabsWindow) sharing the settings, the RAM watch and the hibernator. Closing
 *  saves every tab of every window, with the window it was in; the next start brings the windows back. */
public final class TabsApp extends Application {

    static Request request;

    final List<TabsWindow> windows = new ArrayList<>();
    Options options;
    TabbyTheme theme;
    SessionStore store;
    History history;
    final AutoSave autoSave = new AutoSave(this);
    /** What was alive while this run lasted, written as it goes; null in a test run without its own state file. */
    RunLog runs;
    RamWatch ram;
    /** Read aloud for the selection of a terminal; its controls show in the footer of the window it is reading in. */
    final ReadTerminal reader = new ReadTerminal(msg -> Platform.runLater(() -> message(msg)));
    UpdateCheck updates;
    /** Set after an in-app update: when Tabs has saved everything and quit, the new version starts. */
    volatile boolean restartAfterQuit;
    /** Where a tab from another launch (Tabby's open / run) goes. */
    TabsWindow lastFocused;
    /** A tab asking for the user: rings once, asks whether to switch to it, switches by itself after 20 seconds. */
    final Attention attention = new Attention(this);
    /** Ctrl+Tab: the popup that goes to any tab of any window. */
    final Switcher switcher = new Switcher(this);
    final NewTabPopup newTabPopup = new NewTabPopup(this);

    /** A colour no open window wears, for a window that has none yet. */
    String freeColour() {
        return WindowLook.free(windows.stream().map(w -> w.colour).filter(Objects::nonNull).toList());
    }

    /** Writes every window's place, name and colour now (not only when Tabs closes), unless this is a test run. */
    void saveWindows() {
        if (!options.offscreen && options.state == null) WindowState.saveAll(windows);
    }

    /** A short notice, for what a button asked for and could not do. */
    void message(String text) {
        var owner = windows.contains(lastFocused) ? lastFocused : windows.isEmpty() ? null : windows.getFirst();
        var a = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.INFORMATION, text);
        if (owner != null) a.initOwner(owner.stage);
        a.setHeaderText(null);
        a.show();
    }

    /** Started by an embedding app (Tabs.start), not as Tabs itself: no update check, and quitting closes the windows
     *  without ending the process. */
    boolean embedded;
    /** Entries an embedding app adds to the end of every window's gear menu; made fresh each time the menu opens. */
    final List<Supplier<javafx.scene.control.MenuItem>> extraMenu = new ArrayList<>();

    @Override
    public void start(Stage first) throws Exception {
        start(first, Options.parse(getParameters().getRaw()));
    }

    void start(Stage first, Options parsed) {
        options = parsed;
        Events.init(options);
        Events.log("start", "pid", ProcessHandle.current().pid());
        theme = TabbyTheme.load(options.theme);
        Ui.fullColour = "full".equals(options.tabFill);
        // a test run (off-screen or its own state file) neither reads nor writes the user's saved size
        FontSize.init(options.font > 0 ? options.font : theme.fontSize, !options.offscreen && options.state == null);
        DefaultFolder.init(!options.offscreen && options.state == null);
        Settings.init(!options.offscreen && options.state == null);
        store = new SessionStore(options);
        history = new History(options);
        var states = options.offscreen || options.state != null ? List.of(new WindowState()) : WindowState.loadAll();
        var saved = options.restore ? store.load() : List.<SavedTab>of();
        var count = Math.max(1, saved.stream().mapToInt(s -> s.window + 1).max().orElse(1));
        for (var i = 0; i < count; i++) windows.add(new TabsWindow(this, i == 0 ? first : new Stage(), state(states, i)));
        saved.forEach(s -> windows.get(Math.min(Math.max(s.window, 0), count - 1)).adopt(wire(TerminalTab.restored(options, theme, s))));
        var main = windows.getFirst();
        var asked = request != null && !"show".equals(request.kind) ? main.adopt(wire(TerminalTab.of(options, theme, request))) : null;
        if (main.realTabs().isEmpty()) for (var i = 0; i < options.tabs; i++) main.adopt(wire(TerminalTab.fresh(options, theme)));
        // an embedding app may start with no tab of its own yet (--tabs 0): its first window stays
        windows.removeIf(w -> w.realTabs().isEmpty() && !(embedded && w == main));
        for (var i = 0; i < windows.size(); i++) {
            var w = windows.get(i);
            if (options.wakeAll) for (var t : w.realTabs().reversed()) w.list.getSelectionModel().select(t);
            if (asked != null && w == main) w.list.getSelectionModel().select(asked);
            // the tab that was shown when Tabs closed, else the first real tab
            else if (!w.realTabs().isEmpty()) w.list.getSelectionModel().select(w.realTabs().stream().filter(t -> t.wasSelected).findFirst().orElse(w.realTabs().getFirst()));
            w.open(state(states, i));
        }
        lastFocused = main;
        Control.serve(this, options.state);
        // a test window that stands in for the user's one (--serve true) also listens where a launch looks for the running window
        if (options.state != null && options.serve) Control.serve(this, null);
        IdleTrim.start();
        new Hibernator(this::hidden, options, s -> history.record(s, "hibernated"), this::refreshAll).start();
        ram = new RamWatch(this::allTabs, this::refreshAll);
        ram.moved = Placement::moved;
        ProjectIcon.changed = () -> windows.forEach(w -> { w.lastRows = null; w.refreshSoon(); });
        ram.start();
        if (!options.offscreen || options.state != null) { runs = new RunLog(options, () -> windows); runs.start(); autoSave.start(); }
        reader.changed = () -> windows.forEach(w -> w.footer.reading(reader));
        // a test run (off-screen, or its own state file) does not go to the network unless asked to
        updates = new UpdateCheck(() -> windows.forEach(w -> w.footer.updateStatus(updates)));
        windows.forEach(w -> w.footer.updateStatus(updates));
        if (!embedded) JarWatch.start(() -> Platform.runLater(() -> windows.forEach(w -> w.footer.updateStatus(updates))));
        if (!embedded && (!options.offscreen && options.state == null || options.checkUpdates)) updates.start();
        TestHooks.start(main, main.scene, options);
    }

    /** A saved window's place, or one a little below and right of the window before it. */
    static WindowState state(List<WindowState> states, int i) {
        if (i < states.size()) return states.get(i);
        var s = new WindowState();
        var before = states.isEmpty() ? null : states.getLast();
        if (before != null && !Double.isNaN(before.x)) {
            s.x = before.x + 40 * (i - states.size() + 1);
            s.y = before.y + 40 * (i - states.size() + 1);
            s.width = before.width;
            s.height = before.height;
            s.sidebar = before.sidebar;
        }
        return s;
    }

    /** What every tab needs whichever window it is in: closing itself when its program exits, waking, a title change
     *  showing; all go to the window that holds it now. */
    TerminalTab wire(TerminalTab t) {
        t.onExit = x -> { if (x.owner != null) x.owner.close(x); };
        t.wake = () -> { if (t.owner != null) t.owner.wake(t); };
        t.title.addListener((ov, was, now) -> {
            t.noteTitle(now);
            attention.update(t);
            if (t.owner != null) t.owner.refreshSoon();
        });
        return t;
    }

    /** A new window: with the given tab moved into it (dragged out, or "Move to window > New window"), or with a fresh
     *  tab; placed at the given screen point, or a little off the window it came from. */
    TabsWindow newWindow(TerminalTab t, double x, double y, TabsWindow from) {
        var ws = new WindowState();
        ws.width = from.stage.getWidth();
        ws.height = from.stage.getHeight();
        ws.sidebar = from.sidebarWidth();
        ws.x = Double.isNaN(x) ? from.stage.getX() + 40 : x - 100;
        ws.y = Double.isNaN(y) ? from.stage.getY() + 40 : y - 20;
        var w = new TabsWindow(this, new Stage(), ws);
        windows.add(w);
        if (t != null && t.owner != null) t.owner.take(t);
        w.put(t != null ? t : wire(TerminalTab.fresh(options, theme)), 0);
        w.open(ws);
        lastFocused = w;
        return w;
    }

    /** A tab sent to another window (dropped on its tab list, or "Move to window"): it keeps running. */
    void moveTo(TerminalTab t, TabsWindow to, int index) {
        if (t.owner == to) {
            to.move(t, index);
            return;
        }
        if (t.owner != null) t.owner.take(t);
        to.put(t, index);
        to.stage.toFront();
    }

    /** A whole group or sub-group (its label and what is under it, in order) sent to another window, or to a new one when
     *  `to` is null. The tabs keep running; the numbers of every window follow. */
    void moveGroupTo(TabsWindow from, TerminalTab head, TabsWindow to) {
        if (to != null) {
            moveGroupAt(from, head, to, Integer.MAX_VALUE);
            to.stage.toFront();
            return;
        }
        var block = from.group(head);
        var first = block.stream().filter(x -> !x.separator).findFirst().orElse(null);
        if (first == null) return;
        to = newWindow(first, Double.NaN, Double.NaN, from);
        // what was above the tab the window opened with goes above it, the rest follows it
        var k = block.indexOf(first);
        for (var i = 0; i < block.size(); i++) if (i != k) moveTo(block.get(i), to, i < k ? i : Integer.MAX_VALUE);
        to.settle(head);
        from.fixLevels();
        to.refresh();
        to.stage.toFront();
    }

    /** The block of a label from one window into another, before row `at` there (or at the end). */
    void moveGroupAt(TabsWindow from, TerminalTab head, TabsWindow to, int at) {
        if (from == to) {
            to.moveGroup(head, Math.min(at, to.tabs.size()));
            return;
        }
        var block = from.group(head);
        var place = at >= to.tabs.size() ? Integer.MAX_VALUE : to.slot(head, at);
        for (var i = 0; i < block.size(); i++) moveTo(block.get(i), to, place == Integer.MAX_VALUE ? place : place + i);
        to.settle(head);
        from.fixLevels();
        to.refresh();
    }

    /** A window with no tabs left vanishes; the last one quits (saving, as closing does). */
    void emptied(TabsWindow w) {
        // a label leaving a window that has already vanished must not count as another window emptying
        if (!windows.contains(w)) return;
        if (windows.size() <= 1) {
            quit();
            return;
        }
        windows.remove(w);
        w.stage.close();
        if (lastFocused == w) lastFocused = windows.getFirst();
    }

    /** The window's own close button. The last window quits (everything saved). With several windows open it asks,
     *  as a browser does: close all (quit; every window comes back at the next start), only this one (its tabs end,
     *  after asking if any claude in it is mid-turn), or cancel. */
    void closeWindow(TabsWindow w) {
        if (windows.size() <= 1) {
            Events.log("window-close", "window", 0, "choice", "last");
            quit();
            return;
        }
        var choice = Ui.closeWhich(w.stage, windows.size(), w.realTabs().size());
        Events.log("window-close", "window", windows.indexOf(w), "choice", choice == 0 ? "all" : choice == 1 ? "this" : "cancel");
        if (choice < 0) return;
        if (choice == 0) {
            quit();
            return;
        }
        var all = List.copyOf(w.tabs);
        if (!okToEnd(w.stage, all, "Closing this window ends its " + all.size() + " tabs (claude conversations stay on disk"
                + " and can be resumed).")) return;
        all.forEach(w::close);
    }

    /** True when none of the tabs has claude mid-reply, or the user agreed to end them anyway. */
    static boolean okToEnd(Stage owner, List<TerminalTab> which, String consequence) {
        var busy = which.stream().filter(TerminalTab::local).flatMap(t -> ClaudeProbe.of(t.connector.process.pid()).stream())
                .filter(c -> !c.idle()).map(c -> c.name != null ? c.name : c.sessionId).toList();
        return busy.isEmpty() || Ui.confirm(owner, "Still working: " + String.join(", ", busy) + ".\n" + consequence);
    }

    /** Every terminal in every window takes the new font size, keeping its pixel area (so its rows and columns
     *  change), and so does the text of a sleeping tab. */
    void fontSize(double size) {
        if (!FontSize.set(size)) return;
        for (var t : allTabs()) t.fontChanged();
        windows.forEach(w -> w.footer.magnified());
    }

    List<TerminalTab> allTabs() {
        return windows.stream().flatMap(w -> w.tabs.stream()).toList();
    }

    List<TerminalTab> hidden() {
        return windows.stream().flatMap(w -> w.hidden().stream()).toList();
    }

    void refreshAll() {
        windows.forEach(TabsWindow::refresh);
    }

    void copy(String text) {
        var c = new javafx.scene.input.ClipboardContent();
        c.putString(text);
        javafx.scene.input.Clipboard.getSystemClipboard().setContent(c);
    }

    /** The line that brings this tab back in any cmd window: its folder, then claude --resume with its flags, or its
     *  shell. Reading a live claude's flags takes a WMI call, so it runs off the FX thread. */
    void copyCommand(TerminalTab t) {
        Thread.ofPlatform().daemon().start(() -> {
            var s = t.live() ? t.snapshot(ClaudeProbe.commandLines()) : t.sleeping;
            if (s != null) Platform.runLater(() -> copy(s.resumeLine()));
        });
    }

    /** Saves every tab of every window (claude sessions with their id and flags, which window it was in), asks first
     *  if any claude is mid-turn, then ends all. */
    void quit() {
        var snapshot = new ArrayList<TabsWindow>(windows);
        var owner = (lastFocused != null ? lastFocused : snapshot.getFirst()).stage;
        Thread.ofPlatform().daemon().start(() -> {
            if (runs != null) runs.tick();
            var lines = ClaudeProbe.commandLines();
            var all = snapshot.stream().flatMap(w -> w.tabs.stream()).toList();
            var saved = new ArrayList<SavedTab>();
            for (var i = 0; i < snapshot.size(); i++) {
                for (var t : snapshot.get(i).tabs) {
                    var s = t.snapshot(lines);
                    if (s == null) continue;
                    s.window = i;
                    s.selected = t == snapshot.get(i).selected();
                    saved.add(s);
                    // a live tab goes into history as it was when Tabs closed (a sleeping one went in when it slept)
                    if (t.live()) history.record(s, "open when Tabs closed");
                }
            }
            var busy = all.stream().filter(TerminalTab::local).flatMap(t -> ClaudeProbe.of(t.connector.process.pid()).stream())
                    .filter(c -> !c.idle()).map(c -> c.name != null ? c.name : c.sessionId).toList();
            Platform.runLater(() -> {
                if (!busy.isEmpty() && !Ui.confirm(owner, "Still working: " + String.join(", ", busy)
                        + ".\nClosing ends them mid-turn. They are saved and resume when their tab is opened again.")) return;
                autoSave.close();
                store.save(saved);
                history.flush();
                all.forEach(TerminalTab::close);
                if (!options.offscreen && options.state == null) WindowState.saveAll(snapshot);
                Control.release(options.state);
                Events.log("quit", "windows", snapshot.size(), "tabs", saved.size());
                if (embedded) {
                    // the embedding app's process goes on: only the windows go
                    snapshot.forEach(w -> w.stage.close());
                    windows.clear();
                    return;
                }
                if (restartAfterQuit) AppUpdate.relaunch();
                Platform.exit();
                System.exit(0);
            });
        });
    }
}
