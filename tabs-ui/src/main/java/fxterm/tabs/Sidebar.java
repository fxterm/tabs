package fxterm.tabs;

import module java.base;
import javafx.beans.binding.Bindings;
import javafx.collections.ObservableList;
import javafx.scene.control.*;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import littlejlib.vertbar.VertBar;

/** The tab list on the left. The list is only as tall as its tabs, so the + button sits right under the last one;
 *  past the window's height the list scrolls. Right-click a tab: rename, colour, close. */
public final class Sidebar {

    static final double ROW = 64, SEPARATOR_ROW = 30, SUB_ROW = 22;
    static final Map<String, Integer> COLOURS = new LinkedHashMap<>();

    static {
        COLOURS.put("Red", 1);
        COLOURS.put("Green", 2);
        COLOURS.put("Yellow", 3);
        COLOURS.put("Blue", 4);
        COLOURS.put("Magenta", 5);
        COLOURS.put("Cyan", 6);
    }

    final TabsWindow app;
    final TabbyTheme theme;
    final ListView<TerminalTab> list;
    final VBox node;
    final HBox addButtons;
    /** Over the list: type to list only the tabs that match. */
    final TextField filter = new TextField();
    final Toolbar toolbar;
    /** The window's title bar, above the toolbar; null when the system draws one. */
    final VertBar bar;

    Sidebar(TabsWindow app, ObservableList<TerminalTab> tabs, TabbyTheme theme) {
        this.app = app;
        this.theme = theme;
        list = tabList(tabs);
        acceptDrops();
        addButtons = addButtons();
        bar = app.extended ? new VertBar(app.stage).title("FxTerm Tabs") : null;
        toolbar = new Toolbar(app, theme, bar);
        node = column();
        fit();
    }

    /** The list of tabs. Tabs and separators have their own heights, and a folded group's tabs have none; the list is as
     *  tall as the rows it shows, so + sits under the last. fit() is called when the rows or the folds change (TabsWindow.refresh). */
    private ListView<TerminalTab> tabList(ObservableList<TerminalTab> tabs) {
        var view = new ListView<>(tabs);
        view.setCellFactory(v -> new TabCell(this));
        view.setFocusTraversable(false);
        view.setStyle(Ui.sidebar(theme));
        view.setMinHeight(0);
        view.setMaxHeight(Region.USE_PREF_SIZE);
        tabs.addListener((javafx.collections.ListChangeListener<TerminalTab>) c -> fit());
        return view;
    }

    /** A tab dropped on the list but below the last tab goes to the end; from another window too. */
    private void acceptDrops() {
        list.setOnDragOver(e -> {
            if (e.getGestureSource() instanceof TabCell) e.acceptTransferModes(TransferMode.MOVE);
            e.consume();
        });
        list.setOnDragDropped(e -> {
            if (e.getGestureSource() instanceof TabCell src && src.getItem() != null) {
                app.app.moveTo(src.getItem(), app, Integer.MAX_VALUE);
                e.setDropCompleted(true);
            }
            e.consume();
        });
    }

    /** Under the list: + (a new tab), a separator with a label (added at the end; drag it to where the group should
     *  start) and one that sorts every tab into a group by its folder path. */
    private HBox addButtons() {
        var plus = button("+", Ui.plus(theme), Os.keys("New tab (Ctrl+Shift+T)"), e -> app.newTab());
        // narrow sides, so that all three fit the list at its smallest width (160)
        var small = Ui.plus(theme) + " -fx-font-size: 12.5; -fx-opacity: 0.8; -fx-padding: 4 6 8 6;";
        plus.setMinWidth(Region.USE_PREF_SIZE);
        var separatorButton = button("⎯ label", small, "New separator: a label that groups the tabs under it (drag it into place)",
                e -> app.insertSeparator(null, false));
        var byFolder = button("▤ folders", small, "Group the tabs by their folders: two levels (org and repo, or workspace and org), or one", null);
        byFolder.setOnAction(e -> foldersMenu(byFolder));
        var row = new HBox(0, plus, separatorButton, byFolder);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return row;
    }

    private static Button button(String text, String style, String tip, javafx.event.EventHandler<javafx.event.ActionEvent> action) {
        var b = new Button(text);
        b.setFocusTraversable(false);
        b.setStyle(style);
        b.setTooltip(new Tooltip(tip));
        b.setOnAction(action);
        return b;
    }

