package fxterm.tabs;

import module java.base;
import javafx.beans.property.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import com.techsenger.jeditermfx.ui.JediTermFxWidget;

/** One tab. Either live (a widget and a shell) or asleep (only what is needed to start it again: no process, no
 *  widget, no screen buffer). A sleeping tab wakes when it is shown. */
public final class TerminalTab {

    final StringProperty title = new SimpleStringProperty("shell"), custom = new SimpleStringProperty(), color = new SimpleStringProperty();
    /** A short name for this tab while Tabs runs, for the control channel and the event log (not kept across restarts). */
    final String id = Long.toString(java.util.concurrent.ThreadLocalRandom.current().nextLong(46656, 1679616), 36);
    final BooleanProperty asleep = new SimpleBooleanProperty();
    /** Goes up whenever what the tab shows changes (the widget's model and cursor, a start, a sleep); `ctl screen` reads it. */
    final AtomicLong version = new AtomicLong();
    StackPane host = new StackPane();
    final Options o;
    final TabbyTheme theme;
    List<String> argv;
    /** Extra environment for the program of this tab (a woken claude of another CLAUDE_CONFIG_DIR). */
    Map<String, String> env = Map.of();
    String cwd;
    JediTermFxWidget widget;
    PtyConnector connector;
    /** Set for a tab an embedding app opened on its own connector (Tabs.open): never saved, slept or restored. */
    com.techsenger.jeditermfx.core.TtyConnector remote;
    SavedTab sleeping;
    Consumer<TerminalTab> onExit = t -> { };
    Runnable wake = () -> { };
    /** A separator row: a label that groups the tabs under it; it runs nothing and cannot be selected. */
    boolean separator;
    /** How deep a separator's group sits: 0 for a group, 1 for a sub-group inside the group above it, and so on. */
    int level;
    /** The folder a separator stands for, when a grouping by folder made it (null for a label of the user's own). */
    String folder;
    /** For a tab whose own folder says nothing (a claude started in the home folder): the folder the user said it belongs to. */
    String place;
    /** Where it was working when it was last put in its group (null: not yet known), until when a launch may still be on its
     *  way to its real folder, and whether the user placed it by hand (then nothing moves it by itself). */
    volatile String placedAt;
    volatile long settleUntil;
    boolean byHand;
    /** A separator's group folded away, as a tree node: its tabs are not shown, and it still moves as one. */
    boolean collapsed;
    /** A separator whose group hides its hibernated tabs (the live ones, and the shown one, stay in sight). */
    boolean hideAsleep;
    /** The symbol the program's title started with last time, and when it last changed: a program that is working
     *  keeps changing it (a spinner), one that waits leaves it alone. */
    String lastGlyph;
    long glyphChangedAt;

    /** Called with every new title. */
    void noteTitle(String now) {
        var m = TabCell.GLYPH.matcher(now);
        var glyph = m.matches() ? m.group(1) : null;
        if (glyph != null && !glyph.equals(lastGlyph)) glyphChangedAt = System.nanoTime();
        lastGlyph = glyph;
    }

    /** True while the title's symbol is changing: the program is animating, so working. */
    boolean busy() {
        return lastGlyph != null && System.nanoTime() - glyphChangedAt < 1_500_000_000L;
    }

    /** Asking for the user: set by `ctl attention on` (a program in the tab, usually claude, is blocked on the user), or the
     *  title starts with a bell or a warning mark. wasAttention is what Attention last acted on. */
    boolean asking, wasAttention;

    boolean attention() {
        return asking || TabCell.attention(shown());
    }

    /** Hibernate was asked for and is being saved (reading claude's flags can take seconds on a loaded machine). */
    boolean hibernating;
    /** Pinned: automatic hibernation never takes it (a manual hibernate still can). */
    volatile boolean pinned;
    /** Where the tab was last seen to be (RamWatch), so a cd redraws its row. */
    String lastWhere;
    /** When a 10 s warning ends and the tab hibernates (0: none), and until when a cancelled tab is left alone. */
    volatile long warnUntil, snoozeUntil;

    /** Seconds left of the hibernation warning, 0 when there is none. */
    int warnLeft() {
        var w = warnUntil;
        return w == 0 ? 0 : (int) Math.max(1, (w - System.currentTimeMillis() + 999) / 1000);
    }

