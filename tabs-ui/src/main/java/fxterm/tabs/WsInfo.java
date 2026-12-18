package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;

/** Reads what the two-level grouping needs from disk: a workspace's wsinfo.json and a project's prp/proj.json. A folder
 *  may be on a network drive that is slow or gone, so read() runs off the FX thread, gives up after a while and keeps
 *  every answer for a minute. A folder it could not read counts as neither workspace nor project. */
final class WsInfo implements TwoLevels.Reader {

    static final long FRESH_MS = 60_000, WAIT_MS = 6_000;

    /** What one folder is: each null when it is not. */
    record Found(String workspace, String project, long at) { }

    private static final Map<Path, Found> cache = new ConcurrentHashMap<>();

    /** Reads every folder of these tabs and every folder above each, waiting at most WAIT_MS in all. Blocks: never on the
     *  FX thread. The reader answers from what was read, and never touches the disk itself. */
    static TwoLevels.Reader read(List<String> wheres) {
        var folders = new LinkedHashSet<Path>();
        for (var w : wheres) for (var f = FolderGroups.folder(w, false); f != null; f = f.getParent()) folders.add(f);
        var now = System.currentTimeMillis();
        folders.removeIf(f -> cache.get(f) instanceof Found k && now - k.at < FRESH_MS);
        // a thread for each: on a network drive every file asked for is a round trip, and one that hangs holds up no other
        var threads = folders.stream().map(f -> Thread.ofPlatform().daemon().name("wsinfo").start(() -> cache.put(f, load(f)))).toList();
        var end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        try {
            for (var t : threads) t.join(Duration.ofNanos(Math.max(1, end - System.nanoTime())));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new WsInfo();
    }

    private static Found load(Path folder) {
        var ws = json(folder.resolve("wsinfo.json"));
        var proj = json(folder.resolve("prp").resolve("proj.json"));
        return new Found(ws == null ? null : text(ws, "name", text(ws, "shortName", "")),
                proj == null ? null : text(proj, "longName", null), System.currentTimeMillis());
    }

    /** The file's content; an empty object when it is there but unreadable; null when it is not there. */
    private static JsonNode json(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try {
            return ProjectIcon.JSON.readTree(file.toFile());
        } catch (IOException | RuntimeException e) {
            System.err.println("fxterm-tabs: " + file + " unreadable: " + e);
            return ProjectIcon.JSON.createObjectNode();
        }
    }

    private static String text(JsonNode n, String field, String otherwise) {
        var s = n.path(field).asText("");
        return s.isBlank() ? otherwise : s;
    }

    @Override
    public String workspace(Path folder) {
        var f = cache.get(folder);
        return f == null ? null : f.workspace;
    }

    @Override
    public String project(Path folder) {
        var f = cache.get(folder);
        return f == null ? null : f.project;
    }
}
