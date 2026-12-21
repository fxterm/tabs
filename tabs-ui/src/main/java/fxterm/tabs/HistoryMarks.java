package fxterm.tabs;

import module java.base;
import javafx.scene.control.*;

/** What History adds for the sessions work: which entries are open now (awake or asleep), which were alive in the last
 *  run, a filter and a sort over them, and "every save" (otherwise only the newest entry of a claude session is shown). */
final class HistoryMarks {

    final ChoiceBox<String> filter = new ChoiceBox<>(javafx.collections.FXCollections.observableArrayList(
            "All entries", "Open now", "Not open", "Alive last session"));
    final ChoiceBox<String> sort = new ChoiceBox<>(javafx.collections.FXCollections.observableArrayList("Last active", "Name", "Folder"));
    final CheckBox every = new CheckBox("every save");
    /** Rebuilt on the FX thread each time the list is filtered; only read after that. */
    volatile SessionIndex index = new SessionIndex();
    /** Keys (SessionIndex.key) of the tabs of the last run; read from disk off the FX thread when History opens. */
    volatile Set<String> lastRun = Set.of();

    HistoryMarks() {
        filter.setValue("All entries");
        sort.setValue("Last active");
        // the box of a check box is light unless said: dark here, as the rest of the pane
        var css = ".check-box .box { -fx-background-color: rgba(128,128,128,0.35); -fx-background-radius: 3; } .check-box .mark { -fx-background-color: transparent; } .check-box:selected .mark { -fx-background-color: #e8e8e8; }";
        every.getStylesheets().add("data:text/css;base64," + Base64.getEncoder().encodeToString(css.getBytes(StandardCharsets.UTF_8)));
        every.setTooltip(new Tooltip("Show every save of a claude session, not only the newest"));
    }

    void load(TabsApp app, Runnable then) {
        var dir = RunLog.dir(app.options);
        var own = app.runs == null ? "" : app.runs.name;
        Thread.ofPlatform().daemon().start(() -> {
            var last = RunLog.last(RunLog.read(dir, own));
            lastRun = last == null ? Set.of() : last.tabs.stream().map(i -> SessionIndex.key(i.tab)).collect(Collectors.toSet());
            javafx.application.Platform.runLater(then);
        });
    }

    SessionIndex.State state(History.Entry e) {
        return index.state(e.asSaved());
    }

    boolean aliveLast(History.Entry e) {
        return lastRun.contains(SessionIndex.key(e.asSaved()));
    }

    /** Settings read on the FX thread, applied on the filtering thread. */
    record Choice(String filter, String sort, boolean every) { }

    Choice choice() {
        return new Choice(filter.getValue(), sort.getValue(), every.isSelected());
    }

    List<History.Entry> apply(List<History.Entry> newestFirst, Choice c) {
        var seen = new HashSet<String>();
        var out = new ArrayList<History.Entry>();
        for (var e : newestFirst) {
            if (!c.every() && e.claude() && !seen.add(e.claudeSessionId)) continue;
            switch (c.filter()) {
                case "Open now" -> { if (state(e) == SessionIndex.State.NOT_OPEN) continue; }
                case "Not open" -> { if (state(e) != SessionIndex.State.NOT_OPEN) continue; }
                case "Alive last session" -> { if (!aliveLast(e)) continue; }
                default -> { }
            }
            out.add(e);
        }
        switch (c.sort()) {
            case "Name" -> out.sort(Comparator.comparing((History.Entry e) -> String.valueOf(e.shown()).toLowerCase(Locale.ROOT)));
            case "Folder" -> out.sort(Comparator.comparing((History.Entry e) -> String.valueOf(e.cwd).toLowerCase(Locale.ROOT)));
            default -> { }
        }
        return out;
    }
}
