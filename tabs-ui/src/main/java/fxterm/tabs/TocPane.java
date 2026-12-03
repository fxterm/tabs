package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** PRP 27: the side panel of a tab (F4, the footer's Contents button, Esc closes it). Two tabs: Contents, the points of the current profile
 *  to click through, and Profile, the settings of that profile (TocProfileForm). The profile is chosen here once for the tab; when the user
 *  has not chosen one, the first automatic profile whose Program pattern matches the tab is used, else claude-code. */
final class TocPane extends VBox {

    final TerminalTab tab;
    final TabbyTheme theme;
    final TocContents contents;
    final TocProfileForm form;
    final ChoiceBox<String> chooser = new ChoiceBox<>();
    final Label why = new Label();
    List<TocProfile> all = TocProfiles.load();
    TocProfile current;
    boolean switching;

    TocPane(TerminalTab tab, TabbyTheme theme) {
        this.tab = tab;
        this.theme = theme;
        var chosen = TocProfiles.named(all, tab.tocProfile);
        var auto = chosen.isPresent() ? Optional.<TocProfile>empty() : TocProfiles.auto(tab, all);
        current = chosen.or(() -> auto).orElseGet(() -> TocProfiles.named(all, TocProfile.CLAUDE).orElseThrow());
        contents = new TocContents(tab, theme, TocMatcher.of(current));
        form = new TocProfileForm(this, theme);
        contents.shown = form::found;
        var dim = Ui.mix(theme.foreground, theme.background, 0.45);
        var title = new Label("Contents");
        title.setStyle("-fx-text-fill: " + theme.foreground + "; -fx-font-weight: bold; -fx-font-size: 12.5;");
        var close = new Button("✕");
        close.setOnAction(e -> tab.toggleToc());
        close.setStyle("-fx-font-size: 11; -fx-padding: 2 8 2 8; -fx-background-color: " + Ui.shade(theme.background, 22) + "; -fx-text-fill: " + theme.foreground + ";");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var head = new HBox(8, title, spacer, close);
        head.setAlignment(Pos.CENTER_LEFT);
        var profile = new Label("Profile");
        profile.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11;");
        chooser.setMaxWidth(Double.MAX_VALUE);
        chooser.setTooltip(new Tooltip("How this tab's text is turned into contents. Chosen here, it stays chosen for this tab"));
        HBox.setHgrow(chooser, Priority.ALWAYS);
        var choice = new HBox(8, profile, chooser);
        choice.setAlignment(Pos.CENTER_LEFT);
        why.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 10.5;");
        why.setText(chosen.isPresent() ? "chosen by you for this tab" : auto.isPresent() ? "picked by itself for this program" : "the default");
        names();
        chooser.valueProperty().addListener((ov, was, now) -> { if (!switching && now != null) choose(now); });
        var body = new StackPane(contents, form);
        VBox.setVgrow(body, Priority.ALWAYS);
        form.setVisible(false);
        var group = new ToggleGroup();
        var tabs = new HBox(2, switcher("Contents  F2", contents, body, group), switcher("Profile settings  F3", form, body, group));
        group.getToggles().getFirst().setSelected(true);
        group.selectedToggleProperty().addListener((ov, was, now) -> { if (now == null) was.setSelected(true); });
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            switch (e.getCode()) {
                case ESCAPE -> { tab.toggleToc(); e.consume(); }
                case F2 -> { group.getToggles().getFirst().setSelected(true); e.consume(); }
                case F3 -> { group.getToggles().getLast().setSelected(true); e.consume(); }
                default -> { }
            }
        });
        form.load(current);
        setSpacing(6);
        setPadding(new Insets(8, 6, 6, 8));
        setPrefWidth(340);
        setMinWidth(240);
        setMaxWidth(560);
        setStyle("-fx-background-color: " + Ui.shade(theme.background, -6) + "; -fx-border-color: " + Ui.shade(theme.background, 30) + "; -fx-border-width: 0 0 0 1;");
        getChildren().addAll(head, choice, why, tabs, body);
    }

    /** A tab-like toggle button that shows `page` and hides the other page of `body`. */
    ToggleButton switcher(String text, Node page, StackPane body, ToggleGroup group) {
        var b = new ToggleButton(text);
        b.setToggleGroup(group);
        b.setFocusTraversable(false);
        var on = "-fx-font-size: 11.5; -fx-padding: 3 10 3 10; -fx-background-radius: 4; -fx-font-weight: bold; -fx-background-color: " + Ui.shade(theme.background, 24) + "; -fx-text-fill: " + theme.foreground + ";";
        var off = "-fx-font-size: 11.5; -fx-padding: 3 10 3 10; -fx-background-radius: 4; -fx-background-color: transparent; -fx-text-fill: " + Ui.mix(theme.foreground, theme.background, 0.45) + ";";
        b.setStyle(off);
        b.selectedProperty().addListener((ov, was, now) -> {
            b.setStyle(now ? on : off);
            if (now) body.getChildren().forEach(c -> c.setVisible(c == page));
        });
        return b;
    }

    /** The profile names in the chooser, the current one selected. */
    void names() {
        switching = true;
        chooser.getItems().setAll(all.stream().map(p -> p.name).toList());
        chooser.setValue(current.name);
        switching = false;
    }

    /** The user picked a profile: it stays picked for this tab. */
    void choose(String name) {
        TocProfiles.named(all, name).ifPresent(p -> current = p);
        tab.tocProfile = current.name;
        why.setText("chosen by you for this tab");
        form.load(current);
        contents.matcher(TocMatcher.of(current));
    }

    /** The profile being edited, applied to the contents before it is saved. */
    void preview(TocProfile p) {
        var m = TocMatcher.of(p);
        contents.matcher(m);
        form.check(m.error);
    }

    /** Keeps the edited profile under its name (a new name makes a new profile). */
    void save() {
        var p = form.working.copy();
        if (p.name.isBlank()) { form.check("Give the profile a name first"); return; }
        var at = all.indexOf(TocProfiles.named(all, p.name).orElse(null));
        if (at >= 0) all.set(at, p); else all.add(p);
        TocProfiles.save(all);
        current = p;
        tab.tocProfile = p.name;
        why.setText("saved, and chosen for this tab");
        names();
    }

    /** Back to the saved version of the profile. */
    void revert() {
        form.load(current);
        contents.matcher(TocMatcher.of(current));
    }

    /** Removes the profile; claude-code, being built in, comes back as it was shipped. */
    void delete() {
        all.removeIf(p -> p.name.equals(current.name));
        TocProfiles.save(all);
        all = TocProfiles.load();
        current = TocProfiles.named(all, TocProfile.CLAUDE).orElseThrow();
        tab.tocProfile = current.name;
        why.setText("the default");
        names();
        form.load(current);
        contents.matcher(TocMatcher.of(current));
    }

    void start() { contents.start(); }

    void stop() { contents.stop(); }
}