    /** Ends a warning (or declines one to come) and leaves the tab alone for a while. */
    void cancelWarning(long snoozeMs) {
        warnUntil = 0;
        snoozeUntil = System.currentTimeMillis() + snoozeMs;
    }
    /** Restored from a tab that was the shown one when Tabs closed. */
    boolean wasSelected;
    /** The window holding it now; changes when the tab is moved to another window. */
    TabsWindow owner;
    Button wakeButton;
    /** The last claude this tab ran, as it would be resumed; kept after that claude exits. */
    volatile SavedTab lastClaude;
    volatile long lastClaudePid;
    volatile long ramBytes;
    volatile String liveCwd;

    TerminalTab(Options o, TabbyTheme theme, List<String> argv, String cwd) {
        this.o = o;
        this.theme = theme;
        this.argv = argv;
        this.cwd = cwd;
        host.setStyle("-fx-background-color: " + theme.background + ";");
    }

    static TerminalTab fresh(Options o, TabbyTheme theme) {
        return new TerminalTab(o, theme, ClaudeProbe.tokens(o.shell), DefaultFolder.pick(o.cwd));
    }

    static TerminalTab of(Options o, TabbyTheme theme, Request r) {
        return new TerminalTab(o, theme, r.command(o), r.cwd != null ? r.cwd : DefaultFolder.pick(o.cwd));
    }

    /** Where the tab is working: what claude reports, else what the shell's prompt last reported, else where the tab
     *  was started. */
    String where() {
        if (liveCwd != null) return liveCwd;
        var c = connector;
        if (c != null && c.promptCwd != null) return c.promptCwd;
        if (sleeping != null && sleeping.cwd != null) return sleeping.cwd;
        return cwd != null ? cwd : System.getProperty("user.home");
    }

    /** A separator row with this label. */
    static TerminalTab separator(Options o, TabbyTheme theme, String label) {
        var t = new TerminalTab(o, theme, List.of(), null);
        t.separator = true;
        t.title.set(label);
        t.custom.set(label);
        return t;
    }

    static TerminalTab restored(Options o, TabbyTheme theme, SavedTab s) {
        if (s.separator) {
            var sep = separator(o, theme, s.customTitle != null ? s.customTitle : s.title);
            sep.level = s.level > 0 ? s.level : s.sub ? 1 : 0;
            sep.folder = s.folder;
            sep.collapsed = s.collapsed;
            sep.hideAsleep = s.hideAsleep;
            sep.color.set(s.color);
            return sep;
        }
        var restoredSelected = s.selected;
        var t = new TerminalTab(o, theme, s.command(), s.cwd);
        t.custom.set(s.customTitle);
        t.pinned = s.pinned;
        t.place = s.place;
        t.color.set(s.color);
        t.sleep(s);
        t.wasSelected = restoredSelected;
        return t;
    }

    /** The name the user gave the tab, else the title its program set. */
    String shown() {
        var c = custom.get();
        return c != null && !c.isBlank() ? c : title.get();
    }

    /** Adds what the user chose for this tab (name, colour) to its saved form. */
    SavedTab decorate(SavedTab s) {
        return decorate(s, true);
    }

    SavedTab decorate(SavedTab s, boolean withText) {
        s.customTitle = custom.get();
        s.pinned = pinned;
        s.place = place;
        s.color = color.get();
        var text = withText ? screenText() : null;
        if (text != null) s.screen = text;
        return s;
    }

    /** What the tab shows and holds now, as plain text, so it can be shown while asleep and searched in history. */
    String screenText() {
        var w = widget;
        if (w == null) return null;
        var b = w.getTerminalTextBuffer();
        b.lock();
        String all;
        try {
            var history = b.getHistoryBuffer().getLines();
            all = (history.isEmpty() ? "" : history + "\n") + b.getScreenLines();
        } finally {
            b.unlock();
        }
        var lines = new ArrayList<String>();
        for (var line : all.split("\n", -1)) lines.add(line.stripTrailing());
        while (!lines.isEmpty() && lines.getLast().isEmpty()) lines.removeLast();
        var from = Math.max(0, lines.size() - SavedTab.SCREEN_LINES);
        return String.join("\n", lines.subList(from, lines.size()));
    }

