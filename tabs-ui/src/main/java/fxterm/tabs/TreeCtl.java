package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.*;
import javafx.application.Platform;

/** The control commands about groups: tree, place, organize, level, close-empty-groups, setting, and moving into a group. */
final class TreeCtl {

    static final String HELP = """
            Groups (a group is named by its label or by its way down: group="code/org/repo"; ids of labels come from list or tree)
              tree [window=]                         the groups inside each other: {label,id,level,folder,tabs,asleep,groups:[...]}
              new dir= [group=<label or way>]        without group=, a folder inside a workspace (wsinfo.json) opens in its own group,
                                                     workspace > org > repo, made if missing; a folder outside goes by from=, else to the end
              place id= [dir=<folder>]               put a tab in the group of its folder (or of this one, remembered for it)
              move id= group=<label or way>          to the end of that group, made if missing; a label takes its group along, inside that one
              organize [window=] [dry=true] [ask=true]  every tab to the group of its folder. Tabs whose folder does not tell are answered
                                                     in `unsure`; they go where their title says, else stay. dry changes nothing; ask opens the question
              level id=<label> by=1|-1               one level in or out, its inner groups along
              close-group id=<label> [tabs=true]     remove a label (its tabs stay), or close its tabs too
              close-empty-groups [window=] [dry=true]  remove every label that holds no tab at any depth
              setting name= [value=]                 read or change: placeByFolder, followFolder (true|false), emptyGroups (ask|close|keep)
            """;

    /** True when the request was one of these and is answered in `out`. On the FX thread. */
    static boolean run(TabsApp app, JsonNode r, ObjectNode out) {
        switch (r.path("cmd").asText()) {
            case "tree" -> {
                var windows = out.putArray("windows");
                for (var w : r.has("window") ? List.of(Control.window(app, r)) : app.windows)
                    windows.addObject().put("index", app.windows.indexOf(w)).put("name", w.windowLabel()).set("groups", tree(w));
            }
            case "place" -> {
                var t = real(app, r);
                if (r.hasNonNull("dir")) t.place = r.get("dir").asText();
                Placement.toItsPlace(t.owner, t);
                out.put("group", Groups.way(t.owner, t.owner.headOf(t)));
            }
            case "level" -> {
                var h = label(app, r);
                var by = r.path("by").asInt(0);
                if (by != 1 && by != -1) throw new IllegalArgumentException("by=1 (in) or by=-1 (out)");
                if (by == 1 && h.level >= h.owner.deepest(h) || by == -1 && h.level == 0) throw new IllegalArgumentException("no level that way");
                h.owner.shift(h, by);
                out.put("level", h.level);
            }
            case "close-group" -> {
                var h = label(app, r);
                var w = h.owner;
                var inside = w.group(h);
                if (r.path("tabs").asBoolean(false)) {
                    inside.stream().filter(x -> !x.separator).toList().forEach(w::close);
                    inside.stream().filter(x -> x.separator).forEach(w::drop);
                } else {
                    w.promoteInside(h);
                    w.drop(h);
                }
                w.fixLevels();
                w.refresh();
            }
            case "close-empty-groups" -> {
                var labels = out.putArray("labels");
                for (var w : r.has("window") ? List.of(Control.window(app, r)) : List.copyOf(app.windows)) {
                    var empty = EmptyGroups.of(w);
                    empty.forEach(h -> labels.add(Groups.way(w, h)));
                    if (!r.path("dry").asBoolean(false)) EmptyGroups.close(w, empty);
                }
            }
            case "setting" -> setting(r, out);
            // for tests: the colours, opened for a tab or a label, pictured, given keys
            case "colours" -> {
                var t = Control.tab(app, r);
                ColourPicker.show(t.owner, "Colour", t.color.get(), hex -> { if (t.separator) t.owner.colourGroup(t, hex); else t.owner.sidebar.recolour(t, hex); });
            }
            case "colours-shot" -> Snapshot.write(ColourPicker.open.stage.getScene(), Control.need(r, "file"));
            case "colours-key" -> TestHooks.pressKeys(ColourPicker.open.stage.getScene(), Control.need(r, "spec"));
            case "colours-type" -> { ColourPicker.open.field.requestFocus(); ColourPicker.open.field.setText(Control.need(r, "text")); }
            // for tests: the question of organize ask=true, pictured or answered
            case "organize-shot" -> Snapshot.write(OrganizeDialog.open.stage.getScene(), Control.need(r, "file"));
            case "organize-key" -> TestHooks.pressKeys(OrganizeDialog.open.stage.getScene(), Control.need(r, "spec"));
            default -> { return false; }
        }
        return true;
    }

