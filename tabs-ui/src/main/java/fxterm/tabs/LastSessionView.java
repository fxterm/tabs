package fxterm.tabs;

import module java.base;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.util.Duration;

/** The tabs that were alive in an earlier run of Tabs (the newest one that is not this run, by default), last alive first.
 *  Enter restores the chosen one, F2 the marked ones, one after another, and the view stays open with the badge changed. */
final class LastSessionView extends SessionsView {

    static final int ASK_ABOVE = 5;

    final ChoiceBox<RunLog.Run> which = new ChoiceBox<>();
    List<RunLog.Run> runs = List.of();
    boolean busy;

    LastSessionView(TabsWindow win) {
        super(win);
        which.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(RunLog.Run r) {
                return r == null ? "" : SessionRow.WHEN.format(Instant.ofEpochMilli(r.started)) + " · " + r.tabs.size() + " tabs" + (r.own ? " (this run)" : "");
            }
            @Override public RunLog.Run fromString(String s) { return null; }
        });
        choices.getChildren().addAll(new Label("Earlier runs:"), which);
        ((Label) choices.getChildren().getFirst()).setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.7; -fx-font-size: 11.5;");
        which.valueProperty().addListener((ov, was, now) -> show(now));
    }

    @Override
    void open() {
        var dir = RunLog.dir(win.options);
        var own = win.app.runs == null ? "" : win.app.runs.name;
        head.setText("Reading what Tabs kept of its earlier runs…");
        Thread.ofPlatform().daemon().start(() -> {
            var read = RunLog.read(dir, own);
            Platform.runLater(() -> {
                runs = read;
                var last = RunLog.last(read);
                which.getItems().setAll(read);
                if (last != null) which.setValue(last); else if (!read.isEmpty()) which.setValue(read.getFirst()); else show(null);
            });
        });
    }

    void show(RunLog.Run run) {
        marked.clear();
        if (run == null) {
            head.setText("Tabs has no record of an earlier run yet (it keeps one while it runs, once a minute).");
            setRows(List.of());
            return;
        }
        var from = SessionRow.WHEN.format(Instant.ofEpochMilli(run.started));
        var to = SessionRow.WHEN.format(Instant.ofEpochMilli(run.lastSeen));
        head.setText((run.own ? "This run of Tabs: " : "Tabs last ran ") + from + " to " + to + "  (" + SessionRow.ago(System.currentTimeMillis() - run.lastSeen) + ")");
        var rows = new ArrayList<SessionRow>();
        for (var i : run.tabs) rows.add(new SessionRow(i.tab, i.groups, i.lastActive, null));
        rows.sort(Comparator.comparingLong((SessionRow r) -> r.at).reversed());
        badges(rows);
        setRows(rows);
        note.setText(rows.size() + " tabs alive then, newest first.   Restoring starts a tab in the background: this view stays open.");
    }

    /** The state of every row now: open, asleep here, or not open. */
    void badges(List<SessionRow> rows) {
        var index = SessionIndex.of(win.app);
        for (var r : rows) {
            r.state = index.state(r.saved);
            r.badge = r.state.text;
            r.when = SessionRow.stamp(r.at);
        }
    }

    @Override
    List<Legend.Item> items() {
        var n = marked.size();
        return List.of(new Legend.Item("Enter", "Restore", this::enter, KeyCode.ENTER),
                markItem(),
                new Legend.Item("F2", n == 0 ? "Restore marked" : "Restore " + n + " marked", this::restoreMarked, KeyCode.F2),
                new Legend.Item("Ctrl+A", "Mark all", this::markAll),
                new Legend.Item("Esc", "Back to the tab", win::hideHistory, KeyCode.ESCAPE));
    }

    @Override
    void enter() {
        var r = chosen();
        if (r != null) restore(List.of(r));
    }

    void restoreMarked() {
        if (!marked.isEmpty()) restore(targets());
    }

    /** One after another with a short pause, so the machine is never asked to start two programs at once. */
    void restore(List<SessionRow> rows) {
        var todo = rows.stream().filter(r -> r.state != SessionIndex.State.OPEN).toList();
        if (busy || todo.isEmpty()) return;
        if (todo.size() > ASK_ABOVE && !Ui.ask(win.stage, "Restore " + todo.size() + " sessions?",
                "This starts " + todo.size() + " tabs, one after another.", "F2: restore   Esc: cancel")) return;
        busy = true;
        next(new ArrayDeque<>(todo));
    }

    private void next(Deque<SessionRow> queue) {
        var r = queue.poll();
        if (r == null) { busy = false; badges(list.getItems()); list.refresh(); showLegend(); return; }
        try {
            SessionRestore.one(win, SessionIndex.of(win.app), r.saved);
        } catch (RuntimeException e) {
            System.err.println("fxterm-tabs: restore failed: " + e);
        }
        marked.remove(r);
        badges(list.getItems());
        var i = list.getItems().indexOf(r);
        if (i >= 0 && i + 1 < list.getItems().size()) list.getSelectionModel().select(i + 1);
        list.refresh();
        showLegend();
        var pause = new PauseTransition(Duration.millis(250));
        pause.setOnFinished(e -> next(queue));
        pause.play();
    }
}
