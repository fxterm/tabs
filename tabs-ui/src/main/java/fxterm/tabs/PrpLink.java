package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.application.Platform;
import javafx.scene.control.*;

/** PRP 001A: the PRP a running tab works on, and what a right-click offers for it: open it in notepadfx, or make a new
 *  sub-file of it. Unlike a reply file's PRP (Quote.prpOf) nothing is guessed: a tab that names no PRP gets no entry. */
final class PrpLink {

    /** The prp folder, the PRP's number as its files spell it, and its requirement file. */
    record Found(Path dir, String number, Path main) { }

    /** What is read from a tab on the FX thread; the rest is read from disk elsewhere. */
    private record Seen(String title, String folder, long pid, List<String> wheres) { }

    static final long WAIT_MS = 2_000;
    static final String BASE34 = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static Seen seen(TabsApp app, TerminalTab t) {
        var folder = t.place != null ? t.place : t.where();
        var pid = t.local() ? t.connector.process.pid() : 0;
        var wheres = app.allTabs().stream().filter(x -> !x.separator).map(TabsWindow::place).filter(Objects::nonNull).distinct().toList();
        return new Seen(TabCell.plain(t.shown()), folder, pid, wheres);
    }

    /** The tab's PRP, or null (no tab running, or it names none). Call on the FX thread; completes elsewhere. */
    static CompletableFuture<Found> find(TabsApp app, TerminalTab t) {
        if (t.separator || !t.live() || t.remote != null) return CompletableFuture.completedFuture(null);
        var s = seen(app, t);
        var out = new CompletableFuture<Found>();
        Thread.ofVirtual().start(() -> {
            try {
                out.complete(look(s));
            } catch (RuntimeException e) {
                System.err.println("fxterm-tabs: could not tell the tab's PRP: " + e);
                out.complete(null);
            }
        });
        return out.completeOnTimeout(null, WAIT_MS, TimeUnit.MILLISECONDS);
    }

    private static Found look(Seen s) {
        var named = byTitle(s.title, s.folder, s.wheres);
        if (named != null) return named;
        var session = s.pid == 0 ? null : ClaudeProbe.of(s.pid).map(c -> c.sessionId).orElse(null);
        return bySession(s.folder, session);
    }

    /** A title such as "billing-7-refunds": project billing, PRP 7. The project is the one at or above the tab's folder,
     *  else one of that name in the open tabs' workspaces. */
    static Found byTitle(String title, String folder, List<String> wheres) {
        var m = Projects.TICKET.matcher(title);
        if (!m.matches()) return null;
        var name = m.group(1);
        Path project = null;
        for (var d = folder == null ? null : Path.of(folder); d != null && project == null; d = d.getParent())
            if (isNamed(d, name)) project = d;
        if (project == null) {
            var reader = WsInfo.read(wheres);
            var spaces = wheres.stream().map(x -> FolderGroups.folder(x, false)).filter(Objects::nonNull)
                    .map(f -> FolderTree.workspace(f, reader)).filter(Objects::nonNull).distinct().toList();
            Projects.read(spaces);
            project = Projects.named(title, spaces);
        }
        if (project == null) return null;
        var prp = project.resolve("prp");
        var number = m.group(2);
        var mains = Quote.mains(prp);
        for (var width : new int[] {4, 2}) {
            if (number.length() > width) continue;
            var n = "0".repeat(width - number.length()) + number;
            if (mains.get(n) instanceof Path main) return new Found(prp, n, main);
        }
        return null;
    }

    private static boolean isNamed(Path folder, String name) {
        var file = folder.resolve("prp").resolve("proj.json");
        if (!Files.isRegularFile(file)) return false;
        try {
            var n = ProjectIcon.JSON.readTree(file.toFile());
            return Stream.of("name", "alias3", "alias4").anyMatch(f -> n.path(f).asText("").equalsIgnoreCase(name));
        } catch (IOException e) {
            return false;
        }
    }

    /** The PRP whose timeline records this claude session (proj writes it at the start and with every note), else the
     *  last one the session's transcript names. */
    static Found bySession(String folder, String session) {
        if (session == null) return null;
        var prp = Quote.prpDir(folder);
        if (prp == null) return null;
        var mains = Quote.mains(prp);
        String number = null, latest = "";
        for (var n : mains.keySet()) {
            var timeline = prp.resolve(n + "01.status.jsonl");
            if (!Files.isReadable(timeline)) continue;
            try (var lines = Files.lines(timeline)) {
                for (var line : (Iterable<String>) lines.filter(l -> l.contains(session))::iterator) {
                    var j = ProjectIcon.JSON.readTree(line);
                    var at = j.path("at").asText("");
                    if (session.equals(j.path("session").asText()) && at.compareTo(latest) >= 0) { latest = at; number = n; }
                }
            } catch (IOException | UncheckedIOException e) {
                System.err.println("fxterm-tabs: " + timeline + " unreadable: " + e);
            }
        }
        if (number == null) number = Quote.named(mains, session);
        return number == null ? null : new Found(prp, number, mains.get(number));
    }

