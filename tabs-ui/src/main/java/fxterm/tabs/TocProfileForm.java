package fxterm.tabs;

import module java.base;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** PRP 27: the Profile tab of the panel: the fields of one TocProfile. A change applies to the Contents tab at once (and a pattern that
 *  does not compile is named, never breaks it); Save keeps it under the name in the Name field, so a new name makes a new profile. */
final class TocProfileForm extends VBox {

    final TocPane pane;
    final Map<TextField, Function<TocProfile, String>> reads = new LinkedHashMap<>();
    final CheckBox auto = new CheckBox("Pick this profile by itself when the contents open");
    final Label status = new Label();
    final String fg, dim;
    TocProfile working = new TocProfile();
    String error, found = "";
    boolean loading;

    TocProfileForm(TocPane pane, TabbyTheme theme) {
        this.pane = pane;
        fg = theme.foreground;
        dim = Ui.mix(theme.foreground, theme.background, 0.45);
        setSpacing(3);
        var help = new Label("Each line of the tab's text is tested against these regular expressions (Java syntax, the same on Windows, Linux and Mac). "
                + "Group 1, when a pattern has one, is the text shown in the contents; otherwise the whole match.");
        help.setWrapText(true);
        help.setStyle("-fx-text-fill: " + dim + "; -fx-font-size: 11;");
        getChildren().add(help);
        row("Name", "Saving under another name makes a new profile", p -> p.name, (p, s) -> p.name = s);
        row("Your lines", "A line that starts something you typed, shown in bold. Claude Code: ^❯ +(.+)$", p -> p.userRegex, (p, s) -> p.userRegex = s);
        row("   but not right under a line matching", "Skips it when the line above matches. Claude Code's input box is a ❯ line under a ─ rule: ^─", p -> p.userNotAfter, (p, s) -> p.userNotAfter = s);
        row("Replies", "A line that starts a reply of the program's. Claude Code: ^[●⏺] +(.+)$", p -> p.aiRegex, (p, s) -> p.aiRegex = s);
        row("   but not when its text matches", "Skips tool calls such as Bash(...): ^[\\w.:-]+\\(", p -> p.aiIgnore, (p, s) -> p.aiIgnore = s);
        row("First characters (speed)", "Only lines starting with one of these characters are tested. Empty tests every line, slower on a long history", p -> p.firstChars, (p, s) -> p.firstChars = s);
        row("Program (regex)", "Tested, ignoring case, against the tab's start command and the command of each process running in it, with \\ read as /. "
                + "Windows gives a running process's program path only, Linux and Mac give its arguments too", p -> p.command, (p, s) -> p.command = s);
        auto.setStyle("-fx-text-fill: " + fg + "; -fx-font-size: 11;");
        auto.setOnAction(e -> { if (!loading) working.auto = auto.isSelected(); });
        auto.setTooltip(new Tooltip("When the contents open, the first profile that picks itself and whose Program pattern matches the tab is used, unless you chose one in that tab"));
        var buttons = new HBox(8, button("Save", pane::save), button("Revert", pane::revert), button("Delete", pane::delete));
        status.setWrapText(true);
        status.setStyle("-fx-font-size: 11;");
        VBox.setMargin(auto, new Insets(6, 0, 0, 0));
        VBox.setMargin(buttons, new Insets(6, 0, 0, 0));
        getChildren().addAll(auto, buttons, status);
    }

    void row(String label, String tip, Function<TocProfile, String> read, BiConsumer<TocProfile, String> write) {
        var l = new Label(label);
        l.setStyle("-fx-text-fill: " + fg + "; -fx-font-size: 11.5;");
        var f = new TextField();
        f.setTooltip(new Tooltip(tip));
        f.setPromptText(tip.length() > 60 ? tip.substring(0, 57) + "…" : tip);
        f.textProperty().addListener((ov, was, now) -> { if (!loading) { write.accept(working, now); pane.preview(working); } });
        reads.put(f, read);
        VBox.setMargin(l, new Insets(4, 0, 0, 0));
        getChildren().addAll(l, f);
    }

    Button button(String text, Runnable action) {
        var b = new Button(text);
        b.setOnAction(e -> action.run());
        b.setStyle("-fx-font-size: 11; -fx-padding: 2 10 2 10; -fx-background-color: " + Ui.shade(pane.theme.background, 22) + "; -fx-text-fill: " + fg + ";");
        return b;
    }

    /** Shows `p` for editing (a copy, so nothing changes until Save). */
    void load(TocProfile p) {
        loading = true;
        working = p.copy();
        reads.forEach((f, read) -> f.setText(read.apply(working)));
        auto.setSelected(working.auto);
        loading = false;
        check(TocMatcher.of(working).error);
    }

    /** The result of compiling the patterns as they are now: null, or what is wrong. */
    void check(String error) {
        this.error = error;
        show();
    }

    /** What the profile finds in this tab, after each read. */
    void found(List<Turn> turns) {
        var mine = turns.stream().filter(Turn::user).count();
        found = mine + " of yours, " + (turns.size() - mine) + " replies found in this tab";
        show();
    }

    void show() {
        status.setText(error != null ? error : found.isEmpty() ? "✓ the patterns are valid" : "✓ " + found);
        status.setStyle("-fx-font-size: 11; -fx-text-fill: " + (error != null ? "#e06c75" : dim) + ";");
    }
}
