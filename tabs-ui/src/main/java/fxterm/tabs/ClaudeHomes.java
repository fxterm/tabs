package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The folders in which a claude keeps its live-session files: ~/.claude, the CLAUDE_CONFIG_DIR this process has, and
 *  those listed in ~/fxterm/tabs/claude-homes.json ({"homes": ["C:\\folder", "C:\\parent\\*"]}; a trailing * stands
 *  for every folder inside that has a sessions folder). A claude started with CLAUDE_CONFIG_DIR writes there only. */
final class ClaudeHomes {

    static final Path STANDARD = Path.of(System.getProperty("user.home"), ".claude");
    static final Path FILE = WindowState.FILE.resolveSibling("claude-homes.json");

    static List<Path> all() {
        var out = new LinkedHashSet<Path>(List.of(STANDARD));
        var env = System.getenv("CLAUDE_CONFIG_DIR");
        if (env != null && !env.isBlank()) out.add(Path.of(env.strip()));
        for (var entry : listed()) out.addAll(expand(entry));
        return out.stream().filter(Files::isDirectory).toList();
    }

    /** The session file of a live claude, wherever it was started from. */
    static Optional<Path> sessionFile(long pid) {
        return all().stream().map(h -> h.resolve("sessions").resolve(pid + ".json")).filter(Files::isReadable).findFirst();
    }

    /** The folder a session file is in, or null for ~/.claude, which a claude without CLAUDE_CONFIG_DIR uses anyway. */
    static String toSet(Path sessionFile) {
        var home = sessionFile.getParent().getParent();
        return same(home, STANDARD) ? null : home.toString();
    }

    static boolean same(Path a, Path b) {
        try { return a.toRealPath().equals(b.toRealPath()); } catch (IOException e) { return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize()); }
    }

    static List<String> listed() {
        if (!Files.isRegularFile(FILE)) return List.of();
        try {
            var out = new ArrayList<String>();
            new ObjectMapper().readTree(FILE.toFile()).path("homes").forEach(n -> out.add(n.asText()));
            return out;
        } catch (IOException e) {
            System.err.println("fxterm-tabs: claude-homes.json unreadable: " + e);
            return List.of();
        }
    }

    static List<Path> expand(String entry) {
        try {
            var e = entry.strip();
            if (!e.endsWith("\\*") && !e.endsWith("/*")) return List.of(Path.of(e));
            try (var dirs = Files.list(Path.of(e.substring(0, e.length() - 2)))) {
                return dirs.filter(d -> Files.isDirectory(d.resolve("sessions"))).sorted().toList();
            }
        } catch (IOException | InvalidPathException x) {
            return List.of();
        }
    }

    private ClaudeHomes() {}
}
