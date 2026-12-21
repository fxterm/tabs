package fxterm.tabs;

import module java.base;

/** What the new-tab popup learns from the disk: the workspace a folder belongs to (the nearest folder above it with a
 *  wsinfo.json), and the folders under a workspace (its first level and the level below). A workspace may be on a slow
 *  network drive, so everything here runs on its own threads, is waited for a few seconds at most, and is kept for some
 *  minutes. A task that is slower than the wait goes on and fills the cache for the next time. Never call from the FX thread. */
final class NewTabScan {

    static final long WAIT_MS = 6_000, FRESH_MS = 5 * 60_000;
    static final Set<String> SKIP = Set.of("target", "node_modules", "prp", "dist", "build");
    static final int LIMIT = 3000;

    /** A workspace: its folder and the name wsinfo.json gives it. */
    record Workspace(Path root, String name) { }

    /** What was learnt so far: the workspaces and the project folders under them. */
    record Found(List<Workspace> workspaces, List<Path> projects) { }

    private record Cached<T>(T value, long at) { }

    private static final Map<Path, Cached<Optional<Workspace>>> ws = new ConcurrentHashMap<>();
    private static final Map<Path, Cached<List<Path>>> below = new ConcurrentHashMap<>();
    private static final ExecutorService pool = Executors.newCachedThreadPool(r -> Thread.ofPlatform().daemon().name("newtab-scan").unstarted(r));

    /** Forgets everything (tests). */
    static void forget() {
        ws.clear();
        below.clear();
    }

    /** The workspace the folder is in or is, or empty. */
    static Optional<Workspace> workspaceOf(Path folder) {
        var now = System.currentTimeMillis();
        var c = ws.get(folder);
        if (c != null && now - c.at < FRESH_MS) return c.value;
        Optional<Workspace> found = Optional.empty();
        var file = folder.resolve("wsinfo.json");
        if (Files.isRegularFile(file)) {
            var name = name(file);
            found = Optional.of(new Workspace(folder, name == null ? Objects.toString(folder.getFileName(), folder.toString()) : name));
        } else if (folder.getParent() != null) {
            found = workspaceOf(folder.getParent());
        }
        ws.put(folder, new Cached<>(found, now));
        return found;
    }

    private static String name(Path file) {
        try {
            var n = ProjectIcon.JSON.readTree(file.toFile());
            var s = n.path("name").asText(n.path("shortName").asText(""));
            return s.isBlank() ? null : s;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The folders to offer under a workspace: its first-level folders and theirs, in name order. */
    static List<Path> projects(Path root) {
        var now = System.currentTimeMillis();
        var c = below.get(root);
        if (c != null && now - c.at < FRESH_MS) return c.value;
        var out = new ArrayList<Path>();
        for (var org : children(root)) {
            out.add(org);
            for (var repo : children(org)) if (out.size() < LIMIT) out.add(repo);
        }
        below.put(root, new Cached<>(List.copyOf(out), now));
        return out;
    }

    /** The folders directly under `dir`, name order, without those that start with a dot and the build ones. */
    static List<Path> children(Path dir) {
        try (var s = Files.newDirectoryStream(dir, Files::isDirectory)) {
            var out = new ArrayList<Path>();
            for (var p : s) {
                var n = p.getFileName().toString();
                if (!n.startsWith(".") && !SKIP.contains(n.toLowerCase(Locale.ROOT))) out.add(p);
            }
            out.sort(Comparator.comparing((Path p) -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
            return out;
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** The workspaces of these folders and what is under them, handed to `partial` after each workspace is read (so rows
     *  appear as they come). Waits WAIT_MS in all, then returns what it has; late answers only fill the cache. */
    static void run(Collection<Path> folders, Consumer<Found> partial) {
        var end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        var asked = folders.stream().distinct().map(f -> pool.submit(() -> workspaceOf(f))).toList();
        var roots = new LinkedHashMap<Path, Workspace>();
        for (var f : asked) {
            try {
                f.get(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS).ifPresent(w -> roots.putIfAbsent(w.root, w));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException ignored) { }
        }
        var scans = roots.values().stream().map(w -> Map.entry(w, pool.submit(() -> projects(w.root)))).toList();
        var all = new ArrayList<Workspace>();
        var projects = new ArrayList<Path>();
        for (var e : scans) {
            try {
                projects.addAll(e.getValue().get(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS));
                all.add(e.getKey());
                partial.accept(new Found(List.copyOf(all), List.copyOf(projects)));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException ignored) { }
        }
        if (all.isEmpty()) partial.accept(new Found(List.of(), List.of()));
    }

    /** `workspace › org › repo` for a folder under one of these workspaces, else the plain path. */
    static String crumbs(String path, Collection<Workspace> workspaces) {
        var p = Path.of(path);
        for (var w : workspaces) {
            if (!p.startsWith(w.root)) continue;
            var parts = new ArrayList<String>(List.of(w.name));
            for (var n : w.root.relativize(p)) if (!n.toString().isEmpty()) parts.add(n.toString());
            return String.join(" › ", parts);
        }
        return path;
    }

    /** The folders that exist among the folders of history, newest first, each once, at most `max`. */
    static List<String> existing(List<String> candidates, int max) {
        var out = new ArrayList<String>();
        for (var c : candidates) {
            if (out.size() >= max) break;
            if (DefaultFolder.exists(c)) out.add(c);
        }
        return out;
    }

    private NewTabScan() { }
}
