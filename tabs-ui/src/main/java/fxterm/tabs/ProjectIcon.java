package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.*;
import javafx.application.Platform;
import javafx.scene.image.Image;

/** The picture of the project a tab works in, shown beside its number, and of the workspace, org or project a label stands
 *  for. It comes from the nearest prp/proj.json at or above the folder, else the next one up, else the workspace's
 *  wsinfo.json: a file the json names (icon.relpath, beside it), else what the proj tool cached for its uuid in
 *  ~/littlejlib/proj/icons. Only local files are read, off the FX thread; with no picture at all the row draws a letter. */
public final class ProjectIcon {

    static final Path CACHE = Path.of(System.getProperty("user.home"), "littlejlib", "proj", "icons");
    static final ObjectMapper JSON = new ObjectMapper();
    /** Looked up again after this long, so an icon proj writes later appears without a restart. */
    static final long FRESH_MS = 60_000;
    /** Pixels loaded: the largest size drawn (32) on a screen scaled to 200%. */
    static final int SIZE = 64;

    /** What one folder shows: a picture (or null), and the name and colour of the letter that stands in for it. */
    record Found(Image image, String name, String colour, long at) { }

    static final Found NOTHING = new Found(null, null, null, 0);
    static final Map<String, Found> byFolder = new ConcurrentHashMap<>();
    private static final Set<String> reading = ConcurrentHashMap.newKeySet();
    /** Told on the FX thread when a picture has arrived. */
    static Runnable changed = () -> { };

    private static final List<String> COLOURS = List.of("#2b8a5a", "#c0622b", "#3b6fd6", "#9a4fc4", "#c2487a", "#1f8a9a", "#8a7a1f", "#5a6bd6");

    /** The picture for a tab's folder, or null. */
    static Image of(String cwd) {
        return find(cwd, false).image;
    }

    /** Of exactly this folder's own project or workspace: its picture, and the letter for when it has none. */
    static Found exactly(String folder) {
        return find(folder, true);
    }

    /** What is known now; what is missing or old is read in the background and shown when it arrives. */
    static Found find(String cwd) {
        return find(cwd, false);
    }

    private static Found find(String cwd, boolean exact) {
        if (cwd == null) return NOTHING;
        var key = (exact ? "=" : "") + cwd;
        var f = byFolder.getOrDefault(key, NOTHING);
        if (System.currentTimeMillis() - f.at > FRESH_MS && reading.add(key)) Thread.ofVirtual().start(() -> {
            try {
                var now = load(cwd, exact);
                var was = byFolder.put(key, now);
                if (was == null || was.image == null != (now.image == null) || !Objects.equals(was.name, now.name)) Platform.runLater(changed);
            } finally {
                reading.remove(key);
            }
        });
        return f;
    }

    static Found load(String cwd, boolean exact) {
        var now = System.currentTimeMillis();
        String name = null, uuid = null;
        var start = FolderGroups.folder(cwd, false);
        var home = Path.of(System.getProperty("user.home"));
        for (var d = start; d != null && !d.equals(home); d = exact ? null : d.getParent()) {
            var proj = d.resolve("prp").resolve("proj.json");
            var ws = d.resolve("wsinfo.json");
            var isWs = Files.isRegularFile(ws);
            for (var file : new Path[] {proj, ws}) {
                if (file == ws ? !isWs : !Files.isRegularFile(file)) continue;
                try {
                    var n = JSON.readTree(file.toFile());
                    // the letter is the nearest project's; a workspace names it only when there is no project
                    if (name == null) { name = n.path("name").asText(null); uuid = n.path("uuid").asText(null); }
                    // a project without a picture keeps its letter rather than wear the workspace's
                    if (file == ws && uuid != null && !uuid.equals(n.path("uuid").asText(null))) continue;
                    var image = image(n, file, d);
                    if (image != null) return new Found(image, name, colour(uuid, name), now);
                } catch (IOException | RuntimeException e) {
                    System.err.println("fxterm-tabs: " + file + " unreadable: " + e);
                }
            }
            if (isWs) break;
        }
        if (name == null && !exact && start != null && start.getFileName() != null && !start.equals(home)) name = start.getFileName().toString();
        return new Found(null, name, colour(uuid, name), now);
    }

    private static Image image(JsonNode n, Path json, Path folder) {
        var icon = n.path("icon");
        // an object {relpath: beside the json}; before that a text: a path beside the project's folder
        var rel = icon.isObject() ? icon.path("relpath").asText("") : icon.asText("");
        if (!rel.isBlank() && !rel.contains("://")) {
            var f = (icon.isObject() ? json.getParent() : folder).resolve(rel).normalize();
            if (load(f) instanceof Image i) return i;
        }
        var uuid = n.path("uuid").asText("");
        if (!uuid.matches("[A-Za-z0-9_-]+")) return null;
        return load(CACHE.resolve(uuid + ".png")) instanceof Image i ? i : load(CACHE.resolve(uuid.toLowerCase(Locale.ROOT) + ".png"));
    }

    private static Image load(Path file) {
        if (!Files.isReadable(file)) return null;
        var i = new Image(file.toUri().toString(), SIZE, SIZE, true, true);
        return i.isError() ? null : i;
    }

    private static String colour(String uuid, String name) {
        return name == null ? null : COLOURS.get(Math.floorMod((uuid != null ? uuid : name).hashCode(), COLOURS.size()));
    }

    private ProjectIcon() { }
}
