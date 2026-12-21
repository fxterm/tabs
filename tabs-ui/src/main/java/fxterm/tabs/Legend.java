package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** The line of keys along the bottom of a view. Every item is clickable, and the key press and the click run the same
 *  action: the legend is built from the very list the key handler reads, so it cannot show a key nobody bound. */
final class Legend extends HBox {

    /** One entry: the key as shown, what it does, the action, and the keys that run it (the first is the one shown). */
    record Item(String key, String text, Runnable action, KeyCode... codes) { }

    final TabbyTheme theme;
    List<Item> items = List.of();

    Legend(TabbyTheme theme) {
        this.theme = theme;
        setSpacing(14);
        setAlignment(Pos.CENTER_LEFT);
        setPadding(new Insets(4, 2, 0, 2));
    }

    void set(List<Item> now) {
        items = now;
        getChildren().clear();
        for (var item : now) {
            var key = new Label(item.key());
            key.setStyle("-fx-text-fill: " + theme.colors.get(11) + "; -fx-font-weight: bold; -fx-font-size: 11.5;");
            var text = new Label(" " + item.text());
            text.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-opacity: 0.8; -fx-font-size: 11.5;");
            var cell = new HBox(key, text);
            cell.setCursor(Cursor.HAND);
            cell.setOnMouseClicked(e -> item.action().run());
            cell.setOnMouseEntered(e -> text.setUnderline(true));
            cell.setOnMouseExited(e -> text.setUnderline(false));
            getChildren().add(cell);
        }
    }

    /** Runs the item bound to this key; true when there was one. */
    boolean press(KeyEvent e) {
        if (e.isControlDown() || e.isAltDown() || e.isMetaDown()) return false;
        for (var item : items) for (var code : item.codes()) if (code == e.getCode()) { item.action().run(); return true; }
        return false;
    }
}
