package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;

/** One line of the new-tab popup: the project's icon, the folder's name in bold, its path (or workspace › org › repo)
 *  small and dim, and a small word for where the row comes from. Nothing here touches the disk: icons and workspaces
 *  are what the popup has already read. */
final class NewTabLine extends ListCell<NewTabRow> {

    final TabbyTheme theme;
    final NewTabPopup popup;
    final Runnable go;

    NewTabLine(TabbyTheme theme, NewTabPopup popup, Runnable go) {
        this.theme = theme;
        this.popup = popup;
        this.go = go;
        setPrefWidth(0);
    }

    @Override
    protected void updateItem(NewTabRow r, boolean empty) {
        super.updateItem(r, empty);
        setText(null);
        setOnMouseClicked(null);
        if (empty || r == null) {
            setGraphic(null);
            return;
        }
        var dim = Ui.mix(theme.foreground, theme.background, 0.45);
        var slot = new StackPane();
        slot.setMinSize(20, 20);
        slot.setMaxSize(20, 20);
        var icon = popup.icons.get(r.path());
        if (icon != null) {
            var v = new ImageView(icon);
            v.setFitWidth(18);
            v.setFitHeight(18);
            v.setPreserveRatio(true);
            slot.getChildren().add(v);
        } else {
            var dot = new Label("▪");
            dot.setStyle("-fx-text-fill: " + Ui.mix(theme.foreground, theme.background, 0.6) + "; -fx-font-size: 13;");
            slot.getChildren().add(dot);
        }
        var name = new Label(r.name());
        name.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-size: 14; -fx-font-weight: bold;");
        name.setMinWidth(Region.USE_PREF_SIZE);
        var where = new Label(NewTabScan.crumbs(r.path(), popup.workspaces));
        where.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11.5;");
        where.setMinWidth(0);
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var tag = new Label(r.source());
        tag.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11; -fx-background-color: " + Ui.mix(theme.background, theme.foreground, 0.1)
                + "; -fx-background-radius: 8; -fx-padding: 0 7 0 7;");
        var box = new HBox(8, slot, name, where, spacer, tag);
        box.setAlignment(Pos.CENTER_LEFT);
        setGraphic(box);
        setStyle("-fx-padding: 4 6 4 6; -fx-background-color: " + (isSelected() ? Ui.shade(theme.background, 26) : "transparent") + "; -fx-background-radius: 5;");
        setOnMouseClicked(e -> { if (e.getClickCount() == 2) go.run(); else popup.refocus(); });
    }

    @Override
    public void updateSelected(boolean selected) {
        super.updateSelected(selected);
        setStyle("-fx-padding: 4 6 4 6; -fx-background-color: " + (selected ? Ui.shade(theme.background, 26) : "transparent") + "; -fx-background-radius: 5;");
    }
}