    /** The ▤ folders menu, above its button: group in two levels, or by one folder, or undo the last grouping. */
    private void foldersMenu(Button anchor) {
        var orgs = new MenuItem("Org, then repo  (code\\org\\repo → org / repo)");
        orgs.setOnAction(x -> app.groupInTwo(false));
        var spaces = new MenuItem("Workspace, then org  (code\\org\\repo → code / org)");
        spaces.setOnAction(x -> app.groupInTwo(true));
        var parent = new MenuItem("By parent folder  (C:\\code\\org\\repo → org)");
        parent.setOnAction(x -> app.groupByFolder(true));
        var own = new MenuItem("By the tab's own folder  (C:\\code\\org\\repo → repo)");
        own.setOnAction(x -> app.groupByFolder(false));
        var undo = new MenuItem("Undo grouping  (the tabs' order and labels from before)");
        undo.setOnAction(x -> app.undoGrouping());
        undo.setDisable(app.grouped == null);
        var fold = new Menu("Fold");
        fold.getItems().addAll(foldAll());
        var sleep = new Menu("Hibernate");
        sleep.getItems().addAll(item("All but the shown tab's group…", () -> app.askHibernate(null, true)),
                item("All tabs…", () -> app.askHibernate(null, false)));
        new ContextMenu(orgs, spaces, new SeparatorMenuItem(), parent, own, new SeparatorMenuItem(), undo, new SeparatorMenuItem(), fold, sleep)
                .show(anchor, javafx.geometry.Side.TOP, 0, 0);
    }

    private static MenuItem item(String text, Runnable action) {
        var m = new MenuItem(text);
        m.setOnAction(e -> action.run());
        return m;
    }

    private List<MenuItem> foldAll() {
        return List.of(item("Collapse all", () -> app.fold("all", null)),
                item("Show headings only (groups open, sub-groups folded)", () -> app.fold("headings", null)),
                item("Expand all", () -> app.fold("none", null)));
    }

