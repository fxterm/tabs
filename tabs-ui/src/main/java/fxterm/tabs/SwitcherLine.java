package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

/** One line of the switcher's list, drawn by its kind; only tab lines can be clicked (twice to go there). */
final class SwitcherLine extends ListCell<SwitcherRow> {

    final TabbyTheme theme;
    final Runnable go, refocus;

    private static final double LEVEL = 14, TREE_X = 12;
    private final javafx.scene.shape.SVGPath lines = new javafx.scene.shape.SVGPath();

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        var rows = getListView() == null ? null : getListView().getItems();
        var r = getItem();
        lines.setContent(r == null || isEmpty() || rows == null || getIndex() >= rows.size() ? ""
                : TreeLines.path(i -> rows.get(i).depth, getIndex(), rows.size(), TREE_X, LEVEL, getHeight(), Math.floor(getHeight() / 2) + 0.5,
                        r.kind == SwitcherRow.Kind.GROUP || r.kind == SwitcherRow.Kind.SUBGROUP ? getHeight() - 3 : 0));
        if (!getChildren().contains(lines)) getChildren().add(lines);
        lines.toFront();
    }

    SwitcherLine(TabbyTheme theme, Runnable go, Runnable refocus) {
        lines.setManaged(false);
        lines.setMouseTransparent(true);
        lines.setStyle("-fx-stroke: rgba(170,170,170,0.55); -fx-stroke-width: 1; -fx-fill: null;");
        // a long folder name is cut, not scrolled to
        setPrefWidth(0);
        this.theme = theme;
        this.go = go;
        this.refocus = refocus;
    }

    @Override
    protected void updateItem(SwitcherRow r, boolean empty) {
        super.updateItem(r, empty);
        setText(null);
        requestLayout();
        setOnMouseClicked(null);
        if (empty || r == null) {
            setGraphic(null);
            setMouseTransparent(false);
            return;
        }
        setMouseTransparent(r.kind != SwitcherRow.Kind.TAB);
        setGraphic(switch (r.kind) {
            case SECTION -> label(r.text, "-fx-text-fill: " + dim() + "; -fx-font-size: 11; -fx-font-weight: bold; -fx-padding: 12 0 2 6;");
            case WINDOW -> window(r);
            case GROUP -> pill(r.text.toUpperCase(Locale.ROOT), r, 0.22, "-fx-font-weight: bold;", 6);
            case SUBGROUP -> pill(r.text, r, 0.14, "", 6 + LEVEL * r.depth);
            case TAB -> tab(r);
        });
        restyle();
    }

    @Override
    public void updateSelected(boolean selected) {
        super.updateSelected(selected);
        restyle();
    }

    /** An inline background would hide the selection's, so the chosen tab line gets its own here. */
    private void restyle() {
        var r = getItem();
        if (r == null) return;
        var bar = r.kind == SwitcherRow.Kind.TAB && r.colour != null;
        var fill = isSelected() && r.kind == SwitcherRow.Kind.TAB ? Ui.shade(theme.background, 26) : "transparent";
        setStyle("-fx-padding: 3 6 3 " + ((bar ? 3 : 6) + (r.kind == SwitcherRow.Kind.TAB ? LEVEL * r.depth : 0)) + "; -fx-background-color: " + fill + "; -fx-background-radius: 5;"
                + (bar ? " -fx-border-color: " + r.colour + "; -fx-border-width: 0 0 0 3;" : ""));
    }

    private String dim() {
        return Ui.mix(theme.foreground, theme.background, 0.45);
    }

    /** A heading as a soft pill in its group's colour; `left` is the indent of the line it sits in. */
    private javafx.scene.Node pill(String text, SwitcherRow r, double strength, String more, double left) {
        var colour = r.colour != null ? r.colour : Ui.mix(theme.foreground, theme.background, 0.15);
        var l = label(text, "-fx-text-fill: " + colour + "; -fx-font-size: 11; " + more + " -fx-background-color: "
                + Ui.mix(theme.background, colour, strength) + "; -fx-background-radius: 9; -fx-padding: 1 8 1 8;");
        var box = new HBox(l);
        box.setPadding(new Insets(2, 0, 0, left));
        return box;
    }

    private static Label label(String text, String style) {
        var l = new Label(text);
        l.setStyle(style);
        return l;
    }

    private HBox window(SwitcherRow r) {
        var dot = new Circle(5, Color.web(r.colour == null ? theme.colors.get(4) : r.colour));
        var box = new HBox(8, dot, label(r.text, "-fx-text-fill: " + theme.foreground + "; -fx-font-size: 13.5; -fx-font-weight: bold;"));
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(6, 0, 1, 6));
        return box;
    }

    private HBox tab(SwitcherRow r) {
        var t = r.tab;
        var number = label(String.valueOf(r.number), TabCell.badge(theme));
        number.setMinSize(22, 22);
        number.setMaxSize(22, 22);
        number.setAlignment(Pos.CENTER);
        var asks = t.attention();
        var name = label((asks && !TabCell.attention(t.shown()) ? "\uD83D\uDD14 " : "") + r.text, "-fx-text-fill: " + (asks ? Ui.ASKING : theme.foreground) + "; -fx-font-size: 14;" + (asks ? " -fx-font-weight: bold;" : ""));
        name.setMinWidth(0);
        var folder = Path.of(t.where()).getFileName();
        var where = label(folder == null ? t.where() : folder.toString(), "-fx-text-fill: " + dim() + "; -fx-font-size: 11.5;");
        where.setMinWidth(0);
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var box = new HBox(8, number, name, spacer, where);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setOpacity(t.live() ? 1 : 0.75);
        setOnMouseClicked(e -> { if (e.getClickCount() == 2) go.run(); else refocus.run(); });
        return box;
    }
}
