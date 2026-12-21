package fxterm.tabs;

import module java.base;

/** For a claude started where the folder says nothing (the home folder): the project its own tool calls worked in most.
 *  Only tool calls count, so paths a prompt file merely mentions do not. Reads the end of the transcript; never on the FX
 *  thread. */
final class TranscriptGuess {

    static final long TAIL = 4_000_000;
    static final int ENOUGH = 3;
    /** The winner must have this share of all the paths seen, else the session worked all over and nothing is offered. */
    static final double SHARE = 0.4;

    /** The project folder, or null. claudeHome is null for ~/.claude. */
    static Path of(String claudeHome, String sessionId, Collection<Path> workspaces) {
        if (sessionId == null || workspaces.isEmpty()) return null;
        var home = claudeHome != null ? Path.of(claudeHome) : Path.of(System.getProperty("user.home"), ".claude");
        try (var dirs = Files.newDirectoryStream(home.resolve("projects"), Files::isDirectory)) {
            for (var d : dirs) {
                var file = d.resolve(sessionId + ".jsonl");
                if (!Files.isReadable(file)) continue;
                try (var in = Files.newByteChannel(file)) {
                    in.position(Math.max(0, in.size() - TAIL));
                    // lossy decoding on purpose: the cut may fall inside a character
                    var text = new String(Channels.newInputStream(in).readAllBytes(), StandardCharsets.UTF_8);
                    return most(text.lines(), workspaces);
                }
            }
        } catch (IOException | RuntimeException e) {
            // no transcript, no guess
        }
        return null;
    }

    static Path most(Stream<String> lines, Collection<Path> workspaces) {
        var patterns = workspaces.stream().collect(Collectors.toMap(w -> w, w -> Pattern.compile(
                Pattern.quote(w.toString().replace('\\', '/')) + "((?:/[^/\"'<>|:*?;&()\\n]+){1,4})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)));
        var seen = new HashMap<Path, Integer>();
        var projects = new HashMap<Path, Path>();
        lines.filter(l -> l.contains("\"type\":\"tool_use\"")).forEach(l -> {
            // JSON doubles each backslash, a command inside it may double them again
            var plain = l.replaceAll("\\\\+", "/");
            patterns.forEach((ws, p) -> p.matcher(plain).results().forEach(m -> {
                if (projects.computeIfAbsent(ws.resolve(m.group(1).substring(1).strip()), f -> project(ws, f)) instanceof Path found
                        && !found.equals(ws)) seen.merge(found, 1, Integer::sum);
            }));
        });
        var total = seen.values().stream().mapToInt(Integer::intValue).sum();
        return seen.entrySet().stream().max(Map.Entry.comparingByValue())
                .filter(e -> e.getValue() >= ENOUGH && e.getValue() >= total * SHARE).map(Map.Entry::getKey).orElse(null);
    }

    /** The deepest folder on the way with a prp/proj.json, else the first one below the workspace (null when not there). */
    private static Path project(Path ws, Path f) {
        for (var d = f; d != null && !d.equals(ws); d = d.getParent())
            if (Files.isRegularFile(d.resolve("prp").resolve("proj.json"))) return d;
        var first = ws.resolve(ws.relativize(f).getName(0));
        return Files.isDirectory(first) ? first : null;
    }

    private TranscriptGuess() { }
}
