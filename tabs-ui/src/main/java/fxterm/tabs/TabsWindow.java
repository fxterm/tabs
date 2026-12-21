package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.collections.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;

/** One window: tabs listed down the left, the shown tab's terminal, the compose box and footer under it; only the
 *  shown tab is attached and painting. Several windows can be open in one process: a tab dragged out of a window, or
 *  sent with "Move to window", moves with its process still running, and a window left with no tabs vanishes.
 *  Keys (see keys()): Ctrl+Shift+T new tab, Ctrl+Shift+N new window, Ctrl+Shift+W close, Ctrl+Tab / Ctrl+Shift+Tab,
 *  Alt or Ctrl+1..9, Ctrl+Shift+PgUp/PgDn move, Ctrl+Shift+E compose, F11 full screen, Ctrl+= / Ctrl+- / Ctrl+0
 *  font size (also Ctrl+wheel and pinch over the terminal). */
public final class TabsWindow {

    final TabsApp app;
    final Options options;
    final TabbyTheme theme;
    final Stage stage;
    final ObservableList<TerminalTab> tabs = FXCollections.observableArrayList();
    final StackPane content = new StackPane();
    final SplitPane split = new SplitPane();
    /** Under the terminal: the compose box when open, then the footer. */
    final VBox bottom = new VBox();
    final ListView<TerminalTab> list;
    final Sidebar sidebar;
    final Footer footer;
    final Composer composer;
    final Scene scene;
    boolean moving;
    /** True when the sidebar's top row is the window's title bar. Not for an offscreen test window, nor on a stage an
     *  embedding app made (it may be shown already, and JavaFX's preview switch is that app's to set). */
    final boolean extended;
    /** What the user called this window (null: none, it is "Window N"), and its colour: the colour of its title bar,
     *  its border and its taskbar icon (null: no colour, the plain look). */
    String name, colour;