    /** `move id= group=`: a tab to the end of a group, a label's whole group inside it. */
    static void into(TabsApp app, JsonNode r, ObjectNode out) {
        var t = Control.tab(app, r);
        var name = Control.need(r, "group");
        var w = r.has("window") ? Control.window(app, r) : Groups.named(t.owner, name) != null ? t.owner
                : app.windows.stream().filter(x -> Groups.named(x, name) != null).findFirst().orElse(t.owner);
        var up = Groups.namedOrMade(w, name);
        if (t.separator) Groups.into(w, up, t);
        else {
            Placement.into(w, up, t);
            t.byHand = true;
        }
        out.put("group", Groups.way(w, up));
    }

    /** Reads the disk first, so it runs on the request's own thread, not on the FX thread. */
    static ObjectNode organize(TabsApp app, JsonNode r) {
        var out = Control.JSON.createObjectNode();
        try {
            var w = on(() -> Control.window(app, r));
            if (r.path("ask").asBoolean(false)) {
                on(() -> { Organizer.ask(w); return 0; });
                return out.put("ok", true);
            }
            var plan = on(() -> Organizer.look(w)).get(20, TimeUnit.SECONDS);
            return on(() -> {
                out.put("ok", true).put("sure", plan.sure().size());
                var unsure = out.putArray("unsure");
                for (var d : plan.doubts()) {
                    var n = unsure.addObject().put("id", d.tab().id).put("title", d.tab().shown()).put("folder", d.tab().where());
                    d.choices().forEach(c -> n.withArray("choices").add(c.text()));
                }
                if (r.path("dry").asBoolean(false)) {
                    var would = out.putArray("would");
                    plan.sure().forEach((t, way) -> would.addObject().put("id", t.id).put("title", t.shown()).put("group", Organizer.text(way)));
                } else Organizer.apply(w, plan, Map.of());
                return out;
            });
        } catch (Exception e) {
            var why = e instanceof ExecutionException x && x.getCause() != null ? x.getCause() : e;
            return Control.JSON.createObjectNode().put("ok", false).put("error", String.valueOf(why.getMessage()));
        }
    }

    private static <T> T on(Callable<T> what) throws Exception {
        var f = new FutureTask<>(what);
        Platform.runLater(f);
        return f.get(15, TimeUnit.SECONDS);
    }

    private static ArrayNode tree(TabsWindow w) {
        var top = Control.JSON.createArrayNode();
        var made = new HashMap<TerminalTab, ObjectNode>();
        for (var h : w.tabs) {
            if (!h.separator) continue;
            var up = w.headOf(h);
            var n = (up == null ? top : made.get(up).withArray("groups")).addObject().put("label", h.shown()).put("id", h.id).put("level", h.level)
                    .put("folder", h.folder).put("tabs", w.tabCount(h)).put("asleep", w.asleepIn(h)[0]);
            made.put(h, n);
        }
        return top;
    }

    private static void setting(JsonNode r, ObjectNode out) {
        var name = Control.need(r, "name");
        var s = Settings.cur;
        var value = r.path("value").asText(null);
        switch (name) {
            case "placeByFolder" -> { if (value != null) s.placeByFolder = Boolean.parseBoolean(value); out.put("value", s.placeByFolder); }
            case "followFolder" -> { if (value != null) s.followFolder = Boolean.parseBoolean(value); out.put("value", s.followFolder); }
            case "emptyGroups" -> {
                if (value != null && !Set.of("ask", "close", "keep").contains(value)) throw new IllegalArgumentException("value=ask, close or keep");
                if (value != null) s.emptyGroups = value;
                out.put("value", s.emptyGroups);
            }
            default -> throw new IllegalArgumentException("no setting " + name + " (placeByFolder, followFolder, emptyGroups)");
        }
        if (value != null) Settings.save();
    }

    private static TerminalTab real(TabsApp app, JsonNode r) {
        var t = Control.tab(app, r);
        if (t.separator) throw new IllegalArgumentException(t.id + " is a group label, not a tab");
        return t;
    }

    private static TerminalTab label(TabsApp app, JsonNode r) {
        var t = Control.tab(app, r);
        if (!t.separator) throw new IllegalArgumentException("tab " + t.id + " is not a group label");
        return t;
    }

    private TreeCtl() { }
}
