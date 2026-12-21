package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;

/** The popup of the + button and Ctrl+Shift+T: where should the new tab open? It is made like the Ctrl+Tab popup (same
 *  look, filter box on top, list under it). Rows: the shown tab's folder (chosen, so Enter alone opens a tab there), the
 *  default folder (F2 opens it whatever is typed), the folders of the open tabs, recent folders of History, the projects
 *  of the workspaces. A typed or pasted path that exists leads the list; Tab completes the chosen row into the box; F3 asks
 *  the system for a folder; Esc opens nothing. The disk work (History, workspaces, typed paths) is done on other threads
 *  and its rows join the list while the popup is open, the chosen row staying where it is. */
final class NewTabPopup {

    final TabsApp app;
    final Map<String, Image> icons = new ConcurrentHashMap<>();
    volatile List<NewTabScan.Workspace> workspaces = List.of();
    Stage stage;
    TabsWindow from;
    TextField filter;
    ListView<NewTabRow> list;
    volatile NewTabRows.Known known;
    List<NewTabRow> typed = List.of();
    boolean filling, chooser, moved;
    volatile boolean loading;
    int generation;
    private final ExecutorService paths = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("newtab-path").unstarted(r));

    NewTabPopup(TabsApp app) {
        this.app = app;
    }

    boolean showing() {
        return stage != null && stage.isShowing();
    }

    void open(TabsWindow window, String query) {
        if (showing()) return;
        from = window;
        var shown = window.selected() == null || window.selected().separator ? null : window.selected().where();
        var dflt = Optional.ofNullable(DefaultFolder.get()).or(() -> Optional.ofNullable(app.options.cwd)).orElse(System.getProperty("user.home"));
        typed = List.of();
        known = new NewTabRows.Known(shown, dflt, NewTabRows.byUse(app.allTabs().stream().filter(t -> !t.separator).map(TerminalTab::where).toList()), List.of(), List.of());
        build(window);
        fill(false);
        stage.show();
        stage.focusedProperty().addListener((ov, was, now) -> { if (!now && !chooser) close(false); });
        Platform.runLater(filter::requestFocus);
        if (query != null && !query.isEmpty()) {
            filter.setText(query);
            Platform.runLater(() -> filter.positionCaret(query.length()));
        }
        loading = true;
        Thread.ofPlatform().daemon().name("newtab-load").start(this::load);
    }

    private void build(TabsWindow window) {
        var theme = app.theme;
        var fg = theme.foreground;
        filter = new TextField();
        filter.setPromptText("Type part of a folder name, or paste a path…");
        filter.setStyle("-fx-font-size: 15; -fx-padding: 8 10 8 10;");
        list = new ListView<>();
        list.setFocusTraversable(false);
        var none = new Label("No folder fits. F2 opens the default folder; paste a full path to open any other.");
        none.setStyle("-fx-text-fill: " + Ui.mix(fg, theme.background, 0.45) + "; -fx-font-size: 12.5;");
        list.setPlaceholder(none);
        list.setCellFactory(v -> new NewTabLine(theme, this, this::confirm));
        list.setStyle("-fx-background-color: transparent; -fx-control-inner-background: " + Ui.shade(theme.background, -4) + ";");
        var title = new Label("New tab: which folder?");
        title.setStyle("-fx-text-fill: " + fg + "; -fx-font-size: 13; -fx-font-weight: bold;");
        var dim = Ui.mix(fg, theme.background, 0.45);
        var legend = new FlowPane(16, 2);
        for (var k : List.of(new String[] {"Enter", "open here", "c"}, new String[] {"F2", "default folder", "d"}, new String[] {"F3", "choose a folder…", "f"},
                new String[] {"Tab", "complete", "t"}, new String[] {"Up / Down", "move", "m"}, new String[] {"Esc", "close", "e"})) {
            var l = new Label(Os.keys(k[0] + " " + k[1]));
            l.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11.5; -fx-cursor: hand;");
            if (!k[2].equals("m")) l.setOnMouseClicked(e -> act(k[2]));
            legend.getChildren().add(l);
        }
        var top = new VBox(8, title, filter);
        var root = new BorderPane(list);
        root.setTop(top);
        root.setBottom(legend);
        BorderPane.setMargin(list, new Insets(8, 0, 8, 0));
        root.setPadding(new Insets(14));
        root.setStyle("-fx-background-color: " + Ui.shade(theme.background, -4) + "; -fx-border-color: " + Ui.shade(theme.background, 40)
                + "; -fx-border-width: 1; -fx-background-radius: 8; -fx-border-radius: 8;");
        var owner = window.stage;
        var width = Math.min(820, owner.getWidth() * 0.92);
        var height = Math.min(520, owner.getHeight() * 0.88);
        var scene = new Scene(root, width, height);
        scene.getStylesheets().add(Ui.stylesheet(theme));
        scene.getPreferences().setColorScheme(theme.dark() ? javafx.application.ColorScheme.DARK : javafx.application.ColorScheme.LIGHT);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::keys);
        scene.addEventFilter(KeyEvent.ANY, e -> IdleTrim.activity());
        stage = new Stage(StageStyle.UNDECORATED);
        stage.initOwner(owner);
        stage.setScene(scene);
        stage.setX(owner.getX() + (owner.getWidth() - width) / 2);
        stage.setY(owner.getY() + (owner.getHeight() - height) / 2);
        filter.textProperty().addListener((ov, was, now) -> typedChanged(now));
    }

    /** The disk work: recent folders from History, then the workspaces of every folder known and what is under them. */
    private void load() {
        var seen = new LinkedHashSet<String>();
        for (var e : app.history.load()) if (e.cwd != null && !e.cwd.isBlank()) seen.add(e.cwd);
        var recent = NewTabScan.existing(List.copyOf(seen), 15);
        var k = known;
        known = new NewTabRows.Known(k.shown(), k.dflt(), k.open(), recent, k.projects());
        Platform.runLater(() -> fill(true));
        var folders = new ArrayList<Path>();
        for (var p : Stream.concat(Stream.of(k.shown(), k.dflt()), Stream.concat(k.open().stream(), recent.stream())).toList()) {
            var f = FolderGroups.folder(p, false);
            if (f != null) folders.add(f);
        }
        NewTabScan.run(folders, found -> {
            var cur = known;
            known = new NewTabRows.Known(cur.shown(), cur.dflt(), cur.open(), cur.recent(), found.projects());
            workspaces = found.workspaces();
            icons(NewTabRows.all(known));
            Platform.runLater(() -> { fill(true); list.refresh(); });
        });
        icons(NewTabRows.all(known));
        Platform.runLater(() -> { fill(true); list.refresh(); loading = false; });
    }

    private void icons(List<NewTabRow> rows) {
        for (var r : rows) {
            if (icons.containsKey(r.path())) continue;
            var i = ProjectIcon.of(r.path());
            if (i != null) icons.put(r.path(), i);
        }
    }

    /** What is typed changed: the words filter at once; a path is looked at on the other thread. */
    private void typedChanged(String now) {
        var gen = ++generation;
        moved = false;
        if (!NewTabRows.pathLike(now)) typed = List.of();
        else paths.execute(() -> {
            var rows = NewTabRows.typed(now);
            Platform.runLater(() -> { if (gen == generation) { typed = rows; fill(true); } });
        });
        fill(false);
    }

    /** Refills the list. `keep`: rows arrived; a row the user moved to stays chosen if it is still there, else the first is chosen (the best fit for what is typed). */
    void fill(boolean keep) {
        var was = keep && moved ? list.getSelectionModel().getSelectedItem() : null;
        var rows = NewTabRows.filter(NewTabRows.all(known), typed, filter.getText());
        filling = true;
        try {
            list.getItems().setAll(rows);
        } finally {
            filling = false;
        }
        var at = was == null ? 0 : Math.max(0, rows.indexOf(was));
        if (!rows.isEmpty()) list.getSelectionModel().select(at);
        if (!keep || was == null || rows.indexOf(was) < 0) list.scrollTo(0);
    }

    void keys(KeyEvent e) {
        switch (e.getCode()) {
            case ESCAPE -> close(true);
            case ENTER -> confirm();
            case F2 -> act("d");
            case F3 -> act("f");
            case DOWN -> move(1);
            case UP -> move(-1);
            case PAGE_DOWN -> move(8);
            case PAGE_UP -> move(-8);
            case TAB -> complete();
            default -> { return; }
        }
        e.consume();
    }

    /** The legend's items and keys: c open here, d default folder, f choose a folder, t complete, e close. */
    void act(String what) {
        switch (what) {
            case "c" -> confirm();
            case "d" -> openAt(null);
            case "f" -> choose();
            case "t" -> complete();
            case "e" -> close(true);
            default -> { }
        }
        refocus();
    }

    void refocus() {
        if (showing()) Platform.runLater(filter::requestFocus);
    }

    void move(int by) {
        if (list.getItems().isEmpty()) return;
        moved = true;
        var to = Math.clamp(list.getSelectionModel().getSelectedIndex() + by, 0, list.getItems().size() - 1);
        list.getSelectionModel().select(to);
        list.scrollTo(Math.max(0, to - 4));
    }

    /** The chosen folder goes into the box with a separator after it, so its sub-folders are listed. */
    void complete() {
        var row = list.getSelectionModel().getSelectedItem();
        if (row == null) return;
        var s = row.path().endsWith("\\") || row.path().endsWith("/") ? row.path() : row.path() + File.separator;
        filter.setText(s);
        filter.positionCaret(s.length());
    }

    void choose() {
        var row = list.getSelectionModel().getSelectedItem();
        var dc = new DirectoryChooser();
        dc.setTitle("Open a new tab in…");
        if (row != null && DefaultFolder.exists(row.path())) dc.setInitialDirectory(new File(row.path()));
        chooser = true;
        File f;
        try {
            f = dc.showDialog(stage);
        } finally {
            chooser = false;
        }
        if (f != null) openAt(f.getPath());
        else if (showing()) stage.requestFocus();
    }

    void confirm() {
        var row = list.getSelectionModel().getSelectedItem();
        if (row != null) openAt(row.isDefault() ? null : row.path());
    }

    /** Closes, then opens the tab (null: in the default folder). Only after the popup has gone: closing it hands the focus
     *  back to its owner, and the new tab must win. */
    void openAt(String path) {
        var w = from;
        close(false);
        Platform.runLater(() -> w.openIn(path));
    }

    void close(boolean refocus) {
        if (stage == null) return;
        var s = stage;
        stage = null;
        generation++;
        s.close();
        if (refocus && from != null) from.focusSoon();
    }

    /** For `ctl`: the rows as shown, the chosen one, and whether the disk work is still running. */
    void describe(ObjectNode out) {
        out.put("open", showing()).put("loading", loading).put("query", filter.getText()).put("selected", list.getSelectionModel().getSelectedIndex());
        var rows = out.putArray("rows");
        for (var r : list.getItems()) rows.addObject().put("path", r.path()).put("source", r.source()).put("default", r.isDefault());
        var ws = out.putArray("workspaces");
        workspaces.forEach(w -> ws.add(w.name()));
    }
}
