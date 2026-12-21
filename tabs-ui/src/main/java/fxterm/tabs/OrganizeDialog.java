package fxterm.tabs;

import module java.base;
import fxterm.tabs.Organizer.*;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;

/** Asks where the tabs go whose folder does not tell: one row each, with its guesses in a list (the likeliest chosen). F2
 *  organizes, Esc leaves everything as it is; F3 picks a folder for the row the cursor is in. */
final class OrganizeDialog {

    final TabsWindow w;
    final Plan plan;
    final Map<TerminalTab, ComboBox<Choice>> boxes = new LinkedHashMap<>();
    final Stage stage = new Stage();

    OrganizeDialog(TabsWindow w, Plan plan) {
        this.w = w;
        this.plan = plan;
        var t = w.theme;
        var n = plan.doubts().size();
        var title = label("Organize " + (plan.sure().size() + n) + " tabs: workspace › org › project", 16, 1, true);
        var note = label(plan.sure().size() + " go by their folder. For " + (n == 1 ? "this one" : "these " + n) + " the folder does not tell; the likeliest place is chosen."
                + " A place you change is remembered for the tab. Undo is in the same menu.", 12.5, 0.75, false);
        note.setWrapText(true);
        var rows = new VBox(6);
        plan.doubts().forEach(d -> rows.getChildren().add(row(d)));
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: " + t.background + "; -fx-background-color: transparent; -fx-padding: 0;");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        var keys = new HBox(8, Footer.button("Organize  F2", t.colors.get(4), "Put every tab in its group", this::go),
                Footer.button("Choose a folder…  F3", "#4a4a4a", "For the row the cursor is in", this::choose),
                Footer.button("Cancel  Esc", "#4a4a4a", "Leave everything as it is", stage::close),
                label("Tab: next row    Up / Down: another place", 11.5, 0.6, false));
        keys.setAlignment(Pos.CENTER_LEFT);
        var box = new VBox(10, title, note, scroll, keys);
        box.setPadding(new Insets(16));
        box.setStyle("-fx-background-color: " + t.background + "; -fx-base: " + Ui.shade(t.background, 14) + ";");
        var scene = new Scene(box, Math.min(860, w.stage.getWidth() * 0.9), Math.min(170 + n * 46, w.stage.getHeight() * 0.85));
        scene.getStylesheets().add(Ui.stylesheet(t));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.F2) go();
            else if (e.getCode() == KeyCode.F3) choose();
            else if (e.getCode() == KeyCode.ESCAPE) stage.close();
            else return;
            e.consume();
        });
        stage.initOwner(w.stage);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("Organize tabs");
        stage.setScene(scene);
        stage.setOnHidden(e -> { if (open == this) open = null; w.focusSoon(); });
    }

    /** The one showing now, for the control channel. */
    static OrganizeDialog open;

    void show() {
        open = this;
        if (w.options.offscreen) stage.setX(-5000);
        stage.show();
        boxes.values().stream().findFirst().ifPresent(b -> b.requestFocus());
    }

    private Label label(String text, double size, double opacity, boolean bold) {
        var l = new Label(text);
        l.setStyle("-fx-text-fill: " + w.theme.foreground + "; -fx-font-size: " + size + "; -fx-opacity: " + opacity + ";" + (bold ? " -fx-font-weight: bold;" : ""));
        return l;
    }

    private HBox row(Doubt d) {
        var name = label(TabCell.plain(d.tab().shown()), 13.5, 1, true);
        var where = label(d.tab().where(), 11, 0.6, false);
        var text = new VBox(0, name, where);
        text.setMinWidth(0);
        text.setPrefWidth(320);
        var box = new ComboBox<Choice>();
        box.getItems().setAll(d.choices());
        box.getSelectionModel().selectFirst();
        box.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(box, Priority.ALWAYS);
        boxes.put(d.tab(), box);
        var row = new HBox(12, text, box);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** A folder of the user's own choice for the row in focus. */
    private void choose() {
        var at = boxes.values().stream().filter(b -> b.isFocused()).findFirst().orElse(null);
        if (at == null) return;
        var c = new DirectoryChooser();
        c.setTitle("The folder this tab belongs to");
        var dir = c.showDialog(stage);
        if (dir == null) return;
        var place = dir.toPath();
        Thread.ofPlatform().daemon().start(() -> {
            var way = FolderTree.chain(place, WsInfo.read(List.of(place.toString())));
            javafx.application.Platform.runLater(() -> {
                var own = new Choice(Organizer.text(way) + "   (chosen)", way, place.toString());
                at.getItems().addFirst(own);
                at.getSelectionModel().select(own);
            });
        });
    }

    void go() {
        var answers = new HashMap<TerminalTab, Choice>();
        boxes.forEach((t, b) -> answers.put(t, b.getValue()));
        stage.close();
        Organizer.apply(w, plan, answers);
    }
}
