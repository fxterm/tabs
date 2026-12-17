package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** The side panel of a tab (F5, the footer's Files button, Esc closes it): the folder tree of where the tab is working now.
 *  Folders open one level at a time, as they are expanded, so a big folder costs nothing until it is looked into. */
final class FilesPane extends VBox {

    /** One row: a path, and whether its children have been read yet. */
    static final class Node extends TreeItem<Path> {
        boolean read;
        Node(Path p) { super(p); }
        @Override public boolean isLeaf() { return !Files.isDirectory(getValue()); }
    }

    final TerminalTab tab;
    final TreeView<Path> tree = new TreeView<>();
    final Label where = new Label();
    Path root;

    FilesPane(TerminalTab tab, TabbyTheme theme) {
        this.tab = tab;
        var title = new Label("Files");
        title.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-weight: bold; -fx-font-size: 12.5;");
        var refresh = small("↻", theme, "Read the folder again, at the tab's folder as it is now", this::load);
        var close = small("✕", theme, "Close", tab::toggleFiles);
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var head = new HBox(8, title, spacer, refresh, close);
        head.setAlignment(Pos.CENTER_LEFT);
        where.setStyle("-fx-text-fill: " + Ui.mix(theme.foreground, theme.background, 0.45) + "; -fx-font-size: 10.5;");
        tree.setShowRoot(true);
        tree.setStyle("-fx-background-color: transparent; -fx-control-inner-background: " + Ui.shade(theme.background, -6) + ";");
        tree.setCellFactory(v -> new TreeCell<>() {
            @Override protected void updateItem(Path p, boolean empty) {
                super.updateItem(p, empty);
                var folder = !empty && Files.isDirectory(p);
                setText(empty ? null : p.equals(root) ? p.toString() : p.getFileName().toString());
                setTooltip(empty ? null : new Tooltip(p.toString()));
                setStyle("-fx-text-fill: " + (folder ? theme.foreground : Ui.mix(theme.foreground, theme.background, 0.25)) + "; -fx-font-size: 12;" + (folder ? " -fx-font-weight: bold;" : ""));
            }
        });
        var copy = new MenuItem("Copy path");
        copy.setOnAction(e -> { var i = tree.getSelectionModel().getSelectedItem(); if (i != null) { var c = new ClipboardContent(); c.putString(i.getValue().toString()); Clipboard.getSystemClipboard().setContent(c); }; });
        var up = new MenuItem("Show this folder only");
        up.setOnAction(e -> { var i = tree.getSelectionModel().getSelectedItem(); if (i != null && Files.isDirectory(i.getValue())) show(i.getValue()); });
        tree.setContextMenu(new ContextMenu(copy, up));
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
        load();
    }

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
        try { show(Path.of(tab.where())); }
        catch (RuntimeException e) { where.setText("not a folder on this machine: " + tab.where()); tree.setRoot(null); }
    }

    void show(Path dir) {
        root = dir;
        where.setText(Files.isDirectory(dir) ? "" : "folder not found");
        var top = new Node(dir);
        top.expandedProperty().addListener((ov, was, now) -> { if (now) fill(top); });
        tree.setRoot(top);
        top.setExpanded(true);
    }

    /** Reads one level, off the UI thread, folders first, then files, each by name. */
    void fill(Node n) {
        if (n.read) return;
        n.read = true;
        Thread.startVirtualThread(() -> {
            var kids = new ArrayList<Node>();
            String note = null;
            try (var s = Files.newDirectoryStream(n.getValue())) {
                for (var p : s) kids.add(node(p));
            } catch (IOException | RuntimeException e) { note = "cannot read: " + e.getClass().getSimpleName(); }
            kids.sort(Comparator.<Node, Boolean>comparing(k -> !Files.isDirectory(k.getValue())).thenComparing(k -> k.getValue().getFileName().toString().toLowerCase()));
            var msg = note;
            Platform.runLater(() -> { n.getChildren().setAll(kids); if (msg != null) where.setText(msg); });
        });
    }

    Node node(Path p) {
        var k = new Node(p);
        k.expandedProperty().addListener((ov, was, now) -> { if (now) fill(k); });
        return k;
    }
}
