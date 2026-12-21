package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.*;
import javafx.application.Platform;

/** What was alive while Tabs ran, kept on disk as it goes: runs/&lt;start time&gt;.json (beside the --state file in a test),
 *  rewritten about once a minute, only when something changed or five minutes passed, and once more at quit. The session
 *  file is written only at quit, so after a crash or a Windows restart this file is what shows the tabs that were open.
 *  A tab stays in its run from the moment it was seen awake until it is closed (a hibernated one keeps its last-active time).
 *  The newest 20 files are kept. All disk and process work happens off the FX thread. */
final class RunLog {

    /** One tab of a run: its saved form without text, the names of its groups (outermost first), when it was last active. */
    public static final class Item {
        public SavedTab tab;
        public List<String> groups = new ArrayList<>();
        public long lastActive;
        public boolean asleep;
    }

    /** One run of Tabs, as a file. `file` and `own` are not stored. */
    public static final class Run {
        public long started, lastSeen;
        public List<Item> tabs = new ArrayList<>();
        @JsonIgnore public String file;
        @JsonIgnore public boolean own;
    }

    static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss-SSS").withZone(ZoneId.systemDefault());
    static final int KEEP = 20;
    static final long FIVE_MINUTES = 5 * 60_000L;

    /** Where the files live: beside the --state file in a test, else ~/fxterm/tabs/runs. */
    static Path dir(Options o) {
        return o.state != null ? Path.of(o.state + ".runs") : Home.of("runs");
    }

    /** What the FX thread hands over for one tab. */
    private record Seen(TerminalTab tab, List<String> groups, long version, boolean live) { }

    final Path dir;
    final Supplier<List<TabsWindow>> windows;
    final long started = System.currentTimeMillis();
    final String name = NAME.format(Instant.ofEpochMilli(started)) + ".json";
    final long periodMs = Long.getLong("fxterm.runlog.ms", 60_000L);
    final Map<String, Item> items = new LinkedHashMap<>();
    /** Per tab id: the version counter last seen and when it was seen to change. */
    final Map<String, long[]> versions = new HashMap<>();
    String lastJson = "";
    long lastWritten;

    RunLog(Options o, Supplier<List<TabsWindow>> windows) {
        this.dir = dir(o);
        this.windows = windows;
    }

    void start() {
        Thread.ofPlatform().daemon().name("run-log").start(() -> {
            try { Thread.sleep(Math.min(periodMs, 3_000)); } catch (InterruptedException e) { return; }
            while (true) {
                try { tick(); } catch (RuntimeException e) { System.err.println("fxterm-tabs: run log: " + e); }
                try { Thread.sleep(periodMs); } catch (InterruptedException e) { return; }
            }
        });
    }

    /** One look at every tab, then the file if it changed. Call it off the FX thread (quit does, in its own thread). */
    synchronized void tick() {
        var snapshot = new CompletableFuture<List<Seen>>();
        Platform.runLater(() -> snapshot.complete(collect()));
        List<Seen> seen;
        try {
            seen = snapshot.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            return;
        }
        var now = System.currentTimeMillis();
        var present = new HashSet<String>();
        for (var s : seen) {
            var t = s.tab();
            present.add(t.id);
            if (!s.live()) {
                var item = items.get(t.id);
                if (item != null) { item.asleep = true; item.groups = s.groups(); }
                continue;
            }
            var v = versions.computeIfAbsent(t.id, k -> new long[] {s.version(), now});
            if (v[0] != s.version()) { v[0] = s.version(); v[1] = now; }
            var saved = t.quickSave(false);
            if (saved == null) continue;
            var claudeAt = t.local() ? ClaudeProbe.of(t.connector.process.pid()).map(c -> c.statusUpdatedAt).orElse(0L) : 0L;
            var item = new Item();
            item.tab = saved;
            item.groups = s.groups();
            item.lastActive = Math.max(v[1], claudeAt < 100_000_000_000L ? claudeAt * 1000 : claudeAt);
            items.put(t.id, item);
        }
        items.keySet().retainAll(present);
        versions.keySet().retainAll(present);
        write(now);
    }

    /** On the FX thread: the tabs of every window, with their group names. */
    List<Seen> collect() {
        var out = new ArrayList<Seen>();
        for (var w : windows.get()) for (var t : w.tabs) {
            if (t.separator || t.remote != null) continue;
            var groups = new ArrayList<String>();
            for (var h : w.heads(t)) groups.addFirst(h.shown());
            out.add(new Seen(t, groups, t.version.get(), t.live()));
        }
        return out;
    }

    private void write(long now) {
        if (items.isEmpty() && lastWritten == 0) return;
        try {
            var body = JSON.writeValueAsString(items.values());
            if (body.equals(lastJson) && now - lastWritten < FIVE_MINUTES) return;
            var run = new Run();
            run.started = started;
            run.lastSeen = now;
            run.tabs = new ArrayList<>(items.values());
            Files.createDirectories(dir);
            var file = dir.resolve(name);
            var tmp = dir.resolve(name + ".tmp");
            JSON.writeValue(tmp.toFile(), run);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            if (lastWritten == 0) trim();
            lastJson = body;
            lastWritten = now;
        } catch (IOException e) {
            System.err.println("fxterm-tabs: run log not written: " + e);
        }
    }

    private void trim() {
        try (var files = Files.list(dir)) {
            var old = files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted(Comparator.reverseOrder()).skip(KEEP).toList();
            for (var p : old) Files.deleteIfExists(p);
        } catch (IOException ignored) { }
    }

    /** Every run on disk, newest first; this process's own is marked. A broken file is skipped. */
    List<Run> runs() {
        return read(dir, name);
    }

    static List<Run> read(Path dir, String own) {
        if (!Files.isDirectory(dir)) return List.of();
        var out = new ArrayList<Run>();
        try (var files = Files.list(dir)) {
            for (var p : files.filter(x -> x.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    var r = JSON.readValue(p.toFile(), Run.class);
                    r.file = p.getFileName().toString();
                    r.own = r.file.equals(own);
                    out.add(r);
                } catch (IOException ignored) { }
            }
        } catch (IOException ignored) { }
        out.sort(Comparator.comparingLong((Run r) -> r.started).reversed());
        return out;
    }

    /** The last run: the newest that is not this process's own and had at least one tab. Null when there is none. */
    static Run last(List<Run> runs) {
        return runs.stream().filter(r -> !r.own && !r.tabs.isEmpty()).findFirst().orElse(null);
    }
}
