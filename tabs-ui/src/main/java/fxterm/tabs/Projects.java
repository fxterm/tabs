package fxterm.tabs;

import module java.base;

/** The projects of a workspace by the names used in tab titles ("billing-7-refunds" is project "billing"): the names in each
 *  prp/proj.json one or two folders below it. Read off the FX thread, with a time limit, and kept for ten minutes. */
final class Projects {

    static final long FRESH_MS = 600_000, WAIT_MS = 6_000;

    private record Index(Map<String, Path> byName, long at) { }

    private static final Map<Path, Index> cache = new ConcurrentHashMap<>();

    /** A ticket at the start of a title: the project's name, then the number (letters or digits). */
    private static final Pattern TICKET = Pattern.compile("^([\\p{L}\\d][\\p{L}\\d_.]*)-([0-9A-Z]{1,4})(?:\\b|-).*", Pattern.DOTALL);

    /** The project a title names, or null. */
    static Path named(String title, Collection<Path> workspaces) {
        var m = TICKET.matcher(TabCell.plain(title));
        if (!m.matches()) return null;
        for (var ws : workspaces) if (cache.get(ws) instanceof Index i && i.byName.get(m.group(1).toLowerCase(Locale.ROOT)) instanceof Path p) return p;
        return null;
    }

    /** Reads these workspaces unless that was done lately. Blocks up to WAIT_MS: never on the FX thread. */
    static void read(Collection<Path> workspaces) {
        var now = System.currentTimeMillis();
        var threads = workspaces.stream().filter(ws -> !(cache.get(ws) instanceof Index i && now - i.at < FRESH_MS))
                .map(ws -> Thread.ofVirtual().start(() -> scan(ws))).toList();
        var end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        try {
            for (var t : threads) t.join(Duration.ofNanos(Math.max(1, end - System.nanoTime())));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void scan(Path ws) {
        var names = new ConcurrentHashMap<String, Path>();
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var org : folders(ws)) tasks.submit(() -> {
                note(org, names, true);
                for (var repo : folders(org)) tasks.submit(() -> note(repo, names, false));
            });
            tasks.shutdown();
            tasks.awaitTermination(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        cache.put(ws, new Index(names, System.currentTimeMillis()));
    }

    private static void note(Path folder, Map<String, Path> names, boolean org) {
        var file = folder.resolve("prp").resolve("proj.json");
        if (!Files.isRegularFile(file)) return;
        try {
            var n = ProjectIcon.JSON.readTree(file.toFile());
            // two projects of one name (an org and a repo in it): the org's sessions are the ones without a folder of their own
            for (var f : List.of("name", "alias3", "alias4")) {
                var s = n.path(f).asText("").toLowerCase(Locale.ROOT);
                if (!s.isBlank()) if (org) names.put(s, folder); else names.putIfAbsent(s, folder);
            }
        } catch (IOException | RuntimeException e) {
            // unreadable: a project without names
        }
    }

    private static List<Path> folders(Path dir) {
        try (var s = Files.newDirectoryStream(dir, p -> !p.getFileName().toString().startsWith(".") && Files.isDirectory(p))) {
            var out = new ArrayList<Path>();
            s.forEach(out::add);
            return out;
        } catch (IOException | DirectoryIteratorException e) {
            return List.of();
        }
    }

    private Projects() { }
}