    /** The whole column: toolbar, list, buttons; with our own title bar above and a drag area below. */
    private VBox column() {
        filter.setPromptText(Os.keys("Filter: words or a regex (Ctrl+Shift+F)"));
        filter.setMinWidth(0);
        filter.setFocusTraversable(false);
        VBox.setMargin(filter, new javafx.geometry.Insets(4, 6, 2, 6));
        filter.textProperty().addListener((ov, was, now) -> app.filter(now));
        filter.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            switch (e.getCode()) {
                case DOWN -> app.stepFiltered(1);
                case UP -> app.stepFiltered(-1);
                case ENTER -> app.leaveFilter(true);
                case ESCAPE -> app.leaveFilter(false);
                default -> { return; }
            }
            e.consume();
        });
        var box = new VBox(toolbar, filter, list, addButtons);
        box.setStyle(Ui.sidebar(theme));
        box.setMinWidth(160);
        if (bar != null) {
            icon();
            // the bar reaches the window's top edge, and the empty space under + moves the window too
            box.setStyle(Ui.sidebar(theme) + " -fx-padding: 0;");
            box.getChildren().addFirst(bar);
            var empty = VertBar.dragArea(new Region());
            VBox.setVgrow(empty, Priority.ALWAYS);
            box.getChildren().add(empty);
        }
        return box;
    }

    /** The title bar's icon, in the window's colour. */
    void icon() {
        if (bar != null) bar.icon(WindowLook.icon("icon-256.png", app.colour));
    }

    /** The list as tall as the rows in sight. */
    void fit() {
        var height = app.tabs.stream().mapToDouble(t -> app.folded(t) ? 0 : !t.separator ? ROW : t.sub ? SUB_ROW : SEPARATOR_ROW).sum() + 6;
        if (list.getPrefHeight() != height) list.setPrefHeight(height);
    }

    ContextMenu menu(TerminalTab t) {
        var rename = new MenuItem("Rename…");
        rename.setOnAction(e -> rename(t));
        var colour = colourMenu("Colour", hex -> recolour(t, hex));
        // browser-style: copy, this tab, closing
        var copyDir = new MenuItem("Copy folder path");
        copyDir.setOnAction(e -> app.copy(t.where()));
        var copyCmd = new MenuItem(t.live() ? "Copy command (to resume elsewhere)" : "Copy restore command");
        copyCmd.setOnAction(e -> app.copyCommand(t));
        var duplicate = new MenuItem("Duplicate (new tab in this folder)");
        duplicate.setOnAction(e -> app.duplicate(t));
        var sleep = new MenuItem(t.live() ? "Hibernate" : "Restore");
        sleep.setOnAction(e -> { if (t.live()) app.hibernate(t); else t.wake.run(); });
        var pin = new MenuItem(t.pinned ? "📌 Unpin (may hibernate automatically)" : "📌 Pin (never auto-hibernate)");
        pin.setOnAction(e -> { t.pinned = !t.pinned; if (t.pinned) t.cancelWarning(0); app.app.refreshAll(); });
        var cancelWarn = new MenuItem("Cancel the hibernation warning");
        cancelWarn.setOnAction(e -> { t.cancelWarning(Settings.cur.idleMin * 60_000L); app.app.refreshAll(); });
        cancelWarn.setVisible(t.warnLeft() > 0);
        var close = new MenuItem("Close tab");
        close.setOnAction(e -> app.closeTabs(List.of(t)));
        var i = app.tabs.indexOf(t);
        var above = new MenuItem("Close tabs above");
        above.setOnAction(e -> app.closeTabs(List.copyOf(app.tabs.subList(0, app.tabs.indexOf(t)))));
        above.setDisable(i <= 0);
        var below = new MenuItem("Close tabs below");
        below.setOnAction(e -> app.closeTabs(List.copyOf(app.tabs.subList(app.tabs.indexOf(t) + 1, app.tabs.size()))));
        below.setDisable(i >= app.tabs.size() - 1);
        var others = new MenuItem("Close other tabs");
        others.setOnAction(e -> app.closeTabs(app.tabs.stream().filter(x -> x != t).toList()));
        others.setDisable(app.tabs.size() < 2);
        // send the tab to another window of this process, or to a new one; it keeps running
        var moveTo = new Menu("Move to window");
        var others2 = app.app.windows.stream().filter(w -> w != app).toList();
        for (var w : others2) {
            var shown = w.selected();
            var item = new MenuItem("Window " + (app.app.windows.indexOf(w) + 1) + " (" + w.tabs.size() + " tabs"
                    + (shown != null ? ", showing " + shown.shown() : "") + ")");
            item.setOnAction(e -> app.app.moveTo(t, w, Integer.MAX_VALUE));
            moveTo.getItems().add(item);
        }
        if (!others2.isEmpty()) moveTo.getItems().add(new SeparatorMenuItem());
        var fresh = new MenuItem("New window");
        fresh.setOnAction(e -> app.app.newWindow(t, Double.NaN, Double.NaN, app));
        moveTo.getItems().add(fresh);
        icon(moveTo, "↗");
        // small grey symbols, one per item, all in one tone so the menu stays calm
        icon(copyDir, "🗀");
        icon(copyCmd, "⧉");
        icon(rename, "✎");
        icon(colour, "◐");
        icon(duplicate, "❐");
        icon(sleep, t.live() ? "☾" : "↻");
        icon(close, "✕");
        icon(above, "↥");
        icon(below, "↧");
        icon(others, "⊠");
        var group = new MenuItem("Insert separator above…");
        group.setOnAction(e -> app.insertSeparator(t, false));
        icon(group, "\u2014");
        var subGroup = new MenuItem("Insert sub-group above…");
        subGroup.setOnAction(e -> app.insertSeparator(t, true));
        icon(subGroup, "-");
        return new ContextMenu(copyDir, copyCmd, new SeparatorMenuItem(), rename, colour, duplicate, pin, cancelWarn, sleep, moveTo, group, subGroup,
                new SeparatorMenuItem(), close, above, below, others);
    }

    /** The colour choices (none, then the theme's six), each handed to what the menu is for. */
    Menu colourMenu(String title, java.util.function.Consumer<String> apply) {
        var colour = new Menu(title);
        var none = new MenuItem("None");
        none.setOnAction(e -> apply.accept(null));
        colour.getItems().add(none);
        COLOURS.forEach((name, index) -> {
            var swatch = new Region();
            swatch.setMinSize(12, 12);
            swatch.setStyle("-fx-background-color: " + theme.colors.get(index) + "; -fx-background-radius: 2;");
            var item = new MenuItem(name, swatch);
            item.setOnAction(e -> apply.accept(theme.colors.get(index)));
            colour.getItems().add(item);
        });
        return colour;
    }

    /** A separator's own menu: its label, its colour (the group's), another separator, removing it. */
    ContextMenu separatorMenu(TerminalTab t) {
        var rename = new MenuItem("Rename…");
        rename.setOnAction(e -> rename(t));
        icon(rename, "\u270E");
        var group = new MenuItem("Insert separator above…");
        group.setOnAction(e -> app.insertSeparator(t, false));
        icon(group, "\u2014");
        var level = new MenuItem(t.sub ? "Make it a group" : "Make it a sub-group of the group above");
        level.setOnAction(e -> { t.sub = !t.sub; app.fixLevels(); app.refresh(); });
        level.setDisable(!t.sub && app.tabs.stream().limit(app.tabs.indexOf(t)).noneMatch(x -> x.separator));
        icon(level, t.sub ? "⇤" : "⇥");
        var remove = new MenuItem("Close group (choose: keep its tabs or close them)");
        remove.setOnAction(e -> app.closeGroup(t));
        icon(remove, "\u2715");
        var fold = new MenuItem(t.collapsed ? "Show the group's tabs" : "Fold the group");
        fold.setOnAction(e -> app.toggleGroup(t));
        icon(fold, t.collapsed ? "▸" : "▾");
        var hide = new MenuItem(t.hideAsleep ? "Show the group's hibernated tabs" : "Hide the group's hibernated tabs  (Ctrl+Shift+Z)");
        hide.setOnAction(e -> app.zz(t));
        icon(hide, "Zz");
        // the label's colour is the colour of every tab under it
        var colour = colourMenu("Colour the group", hex -> app.colourGroup(t, hex));
        icon(colour, "◐");
        // the whole group, in order, to another window of this process or to a new one; its tabs keep running
        var moveTo = new Menu("Move group to window");
        for (var w : app.app.windows.stream().filter(w -> w != app).toList()) {
            var item = new MenuItem("Window " + (app.app.windows.indexOf(w) + 1) + " (" + w.tabs.size() + " rows)");
            item.setOnAction(e -> app.app.moveGroupTo(app, t, w));
            moveTo.getItems().add(item);
        }
        if (!moveTo.getItems().isEmpty()) moveTo.getItems().add(new SeparatorMenuItem());
        var fresh = new MenuItem("New window");
        fresh.setOnAction(e -> app.app.moveGroupTo(app, t, null));
        moveTo.getItems().add(fresh);
        icon(moveTo, "↗");
        var kind = t.sub ? "sub-group" : "group";
        var folding = new Menu("Fold more");
        folding.getItems().add(item("Focus: open this " + kind + ", fold all others", () -> app.fold("focus", t)));
        if (app.group(t).stream().skip(1).anyMatch(x -> x.separator))
            folding.getItems().addAll(item("Fold its sub-groups", () -> app.fold("inside", t)), item("Open everything in it", () -> app.fold("open", t)));
        folding.getItems().add(new SeparatorMenuItem());
        folding.getItems().addAll(foldAll());
        icon(folding, "▾");
        var sleeping = new Menu("Hibernate");
        sleeping.getItems().addAll(item("This " + kind + "'s tabs…", () -> app.askHibernate(t, false)),
                item("All tabs outside this " + kind + "…", () -> app.askHibernate(t, true)));
        icon(sleeping, "☾");
        return new ContextMenu(fold, folding, sleeping, hide, rename, colour, moveTo, group, level, new SeparatorMenuItem(), remove);
    }

    static void icon(MenuItem item, String glyph) {
        var l = new Label(glyph);
        l.setStyle("-fx-text-fill: #a0a0a0; -fx-font-family: 'Segoe UI Symbol'; -fx-font-size: 13; -fx-min-width: 18;"
                + " -fx-alignment: center;");
        item.setGraphic(l);
    }

    void rename(TerminalTab t) {
        var d = new TextInputDialog(t.custom.get() == null ? t.title.get() : t.custom.get());
        d.initOwner(app.stage);
        d.setTitle("Rename tab");
        d.setHeaderText("Name for this tab (empty: use the title the program sets)");
        d.showAndWait().ifPresent(name -> {
            t.custom.set(name.isBlank() ? null : name.strip());
            app.refresh();
        });
    }

    void recolour(TerminalTab t, String hex) {
        t.color.set(hex);
        app.refresh();
    }
}
