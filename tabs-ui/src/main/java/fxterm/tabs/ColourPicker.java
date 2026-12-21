package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;

/** The colours for a group or a tab: twelve calm ones in three shades, none, the user's own last ones, or any hex value.
 *  Arrow keys move, Enter takes, Tab goes to the hex field, Esc leaves things as they are. */
final class ColourPicker {

    static final List<String> NAMES = List.of("Rose", "Coral", "Amber", "Olive", "Green", "Teal", "Sky", "Blue", "Indigo", "Violet", "Plum", "Slate");
    static final List<String> BASE = List.of("#d0727f", "#d08863", "#cfa35a", "#a9ad62", "#77ad7c", "#5fb0a3", "#62a6c4", "#7397d6", "#8b8bd8", "#a884cf", "#c47fb0", "#8f9bab");
    static final Pattern HEX = Pattern.compile("#?([0-9a-fA-F]{6}|[0-9a-fA-F]{3})");
    static final int OWN = 8;

    /** The one showing now, for the control channel. */
    static ColourPicker open;

    record Choice(String name, String hex, Region tile) { }

    final TabsWindow w;
    final Consumer<String> apply;
    final Stage stage = new Stage(StageStyle.UNDECORATED);
    final List<List<Choice>> rows = new ArrayList<>();
    final Label name = new Label();
    final TextField field = new TextField();
    final VBox box;
    int row, column;

    ColourPicker(TabsWindow w, String title, String current, Consumer<String> apply) {
        this.w = w;
        this.apply = apply;
        var t = w.theme;
        var none = new Label("⊘  None");
        none.setStyle("-fx-text-fill: " + t.foreground + "; -fx-padding: 4 12 4 12; -fx-border-color: rgba(128,128,128,0.6); -fx-border-radius: 6;");
        rows.add(List.of(new Choice("None: grey", null, none)));
        rows.add(shades("light", "#ffffff", 0.38));
        rows.add(shades("", "#000000", 0));
        rows.add(shades("dark", "#000000", 0.32));
        var grid = new GridPane(5, 5);
        for (var r = 1; r <= 3; r++) for (var c = 0; c < rows.get(r).size(); c++) grid.add(rows.get(r).get(c).tile, c, r);
        var head = new Label(title);
        head.setStyle("-fx-text-fill: " + t.foreground + "; -fx-font-size: 14; -fx-font-weight: bold;");
        var top = new HBox(12, none, name);
        top.setAlignment(Pos.CENTER_LEFT);
        name.setStyle("-fx-text-fill: " + t.foreground + "; -fx-opacity: 0.8;");
        box = new VBox(10, head, top, grid);
        var own = own();
        if (!own.isEmpty()) {
            rows.add(own.stream().map(h -> new Choice("Yours " + h, h, tile(h))).toList());
            var line = new HBox(5);
            line.setAlignment(Pos.CENTER_LEFT);
            var yours = new Label("Yours ");
            yours.setStyle("-fx-text-fill: " + t.foreground + ";");
            line.getChildren().add(yours);
            rows.getLast().forEach(c -> line.getChildren().add(c.tile));
            box.getChildren().add(line);
        }
        field.setPromptText("#a884cf");
        field.setPrefColumnCount(8);
        var preview = new Region();
        preview.setMinSize(24, 24);
        preview.setMaxSize(24, 24);
        field.textProperty().addListener((o, was, now) -> preview.setStyle(hex(now) == null ? "" : fill(hex(now))));
        var custom = new Label("Custom");
        custom.setStyle("-fx-text-fill: " + t.foreground + ";");
        var last = new HBox(8, custom, field, preview, Footer.button("Use  Enter", t.colors.get(4), "Take this colour", this::take), Footer.button("Cancel  Esc", "#4a4a4a", "Leave it as it is", stage::close));
        last.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().add(last);
        box.setPadding(new Insets(14));
        box.setFocusTraversable(true);
        box.setStyle("-fx-background-color: " + Ui.shade(t.background, 12) + "; -fx-border-color: rgba(128,128,128,0.5); -fx-base: " + Ui.shade(t.background, 14) + ";");
        for (var r = 0; r < rows.size(); r++) for (var c = 0; c < rows.get(r).size(); c++) {
            int y = r, x = c;
            var choice = rows.get(r).get(c);
            choice.tile.setOnMouseEntered(e -> name.setText(choice.name));
            choice.tile.setOnMouseExited(e -> name.setText(rows.get(row).get(column).name));
            choice.tile.setOnMouseClicked(e -> { at(y, x); box.requestFocus(); take(); });
            if (current != null && current.equalsIgnoreCase(choice.hex)) { row = r; column = c; }
        }
        if (current != null && row == 0) field.setText(current);
        at(row, column);
        var scene = new Scene(box);
        scene.getStylesheets().add(Ui.stylesheet(t));
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
        stage.initOwner(w.stage);
        stage.setScene(scene);
        stage.setOnHidden(e -> { if (open == this) open = null; w.focusSoon(); });
        // a click elsewhere leaves it, as with a menu
        stage.focusedProperty().addListener((o, was, now) -> { if (!now && !w.options.offscreen) stage.close(); });
    }

