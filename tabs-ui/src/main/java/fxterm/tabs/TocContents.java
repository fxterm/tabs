package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** PRP 27: the Contents tab of the panel: every point of the current profile in a tab (for Claude Code, each message of the user and each
 *  reply), oldest first. Up and Down (or a click) take the terminal to that point and hold it there: whatever is printed afterwards, the
 *  view stays on what is being read. "Follow live" goes back to the bottom. Reads the buffer twice a second while open, and only when the
 *  tab has changed or the profile has. */
final class TocContents extends VBox {

    final TerminalTab tab;
    final ListView<Turn> list = new ListView<>();
    final CheckBox hold = new CheckBox("Hold view");
    final Label count = new Label();
    volatile TocMatcher matcher;
    volatile long seen = -1;
    Consumer<List<Turn>> shown = turns -> { };
    ScheduledExecutorService poll;
    boolean refreshing;

    TocContents(TerminalTab tab, TabbyTheme theme, TocMatcher matcher) {
        this.tab = tab;
        this.matcher = matcher;
        count.setStyle("-fx-text-fill: " + Ui.mix(theme.foreground, theme.background, 0.45) + "; -fx-font-size: 11;");
        var follow = new Button("Follow live ⤓");
        follow.setOnAction(e -> followLive());
        follow.setStyle("-fx-font-size: 11; -fx-padding: 2 8 2 8; -fx-background-color: " + Ui.shade(theme.background, 22) + "; -fx-text-fill: " + theme.foreground + ";");
        hold.setOnAction(e -> panel().setViewLocked(hold.isSelected()));
        hold.setTooltip(new Tooltip("Keep the view where it is even at the bottom, however much is printed"));
        hold.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-size: 11;");
        var tools = new HBox(10, hold, follow, count);
        tools.setAlignment(Pos.CENTER_LEFT);
        list.setCellFactory(v -> new TocCell(theme));
        list.setStyle("-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0;");
        VBox.setVgrow(list, Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((ov, was, now) -> { if (!refreshing && now != null) go(now); });
        list.setOnMouseClicked(e -> { var t = list.getSelectionModel().getSelectedItem(); if (t != null) go(t); });
        list.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) { var t = list.getSelectionModel().getSelectedItem(); if (t != null) go(t); e.consume(); }
        });
        setSpacing(6);
        getChildren().addAll(tools, list);
    }

    com.techsenger.jeditermfx.ui.TerminalPanel panel() { return tab.widget.getTerminalPanel(); }

    /** Another profile (or the same one, edited): the next read uses it. */
    void matcher(TocMatcher m) {
        matcher = m;
        seen = -1;
    }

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
        var turns = TurnIndex.scan(tab.widget.getTerminalTextBuffer(), matcher);
        Platform.runLater(() -> show(turns));
    }

    void show(List<Turn> turns) {
        shown.accept(turns);
        count.setText(turns.size() + " points");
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
        if (first && !turns.isEmpty()) list.scrollTo(turns.size() - 1);
    }
}
