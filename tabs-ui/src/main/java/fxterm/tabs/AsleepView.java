package fxterm.tabs;

import module java.base;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;

/** Every sleeping tab of every window with how long it has slept, longest first, and a threshold. Delete closes the
 *  marked (or chosen) ones after one question; they stay in History. Pinned tabs show and are never closed here. */
final class AsleepView extends SessionsView {

    static final List<String> LIMITS = List.of("All", "3 days", "7 days", "14 days", "30 days");

    final ChoiceBox<String> limit = new ChoiceBox<>(javafx.collections.FXCollections.observableArrayList(LIMITS));

    AsleepView(TabsWindow win) {
        super(win);
        var l = new Label("Asleep for at least:");
        l.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.7; -fx-font-size: 11.5;");
        choices.getChildren().addAll(l, limit);
        limit.setValue("All");
        limit.valueProperty().addListener((ov, was, now) -> open());
    }

    int days() {
        var v = limit.getValue();
        return v == null || v.equals("All") ? 0 : Integer.parseInt(v.split(" ")[0]);
    }

    @Override
    void open() {
        var rows = new ArrayList<SessionRow>();
        for (var t : StaleTabs.asleep(win.app, days())) {
            var groups = new ArrayList<String>();
            if (t.owner != null) for (var h : t.owner.heads(t)) groups.addFirst(TabCell.plain(h.shown()));
            var r = new SessionRow(t.sleeping, groups, t.sleeping.savedAt, t);
            r.pinned = t.pinned;
            r.badge = t.pinned ? "pinned" : "";
            r.when = "asleep " + SessionRow.span(System.currentTimeMillis() - r.at) + " · since " + SessionRow.WHEN.format(Instant.ofEpochMilli(r.at));
            rows.add(r);
        }
        var all = StaleTabs.asleep(win.app, 0).size();
        head.setText(all + " sleeping tab" + (all == 1 ? "" : "s") + ", " + rows.size() + " shown, the longest asleep first");
        note.setText("Delete closes the marked tabs (all of them stay in History). Pinned tabs are never closed here.");
        setRows(rows);
    }

    @Override
    List<Legend.Item> items() {
        var n = marked.size();
        return List.of(new Legend.Item("Enter", "Go to the tab", this::enter, KeyCode.ENTER),
                markItem(),
                new Legend.Item("Del", n == 0 ? "Close" : "Close " + n + " marked", this::closeMarked, KeyCode.DELETE),
                new Legend.Item("Ctrl+A", "Mark all", this::markAll),
                new Legend.Item("Esc", "Back to the tab", win::hideHistory, KeyCode.ESCAPE));
    }

    @Override
    void enter() {
        var r = chosen();
        if (r == null || r.tab == null || r.tab.owner == null) return;
        var w = r.tab.owner;
        w.list.getSelectionModel().select(r.tab);
        w.stage.toFront();
    }

    void closeMarked() {
        var rows = targets();
        var pinned = rows.stream().filter(r -> r.pinned).count();
        var which = StaleTabs.closable(rows.stream().map(r -> r.tab).toList());
        if (which.isEmpty()) { note.setText(pinned > 0 ? "Pinned tabs are never closed here." : "Nothing to close."); return; }
        if (!Ui.ask(win.stage, "Close " + which.size() + " sleeping tab" + (which.size() == 1 ? "" : "s") + "?",
                "They stay in History, and can be opened again from there." + (pinned > 0 ? "\n" + pinned + " pinned stay open." : ""),
                "F2: close   Esc: keep")) return;
        StaleTabs.close(which);
        open();
    }
}
