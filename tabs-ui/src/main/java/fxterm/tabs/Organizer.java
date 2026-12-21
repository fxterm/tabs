package fxterm.tabs;

import module java.base;
import fxterm.tabs.FolderTree.Node;
import javafx.application.Platform;

/** "Organize all tabs": every tab of the window goes under the labels of its folder (workspace, org, project). A tab whose
 *  folder says nothing (a claude started in the home folder, or at the workspace's root) is a doubt: its title may name a
 *  project, else it stays where it is; the user is asked about those, a script gets the default. Undo puts all of it back. */
final class Organizer {

    /** One place a doubtful tab may go: what the user reads, the way down, and the folder to remember for it (null: none). */
    record Choice(String text, List<Node> way, String place) {
        @Override
        public String toString() { return text; }
    }

    /** A tab that needs a word, with its choices; the first is the one taken when nobody is asked. */
    record Doubt(TerminalTab tab, List<Choice> choices) { }

    /** The whole plan: the way of every sure tab, and the doubts. */
    record Plan(Map<TerminalTab, List<Node>> sure, List<Doubt> doubts) { }

    /** From the menu: at once when every tab's place is sure, else after the user has answered for the others. */
    static void ask(TabsWindow w) {
        look(w).thenAccept(plan -> {
            if (plan.doubts.isEmpty()) apply(w, plan, Map.of());
            else new OrganizeDialog(w, plan).show();
        });
    }

    /** Reads what the folders are off the FX thread; the plan arrives on the FX thread. */
    static CompletableFuture<Plan> look(TabsWindow w) {
        var done = new CompletableFuture<Plan>();
        var wheres = w.realTabs().stream().map(TabsWindow::place).filter(Objects::nonNull).toList();
        var titles = w.realTabs().stream().map(TerminalTab::shown).toList();
var sessions = new LinkedHashMap<TerminalTab, SavedTab>();
for (var t : w.realTabs()) if (t.quickSave(false) instanceof SavedTab s && s.claude()) sessions.put(t, s);
var places = new HashMap<TerminalTab, String>();
sessions.keySet().forEach(t -> places.put(t, TabsWindow.place(t)));
Thread.ofPlatform().daemon().name("organize").start(() -> {
            var reader = WsInfo.read(wheres);
            var spaces = wheres.stream().map(x -> FolderGroups.folder(x, false)).filter(Objects::nonNull)
                    .map(f -> FolderTree.workspace(f, reader)).filter(Objects::nonNull).distinct().toList();
            Projects.read(spaces);
            WsInfo.read(titles.stream().map(x -> Projects.named(x, spaces)).filter(Objects::nonNull).map(Path::toString).toList());
            var worked = new HashMap<TerminalTab, Path>();
            sessions.forEach((t, s) -> {
                if (vague(FolderGroups.folder(places.get(t), false), reader)
                        && TranscriptGuess.of(s.claudeHome, s.claudeSessionId, spaces) instanceof Path p) worked.put(t, p);
            });
            WsInfo.read(worked.values().stream().map(Path::toString).toList());
            Platform.runLater(() -> {
                try {
                    done.complete(plan(w, reader, spaces, worked));
                } catch (RuntimeException e) {
                    System.err.println("fxterm-tabs: organizing failed: " + e);
                    done.completeExceptionally(e);
                }
            });
        });
        return done;
    }

    private static Plan plan(TabsWindow w, TwoLevels.Reader reader, List<Path> spaces, Map<TerminalTab, Path> worked) {
        var sure = new LinkedHashMap<TerminalTab, List<Node>>();
        var doubtful = new ArrayList<TerminalTab>();
        for (var t : w.realTabs()) {
            var f = FolderGroups.folder(TabsWindow.place(t), false);
            if (t.place == null && t.remote == null && vague(f, reader)) doubtful.add(t);
            else sure.put(t, FolderTree.chain(f, reader));
        }
        var known = new HashMap<String, Node>();
        sure.values().forEach(way -> way.forEach(n -> { if (n.folder() != null) known.putIfAbsent(FolderGroups.same(n.name()), n); }));
        return new Plan(sure, doubtful.stream().map(t -> new Doubt(t, choices(w, t, reader, spaces, known, worked.get(t)))).toList());
    }

    /** A folder that does not say what the tab is about: none, the home folder, a drive's root, a workspace's own. */
    private static boolean vague(Path f, TwoLevels.Reader reader) {
        return f == null || f.getNameCount() == 0 || reader.workspace(f) != null
                || FolderGroups.same(f.toString()).equals(FolderGroups.same(System.getProperty("user.home")));
    }

    private static List<Choice> choices(TabsWindow w, TerminalTab t, TwoLevels.Reader reader, List<Path> spaces, Map<String, Node> known, Path worked) {
        var out = new ArrayList<Choice>();
        if (Projects.named(t.shown(), spaces) instanceof Path p) {
            var way = FolderTree.chain(p, reader);
            out.add(new Choice(text(way) + "   (its title)", way, p.toString()));
        }
        var over = w.heads(t).reversed();
        // a label from before labels had folders is the same group as the folder of that name
        var here = over.stream().map(h -> h.folder == null && known.get(FolderGroups.same(h.shown())) instanceof Node n ? n
                : new Node(h.folder == null ? null : Path.of(h.folder), h.shown(), true)).toList();
        if (!here.isEmpty()) out.add(new Choice(text(here) + "   (stays where it is)", here, null));
        var f = FolderGroups.folder(t.where(), false);
        var own = f != null && reader.workspace(f) != null ? FolderTree.chain(f, reader) : List.<Node>of();
        if (!own.isEmpty() && !own.equals(here)) out.add(new Choice(text(own) + "   (its folder)", own, null));
        out.add(new Choice("In no group, at the top", List.of(), null));
        if (worked != null) {
            // offered, never the default: right after "stays where it is", else last
            var way = FolderTree.chain(worked, reader);
            var at = here.isEmpty() ? out.size() : 1 + (int) out.stream().takeWhile(c -> c.way != here).count();
            out.add(at, new Choice(text(way) + "   (what it worked on)", way, worked.toString()));
        }
        return out;
    }

    static String text(List<Node> way) {
        return way.stream().map(Node::name).collect(Collectors.joining(" › "));
    }

    /** Puts the tabs under their labels. `answers`: the choice made for a doubtful tab (the first one when missing); a chosen
     *  folder is remembered, so the same tab is not asked about again. */
    static void apply(TabsWindow w, Plan plan, Map<TerminalTab, Choice> answers) {
        var ways = new HashMap<>(plan.sure);
        for (var d : plan.doubts) {
            var c = answers.getOrDefault(d.tab, d.choices.getFirst());
            ways.put(d.tab, c.way);
            if (c.place != null && answers.containsKey(d.tab)) d.tab.place = c.place;
        }
        var real = w.realTabs();
        if (real.isEmpty()) return;
        real.forEach(t -> { t.byHand = false; t.placedAt = t.where(); });
        var placed = real.stream().filter(t -> !ways.getOrDefault(t, List.of()).isEmpty()).toList();
        w.apply(FolderTree.plan(placed.stream().map(ways::get).toList()), placed, "tree");
    }

    private Organizer() { }
}
