package fxterm.tabs;

import javafx.beans.property.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;

/** An on/off slider: a pill with a knob, green when on. Click, Space or Enter flips it. */
final class Switch extends StackPane {

    final BooleanProperty on = new SimpleBooleanProperty();
    final Rectangle pill = new Rectangle(42, 22);
    final Circle knob = new Circle(9, Color.WHITE);

    Switch(boolean initial) {
        pill.setArcWidth(22);
        pill.setArcHeight(22);
        knob.setTranslateX(0);
        getChildren().addAll(pill, knob);
        setMaxSize(42, 22);
        setMinSize(42, 22);
        setFocusTraversable(true);
        setStyle("-fx-cursor: hand;");
        on.addListener((o, was, now) -> look());
        on.set(initial);
        look();
        setOnMouseClicked(e -> { requestFocus(); on.set(!on.get()); });
        setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER) { on.set(!on.get()); e.consume(); }
        });
        focusedProperty().addListener((o, was, now) -> pill.setStroke(now ? Color.web("#4c8dff") : null));
        pill.setStrokeWidth(2);
    }

    void look() {
        pill.setFill(Color.web(on.get() ? "#2f9e44" : "#8a93a0"));
        knob.setTranslateX(on.get() ? 10 : -10);
    }
}
