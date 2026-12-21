package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** What the Last session and Asleep now views share: a header and choices on top, a list of rows with a mark box (Space or
 *  Insert marks the chosen row and moves down), a note line and the legend of keys. A subclass fills the rows and says what
 *  Enter, F2 and Delete do. Everything stays open while the user works through it. */
abstract class SessionsView extends VBox {

    final TabsWindow win;
    final TabbyTheme theme;
    final ListView<SessionRow> list = new ListView<>();
    final Set<SessionRow> marked = Collections.newSetFromMap(new IdentityHashMap<>());
    final Label head = new Label(), note = new Label();
    final HBox choices = new HBox(8);
    final Legend legend;

    SessionsView(TabsWindow win) {
        this.win = win;
        this.theme = win.theme;
        legend = new Legend(theme);
        head.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-size: 13; -fx-font-weight: bold;");
        head.setMinWidth(0);
        note.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.75; -fx-font-size: 11.5;");
        choices.setAlignment(Pos.CENTER_LEFT);
        var top = new HBox(12, head, choices);
        top.setAlignment(Pos.CENTER_LEFT);
        var back = Ui.shade(theme.background, -10);
        list.setStyle("-fx-background-color: " + back + "; -fx-control-inner-background: " + back + ";");
        list.setCellFactory(v -> new SessionCell(theme, marked));
        VBox.setVgrow(list, Priority.ALWAYS);
        setSpacing(6);
        getChildren().addAll(top, list, note, legend);
    }

    /** Reads what the view shows and fills it; called each time the view comes up. */
    abstract void open();

    abstract List<Legend.Item> items();

    /** Enter: what the chosen row does. */
    abstract void enter();

    SessionRow chosen() {
        return list.getSelectionModel().getSelectedItem();
    }

    /** The marked rows in list order, or the chosen one when nothing is marked. */
    List<SessionRow> targets() {
        var rows = list.getItems().stream().filter(marked::contains).toList();
        return !rows.isEmpty() ? rows : chosen() == null ? List.of() : List.of(chosen());
    }

    void showLegend() {
        legend.set(items());
    }

    /** New rows; the chosen place stays (by index), marks of rows that are gone are dropped. */
    void setRows(List<SessionRow> rows) {
        var at = Math.max(0, list.getSelectionModel().getSelectedIndex());
        list.getItems().setAll(rows);
        marked.retainAll(rows);
        if (!rows.isEmpty()) list.getSelectionModel().select(Math.min(at, rows.size() - 1));
        showLegend();
        Platform.runLater(list::requestFocus);
    }

    /** Space or Insert: marks or unmarks the chosen row and moves to the next. */
    void toggleMark() {
        var r = chosen();
        if (r == null) return;
        if (!marked.remove(r)) marked.add(r);
        var i = list.getSelectionModel().getSelectedIndex();
        if (i + 1 < list.getItems().size()) list.getSelectionModel().select(i + 1);
        list.refresh();
        showLegend();
    }

    void markAll() {
        if (marked.size() == list.getItems().size()) marked.clear(); else marked.addAll(list.getItems());
        list.refresh();
        showLegend();
    }

    Legend.Item markItem() {
        return new Legend.Item("Space", "Mark", this::toggleMark, KeyCode.SPACE, KeyCode.INSERT);
    }

    /** True when the view took the key. */
    boolean key(KeyEvent e) {
        if (e.getCode() == KeyCode.A && e.isControlDown()) { markAll(); return true; }
        return legend.press(e);
    }
}
