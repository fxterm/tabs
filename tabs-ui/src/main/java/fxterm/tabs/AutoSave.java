package fxterm.tabs;

import module java.base;
import javafx.application.Platform;

/** Writes the session file while Tabs runs, not only when it quits: after a crash or a Windows restart the next start brings
 *  back the tabs and groups as they were minutes ago, all asleep. The file the run started from is kept as session.previous.json. */
final class AutoSave {

    static final long EVERY_MS = Long.getLong("fxterm.autosave.ms", 180_000L);

    private final TabsApp app;
    private byte[] last = {};
    private boolean kept, closed;

    AutoSave(TabsApp app) {
        this.app = app;
    }

    void start() {
        Thread.ofPlatform().daemon().name("auto-save").start(() -> {
            while (true) {
                try { Thread.sleep(EVERY_MS); } catch (InterruptedException e) { return; }
                try { save(); } catch (RuntimeException e) { System.err.println("fxterm-tabs: auto save: " + e); }
            }
        });
    }

    /** One tab as the FX thread saw it: which window, and whether it was the shown one. */
    private record Seen(TerminalTab tab, int window, boolean selected) { }

    private void save() {
        var rows = new CompletableFuture<List<Seen>>();
        Platform.runLater(() -> {
            var out = new ArrayList<Seen>();
            for (var i = 0; i < app.windows.size(); i++) for (var t : app.windows.get(i).tabs) out.add(new Seen(t, i, t == app.windows.get(i).selected()));
            rows.complete(out);
        });
        List<Seen> seen;
        try {
            seen = rows.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            return;
        }
        var saved = new ArrayList<SavedTab>();
        for (var x : seen) {
            // no list of command lines: that is a slow call, and a claude's flags are known from when it started
            var s = x.tab.separator ? x.tab.snapshot(Map.of()) : x.tab.quickSave();
            if (s == null) continue;
            s.window = x.window;
            s.selected = x.selected;
            saved.add(s);
        }
        write(saved);
    }

    private synchronized void write(List<SavedTab> saved) {
        if (closed || saved.stream().allMatch(s -> s.separator)) return;
        try {
            // when it was saved is not a change worth a write
            var now = MessageDigest.getInstance("SHA-256").digest(SessionStore.JSON.writeValueAsString(saved).replaceAll("\"savedAt\" : \\d+", "").getBytes(StandardCharsets.UTF_8));
            if (Arrays.equals(now, last)) return;
            if (!kept && Files.exists(app.store.file))
                Files.copy(app.store.file, app.store.file.resolveSibling(app.store.file.getFileName().toString().replace(".json", "") + ".previous.json"), StandardCopyOption.REPLACE_EXISTING);
            kept = true;
            app.store.save(saved);
            last = now;
        } catch (IOException | NoSuchAlgorithmException e) {
            System.err.println("fxterm-tabs: auto save: " + e);
        }
    }

    /** Tabs is quitting and saves everything itself: nothing older may be written after that. */
    synchronized void close() {
        closed = true;
    }
}
