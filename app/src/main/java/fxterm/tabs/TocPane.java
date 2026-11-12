package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** PRP 27: a side panel for a Claude Code tab listing every message of the user and every reply of Claude's, oldest first. Up and Down
 *  (or a click) take the terminal to that turn and hold it there: whatever Claude prints afterwards, the view stays on what is being read.
 *  "Follow live" goes back to the bottom. Opened and closed with F4; Esc closes it. Reads the buffer twice a second while open and only
 *  when the tab has changed. */
final class TocPane extends VBox {

    final TerminalTab tab;
    final ListView<Turn> list = new ListView<>();
    final CheckBox hold = new CheckBox("Hold view");
    final Label count = new Label();
    ScheduledExecutorService poll;
    long seen = -1;
    boolean refreshing;

    TocPane(TerminalTab tab, TabbyTheme theme) {
        this.tab = tab;
        var dim = Ui.mix(theme.foreground, theme.background, 0.45);
        var title = new Label("Contents");
        title.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-weight: bold; -fx-font-size: 12.5;");
        count.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11;");
        var follow = new Button("Follow live ⤓");
        follow.setOnAction(e -> followLive());
        hold.setOnAction(e -> panel().setViewLocked(hold.isSelected()));
        hold.setTooltip(new Tooltip("Keep the view where it is even at the bottom, however much Claude prints"));
        var close = new Button("✕");
        close.setOnAction(e -> tab.toggleToc());
        for (var b : List.of(follow, close)) b.setStyle("-fx-font-size: 11; -fx-padding: 2 8 2 8; -fx-background-color: " + Ui.shade(theme.background, 22) + "; -fx-text-fill: " + theme.foreground + ";");
        hold.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-size: 11;");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var head = new HBox(8, title, count, spacer, close);
        head.setAlignment(Pos.CENTER_LEFT);
        var tools = new HBox(10, hold, follow);
        tools.setAlignment(Pos.CENTER_LEFT);
        list.setCellFactory(v -> new TocCell(theme));
        list.setStyle("-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0;");
        VBox.setVgrow(list, Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((ov, was, now) -> { if (!refreshing && now != null) go(now); });
        list.setOnMouseClicked(e -> { var t = list.getSelectionModel().getSelectedItem(); if (t != null) go(t); });
        list.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) { tab.toggleToc(); e.consume(); }
            else if (e.getCode() == KeyCode.ENTER) { var t = list.getSelectionModel().getSelectedItem(); if (t != null) go(t); e.consume(); }
        });
        setSpacing(6);
        setPadding(new Insets(8, 6, 6, 8));
        setPrefWidth(320);
        setMinWidth(220);
        setMaxWidth(520);
        setStyle("-fx-background-color: " + Ui.shade(theme.background, -6) + "; -fx-border-color: " + Ui.shade(theme.background, 30) + "; -fx-border-width: 0 0 0 1;");
        getChildren().addAll(head, tools, list);
    }

    com.techsenger.jeditermfx.ui.TerminalPanel panel() { return tab.widget.getTerminalPanel(); }

    void go(Turn turn) {
        panel().showLine(turn.line());
        hold.setSelected(panel().isViewLocked());
    }

    void followLive() {
        panel().setViewLocked(false);
        panel().scrollTo(Integer.MAX_VALUE);
        hold.setSelected(false);
        list.getSelectionModel().clearSelection();
    }

    void start() {
        poll = Executors.newSingleThreadScheduledExecutor(r -> Thread.ofPlatform().daemon().name("toc-poll").unstarted(r));
        poll.scheduleWithFixedDelay(this::refresh, 0, 500, TimeUnit.MILLISECONDS);
        Platform.runLater(list::requestFocus);
    }

    void stop() { if (poll != null) poll.shutdownNow(); }

    void refresh() {
        var v = tab.version.get();
        if (v == seen || tab.widget == null) return;
        seen = v;
        var turns = TurnIndex.scan(tab.widget.getTerminalTextBuffer());
        Platform.runLater(() -> show(turns));
    }

    void show(List<Turn> turns) {
        var now = list.getItems();
        var same = now.size() == turns.size();
        for (var i = 0; same && i < now.size(); i++) same = now.get(i).line() == turns.get(i).line() && now.get(i).text().equals(turns.get(i).text());
        if (same) return;
        var first = now.isEmpty();
        var keep = list.getSelectionModel().getSelectedItem();
        refreshing = true;
        list.getItems().setAll(turns);
        if (keep != null) turns.stream().filter(t -> t.line() == keep.line()).findFirst().ifPresent(list.getSelectionModel()::select);
        refreshing = false;
        count.setText(turns.size() + " turns");
        if (first && !turns.isEmpty()) list.scrollTo(turns.size() - 1);
    }
}
