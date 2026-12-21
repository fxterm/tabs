package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

/** The `ctl` commands of the sessions view: runs, last-session, restore, stale, close-stale. Called on the FX thread by
 *  Control.run, which holds the one `case` line. The run files are small (20 at most), so they are read here. */
final class SessionCtl {

    static void run(TabsApp app, JsonNode r, ObjectNode out) {
        switch (r.path("cmd").asText()) {
            case "runs" -> {
                var arr = out.putArray("runs");
                for (var x : runs(app)) arr.addObject().put("run", x.file).put("started", x.started).put("lastSeen", x.lastSeen)
                        .put("tabs", x.tabs.size()).put("own", x.own);
            }
            case "last-session" -> {
                var run = pick(app, r.path("run").asText(null));
                out.put("run", run == null ? null : run.file);
                var arr = out.putArray("tabs");
                if (run != null) {
                    out.put("started", run.started).put("lastSeen", run.lastSeen);
                    var index = SessionIndex.of(app);
                    var rows = rows(run);
                    for (var i = 0; i < rows.size(); i++) {
                        var x = rows.get(i);
                        var n = arr.addObject().put("index", i).put("name", x.name()).put("folder", x.saved.cwd).put("lastActive", x.at)
                                .put("kind", x.kind()).put("state", index.state(x.saved).text);
                        n.put("session", x.saved.claudeSessionId);
                        var g = n.putArray("groups");
                        x.groups.forEach(g::add);
                    }
                }
            }
            case "restore" -> restore(app, r, out);
            case "stale" -> {
                var arr = out.putArray("tabs");
                var days = r.path("days").asInt(7);
                for (var t : StaleTabs.asleep(app, days)) describe(arr.addObject(), app, t);
            }
            case "close-stale" -> {
                var days = r.path("days").asInt(-1);
                if (days < 0) throw new IllegalArgumentException("missing days=");
                var all = StaleTabs.asleep(app, days);
                var which = StaleTabs.closable(all);
                var arr = out.putArray("closed");
                for (var t : which) describe(arr.addObject(), app, t);
                out.put("kept", all.size() - which.size()).put("dry", r.path("dry").asBoolean(false));
                if (!r.path("dry").asBoolean(false)) StaleTabs.close(which);
            }
            default -> throw new IllegalArgumentException("unknown sessions command");
        }
    }

    static void describe(ObjectNode n, TabsApp app, TerminalTab t) {
        n.put("id", t.id).put("window", app.windows.indexOf(t.owner)).put("title", t.shown()).put("folder", t.where())
                .put("pinned", t.pinned).put("asleepMs", System.currentTimeMillis() - t.sleeping.savedAt);
    }

    static List<RunLog.Run> runs(TabsApp app) {
        return RunLog.read(RunLog.dir(app.options), app.runs == null ? "" : app.runs.name);
    }

    static RunLog.Run pick(TabsApp app, String file) {
        var all = runs(app);
        return file == null ? RunLog.last(all) : all.stream().filter(x -> x.file.equals(file)).findFirst().orElseThrow(() -> new IllegalArgumentException("no run " + file));
    }

    /** The rows of a run as the view lists them: last alive first. */
    static List<SessionRow> rows(RunLog.Run run) {
        var rows = new ArrayList<SessionRow>();
        for (var i : run.tabs) rows.add(new SessionRow(i.tab, i.groups, i.lastActive, null));
        rows.sort(Comparator.comparingLong((SessionRow x) -> x.at).reversed());
        return rows;
    }

    /** restore session=<claude id> (from the last session, else History), or index=<n of last-session>. Shown tab stays shown. */
    static void restore(TabsApp app, JsonNode r, ObjectNode out) {
        SavedTab saved = null;
        if (r.has("index")) {
            var run = pick(app, r.path("run").asText(null));
            var rows = run == null ? List.<SessionRow>of() : rows(run);
            var i = r.path("index").asInt();
            if (i < 0 || i >= rows.size()) throw new IllegalArgumentException("no row " + i + " in the last session (" + rows.size() + " rows)");
            saved = rows.get(i).saved;
        } else if (r.hasNonNull("session")) {
            var id = r.get("session").asText();
            var run = pick(app, null);
            if (run != null) saved = run.tabs.stream().map(x -> x.tab).filter(s -> id.equals(s.claudeSessionId)).findFirst().orElse(null);
            if (saved == null) saved = app.history.load().stream().filter(e -> id.equals(e.claudeSessionId)).findFirst().map(History.Entry::asSaved).orElse(null);
            if (saved == null) throw new IllegalArgumentException("no session " + id + " in the last run or in History");
        } else {
            throw new IllegalArgumentException("restore needs session=<claude session id> or index=<n>");
        }
        var win = Control.window(app, r);
        var t = SessionRestore.one(win, SessionIndex.of(app), saved);
        out.put("restored", t != null);
        if (t != null) out.put("id", t.id);
        out.put("state", SessionIndex.of(app).state(saved).text);
    }

    private SessionCtl() { }
}