    static void show(TabsWindow w, String title, String current, Consumer<String> apply) {
        if (open != null) open.stage.close();
        open = new ColourPicker(w, title, current, apply);
        open.show();
    }

    private void show() {
        var at = w.options.offscreen ? null : TitleBar.cursor();
        stage.setX(w.options.offscreen ? -5000 : at != null ? at[0] : w.stage.getX() + 60);
        stage.setY(at != null ? at[1] : w.stage.getY() + 120);
        stage.show();
        // the whole of it stays on the screen the window is on
        var screen = Screen.getScreensForRectangle(stage.getX(), stage.getY(), 1, 1);
        if (!w.options.offscreen && !screen.isEmpty()) {
            var b = screen.getFirst().getVisualBounds();
            stage.setX(Math.clamp(stage.getX(), b.getMinX(), Math.max(b.getMinX(), b.getMaxX() - stage.getWidth())));
            stage.setY(Math.clamp(stage.getY(), b.getMinY(), Math.max(b.getMinY(), b.getMaxY() - stage.getHeight())));
        }
        box.requestFocus();
    }

    private void key(KeyEvent e) {
        var typing = field.isFocused();
        switch (e.getCode()) {
            case ESCAPE -> stage.close();
            case ENTER -> take();
            case LEFT, RIGHT -> {
                if (typing) return;
                var n = rows.get(row).size();
                at(row, Math.floorMod(column + (e.getCode() == KeyCode.LEFT ? -1 : 1), n));
            }
            case UP, DOWN -> {
                box.requestFocus();
                at(Math.clamp(row + (e.getCode() == KeyCode.UP ? -1 : 1), 0, rows.size() - 1), column);
            }
            default -> { return; }
        }
        e.consume();
    }

    private void at(int r, int c) {
        rows.get(row).get(Math.min(column, rows.get(row).size() - 1)).tile.setEffect(null);
        row = r;
        column = Math.min(c, rows.get(r).size() - 1);
        var now = rows.get(row).get(column);
        now.tile.setEffect(new javafx.scene.effect.DropShadow(javafx.scene.effect.BlurType.ONE_PASS_BOX, javafx.scene.paint.Color.web(w.theme.foreground), 5, 1, 0, 0));
        name.setText(now.name);
    }

    private void take() {
        var typed = field.isFocused();
        var hex = typed ? hex(field.getText()) : rows.get(row).get(column).hex;
        if (typed && hex == null) {
            name.setText("Not a colour: type six hex digits, like #a884cf");
            return;
        }
        if (typed && rows.stream().flatMap(List::stream).noneMatch(c -> hex.equals(c.hex))) keep(hex);
        stage.close();
        apply.accept(hex);
    }

    private List<Choice> shades(String word, String towards, double amount) {
        return IntStream.range(0, BASE.size()).mapToObj(i -> {
            var hex = Ui.mix(BASE.get(i), towards, amount);
            return new Choice(NAMES.get(i) + (word.isEmpty() ? "" : ", " + word), hex, tile(hex));
        }).toList();
    }

    private static Region tile(String hex) {
        var r = new Region();
        r.setMinSize(26, 24);
        r.setMaxSize(26, 24);
        r.setStyle(fill(hex) + " -fx-cursor: hand;");
        return r;
    }

    private static String fill(String hex) {
        return "-fx-background-color: " + hex + "; -fx-background-radius: 6;";
    }

    /** #rrggbb in small letters from what was typed (with or without #, three digits or six), or null. */
    static String hex(String text) {
        var m = HEX.matcher(text == null ? "" : text.strip());
        if (!m.matches()) return null;
        var h = m.group(1).toLowerCase(Locale.ROOT);
        return "#" + (h.length() == 6 ? h : h.replaceAll("(.)", "$1$1"));
    }

    // the user's own colours, the last one first, one per line in colours.txt beside the saved session

    private static Path file(TabsWindow w) {
        var state = w.options.state;
        return state != null ? Path.of(state + ".colours.txt") : Home.of("colours.txt");
    }

    private List<String> own() {
        try {
            return Files.readAllLines(file(w)).stream().map(ColourPicker::hex).filter(Objects::nonNull).limit(OWN).toList();
        } catch (IOException | UncheckedIOException e) {
            return List.of();
        }
    }

    private void keep(String hex) {
        try {
            Files.write(file(w), Stream.concat(Stream.of(hex), own().stream()).distinct().limit(OWN).toList());
        } catch (IOException e) {
            System.err.println("fxterm-tabs: could not keep the colour " + hex + ": " + e);
        }
    }
}
