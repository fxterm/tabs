package fxterm.tabs;

import javafx.scene.control.*;

/** PRP 27: one row of a tab's contents: the user's messages in the accent colour and bold, Claude's replies quieter. */
final class TocCell extends ListCell<Turn> {

    final String user, ai;

    TocCell(TabbyTheme theme) {
        user = theme.colors.get(12);
        ai = Ui.mix(theme.foreground, theme.background, 0.35);
        setTextOverrun(OverrunStyle.ELLIPSIS);
        setPrefWidth(0);
        setStyle("-fx-background-color: transparent; -fx-padding: 3 8 3 8; -fx-font-size: 12;");
    }

    @Override
    protected void updateItem(Turn turn, boolean empty) {
        super.updateItem(turn, empty);
        setText(empty || turn == null ? null : (turn.user() ? "❯ " : "● ") + turn.text());
        setTooltip(empty || turn == null ? null : new Tooltip(turn.text()));
        setStyle("-fx-background-color: " + (isSelected() ? "#ffffff22" : "transparent") + "; -fx-padding: 3 8 3 8; -fx-font-size: 12; -fx-text-fill: "
                + (turn != null && turn.user() ? user + "; -fx-font-weight: bold;" : ai + ";"));
    }
}