    /** The next free sub-file slot: after the highest taken. 00 is the PRP, 01 its data, ZZ its logs; slots count in base34. */
    static int nextSlot(Path prp, String number) throws IOException {
        var old = number.length() == 2;
        var sub = Pattern.compile(old ? "^" + number + "-prp\\.(\\d\\d)\\." : "^" + number + "([0-9A-HJ-NP-Z]{2})[-.]");
        var next = old ? 1 : 2;
        try (var files = Files.list(prp)) {
            for (var f : files.toList()) {
                var m = sub.matcher(f.getFileName().toString());
                if (!m.find() || m.group(1).equals("ZZ") || old && m.group(1).equals("99")) continue;
                var slot = old ? Integer.parseInt(m.group(1)) : BASE34.indexOf(m.group(1).charAt(0)) * 34 + BASE34.indexOf(m.group(1).charAt(1));
                next = Math.max(next, slot + 1);
            }
        }
        return next;
    }

    /** Where a sub-file of that name would go: NNNNSS-name.md, or NN-prp.SS.name.md in a folder not yet renumbered. */
    static Path subFile(Path prp, String number, String what, String ext) throws IOException {
        var slot = nextSlot(prp, number);
        if (number.length() == 2) return prp.resolve("%s-prp.%02d.%s.%s".formatted(number, slot, what, ext));
        if (slot >= 34 * 34 - 1) throw new IOException("PRP " + number + " has no free sub-file slot");
        return prp.resolve(number + BASE34.charAt(slot / 34) + BASE34.charAt(slot % 34) + "-" + what + "." + ext);
    }

    /** Makes the sub-file from what was typed: spaces become _, what a file name cannot hold is dropped, .md unless an
     *  extension was given. Never overwrites. */
    static Path create(Found p, String typed) throws IOException {
        var name = typed.strip().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").replaceAll("\\s+", "_");
        var ext = "md";
        var dot = name.lastIndexOf('.');
        if (dot >= 0 && name.substring(dot + 1).matches("[A-Za-z][A-Za-z0-9]{0,5}")) {
            ext = name.substring(dot + 1);
            name = name.substring(0, dot);
        }
        if (name.isBlank()) name = "note";
        var file = subFile(p.dir, p.number, name, ext);
        Files.writeString(file, ext.equals("md") ? "# " + name.replace('_', ' ') + "\n\n" : "", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        return file;
    }

    /** Puts the two PRP entries at the top of a tab's menu. */
    static void addTo(ContextMenu menu, TabsWindow w, Found p) {
        var open = new MenuItem("Open PRP " + p.number + " in notepadfx");
        open.setOnAction(e -> Quote.edit(p.main));
        var sub = new MenuItem("New sub-file of PRP " + p.number + "…");
        sub.setOnAction(e -> ask(w, p));
        Sidebar.icon(open, "✎");
        Sidebar.icon(sub, "＋");
        menu.getItems().addAll(0, List.of(open, sub, new SeparatorMenuItem()));
    }

    private static void ask(TabsWindow w, Found p) {
        var d = new TextInputDialog();
        d.initOwner(w.stage);
        d.setTitle("New PRP sub-file");
        d.setHeaderText("A new file for PRP " + p.number + " (" + p.main.getFileName() + ")\nWhat is it? (empty: note)");
        d.showAndWait().ifPresent(typed -> {
            try {
                Quote.edit(create(p, typed));
            } catch (IOException e) {
                System.err.println("fxterm-tabs: no sub-file made: " + e);
                var a = new Alert(Alert.AlertType.ERROR, "No sub-file was made: " + e.getMessage());
                a.initOwner(w.stage);
                a.show();
            }
        });
    }

    static final String HELP = """
              prp id=<tab> [new=<name>] [open=true]   the PRP that running tab works on: {prp,file}; new= makes its next sub-file (created),
                                                     open=true opens the sub-file, else the PRP, in notepadfx. An error when the tab names no PRP
            """;

    /** `ctl prp`, on the socket's thread. */
    static ObjectNode ctl(TabsApp app, JsonNode r) {
        try {
            var asked = new CompletableFuture<CompletableFuture<Found>>();
            Platform.runLater(() -> {
                try {
                    asked.complete(find(app, Control.tab(app, r)));
                } catch (RuntimeException e) {
                    asked.completeExceptionally(e);
                }
            });
            var p = asked.get(10, TimeUnit.SECONDS).get(10, TimeUnit.SECONDS);
            if (p == null) throw new IllegalStateException("that tab is not running a PRP");
            var out = Control.JSON.createObjectNode().put("ok", true).put("prp", p.number).put("file", p.main.toString());
            var made = r.hasNonNull("new") ? create(p, r.get("new").asText()) : null;
            if (made != null) out.put("created", made.toString());
            if (r.path("open").asBoolean(false)) Quote.edit(made != null ? made : p.main);
            return out;
        } catch (ExecutionException e) {
            return Control.JSON.createObjectNode().put("ok", false).put("error", String.valueOf(e.getCause().getMessage()));
        } catch (IOException | InterruptedException | TimeoutException | RuntimeException e) {
            return Control.JSON.createObjectNode().put("ok", false).put("error", String.valueOf(e.getMessage()));
        }
    }

    private PrpLink() { }
}