    void start() throws IOException {
        if (widget != null || separator) return;
        // the program first: when it cannot start, nothing of the tab has changed yet
        var program = remote == null ? new PtyConnector(argv, cwd, 120, 30, id, env) : null;
        failure = null;
        widget = new JediTermFxWidget(120, 30, new Theme(theme, o));
        widget.getTerminalPanel().changes = version;
        version.incrementAndGet();
        if (program != null) connector = program;
        widget.setTtyConnector(remote != null ? remote : connector);
        widget.getTerminalPanel().setTitleListener(t -> { if (!t.isBlank()) title.set(t); });
        widget.addHyperlinkFilter(new Links(true));
        widget.getTerminalPanel().setSelectionListener((x, y) -> { if (owner != null) owner.selectionPopup(this, x, y); });
        widget.start();
        var started = connector;
        // the program ended by itself (exit in cmd): the tab goes, as in other terminals. An exit fxterm-tabs caused
        // (close, sleep) has already replaced the connector, so it is not mistaken for this.
        if (started != null) started.process.onExit().thenRun(() -> javafx.application.Platform.runLater(() -> { if (connector == started) onExit.accept(this); }));
        HBox.setHgrow(widget.getPane(), Priority.ALWAYS);
        row.getChildren().setAll(widget.getPane());
        host.getChildren().setAll(row);
        wakeButton = null;
        // a woken claude tab knows its session from the start, so it is never saved without it (see snapshot)
        if (sleeping != null && sleeping.claude() && lastClaude == null) lastClaude = sleeping;
        sleeping = null;
        screenText = null;
        asleep.set(false);
    }

    /** Why the tab's program did not start (null: it did, or was not tried). */
    String failure;
    private Label failureNote;

