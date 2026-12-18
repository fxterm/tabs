package fxterm.tabs;

import module java.base;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.util.Duration;

/** The side panel of a tab (F5, the footer's Files button, Esc closes it): the folder tree of where the tab is working now.
 *  Folders open one level at a time, as they are expanded, so a big folder costs nothing until it is looked into. Nothing here
 *  touches the disk on the UI thread (a slow or offline drive must not freeze the window): whether a path is a folder is found
 *  when its parent is read, and kept on the row. The panel follows the tab when it changes folder, until "Show this folder only"
 *  pins it; ↻ unpins and reads the tab's folder again. */
final class FilesPane extends VBox {

    /** One row: a path, whether it is a folder (known from the read that listed it), or a message row (note) such as "cannot read". */
    static final class Node extends TreeItem<Path> {
        final boolean dir;
        final String note;
        boolean read;
        Node(Path p, boolean dir) { super(p); this.dir = dir; this.note = null; }
        Node(Path p, String note) { super(p); this.dir = false; this.note = note; }
        @Override public boolean isLeaf() { return !dir; }
    }

    final TerminalTab tab;
    final TreeView<Path> tree = new TreeView<>();
    final Label where = new Label();
    final Timeline follow;
    Path root;
    /** The tab's folder this panel last showed for the tab; a different one means the tab moved. */
    String followed;
    boolean pinned;
    /** Counts the times the root was replaced; a read that finishes for an older root is dropped. UI thread only. */
    int generation;

    FilesPane(TerminalTab tab, TabbyTheme theme) {
        this.tab = tab;
        var title = new Label("Files");
        title.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-weight: bold; -fx-font-size: 12.5;");
        var refresh = small("↻", theme, "Read the tab's folder again (and follow it when it changes folder)", () -> { pinned = false; load(); });
        var close = small("✕", theme, "Close", tab::toggleFiles);
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var head = new HBox(8, title, spacer, refresh, close);
        head.setAlignment(Pos.CENTER_LEFT);
        where.setStyle("-fx-text-fill: " + Ui.mix(theme.foreground, theme.background, 0.45) + "; -fx-font-size: 10.5;");
        where.setWrapText(true);
        tree.setShowRoot(true);
        tree.setStyle("-fx-background-color: transparent; -fx-control-inner-background: " + Ui.shade(theme.background, -6) + ";");
        tree.setCellFactory(v -> new TreeCell<>() {
            final Tooltip tip = new Tooltip();
            @Override protected void updateItem(Path p, boolean empty) {
                super.updateItem(p, empty);
                if (empty || !(getTreeItem() instanceof Node n)) { setText(null); setTooltip(null); return; }
                var dim = Ui.mix(theme.foreground, theme.background, 0.45);
                if (n.note != null) { setText(n.note); setTooltip(null); setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11.5; -fx-font-style: italic;"); return; }
                setText(p.equals(root) ? p.toString() : p.getFileName().toString());
                tip.setText(p.toString());
                setTooltip(tip);
                setStyle("-fx-text-fill: " + (n.dir ? theme.foreground : Ui.mix(theme.foreground, theme.background, 0.25)) + "; -fx-font-size: 12;" + (n.dir ? " -fx-font-weight: bold;" : ""));
            }
        });
        var copy = new MenuItem("Copy path");
        copy.setOnAction(e -> {
            if (tree.getSelectionModel().getSelectedItem() instanceof Node n && n.note == null) {
                var c = new ClipboardContent();
                c.putString(n.getValue().toString());
                Clipboard.getSystemClipboard().setContent(c);
            }
        });
        var only = new MenuItem("Show this folder only");
        only.setOnAction(e -> {
            if (tree.getSelectionModel().getSelectedItem() instanceof Node n && n.dir) { pinned = true; show(n.getValue()); }
        });
        tree.setContextMenu(new ContextMenu(copy, only));
        VBox.setVgrow(tree, Priority.ALWAYS);
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) { tab.toggleFiles(); e.consume(); }
        });
        setSpacing(6);
        setPadding(new Insets(8, 6, 6, 8));
        setPrefWidth(320);
        setMinWidth(220);
        setMaxWidth(560);
        setStyle("-fx-background-color: " + Ui.shade(theme.background, -6) + "; -fx-border-color: " + Ui.shade(theme.background, 30) + "; -fx-border-width: 0 0 0 1;");
        getChildren().addAll(head, where, tree);
        follow = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            if (!pinned && !Objects.equals(followed, tab.where())) load();
        }));
        follow.setCycleCount(Animation.INDEFINITE);
        load();
        follow.play();
    }

    void stop() { follow.stop(); generation++; }

    static Button small(String text, TabbyTheme theme, String tip, Runnable r) {
        var b = new Button(text);
        b.setOnAction(e -> r.run());
        b.setTooltip(new Tooltip(tip));
        b.setFocusTraversable(false);
        b.setStyle("-fx-font-size: 11; -fx-padding: 2 8 2 8; -fx-background-color: " + Ui.shade(theme.background, 22) + "; -fx-text-fill: " + theme.foreground + ";");
        return b;
    }

    /** The tab's folder as it is now. */
    void load() {
        followed = tab.where();
        show(followed);
    }

    void show(String dir) {
        try { show(Path.of(dir)); }
        catch (RuntimeException e) { generation++; tree.setRoot(null); where.setText("not a folder on this machine: " + dir); }
    }

    /** Replaces the tree with `dir`; whether it is a folder is found off the UI thread. */
    void show(Path dir) {
        var mine = ++generation;
        root = dir;
        where.setText(dir.toString());
        Thread.startVirtualThread(() -> {
            var folder = Files.isDirectory(dir);
            Platform.runLater(() -> {
                if (mine != generation) return;
                if (!folder) { tree.setRoot(null); where.setText("folder not found: " + dir); return; }
                var top = node(dir, true);
                tree.setRoot(top);
                top.setExpanded(true);
            });
        });
    }

    /** Reads one level, off the UI thread, folders first, then files, each by name. A failed read leaves a message row and is tried again
     *  the next time the folder is opened. */
    void fill(Node n) {
        if (n.read) return;
        n.read = true;
        var mine = generation;
        Thread.startVirtualThread(() -> {
            var kids = new ArrayList<Node>();
            String failed = null;
            try (var s = Files.newDirectoryStream(n.getValue())) {
                for (var p : s) kids.add(node(p, Files.isDirectory(p)));
            } catch (IOException | RuntimeException e) { failed = "cannot read: " + e.getClass().getSimpleName(); }
            kids.sort(Comparator.<Node, Boolean>comparing(k -> !k.dir).thenComparing(k -> k.getValue().getFileName().toString().toLowerCase()));
            if (failed != null) kids.add(new Node(n.getValue(), failed));
            var bad = failed != null;
            Platform.runLater(() -> {
                if (mine != generation) return;
                if (bad) n.read = false;
                n.getChildren().setAll(kids);
            });
        });
    }

    Node node(Path p, boolean dir) {
        var k = new Node(p, dir);
        if (dir) k.expandedProperty().addListener((ov, was, now) -> { if (now) fill(k); });
        return k;
    }
}
