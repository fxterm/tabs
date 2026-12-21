package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** One row of a sessions view, drawn for the dark theme: a mark box, the name over its groups and folder, and on the right
 *  when it was alive, claude or shell, and the badge (green open, blue asleep here, grey not open, amber pinned). */
final class SessionCell extends ListCell<SessionRow> {

    final TabbyTheme theme;
    final Set<SessionRow> marked;
    final Label tick = new Label(), name = new Label(), sub = new Label(), when = new Label(), kind = new Label(), badge = new Label();
    final HBox box = new HBox(10), right = new HBox(8, kind, badge);
    final VBox middle = new VBox(1, name, sub), side = new VBox(2, when, right);

    SessionCell(TabbyTheme theme, Set<SessionRow> marked) {
        this.theme = theme;
        this.marked = marked;
        tick.setMinSize(16, 16);
        tick.setAlignment(Pos.CENTER);
        name.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-size: 13.5; -fx-font-weight: bold;");
        sub.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.6; -fx-font-size: 11;");
        when.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.85; -fx-font-size: 11.5;");
        kind.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.6; -fx-font-size: 11;");
        HBox.setHgrow(middle, Priority.ALWAYS);
        middle.setMinWidth(0);
        side.setAlignment(Pos.CENTER_RIGHT);
        right.setAlignment(Pos.CENTER_RIGHT);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().addAll(tick, middle, side);
        setPrefWidth(0);
        setStyle("-fx-background-color: transparent;");
    }

    @Override
    protected void updateItem(SessionRow r, boolean empty) {
        super.updateItem(r, empty);
        setText(null);
        if (empty || r == null) {
            setGraphic(null);
            return;
        }
        var on = marked.contains(r);
        tick.setText(on ? "✓" : "");
        tick.setStyle("-fx-text-fill: " + theme.colors.get(10) + "; -fx-font-weight: bold; -fx-border-color: "
                + Ui.mix(theme.foreground, theme.background, on ? 0.2 : 0.65) + "; -fx-border-radius: 3; -fx-background-radius: 3;"
                + (on ? " -fx-background-color: " + Ui.mix(theme.colors.get(10), theme.background, 0.8) + ";" : ""));
        name.setText(r.name());
        sub.setText(r.where());
        when.setText(r.when);
        kind.setText(r.kind());
        badge.setVisible(!r.badge.isEmpty());
        badge.setManaged(!r.badge.isEmpty());
        badge.setText(r.badge);
        var colour = r.pinned ? "#8a6d1f" : r.state == SessionIndex.State.OPEN ? "#2f7d4f" : r.state == SessionIndex.State.ASLEEP ? "#3b5d8f" : "#555a63";
        badge.setStyle("-fx-text-fill: #f2f2f2; -fx-font-size: 11; -fx-font-weight: bold; -fx-padding: 1 8 1 8; -fx-background-radius: 9; -fx-background-color: " + colour + ";");
        setGraphic(box);
    }
}