    /** Says in the tab why its program did not start: alone in a new tab (never a blank one), and over the saved screen
     *  of a sleeping one, which stays asleep with its buttons. */
    void failed(String why) {
        failure = why;
        var note = new Label("This tab could not start.\n\n" + why);
        note.setWrapText(true);
        note.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-background-color: " + Ui.shade(theme.background, 16) + ";"
                + " -fx-padding: 12 16 12 16; -fx-font-size: 13.5;");
        host.getChildren().remove(failureNote);
        failureNote = note;
        javafx.scene.layout.StackPane.setAlignment(note, sleeping == null ? Pos.TOP_LEFT : Pos.BOTTOM_LEFT);
        host.getChildren().add(note);
    }

    /** What to save for this tab; null when it is a plain shell with nothing worth restoring beyond a new shell. */
    SavedTab snapshot(Map<Long, String> commandLines) {
        if (separator) {
            var s = new SavedTab();
            s.separator = true;
            s.title = shown();
            s.customTitle = shown();
            s.sub = level > 0;
            s.level = level;
            s.folder = folder;
            s.collapsed = collapsed;
            s.hideAsleep = hideAsleep;
            s.color = color.get();
            return s;
        }
        if (sleeping != null) return decorate(sleeping);
        if (connector == null) return null;
        return decorate(ClaudeProbe.of(connector.process.pid()).map(c -> c.withArgs(commandLines).saved(title.get())).orElseGet(() -> {
            var s = new SavedTab();
            s.title = title.get();
            s.cwd = connector.promptCwd != null ? connector.promptCwd : cwd;
            s.shell = SavedTab.shellOf(argv);
            s.lastClaude = lastClaude;
            if (lastClaudePid != 0 && ProcessHandle.of(lastClaudePid).map(ProcessHandle::isAlive).orElse(false))
                System.err.println("fxterm-tabs: claude " + lastClaudePid + " is running but was not found under tab '" + shown()
                        + "'; saved as a shell with its session offered (F3)");
            return s;
        }));
    }

    /** Its saved form at the moment it closes, for history: no WMI call (that takes a second), so a live claude's flags
     *  come from what RamWatch noted when that claude started. */
    SavedTab quickSave() {
        return quickSave(true);
    }

    /** Without the text (RunLog, once a minute): a sleeping tab answers its saved form as it is. */
    SavedTab quickSave(boolean withText) {
        if (separator) return null;
        if (sleeping != null) return decorate(sleeping, withText);
        if (connector == null) return null;
        var probe = ClaudeProbe.of(connector.process.pid());
        SavedTab s;
        if (probe.isPresent()) {
            var c = probe.get();
            s = c.saved(title.get());
            var known = lastClaude;
            if (known != null && c.sessionId.equals(known.claudeSessionId)) s.claudeArgs = new ArrayList<>(known.claudeArgs);
        } else {
            s = new SavedTab();
            s.title = title.get();
            s.cwd = connector.promptCwd != null ? connector.promptCwd : cwd;
            s.shell = SavedTab.shellOf(argv);
        }
        return decorate(s, withText);
    }

    /** A sleeping tab's saved text, and its style without the font size, so a size change can reach it. */
    TextArea screenText;
    String screenStyle;

    /** The font size changed (TabsApp.fontSize): the terminal refits, a sleeping tab's text follows. */
    void fontChanged() {
        if (widget != null) widget.getTerminalPanel().fontChanged();
        if (screenText != null) screenText.setStyle(screenStyle + " -fx-font-size: " + FontSize.get() + ";");
    }

    /** Ends the process and frees the widget; keeps the saved form so the tab can start again. In its place the tab
     *  shows what waking it would start, and waits to be asked: Enter or F2, or the button. */
    void sleep(SavedTab s) {
        close();
        version.incrementAndGet();
        sleeping = s;
        // waking starts what was saved (claude --resume ... in its folder, or the shell in its last folder), not whatever
        // the tab was first opened with: a plain shell in which claude had been typed would otherwise wake as a bare shell
        if (s.claude() || s.shell != null) argv = s.command();
        env = s.env();
        if (s.cwd != null) cwd = s.cwd;
        title.set(s.title);
        asleep.set(true);
        // a bar saying what waking runs, with the buttons; under it the tab as it looked, dimmed, selectable to copy
        var fg = "-fx-text-fill: " + theme.foreground + ";";
        var mono = " -fx-font-family: '" + o.family + "';";
        var moon = new javafx.scene.image.ImageView(TabCell.SLEEPING);
        moon.setFitWidth(22);
        moon.setFitHeight(22);
        var head = new Label("Asleep" + (s.claude() ? ": claude session " + s.claudeSessionId : ""));
        head.setStyle(fg + " -fx-font-size: 14; -fx-font-weight: bold;");
        var what = new Label(s.commandLine() + "   in   " + (s.cwd != null ? s.cwd : System.getProperty("user.home")));
        what.setStyle(fg + " -fx-opacity: 0.75; -fx-font-size: 12;" + mono);
        what.setWrapText(true);
        var restore = new Button("Restore (Enter or F2)");
        restore.setStyle("-fx-font-size: 12.5; -fx-background-color: " + theme.colors.get(4) + "; -fx-text-fill: #ffffff; -fx-padding: 4 12 4 12;");
        restore.setOnAction(e -> wake.run());
        var buttons = new HBox(8, restore);
        var last = s.claude() ? null : s.lastClaude;
        Runnable resumeLast = () -> { };
        if (last != null) {
            // the shell had run claude and it was ended before fxterm-tabs closed: offer that session too
            var resume = new Button("Resume its last claude" + (last.title != null ? " (" + last.title + ")" : "") + " (F3)");
            resume.setStyle("-fx-font-size: 12.5; -fx-padding: 4 12 4 12;");
            resume.setTooltip(new Tooltip(last.commandLine() + "\nin " + last.cwd));
            resumeLast = () -> {
                lastClaude = last;
                argv = last.command();
                env = last.env();
                cwd = last.cwd;
                wake.run();
            };
            var go = resumeLast;
            resume.setOnAction(e -> go.run());
            buttons.getChildren().add(resume);
        }
        var f3 = resumeLast;
        var titleRow = new HBox(8, moon, head);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        var bar = new VBox(6, titleRow, what, buttons);
        bar.setPadding(new Insets(10, 14, 10, 14));
        bar.setStyle("-fx-background-color: " + Ui.shade(theme.background, 10) + ";");
        Node shot;
        if (s.screen != null && !s.screen.isBlank()) {
            var text = new TextArea(s.screen);
            text.setEditable(false);
            text.setFocusTraversable(false);
            screenStyle = "-fx-control-inner-background: " + theme.background + "; -fx-background-color: " + theme.background + ";"
                    + " -fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.7; -fx-background-insets: 0; -fx-focus-color: transparent;"
                    + " -fx-faint-focus-color: transparent;" + mono;
            screenText = text;
            text.setStyle(screenStyle + " -fx-font-size: " + FontSize.get() + ";");
            // the end of the text is what the screen showed
            text.sceneProperty().addListener((ov, was, now) -> { if (now != null) javafx.application.Platform.runLater(() -> text.setScrollTop(Double.MAX_VALUE)); });
            shot = text;
        } else {
            var none = new Label("No saved screen for this tab (it was saved before screens were kept).");
            none.setStyle(fg + " -fx-opacity: 0.5; -fx-font-size: 12;");
            none.setPadding(new Insets(14));
            shot = none;
        }
        VBox.setVgrow(shot, Priority.ALWAYS);
        var box = new VBox(0, bar, shot);
        box.setAlignment(Pos.TOP_LEFT);
        // a keystroke typed into the previous tab just before switching must not wake this one
        var armedAt = new long[] {Long.MAX_VALUE};
        box.sceneProperty().addListener((ov, was, now) -> { if (now != null) armedAt[0] = System.currentTimeMillis() + 700; });
        box.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            var k = e.getCode();
            if (k != KeyCode.ENTER && k != KeyCode.F2 && k != KeyCode.F3 && k != KeyCode.SPACE) return;
            e.consume();
            if (k == KeyCode.SPACE || System.currentTimeMillis() < armedAt[0]) return;
            if (k == KeyCode.F3) f3.run(); else wake.run();
        });
        wakeButton = restore;
        StackPane.setAlignment(box, Pos.TOP_LEFT);
        if (toc != null) { toc.stop(); toc = null; }
        if (files != null) { files.stop(); files = null; }
        host.getChildren().setAll(box);
    }

    /** PRP 27: the terminal, with the contents panel beside it while that is open. */
    HBox row = new HBox();
    TocPane toc;
    /** The TOC profile the user chose for this tab (by name); null until they do, then the automatic pick or claude-code is used. */
    String tocProfile;

    void toggleToc() {
        if (widget == null) return;
        if (toc != null) {
            toc.stop();
            row.getChildren().remove(toc);
            toc = null;
            widget.getTerminalPanel().getCanvas().requestFocus();
            return;
        }
        toc = new TocPane(this, theme);
        row.getChildren().add(toc);
        toc.start();
    }

    FilesPane files;

    /** The Files panel (the folder tree of where the tab is working) beside the terminal, or closed again. */
    void toggleFiles() {
        if (widget == null) return;
        if (files != null) {
            files.stop();
            row.getChildren().remove(files);
            files = null;
            widget.getTerminalPanel().getCanvas().requestFocus();
            return;
        }
        files = new FilesPane(this, theme);
        row.getChildren().add(files);
    }

    /** Whether a full-screen program (vim, mc, htop) is showing, which wants the function keys for itself. */
    boolean altScreen() {
        return widget != null && widget.getTerminalTextBuffer().isUsingAlternateBuffer();
    }

    /** A shell of its own (a ConPTY process), as opposed to a terminal fed by an embedding app's connector. */
    boolean local() {
        return connector != null;
    }

    boolean live() {
        return widget != null;
    }

    void focus() {
        if (widget == null) {
            if (wakeButton != null) wakeButton.requestFocus();
            return;
        }
        var n = widget.getPreferredFocusableNode();
        if (n != null) n.requestFocus();
    }

    /** PRP 000V: a new host and row in place of the old ones. JavaFX updates its render copy of a node only while the node
     *  is on screen, so a pane emptied while hidden keeps the terminal's canvas and its GPU texture alive in that copy;
     *  dropping the panes whole lets all of it go. A shown tab's new host takes the old one's place. */
    void dropPanes() {
        var old = host;
        host = new StackPane();
        host.setStyle(old.getStyle());
        row = new HBox();
        if (owner != null) owner.content.getChildren().replaceAll(n -> n == old ? host : n);
    }

    void painting(boolean on) {
        if (widget != null) widget.getTerminalPanel().setPainting(on);
    }

    void close() {
        if (files != null) { files.stop(); files = null; }
        if (toc != null) { toc.stop(); toc = null; }
        dropPanes();
        if (widget != null) {
            try { widget.close(); } catch (RuntimeException ignored) { }
        }
        if (connector != null) connector.close();
        if (remote != null) try { remote.close(); } catch (RuntimeException ignored) { }
        widget = null;
        connector = null;
    }
}
