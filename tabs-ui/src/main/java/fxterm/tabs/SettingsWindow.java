package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.*;

/** The settings window (the gear): hibernation. A change applies and is saved at once; Esc or Close ends it. */
final class SettingsWindow {

    static Stage open;

    static void show(TabsWindow w) {
        if (open != null) { open.toFront(); open.requestFocus(); return; }
        var s = Settings.cur;
        var t = w.app.theme;
        var master = new Switch(s.autoHibernate);
        var short_ = new Switch(s.onlyWhenRamShort);
        var ramMb = spinner(s.ramShortMb, 256, 65536, 256);
        var idle = spinner(s.idleMin, 1, 1440, 5);
        var warn = spinner(s.warnSeconds, 0, 120, 5);
        var hint = new Label();
        hint.setWrapText(true);
        hint.setStyle("-fx-opacity: 0.75;");
        Runnable apply = () -> {
            s.autoHibernate = master.on.get();
            s.onlyWhenRamShort = short_.on.get();
            s.ramShortMb = ramMb.getValue();
            s.idleMin = idle.getValue();
            s.warnSeconds = warn.getValue();
            Settings.save();
            hint.setText(s.autoHibernate ? "Available RAM now: " + Mem.mb(Hibernator.freeMb() * 1024 * 1024) + ". A tab you pin is never hibernated automatically."
                    : "Automatic hibernation is off. RAM available now: " + Mem.mb(Hibernator.freeMb() * 1024 * 1024) + ".");
        };
        var rows = List.of(row("Hibernate idle Claude tabs automatically", master), row("Only when RAM is short", short_),
                row("RAM is short when available is under (MB)", ramMb), row("A Claude tab may sleep after idle (minutes)", idle),
                row("Warning before hibernating (seconds, 0 = none)", warn));
        Runnable grey = () -> rows.stream().skip(1).forEach(r -> r.setDisable(!master.on.get()));
        master.on.addListener((o, a, b) -> { grey.run(); apply.run(); });
        for (var sw : List.of(short_)) sw.on.addListener((o, a, b) -> apply.run());
        for (var sp : List.of(ramMb, idle, warn)) sp.valueProperty().addListener((o, a, b) -> apply.run());
        ramMb.disableProperty().bind(short_.on.not());
        var close = new Button("Close");
        var title = new Label("Hibernation");
        title.setStyle("-fx-font-weight: bold; -fx-font-size: 14;");
        var box = new VBox(10, title, rows.get(0), rows.get(1), rows.get(2), rows.get(3), rows.get(4), hint, close);
        box.setPadding(new Insets(14, 18, 14, 18));
        box.setAlignment(Pos.TOP_LEFT);
        box.setStyle("-fx-background-color: " + t.background + "; -fx-text-fill: " + t.foreground + ";");
        var scene = new Scene(box, 560, 340);
        scene.getRoot().setStyle(scene.getRoot().getStyle() + " -fx-base: " + t.background + ";");
        var st = new Stage();
        st.initOwner(w.stage);
        st.setTitle("Settings");
        st.setScene(scene);
        scene.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ESCAPE) st.close(); });
        close.setOnAction(e -> st.close());
        close.setDefaultButton(false);
        st.setOnHidden(e -> { open = null; w.focusSoon(); });
        open = st;
        grey.run();
        apply.run();
        st.show();
        master.requestFocus();
    }

    static Spinner<Integer> spinner(int v, int min, int max, int step) {
        var sp = new Spinner<Integer>(min, max, v, step);
        sp.setEditable(true);
        sp.setPrefWidth(96);
        sp.getEditor().focusedProperty().addListener((o, was, now) -> { if (!now) sp.increment(0); });
        return sp;
    }

    static HBox row(String text, javafx.scene.Node control) {
        var l = new Label(text);
        l.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(l, Priority.ALWAYS);
        var r = new HBox(10, l, control);
        r.setAlignment(Pos.CENTER_LEFT);
        return r;
    }

    private SettingsWindow() { }
}