    TabsWindow(TabsApp app, Stage stage, WindowState ws) {
        this.app = app;
        this.options = app.options;
        this.theme = app.theme;
        this.stage = stage;
        this.name = ws.name;
        this.colour = ws.colour == null ? app.freeColour() : ws.colour.isBlank() || WindowLook.NONE.equals(ws.colour) ? null : ws.colour;
        soon.setOnFinished(e -> refresh());
        // a tab added or taken away here renumbers the windows after this one
        tabs.addListener((ListChangeListener<TerminalTab>) c -> app.windows.forEach(TabsWindow::refreshSoon));
        extended = !options.offscreen && !app.embedded;
        if (extended) stage.initStyle(StageStyle.EXTENDED);
        footer = new Footer(this, theme);
        composer = new Composer(this, theme);
        sidebar = new Sidebar(this, tabs, theme);
        list = sidebar.list;
        list.getSelectionModel().selectedItemProperty().addListener((ov, was, now) -> {
            // a separator cannot be chosen: the choice goes back to the tab that had it (or the nearest real tab)
            if (now != null && now.separator) {
                // only if the separator is still chosen by then: closing a tab may pass through one on its way
                Platform.runLater(() -> {
                    if (selected() != now) return;
                    list.getSelectionModel().select(was != null && tabs.contains(was) && !was.separator ? was : nearestReal(tabs.indexOf(now)));
                });
                return;
            }
            show(now);
        });
        stage.iconifiedProperty().addListener((ov, was, now) -> paint());
        scene = new Scene(layout(), ws.width, ws.height);
        scene.getStylesheets().add(Ui.stylesheet(theme));
        wash();
        // JavaFX sets the title bar dark or light from this itself, overriding any DWM call made without it
        scene.getPreferences().setColorScheme(theme.dark() ? javafx.application.ColorScheme.DARK : javafx.application.ColorScheme.LIGHT);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::keys);
        scene.addEventFilter(KeyEvent.ANY, e -> IdleTrim.activity());
        // typing in a tab that was asking for the user is the answer: the bell goes
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            var shown = selected();
            if (shown != null && shown.asking) { shown.asking = false; app.attention.update(shown); refreshSoon(); }
        });
        // a new press anywhere in the window (a click, a right-click paste) closes the selection's popup
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> hideSelectionPopup());
        scene.addEventFilter(MouseEvent.MOUSE_CLICKED, e -> { if (e.getButton() == MouseButton.SECONDARY) hideSelectionPopup(); });
        // font size by gesture: a touch screen's pinch arrives as zoom events, a touchpad's pinch on Windows as
        // Ctrl+wheel, which is also the mouse's way
        var pinch = new double[] {1};
        scene.addEventFilter(ZoomEvent.ZOOM_STARTED, e -> pinch[0] = FontSize.get());
        scene.addEventFilter(ZoomEvent.ZOOM, e -> {
            if (inside(e.getPickResult().getIntersectedNode(), content)) { app.fontSize(pinch[0] * e.getTotalZoomFactor()); e.consume(); }
        });
        // a wheel notch is 40; a touchpad pinch sends many small deltas, so they are added up to a notch per step
        var wheel = new double[] {0};
        scene.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (!(Os.MAC ? e.isMetaDown() : e.isControlDown()) || e.getDeltaY() == 0 || !inside(e.getPickResult().getIntersectedNode(), content)) return;
            wheel[0] += e.getDeltaY();
            var steps = (int) (wheel[0] / 40);
            if (steps != 0) {
                wheel[0] -= steps * 40;
                app.fontSize(FontSize.get() + steps * FontSize.STEP);
            }
            e.consume();
        });
        // the keys always belong to the shown tab: a click in the tab list, or coming back to the window, must not
        // leave them with the list or with nothing
        scene.focusOwnerProperty().addListener((ov, was, now) -> { if (now == null || now != sidebar.filter && inside(now, sidebar.node)) focusSoon(); });
        stage.focusedProperty().addListener((ov, was, now) -> {
            if (!now) return;
            app.lastFocused = this;
            focusSoon();
        });
        list.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> focusSoon());
        stage.setScene(scene);
        stage.getIcons().setAll(WindowLook.icon("icon-256.png", colour), WindowLook.icon("icon-32.png", colour));
        stage.setOnCloseRequest(e -> { e.consume(); app.closeWindow(this); });
        if (options.offscreen) {
            stage.initStyle(StageStyle.UTILITY);
            stage.setX(-5000);
            stage.setY(0);
        } else {
            ws.apply(stage);
        }
    }

    /** Shows the window, with the tab list at its saved width. */
    void open(WindowState ws) {
        stage.show();
        TitleBar.paintSoon(this);
        split.setDividerPositions(ws.sidebar / stage.getWidth());
    }

    /** "Window 2" until the user names it. */
    String windowLabel() {
        return name != null ? name : "Window " + (app.windows.indexOf(this) + 1);
    }

    /** The window's colour or name changed: its taskbar icon, title bar, border, toolbar and title follow, and the
     *  choice is saved at once (a crash must not lose it). */
    void look() {
        stage.getIcons().setAll(WindowLook.icon("icon-256.png", colour), WindowLook.icon("icon-32.png", colour));
        wash();
        sidebar.icon();
        sidebar.toolbar.look();
        refresh();
        TitleBar.paintSoon(this);
        app.saveWindows();
    }

    /** The toolbar's History button: shows History, or goes back to the tab when it is already showing. */
    void toggleHistory() {
        if (historyShown()) hideHistory(); else showHistory();
    }

    /** The tab list and the terminal side by side with a draggable divider; the list keeps its width when the window
     *  is resized. */
    BorderPane layout() {
        split.getItems().setAll(sidebar.node, extended ? card() : content);
        SplitPane.setResizableWithParent(sidebar.node, false);
        split.setStyle("-fx-background-color: -tabs-wash; -fx-padding: 0; -fx-box-border: transparent;");
        // nothing may ask for more than the window has: what overflows paints over the window's border
        split.setMinWidth(0);
        content.setMinWidth(0);
        bottom.setMinWidth(0);
        var cut = new javafx.scene.shape.Rectangle();
        cut.widthProperty().bind(bottom.widthProperty());
        cut.heightProperty().bind(bottom.heightProperty());
        bottom.setClip(cut);
        var root = new BorderPane(split);
        bottom.getChildren().setAll(footer);
        root.setBottom(bottom);
        return root;
    }

    /** The colour behind everything around the terminal: a little of the window's colour in the sidebar's dark. */
    String washColour() {
        var side = Ui.shade(theme.background, -10);
        return extended && colour != null ? Ui.mix(side, colour, 0.15) : side;
    }

    void wash() {
        scene.getRoot().setStyle("-tabs-wash: " + washColour() + "; -fx-background-color: -tabs-wash;");
    }

    /** The terminal as a rounded card in the wash. Only this gives up room to the frame, so the title bar's icon, title
     *  and buttons never move. The corners are painted over, not clipped: a rounded clip would redraw the whole
     *  terminal through a texture of its own. */
    StackPane card() {
        var card = new StackPane(content);
        card.setMinWidth(0);
        card.setPadding(new javafx.geometry.Insets(CARD_TOP, CARD_RIGHT, CARD_BOTTOM, CARD_LEFT));
        var at = new javafx.geometry.Pos[] {javafx.geometry.Pos.TOP_LEFT, javafx.geometry.Pos.TOP_RIGHT,
                javafx.geometry.Pos.BOTTOM_RIGHT, javafx.geometry.Pos.BOTTOM_LEFT};
        for (var i = 0; i < at.length; i++) {
            var corner = new javafx.scene.shape.SVGPath();
            corner.setContent("M0 0 H10 A10 10 0 0 0 0 10 Z");
            corner.setRotate(90 * i);
            corner.setStyle("-fx-fill: -tabs-wash;");
            corner.setMouseTransparent(true);
            StackPane.setAlignment(corner, at[i]);
            card.getChildren().add(corner);
        }
        return card;
    }

    static final double CARD_TOP = 6, CARD_RIGHT = 6, CARD_BOTTOM = 4, CARD_LEFT = 2;

    double sidebarWidth() {
        return sidebar.node.getWidth();
    }

    TerminalTab adopt(TerminalTab t) {
        tabs.add(t);
        t.owner = this;
        return t;
    }

    /** A tab arriving from another window: placed at that index and shown, its process still running. */
    void put(TerminalTab t, int index) {
        tabs.add(Math.clamp(index, 0, tabs.size()), t);
        t.owner = this;
        list.getSelectionModel().select(t);
        refresh();
    }

    void keys(KeyEvent e) {
        hideSelectionPopup();
        var mod = Os.MAC ? e.isMetaDown() : e.isControlDown();
        var ctrlShift = mod && e.isShiftDown() && !e.isAltDown();
        var alt = !Os.MAC && e.isAltDown() && !mod && !e.isShiftDown();
        var ctrlOnly = mod && !e.isAltDown() && !e.isShiftDown();
        var code = e.getCode();
        if ((ctrlShift || Os.MAC && ctrlOnly) && code == KeyCode.T) newTab();
        else if ((ctrlShift || Os.MAC && ctrlOnly) && code == KeyCode.N) app.newWindow(null, Double.NaN, Double.NaN, this);
        else if ((ctrlShift || Os.MAC && ctrlOnly) && code == KeyCode.W) requestClose(selected());
        else if (ctrlShift && code == KeyCode.E) toggleCompose();
        else if ((ctrlShift || Os.MAC && ctrlOnly) && code == KeyCode.F) { sidebar.filter.requestFocus(); sidebar.filter.selectAll(); }
        else if (ctrlShift && code == KeyCode.Z) toggleAsleepOfShown();
        else if (ctrlShift && code == KeyCode.H) { if (historyShown()) hideHistory(); else showHistory(); }
        else if (ctrlShift && (code == KeyCode.PAGE_UP || code == KeyCode.PAGE_DOWN) && selected() != null)
            move(selected(), tabs.indexOf(selected()) + (code == KeyCode.PAGE_UP ? -1 : 1));
        else if (e.isControlDown() && code == KeyCode.TAB) app.switcher.open(this, e.isShiftDown() ? -1 : 1);
        else if ((alt || ctrlOnly) && code.isDigitKey() && code != KeyCode.DIGIT0 && code != KeyCode.NUMPAD0)
            select(code.getCode() - (code.isKeypadKey() ? KeyCode.NUMPAD1 : KeyCode.DIGIT1).getCode());
        else if (mod && !e.isAltDown() && (code == KeyCode.EQUALS || code == KeyCode.PLUS || code == KeyCode.ADD))app.fontSize(FontSize.get() + FontSize.STEP);
        else if (ctrlOnly && (code == KeyCode.MINUS || code == KeyCode.SUBTRACT)) app.fontSize(FontSize.get() - FontSize.STEP);
        else if (ctrlOnly && (code == KeyCode.DIGIT0 || code == KeyCode.NUMPAD0)) app.fontSize(FontSize.base);
        else if (code == KeyCode.F4 && !e.isControlDown() && !e.isAltDown() && !e.isShiftDown() && selected() != null) selected().toggleToc();
        else if (code == KeyCode.F5 && !e.isControlDown() && !e.isAltDown() && !e.isShiftDown() && selected() != null && !selected().altScreen()) selected().toggleFiles();
        else if (code == KeyCode.F11 &&!e.isControlDown() && !e.isAltDown() && !e.isShiftDown()) stage.setFullScreen(!stage.isFullScreen());
        else return;
        e.consume();
    }

    /** Ctrl+Tab and Ctrl+Shift+Tab: the next or previous real tab, round the end, over separators. */
    void step(int by) {
        // tabs in a folded group are passed over, as a browser does
        var real = realTabs().stream().filter(t -> !folded(t) || t == selected()).toList();
        if (real.isEmpty()) return;
        var at = Math.max(0, real.indexOf(selected()));
        list.getSelectionModel().select(real.get(Math.floorMod(at + by, real.size())));
    }

    /** Alt or Ctrl+number: the tab with that number (separators are not counted, as their rows show no number).
     *  Numbers run on from one window to the next, so a window holds the numbers after the windows before it. */
    void select(int i) {
        var real = realTabs();
        var at = i - (firstNumber() - 1);
        if (at >= 0 && at < real.size()) list.getSelectionModel().select(real.get(at));
    }

    /** The number of this window's first tab: one more than the tabs in the windows before it (tabs are numbered
     *  straight on across windows; when there are too many, split them over windows). */
    int firstNumber() {
        var n = 1;
        for (var w : app.windows) {
            if (w == this) break;
            n += w.realTabs().size();
        }
        return n;
    }

    List<TerminalTab> realTabs() {
        return tabs.stream().filter(t -> !t.separator).toList();
    }

    /** The real tab at this place or the nearest one, below first (null when there is none). */
    TerminalTab nearestReal(int i) {
        for (var d = 0; d < tabs.size(); d++) {
            if (i + d < tabs.size() && i + d >= 0 && !tabs.get(i + d).separator) return tabs.get(i + d);
            if (i - d >= 0 && i - d < tabs.size() && !tabs.get(i - d).separator) return tabs.get(i - d);
        }
        return null;
    }

    /** A separator, labelled by the user, placed above the given tab (or at the end): of the tab's own group's level, or
     *  (`sub`) one level inside it. */
    void insertSeparator(TerminalTab above, boolean sub) {
        var d = new TextInputDialog("");
        d.initOwner(stage);
        d.setTitle("Separator");
        d.setHeaderText(sub ? "Label for the sub-group (for example: a repository)" : "Label for the separator (for example: work, code, asleep)");
        d.showAndWait().filter(s -> !s.isBlank()).ifPresent(label -> {
            var sep = TerminalTab.separator(options, theme, label.strip());
            var over = above == null ? null : headOf(above);
            sep.level = above != null && above.separator ? above.level : over == null ? 0 : over.level + (sub ? 1 : 0);
            var i = above == null ? tabs.size() : tabs.indexOf(above);
            tabs.add(Math.max(0, i), sep);
            sep.owner = this;
            fixLevels();
            refresh();
        });
        focusSoon();
    }

    /** No label is more than one level below the label before it (a sub-group with no group above it is a group). */
    void fixLevels() {
        var deepest = 0;
        for (var x : tabs) {
            if (!x.separator) continue;
            x.level = Math.clamp(x.level, 0, deepest);
            deepest = x.level + 1;
        }
    }

    /** Moves a label `by` levels in or out, with the labels inside its group. */
    void shift(TerminalTab head, int by) {
        group(head).stream().filter(x -> x.separator).toList().forEach(x -> x.level = Math.max(0, x.level + by));
        fixLevels();
        Events.log("level", "head", Events.tab(head), "level", head.level);
        refresh();
    }

    /** The deepest level a label may have where it stands: one below the label before it. */
    int deepest(TerminalTab head) {
        for (var i = tabs.indexOf(head) - 1; i >= 0; i--) if (tabs.get(i).separator) return tabs.get(i).level + 1;
        return 0;
    }

    /** A block that landed where its label's level is too deep comes up as a whole, so that its inner levels stay apart. */
    void settle(TerminalTab head) {
        var over = head.level - deepest(head);
        if (over > 0) group(head).stream().filter(x -> x.separator).toList().forEach(x -> x.level = Math.max(0, x.level - over));
        fixLevels();
    }

    /** Before a label goes and its tabs stay: the labels inside its group come up one level, unless a group above takes them. */
    void promoteInside(TerminalTab head) {
        if (head.level == 0 && tabs.stream().limit(tabs.indexOf(head)).anyMatch(x -> x.separator)) return;
        group(head).stream().skip(1).filter(x -> x.separator).toList().forEach(x -> x.level--);
    }

    /** What the last grouping by folder changed, for undoing it (null: nothing to undo). */
    FolderGroups.Undo<TerminalTab> grouped;

    /** Groups every tab by its folder path: one separator per folder (named after the folder; when two folders share a
     *  name, with the folder above it), the tabs under it in their present order, groups in the order their first tab
     *  had. Separators already in the list are replaced, but one whose label is wanted again keeps its colour
     *  (not its fold). No question is asked: Undo grouping puts everything back. Nothing is started, stopped or moved between windows; the shown tab stays shown. */
    void groupByFolder(boolean parent) {
        var real = realTabs();
        if (real.isEmpty()) return;
        groupings++;
        var groups = FolderGroups.plan(real.stream().map(TabsWindow::place).toList(), parent);
        apply(groups.stream().map(g -> new TwoLevels.Group(g.label(), g.members(), List.of(),
                FolderGroups.folder(place(real.get(g.members().getFirst())), parent))).toList(), real, "parent=" + parent);
    }

    /** Counts groupings and undos: a two-level grouping still reading the disk when another comes is dropped. */
    private int groupings;

    /** Groups every tab in two levels: org then repo, or (workspaceTop) workspace then org (TwoLevels). The workspaces and
     *  project names are read off the FX thread, so the list changes a moment later; the future is done when it has. */
    CompletableFuture<Void> groupInTwo(boolean workspaceTop) {
        var done = new CompletableFuture<Void>();
        var wheres = realTabs().stream().map(TabsWindow::place).filter(Objects::nonNull).toList();
        var mine = ++groupings;
        Thread.ofPlatform().daemon().name("two-level-grouping").start(() -> {
            var reader = WsInfo.read(wheres);
            Platform.runLater(() -> {
                try {
                    var real = realTabs();
                    if (mine == groupings && !real.isEmpty() && app.windows.contains(this))
                        apply(TwoLevels.plan(real.stream().map(TabsWindow::place).toList(), workspaceTop, reader), real,
                                workspaceTop ? "workspace-org" : "org-repo");
                    done.complete(null);
                } catch (RuntimeException e) {
                    System.err.println("fxterm-tabs: grouping failed: " + e);
                    done.completeExceptionally(e);
                }
            });
        });
        return done;
    }

    /** The folder a tab is grouped by: the one the user said, else where it works (null for a tab on another machine). */
    static String place(TerminalTab t) {
        return t.remote != null ? null : t.place != null ? t.place : t.where();
    }

    /** What the labels were like before the first of a run of groupings, for undoing it. */
    private record Shape(int level, String folder) { }

    private final Map<TerminalTab, Shape> shapes = new HashMap<>();

    /** Puts the tabs under the labels of these groups, as groupByFolder describes. */
    void apply(List<TwoLevels.Group> groups, List<TerminalTab> real, String how) {
        var old = tabs.stream().filter(t -> t.separator).toList();
        // a label already in the list is kept for its colour, each used once. Its fold and hidden-asleep setting belonged to
        // the tabs it held before, so they do not carry over: no tab, the shown one least, comes back out of sight.
        var spare = new ArrayList<>(old);
        var rebuilt = new ArrayList<TerminalTab>();
        var before = List.copyOf(tabs);
        var flags = new HashMap<TerminalTab, boolean[]>();
        if (grouped == null) shapes.clear();
        old.forEach(x -> {
            flags.put(x, new boolean[] {x.collapsed, x.hideAsleep});
            shapes.putIfAbsent(x, new Shape(x.level, x.folder));
        });
        var made = new HashSet<TerminalTab>();
        lay(groups, 0, real, rebuilt, spare, made);
        // a tab in none of the groups stands above them all
        var placed = new HashSet<>(rebuilt);
        rebuilt.addAll(0, realTabs().stream().filter(t -> !placed.contains(t)).toList());
        var shown = selected();
        Events.log("group-by-folder", "how", how, "groups", groups.size(), "tabs", real.size());
        setRows(rebuilt, shown);
        // what is left in `spare` was taken out of the list by this grouping. Grouping again keeps the first snapshot, so one
        // Undo always goes back to how the list was before any grouping.
        var step = new FolderGroups.Undo<>(before, made, new HashSet<>(spare), flags);
        grouped = grouped == null ? step : grouped.then(step);
    }

    /** The rows of these groups: each label, its own tabs, then its sub-groups the same way one level down. */
    private void lay(List<TwoLevels.Group> groups, int level, List<TerminalTab> real, List<TerminalTab> rows, List<TerminalTab> spare, Set<TerminalTab> made) {
        for (var g : groups) {
            rows.add(label(g, level, spare, made));
            g.members().forEach(i -> rows.add(real.get(i)));
            lay(g.subs(), level + 1, real, rows, spare, made);
        }
    }

    /** The label row for a group: an old one that stands for the same folder, else of the same name (one of the same level
     *  first), else a new one. */
    private TerminalTab label(TwoLevels.Group g, int level, List<TerminalTab> spare, Set<TerminalTab> made) {
        var folder = g.folder() == null ? null : g.folder().toString();
        // the same name by the rule the sorting uses: case counts except where paths ignore it
        var same = spare.stream().filter(x -> folder != null && x.folder != null ? FolderGroups.same(x.folder).equals(FolderGroups.same(folder))
                : FolderGroups.same(x.shown()).equals(FolderGroups.same(g.label()))).toList();
        var head = same.stream().filter(x -> x.level == level).findFirst().orElse(same.isEmpty() ? null : same.getFirst());
        if (head == null) {
            head = TerminalTab.separator(options, theme, g.label());
            made.add(head);
        } else spare.remove(head);
        head.level = level;
        head.folder = folder;
        head.collapsed = false;
        head.hideAsleep = false;
        head.owner = this;
        return head;
    }

    /** Undo grouping: the rows as they were before the last grouping by folder, with the labels it replaced (and their
     *  fold and hidden-asleep settings). Tabs and labels closed or sent to another window since stay gone; tabs that came
     *  since go at the end. It goes back to before the first of any run of groupings; after it there is nothing more to undo. */
    void undoGrouping() {
        groupings++;
        var u = grouped;
        if (u == null) return;
        grouped = null;
        var rows = u.restore(List.copyOf(tabs));
        // only the labels that are back in this window get their settings (and their window) again
        for (var row : rows) {
            var f = u.flags().get(row);
            if (f == null) continue;
            row.collapsed = f[0];
            row.hideAsleep = f[1];
            if (shapes.get(row) instanceof Shape s) {
                row.level = s.level;
                row.folder = s.folder;
            }
            row.owner = this;
        }
        shapes.clear();
        Events.log("undo-grouping", "rows", rows.size());
        setRows(rows, selected());
    }

    /** Replaces the whole list in one step; the shown tab stays shown. */
    private void setRows(List<TerminalTab> rows, TerminalTab shown) {
        // the shown tab, if it is still among the rows, else the first tab there is (never a label, never nothing)
        var keep = shown != null && rows.contains(shown) ? shown : rows.stream().filter(t -> !t.separator).findFirst().orElse(null);
        moving = true;
        try {
            tabs.setAll(rows);
            if (keep != null) list.getSelectionModel().select(keep);
        } finally {
            moving = false;
        }
        refresh();
        focusSoon();
    }

    /** Shows a tab. A new tab starts here; a sleeping one shows what waking it would run and waits to be asked
     *  (see wake), so a restored session starts only for a tab the user actually wants back. */
    void show(TerminalTab t) {
        if (t == null || moving) return;
        // the words being read are lit in one tab's terminal: choosing another tab ends the reading
        if (app.reader.tab != null && app.reader.tab != t) app.reader.stop();
        // a tab chosen in a folded group (by its number, from another tool) opens its group
        for (var head : heads(t)) {
            // browsing the filter's matches opens nothing; Enter does
            if (!head.collapsed || !query.isEmpty()) continue;
            head.collapsed = false;
            Events.log("expand", "head", Events.tab(head), "because", Events.tab(t));
        }
        if (t.sleeping == null || options.wakeAll) start(t);
        content.getChildren().setAll(t.host);
        paint();
        refresh();
        if (!filtering()) Platform.runLater(t::focus);
    }

    /** Puts a tab at another place in the list (drag and drop, Ctrl+Shift+PgUp/PgDn); the shown tab stays shown. */
    void move(TerminalTab t, int to) {
        var shown = selected();
        var over = heads(t);
        Events.log("move", "tab", Events.tab(t), "to", to);
        moving = true;
        try {
            tabs.remove(t);
            tabs.add(Math.clamp(to, 0, tabs.size()), t);
            list.getSelectionModel().select(shown);
        } finally {
            moving = false;
        }
        EmptyGroups.left(this, over);
        refresh();
        focusSoon();
    }

    /** Changes rows without leaving the shown tab. */
    void rearrange(Runnable change) {
        var shown = selected();
        var was = moving;
        moving = true;
        try {
            change.run();
            if (shown != null && tabs.contains(shown)) list.getSelectionModel().select(shown);
        } finally {
            moving = was;
        }
    }

    void focusSoon() {
        Platform.runLater(() -> {
            if (historyShown() || filtering()) return;
            var t = selected();
            if (t != null) t.focus();
        });
    }

    HistoryPane historyPane;

    boolean historyShown() {
        return historyPane != null && content.getChildren().contains(historyPane);
    }

    /** The History view in place of the terminal; choosing a tab, Esc, or the button again goes back. */
    void showHistory() {
        showHistory(HistoryPane.Mode.ALL);
    }

    /** The sessions toolbar button: Last session, or back to the tab when that is already showing. */
    void toggleSessions() {
        if (historyShown() && historyPane.mode == HistoryPane.Mode.LAST) hideHistory(); else showHistory(HistoryPane.Mode.LAST);
    }

    void showHistory(HistoryPane.Mode mode) {
        if (historyPane == null) historyPane = new HistoryPane(this, app.history);
        content.getChildren().setAll(historyPane);
        historyPane.open(mode);
    }

    void hideHistory() {
        var t = selected();
        if (t != null) show(t);
        else content.getChildren().clear();
    }

    /** A history entry opened again: a new tab in its folder's group, started at once (claude --resume with its flags and its
     *  Claude Code folder, or its shell), and shown. */
    void resumeFromHistory(SavedTab s) {
        var t = reopen(s);
        list.getSelectionModel().select(t);
        show(t);
    }

    /** A new shell in this folder (null: the default folder), shown. Where it lands in the list is Placement's business. */
    TerminalTab openIn(String dir) {
        var t = app.wire(dir == null ? TerminalTab.fresh(options, theme) : new TerminalTab(options, theme, ClaudeProbe.tokens(options.shell), dir));
        Placement.add(app, t, null, null, this, true);
        list.getSelectionModel().select(t);
        return t;
    }

    /** A saved session opened again as a tab of its own, started, without leaving what is shown now. */
    TerminalTab reopen(SavedTab s) {
        var t = app.wire(new TerminalTab(options, theme, s.command(), s.cwd));
        t.custom.set(s.customTitle);
        t.title.set(s.title);
        t.env = s.env();
        if (s.claude()) t.lastClaude = s;
        Placement.add(app, t, null, null, this, true);
        start(t);
        app.refreshAll();
        return t;
    }

    static boolean inside(javafx.scene.Node n, javafx.scene.Node parent) {
        for (var p = n; p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    /** The small bar a selection brings up, beside where the mouse let go: Copy, Quote & reply (into the compose
     *  box), Quote in notepadfx. A click elsewhere or any key closes it. */
    javafx.stage.Popup selectionBar;

    void selectionPopup(TerminalTab t, double x, double y) {
        hideSelectionPopup();
        var panel = t.widget.getTerminalPanel();
        var sel = panel.getSelection();
        if (sel == null) return;
        var buffer = panel.getTerminalTextBuffer();
        var copy = Footer.button("Copy", theme.colors.get(4), "Copy the selection", () -> {
            var c = new ClipboardContent();
            c.putString(Quote.plain(buffer, sel));
            Clipboard.getSystemClipboard().setContent(c);
            done(panel);
        });
        var read = Footer.button("Read aloud", theme.colors.get(3), "Read the selection aloud, lighting each word in the terminal as it is said", () -> {
            app.reader.start(t, buffer, sel);
            done(panel);
        });
        var here = Footer.button("Quote & reply", null, "Put it in the compose box as a quote, to answer point by point with >>", () -> {
            var md = Quote.markdown(buffer, sel) + "\n\n";
            if (!bottom.getChildren().contains(composer)) toggleCompose();
            composer.insert(md);
            done(panel);
            Platform.runLater(composer::focusEditor);
        });
        var outside = Footer.button("Quote in notepadfx", null, "Write it to a reply file (beside the tab's PRP, or a temp file) and open it in notepadfx, the original as it is, to answer under it with >>", () -> {
            var md = Quote.markdownAsIs(buffer, sel) + "\n\n";
            done(panel);
            composer.editOutside(t, md);
        });
        var row = new HBox(6, copy, read, here, outside);
        row.setPadding(new javafx.geometry.Insets(5));
        // a popup is a scene of its own: it needs the button rules too
        row.getStylesheets().add(Ui.stylesheet(theme));
        row.setStyle("-fx-background-color: " + Ui.shade(theme.background, -6) + "; -fx-background-radius: 6; -fx-border-color: "
                + Ui.shade(theme.background, 26) + "; -fx-border-radius: 6; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.5), 8, 0.2, 0, 2);");
        selectionBar = new javafx.stage.Popup();
        selectionBar.getContent().add(row);
        selectionBar.setAutoHide(true);
        selectionBar.setConsumeAutoHidingEvents(false);
        selectionBar.show(stage, x + 8, y + 14);
    }

    void done(com.techsenger.jeditermfx.ui.TerminalPanel panel) {
        hideSelectionPopup();
        panel.clearSelection();
    }

    void hideSelectionPopup() {
        if (selectionBar != null) selectionBar.hide();
        selectionBar = null;
    }

    /** Opens the compose box under the terminal (pushing it up) and puts the cursor in it; closes it again. */
    void toggleCompose() {
        if (bottom.getChildren().contains(composer)) {
            bottom.getChildren().remove(composer);
            focusSoon();
        } else {
            composer.ensure();
            bottom.getChildren().addFirst(composer);
            Platform.runLater(composer::focusEditor);
        }
    }

    /** Everything the shown tab shows and holds, as text (its saved text when asleep). */
    void copyText() {
        var t = selected();
        if (t == null) return;
        var text = t.live() ? t.screenText() : t.sleeping == null ? null : t.sleeping.screen;
        if (text != null) copy(text);
    }

    void paste() {
        var t = selected();
        if (t != null && t.live()) t.widget.getTerminalPanel().handlePaste();
        focusSoon();
    }

    void find() {
        var t = selected();
        if (t != null && t.live()) t.widget.showFindComponent();
    }

    void copy(String text) {
        app.copy(text);
    }

    void copyCommand(TerminalTab t) {
        app.copyCommand(t);
    }

    /** A new tab with a fresh shell in the same folder. */
    void duplicate(TerminalTab t) {
        var copy = app.wire(new TerminalTab(options, theme, ClaudeProbe.tokens(options.shell), t.where()));
        tabs.add(tabs.indexOf(t) + 1, copy);
        copy.owner = this;
        list.getSelectionModel().select(copy);
    }

    /** Puts one live tab to sleep now, as RAM pressure would: saved (claude session and flags, its text), process ended. */
    void hibernate(TerminalTab t) {
        if (t.hibernating || !t.live()) return;
        // the row says so at once: reading claude's flags is a slow call when the machine is busy, and a click that
        // shows nothing looks like a hang
        t.hibernating = true;
        app.refreshAll();
        Thread.ofPlatform().daemon().start(() -> {
            var saved = t.snapshot(ClaudeProbe.commandLines());
            Platform.runLater(() -> {
                t.hibernating = false;
                if (saved == null || !t.live()) { app.refreshAll(); return; }
                if (app.reader.tab == t) app.reader.stop();
                app.history.record(saved, "hibernated");
                t.sleep(saved);
                if (t.owner != null && t == t.owner.selected()) t.owner.show(t);
                app.refreshAll();
            });
        });
    }

    /** The user closing one tab (its x, Ctrl+Shift+W, the menu). A sleeping tab, or a shell with nothing running in
     *  it, just closes; when claude or any other program is running in it, it asks: close, hibernate or cancel. */
    void requestClose(TerminalTab t) {
        if (t == null) return;
        var running = running(t);
        if (running == null) {
            close(t);
            return;
        }
        var choice = Ui.closeTab(stage, t.shown(), running);
        Events.log("close-tab", "tab", Events.tab(t), "choice", choice == 0 ? "close" : choice == 1 ? "hibernate" : "cancel");
        if (choice == 0) close(t);
        else if (choice == 1) hibernate(t);
    }

    static final Set<String> SHELLS = Set.of("cmd.exe", "powershell.exe", "pwsh.exe", "bash.exe", "zsh.exe", "sh.exe", "wsl.exe"),
            HELPERS = Set.of("conhost.exe", "openconsole.exe", "winpty-agent.exe");

    /** What is running in a live tab beyond its own shell, as a sentence for the close question; null for a bare shell
     *  (or a tab asleep), which is closed without asking. */
    static String running(TerminalTab t) {
        if (t.separator || !t.local()) return null;
        var pid = t.connector.process.pid();
        var claude = ClaudeProbe.of(pid);
        if (claude.isPresent()) {
            var c = claude.get();
            return "Claude Code is running here" + (c.name != null ? " (" + c.name + ")" : "")
                    + (c.idle() ? ", waiting for you." : ", in the middle of a reply.");
        }
        var root = ProcessHandle.of(pid).orElse(null);
        if (root == null) return null;
        // the shell is the process itself, or the first shell below a console helper
        var shell = SHELLS.contains(name(root)) ? root : root.children().filter(p -> SHELLS.contains(name(p))).findFirst().orElse(root);
        var busy = shell.descendants().map(TabsWindow::name).filter(n -> !HELPERS.contains(n)).distinct().limit(3).toList();
        return busy.isEmpty() ? null : "Still running here: " + String.join(", ", busy) + ".";
    }

    static String name(ProcessHandle p) {
        return p.info().command().map(c -> Path.of(c).getFileName().toString().toLowerCase(Locale.ROOT)).orElse("a program");
    }

    /** Closes the given tabs (close, close above/below/others), asking first if any of them has claude mid-reply. */
    void closeTabs(List<TerminalTab> which) {
        if (which.isEmpty()) return;
        if (which.size() == 1 && !which.getFirst().separator) {
            requestClose(which.getFirst());
            return;
        }
        if (!TabsApp.okToEnd(stage, which, "Closing ends them mid-reply (the conversation stays on disk and can be resumed).")) return;
        which.forEach(this::close);
    }

    /** The user asked a sleeping tab to restore. */
    void wake(TerminalTab t) {
        start(t);
        if (t == selected()) show(t);
    }

    void start(TerminalTab t) {
        try {
            t.start();
        } catch (IOException | RuntimeException ex) {
            System.err.println("fxterm-tabs: cannot start tab: " + ex);
            t.failed(ex.getMessage() != null ? ex.getMessage() : ex.toString());
        }
    }

    /** Window title, side list and footer, after a title, RAM or selection change. */
    void refresh() {
        soon.stop();
        var t = selected();
        // without claude's animated symbol: its width changes every frame, and the rest of the title (in the title bar
        // and on the taskbar button) slid left and right with it
        stage.setTitle((name == null ? "" : name + "  ·  ") + (t != null && t.asking && !TabCell.attention(t.shown()) ? "\uD83D\uDD14 " : "") + (t == null ? "Tabs" : "Tabs - " + TabCell.plain(t.shown()) + " (" + t.where() + ")"));
        // "Window N" follows the windows opened and closed before this one, so the toolbar's name is read again each time
        sidebar.toolbar.look();
        sidebar.toolbar.update(tabs);
        // the list is only laid out again when something it shows changed: a title that a program rewrites many
        // times a second (claude's spinner) used to redraw every row each time, and the sidebar shook under it
        var rows = rowsShown();
        if (!rows.equals(lastRows)) {
            lastRows = rows;
            // the list is as tall as the rows it shows (a folded group's tabs take none), so + sits right under the last
            sidebar.fit();
            list.refresh();
        }
        // with the system's title bar, the terminal's border and the divider take the active tab's colour; in the card
        // layout there is neither
        var frame = extended ? "-tabs-wash" : Ui.frame(theme, colourOf(t));
        if (!frame.equals(lastFrame)) {
            lastFrame = frame;
            content.setStyle(extended ? "-fx-padding: 4; -fx-background-color: " + theme.background + ";" : "-fx-border-color: " + frame + "; -fx-border-width: " + Ui.FRAME + " " + Ui.FRAME + " " + Ui.FRAME + " 0;"
                    + " -fx-background-color: " + theme.background + ";");
            split.lookupAll(".split-pane-divider").forEach(d -> d.setStyle("-fx-background-color: " + frame + "; -fx-background-insets: 0; -fx-border-width: 0; -fx-padding: 0 "
                    + (Ui.FRAME / 2.0) + " 0 " + (Ui.FRAME / 2.0) + ";"));
        }
        footer.update(t, tabs, app.allTabs(), app.ram == null ? 0 : app.ram.selfBytes);
    }

    /** What the tab list shows, as one string: when it is the same as last time the list need not be redrawn. */
    String rowsShown() {
        var s = new StringBuilder().append(firstNumber()).append(query).append('\n');
        // while a group hides its hibernated tabs, which tab is shown decides what that group shows
        var hideAny = tabs.stream().anyMatch(x -> x.separator && x.hideAsleep);
        var shownTab = hideAny ? selected() : null;
        for (var x : tabs) {
            s.append(x.separator ? 'S' : 'T').append(x.separator ? x.shown() : "").append('\u0001').append(x.where()).append('\u0001').append(x.live())
                    .append('\u0001').append(x.live() ? x.ramBytes >> 20 : 0).append('\u0001').append(x.color.get()).append('\u0001')
                    .append(x.collapsed).append(x.hideAsleep).append(x.level).append(x == shownTab).append(x.hibernating)
                    .append(!x.separator && x.attention()).append('\n');
        }
        return s.toString();
    }

    String lastRows, lastFrame;
    /** A title or RAM change asks for a refresh through this: many changes a second become a few redraws. */
    final javafx.animation.PauseTransition soon = new javafx.animation.PauseTransition(javafx.util.Duration.millis(300));

    void refreshSoon() {
        if (soon.getStatus() != javafx.animation.Animation.Status.RUNNING) soon.playFromStart();
    }

    /** A row dragged onto row `row` of this window, before it or after it: the list order the user sees, with the
     *  dragged row's own place taken out first (rows below it move up by one). */
    void drop(TerminalTab t, int row, boolean after) {
        var at = row + (after ? 1 : 0);
        // below a folded group's label means after the whole group, not into its hidden tabs
        if (after && row >= 0 && row < tabs.size() && tabs.get(row).separator && tabs.get(row).collapsed)
            at = Placement.end(this, tabs.get(row));
        if (t.separator) {
            moveGroup(t, at);
            return;
        }
        if (tabs.indexOf(t) < at) at--;
        t.byHand = true;
        move(t, at);
    }

    /** The label directly over a row: for a tab the nearest label above it, for a label the nearest one above it of a
     *  higher level; null for a top label and for a tab above every label. */
    TerminalTab headOf(TerminalTab t) {
        if (t.separator && t.level == 0) return null;
        for (var i = tabs.indexOf(t) - 1; i >= 0; i--) {
            var x = tabs.get(i);
            if (x.separator && !(t.separator && x.level >= t.level)) return x;
        }
        return null;
    }

    /** Every label over a row, the nearest first (none for a tab above every label). */
    List<TerminalTab> heads(TerminalTab t) {
        var out = new ArrayList<TerminalTab>(3);
        for (var h = headOf(t); h != null; h = headOf(h)) out.add(h);
        return out;
    }

    /** True for a row that is folded away: a tab of a folded group or sub-group, or a sub-group's label in a folded
     *  group (or one with nothing left to show because its group hides the hibernated tabs). */
    boolean folded(TerminalTab t) {
        // while the list is filtered, what matches is in sight and nothing else, whatever is folded
        if (!query.isEmpty()) return t.separator ? group(t).stream().noneMatch(x -> !x.separator && matches(x)) : !matches(t);
        if (t.separator) {
            var over = heads(t);
            if (over.stream().anyMatch(up -> up.collapsed)) return true;
            if (t.hideAsleep || over.stream().noneMatch(up -> up.hideAsleep)) return false;
            var inside = group(t).stream().filter(x -> !x.separator).toList();
            return !inside.isEmpty() && inside.stream().allMatch(x -> over.stream().anyMatch(up -> hiddenAsleep(x, up)));
        }
        return heads(t).stream().anyMatch(h -> h.collapsed || hiddenAsleep(t, h));
    }

    /** What is typed in the filter box over the list (empty: everything is listed), and its regular expression when it is one. */
    String query = "";
    private java.util.regex.Pattern pattern;

    /** A regular expression found in the tab's name, folder and group names; else every typed word is in them, or the
     *  number starts with it. What is typed counts as a regular expression when it has a regex character and compiles. */
    boolean matches(TerminalTab t) {
        var hay = new StringBuilder(TabCell.plain(t.shown())).append(' ').append(t.where());
        heads(t).forEach(h -> hay.append(' ').append(h.shown()));
        if (pattern != null) return pattern.matcher(hay).find();
        var text = hay.toString().toLowerCase(Locale.ROOT);
        var number = String.valueOf(firstNumber() + realTabs().indexOf(t));
        return Arrays.stream(query.toLowerCase(Locale.ROOT).split("\\s+")).allMatch(w -> text.contains(w) || SwitcherRows.isNumber(w) && number.startsWith(w));
    }

    void filter(String typed) {
        var q = typed == null ? "" : typed.strip();
        if (q.equals(query)) return;
        query = q;
        pattern = null;
        if (q.matches("(?s).*[\\\\^$.*+?()\\[\\]{}|].*")) {
            try {
                pattern = java.util.regex.Pattern.compile(q, java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
            } catch (java.util.regex.PatternSyntaxException e) {
                // half typed: the words count until it compiles
            }
        }
        refresh();
    }

    /** Up and Down in the filter box: the next or previous tab that matches. */
    void stepFiltered(int by) {
        var hits = realTabs().stream().filter(t -> !folded(t)).toList();
        if (hits.isEmpty()) return;
        var at = hits.indexOf(selected());
        var next = hits.get(at < 0 ? 0 : Math.floorMod(at + by, hits.size()));
        list.getSelectionModel().select(next);
        list.scrollTo(Math.max(0, tabs.indexOf(next) - 2));
    }

    /** Enter goes to the shown match (the first one, when the shown tab is not one), Esc only leaves; both clear the box
     *  and give the keys back to the terminal. */
    void leaveFilter(boolean choose) {
        if (choose && !query.isEmpty() && selected() != null && folded(selected())) stepFiltered(1);
        sidebar.filter.clear();
        var t = selected();
        if (t == null) return;
        // the chosen tab's groups open, so that it stays in sight with the whole list back
        show(t);
        list.scrollTo(Math.max(0, tabs.indexOf(t) - 2));
        content.requestFocus();
        t.focus();
    }

    boolean filtering() {
        return sidebar != null && sidebar.filter.isFocused();
    }

    /** True for a hibernated tab that its group hides; the shown tab always stays in sight, so the list never loses
     *  what the terminal beside it is showing. */
    boolean hiddenAsleep(TerminalTab t, TerminalTab head) {
        return head.hideAsleep && !t.separator && !t.live() && t != selected();
    }

    /** True for a real tab that would be in sight whoever is selected: not in a folded group, and not a hibernated tab of
     *  a group that hides those (unlike folded(), the shown tab gets no exemption here). */
    boolean inSight(TerminalTab t) {
        if (t.separator) return false;
        return heads(t).stream().noneMatch(h -> h.collapsed || (h.hideAsleep && !t.live()));
    }

    /** The tab in sight nearest to row i, below first, never `except`; when none is in sight, any real tab (null when
     *  there is none). Chosen by who the tab is, not by the place JavaFX's own selection would fall on. */
    TerminalTab nearestInSight(int i, TerminalTab except) {
        for (var d = 0; d < tabs.size(); d++) {
            for (var j : new int[] {i + d, i - d}) {
                if (j >= 0 && j < tabs.size() && tabs.get(j) != except && inSight(tabs.get(j))) return tabs.get(j);
            }
        }
        for (var d = 0; d < tabs.size(); d++) {
            for (var j : new int[] {i + d, i - d}) {
                if (j >= 0 && j < tabs.size() && tabs.get(j) != except && !tabs.get(j).separator) return tabs.get(j);
            }
        }
        return null;
    }

    /** How many of a group's tabs are hibernated, and how many of those its header hides. */
    int[] asleepIn(TerminalTab head) {
        int all = 0, hidden = 0;
        for (var t : group(head)) {
            if (t.separator || t.live()) continue;
            all++;
            if (hiddenAsleep(t, head)) hidden++;
        }
        return new int[] {all, hidden};
    }

    /** Hides or shows a group's hibernated tabs. Their places in the list do not change, so the to-do order holds. */
    void toggleAsleep(TerminalTab head) {
        head.hideAsleep = !head.hideAsleep;
        Events.log(head.hideAsleep ? "hide-asleep" : "show-asleep", "head", Events.tab(head), "asleep", asleepIn(head)[0]);
        refresh();
        focusSoon();
    }

    /** The Zz button, the label's menu and Ctrl+Shift+Z. A group that already hides, while the shown tab is one of its
     *  hibernated tabs: that tab goes too (the selection moves to the nearest tab in sight) and the group keeps hiding.
     *  Otherwise it switches the group between hiding and showing. */
    void zz(TerminalTab head) {
        var sel = selected();
        if (head.hideAsleep && sel != null && !sel.live() && !sel.separator && heads(sel).contains(head)) {
            var next = nearestInSight(tabs.indexOf(sel), sel);
            if (next != null && inSight(next)) {
                Events.log("hide-asleep-shown", "head", Events.tab(head), "tab", Events.tab(sel), "next", Events.tab(next));
                list.getSelectionModel().select(next);
                refresh();
                focusSoon();
                return;
            }
        }
        toggleAsleep(head);
    }

    /** Ctrl+Shift+Z: the same, for the group of the shown tab. */
    void toggleAsleepOfShown() {
        if (selected() == null) return;
        var over = heads(selected());
        if (over.isEmpty()) return;
        // the label that is already hiding (the outer one first), else the nearest
        zz(over.reversed().stream().filter(h -> h.hideAsleep).findFirst().orElse(over.getFirst()));
    }

    /** Folds or unfolds a group. Folding the group of the shown tab shows the nearest tab still in sight. */
    void toggleGroup(TerminalTab head) {
        head.collapsed = !head.collapsed;
        Events.log(head.collapsed ? "collapse" : "expand", "head", Events.tab(head), "size", tabCount(head));
        var shown = selected();
        if (head.collapsed && shown != null && folded(shown)) {
            var next = nearestInSight(tabs.indexOf(head), null);
            if (next != null && inSight(next)) list.getSelectionModel().select(next);
        }
        refresh();
        focusSoon();
    }

    /** Closing a group asks: remove only the label (its tabs stay, joining the group above), or close the group with
     *  all its tabs, or cancel. An empty group just goes. */
    void closeGroup(TerminalTab head) {
        var block = group(head);
        var inside = block.stream().filter(x -> !x.separator).toList();
        var choice = block.size() == 1 ? 0 : Ui.closeGroup(stage, head.shown(), inside.size());
        Events.log("close-group", "head", Events.tab(head), "size", inside.size(), "choice", choice == 0 ? "label" : choice == 1 ? "all" : "cancel");
        if (choice < 0) return;
        if (choice == 1) {
            if (!TabsApp.okToEnd(stage, inside, "Closing the group ends its " + inside.size() + " tabs (they stay in History).")) return;
            // the sub-groups' labels first: nothing is left to hold once their tabs go
            block.stream().skip(1).filter(x -> x.separator).forEach(this::drop);
            inside.forEach(this::close);
        }
        promoteInside(head);
        drop(head);
        fixLevels();
        refresh();
        focusSoon();
    }

    /** Takes a label out of the list; an undo does not bring it back. */
    void drop(TerminalTab label) {
        if (grouped != null) grouped = grouped.without(label);
        tabs.remove(label);
    }

    /** The colour a row shows: its own, else for a tab the colour of the label it sits under (null for none). */
    String colourOf(TerminalTab t) {
        if (t == null) return null;
        var own = t.color.get();
        if (own != null) return own;
        return heads(t).stream().map(h -> h.color.get()).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** Colours the label and every tab under it alike: the tabs' own colours go, so they follow the label. */
    void colourGroup(TerminalTab head, String hex) {
        for (var x : group(head)) x.color.set(x == head ? hex : null);
        refresh();
    }

    /** A label and what it holds: everything down to the next label of its own level or a higher one. */
    List<TerminalTab> group(TerminalTab head) {
        var from = tabs.indexOf(head);
        var to = from + 1;
        while (to < tabs.size() && !(tabs.get(to).separator && tabs.get(to).level <= head.level)) to++;
        return List.copyOf(tabs.subList(from, to));
    }

    /** The folder a label stands for: its own, else (a label typed by hand, or from before labels had folders) the one of
     *  that name over a tab in it, else the one of that name in the folder of the group around it. Only paths are compared,
     *  no disk is touched. Null when nothing fits. */
    Path headFolder(TerminalTab head) {
        if (head.folder != null) return Path.of(head.folder);
        var name = FolderGroups.same(head.shown());
        for (var t : group(head)) {
            if (t.separator) continue;
            for (var f = FolderGroups.folder(place(t), false); f != null && f.getFileName() != null; f = f.getParent())
                if (FolderGroups.same(f.getFileName().toString()).equals(name)) return f;
        }
        var over = headOf(head) instanceof TerminalTab up ? headFolder(up) : null;
        try {
            return over == null ? null : over.resolve(head.shown());
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** A label's picture or letter: its folder's own, else that of a project of its name among its tabs, else the one all its tabs share. */
    ProjectIcon.Found headIcon(TerminalTab head) {
        var f = headFolder(head);
        var found = f == null ? ProjectIcon.NOTHING : ProjectIcon.exactly(f.toString());
        if (found.image() != null || found.name() != null) return found;
        var name = FolderGroups.same(head.shown());
        var inside = group(head).stream().filter(t -> !t.separator).map(t -> ProjectIcon.find(place(t))).toList();
        var named = inside.stream().filter(i -> i.name() != null && FolderGroups.same(i.name()).equals(name)).findFirst();
        // an org without a project file of its own wears the picture when all its tabs are of one project
        return named.orElseGet(() -> !inside.isEmpty() && inside.getFirst().image() != null
                && inside.stream().map(ProjectIcon.Found::name).distinct().count() == 1 ? inside.getFirst() : found);
    }

    /** How many tabs a label holds. */
    int tabCount(TerminalTab head) {
        return (int) group(head).stream().filter(x -> !x.separator).count();
    }

    /** Where the block of a label may go when dropped before row `at`: a group only between groups, a sub-group only
     *  between sub-groups or at the start or end of a group's own tabs. Elsewhere it goes to the nearer edge of what it
     *  was dropped into, as a browser does, rather than splitting it. */
    int slot(TerminalTab head, int at) {
        if (at <= 0 || at >= tabs.size()) return Math.clamp(at, 0, tabs.size());
        java.util.function.Predicate<TerminalTab> edge = x -> x.separator && x.level <= head.level;
        if (edge.test(tabs.get(at))) return at;
        var start = at;
        while (start > 0 && !edge.test(tabs.get(start))) start--;
        var end = at;
        while (end < tabs.size() && !edge.test(tabs.get(end))) end++;
        // the tabs above every label are not a group: a block cannot go in among them, only after them
        if (!edge.test(tabs.get(start))) return end;
        // among a group's own tabs, before its label would take a sub-group out of that group: it goes after them
        if (tabs.get(start).level < head.level) return end;
        return at - start <= end - at ? start : end;
    }

    /** Moves a whole group or sub-group, as one block, to before list row `at` (counted before the move). A drop inside
     *  the block itself changes nothing. */
    void moveGroup(TerminalTab head, int at) {
        var block = group(head);
        var from = tabs.indexOf(head);
        if (at >= from && at <= from + block.size()) return;
        at = slot(head, at);
        if (at >= from && at <= from + block.size()) return;
        if (at > from) at -= block.size();
        var shown = selected();
        Events.log("move-group", "head", Events.tab(head), "size", block.size(), "to", at);
        moving = true;
        try {
            tabs.removeAll(block);
            tabs.addAll(Math.clamp(at, 0, tabs.size()), block);
            list.getSelectionModel().select(shown);
        } finally {
            moving = false;
        }
        settle(head);
        refresh();
        focusSoon();
    }

    /** Folds or unfolds many groups at once. "all": everything folded; "headings": groups open, sub-groups folded; "projects":
     *  two levels open, the third folded; "none": everything open. About one label: "open" it and all in it; "inside": it open,
     *  its sub-groups folded; "focus": it, what is in it and the groups over it open, every other folded. The shown tab stays shown. */
    void fold(String how, TerminalTab at) {
        var needsLabel = how.equals("open") || how.equals("inside") || how.equals("focus");
        if (!needsLabel && !Set.of("all", "headings", "projects", "none").contains(how))
            throw new IllegalArgumentException("how=all, headings, projects, none, open, inside or focus");
        if (needsLabel && (at == null || !at.separator)) throw new IllegalArgumentException("how=" + how + " needs a group label");
        var block = needsLabel ? group(at) : List.<TerminalTab>of();
        var over = needsLabel ? heads(at) : List.<TerminalTab>of();
        for (var x : tabs) {
            if (!x.separator) continue;
            switch (how) {
                case "all" -> x.collapsed = true;
                case "headings" -> x.collapsed = x.level > 0;
                case "projects" -> x.collapsed = x.level > 1;
                case "none" -> x.collapsed = false;
                case "open" -> { if (block.contains(x) || over.contains(x)) x.collapsed = false; }
                case "inside" -> { if (x == at || over.contains(x)) x.collapsed = false; else if (block.contains(x)) x.collapsed = true; }
                default -> x.collapsed = !(block.contains(x) || over.contains(x));
            }
        }
        Events.log("fold", "how", how, "head", at == null ? null : Events.tab(at));
        refresh();
        focusSoon();
    }

    /** The tabs a bulk hibernation is about: those under this label (every tab without one), or, with others, all the
     *  rest; "the rest" without a label is what is outside the shown tab's group (own()). Only live local tabs that are not
     *  pinned, and never the shown tab among the rest. */
    List<TerminalTab> sleepable(TerminalTab head, boolean others) {
        var shown = selected();
        var keep = head;
        if (keep == null && others) keep = own(shown);
        var block = keep == null ? List.<TerminalTab>of() : group(keep);
        return tabs.stream().filter(t -> !t.separator && t.live() && t.local() && !t.pinned && !t.hibernating
                && (others ? !block.contains(t) && t != shown : head == null || block.contains(t))).toList();
    }

    /** The group a tab is worked on with: the outermost, but the org rather than the whole workspace when there are three
     *  levels (null for a tab in no group). */
    TerminalTab own(TerminalTab t) {
        var over = t == null ? List.<TerminalTab>of() : heads(t);
        return over.isEmpty() ? null : over.size() < 3 ? over.getLast() : over.get(over.size() - 2);
    }

    /** Puts many tabs to sleep, one after another. A tab whose claude is in the middle of a reply, or that has another
     *  program running, is left awake. */
    void hibernateMany(List<TerminalTab> which) {
        if (which.isEmpty()) return;
        which.forEach(t -> t.hibernating = true);
        app.refreshAll();
        var pids = which.stream().map(t -> t.connector.process.pid()).toList();
        Thread.ofPlatform().daemon().name("hibernate-many").start(() -> {
            var lines = ClaudeProbe.commandLines();
            for (var i = 0; i < which.size(); i++) {
                var t = which.get(i);
                SavedTab saved = null;
                try {
                    var claude = ClaudeProbe.of(pids.get(i));
                    var busy = claude.isPresent() ? !claude.get().idle() : running(t) != null;
                    if (!busy) saved = t.snapshot(lines);
                } catch (RuntimeException e) {
                    System.err.println("fxterm-tabs: cannot hibernate " + t.id + ": " + e);
                }
                var s = saved;
                Platform.runLater(() -> {
                    t.hibernating = false;
                    if (s != null && t.live() && !t.pinned) {
                        if (app.reader.tab == t) app.reader.stop();
                        app.history.record(s, "hibernated");
                        t.sleep(s);
                        if (t.owner != null && t == t.owner.selected()) t.owner.show(t);
                    }
                    app.refreshAll();
                });
            }
        });
    }

    /** From a menu: says how many, and asks. */
    void askHibernate(TerminalTab head, boolean others) {
        var which = sleepable(head, others);
        if (which.isEmpty()) return;
        if (Ui.ask(stage, "Hibernate " + which.size() + (which.size() == 1 ? " tab?" : " tabs?"),
                "Claude sessions resume when a tab is woken. Pinned tabs, a claude in the middle of a reply and a shell with a program running are left awake.",
                "F2: hibernate    Esc: cancel")) hibernateMany(which);
    }

    /** The + button and Ctrl+Shift+T: the popup that asks for a folder, or (setting off) a tab at once as add() does. */
    void newTab() {
        if (Settings.cur.newTabAsks) app.newTabPopup.open(this, null);
        else add();
    }

    /** A new tab right after the shown one, so it lands in the same group (under the same separator). */
    void add() {
        sidebar.filter.clear();
        var t = app.wire(TerminalTab.fresh(options, theme));
        var at = selected() == null ? tabs.size() : tabs.indexOf(selected()) + 1;
        tabs.add(at, t);
        t.owner = this;
        list.getSelectionModel().select(t);
    }

    void close(TerminalTab t) {
        if (t != null) remove(t, true);
    }

    /** Takes a tab out to move it to another window: its process keeps running. */
    void take(TerminalTab t) {
        remove(t, false);
    }

    /** Out of the list; ended or not. The shown tab's place goes to the one that took it (or the one above, for the
     *  last), and it gets the keys; a window left empty vanishes, and the last window quits. */
    void remove(TerminalTab t, boolean end) {
        var i = tabs.indexOf(t);
        if (i < 0) return;
        if (!t.separator) EmptyGroups.left(this, heads(t));
        // a tab that has gone is not held on to for an undo
        if (grouped != null) grouped = grouped.without(t);
        var wasSelected = t == selected();
        // the successor is chosen by who it is (in sight), before the tab leaves; the stop-over JavaFX's own selection
        // makes on the row that slides into the place never reaches show()
        var successor = wasSelected ? nearestInSight(i, t) : null;
        moving = true;
        try {
            tabs.remove(t);
            if (wasSelected && successor != null) list.getSelectionModel().select(successor);
        } finally {
            moving = false;
        }
        if (end) {
            if (app.reader.tab == t) app.reader.stop();
            app.history.record(t.quickSave(), "closed");
            t.close();
        } else {
            t.painting(false);
        }
        if (realTabs().isEmpty()) {
            app.emptied(this);
            return;
        }
        if (wasSelected) show(successor);
        var now = selected();
        if (now != null) Platform.runLater(now::focus);
    }

    TerminalTab selected() {
        return list.getSelectionModel().getSelectedItem();
    }

    List<TerminalTab> hidden() {
        return tabs.stream().filter(t -> t != selected() && t.live()).toList();
    }

    void paint() {
        var shown = !stage.isIconified();
        tabs.forEach(t -> t.painting(shown && t == selected()));
    }
}
