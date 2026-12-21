package fxterm.tabs;

import module java.base;

/** The rows of the new-tab popup, from what is known (no disk work here: the popup does that elsewhere). The order with
 *  nothing typed: the shown tab's folder, the default folder, the folders of the other open tabs (most used first),
 *  recent folders of History, the projects of the workspaces. A folder is listed once, under the first place it came from. */
final class NewTabRows {

    /** What the popup has learnt so far. */
    record Known(String shown, String dflt, List<String> open, List<String> recent, List<Path> projects) { }

    /** The folders of the open tabs, most tabs first (ties: the order they were seen in), each once. */
    static List<String> byUse(List<String> wheres) {
        var counts = new LinkedHashMap<String, Integer>();
        var keep = new HashMap<String, String>();
        for (var w : wheres) {
            var f = FolderGroups.folder(w, false);
            if (f == null) continue;
            var k = key(f.toString());
            counts.merge(k, 1, Integer::sum);
            keep.putIfAbsent(k, f.toString());
        }
        return counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).map(e -> keep.get(e.getKey())).toList();
    }

    static String key(String path) {
        return FolderGroups.IGNORE_CASE ? path.toLowerCase(Locale.ROOT) : path;
    }

    /** All rows, nothing typed. */
    static List<NewTabRow> all(Known k) {
        var seen = new HashSet<String>();
        var out = new ArrayList<NewTabRow>();
        add(out, seen, k.shown, "this tab", false);
        add(out, seen, k.dflt, "default", true);
        for (var p : k.open) add(out, seen, p, "open", false);
        for (var p : k.recent) add(out, seen, p, "recent", false);
        for (var p : k.projects) add(out, seen, p.toString(), "project", false);
        // the default folder stays reachable on its row even when the shown tab is in it
        if (k.dflt != null && out.stream().noneMatch(NewTabRow::isDefault)) out.add(1 <= out.size() ? 1 : 0, new NewTabRow(k.dflt, "default", true));
        return out;
    }

    private static void add(List<NewTabRow> out, Set<String> seen, String path, String source, boolean dflt) {
        if (path == null || path.isBlank()) return;
        if (seen.add(key(path))) out.add(new NewTabRow(path, source, dflt));
    }

    /** The rows that fit what is typed: every word is in the path (case ignored); a folder whose own name starts with a
     *  word comes first, then the rest in their order. Path rows (a typed folder, the folders under one) lead and are not
     *  filtered by the words that made them. */
    static List<NewTabRow> filter(List<NewTabRow> rows, List<NewTabRow> typed, String query) {
        var words = Arrays.stream(query.toLowerCase(Locale.ROOT).split("\\s+")).filter(s -> !s.isBlank()).toList();
        var out = new ArrayList<NewTabRow>(typed);
        var seen = new HashSet<String>();
        typed.forEach(r -> seen.add(key(r.path())));
        if (words.isEmpty()) {
            rows.stream().filter(r -> seen.add(key(r.path()))).forEach(out::add);
            return out;
        }
        var fit = rows.stream().filter(r -> words.stream().allMatch(w -> r.path().toLowerCase(Locale.ROOT).contains(w))).filter(r -> seen.add(key(r.path()))).toList();
        fit.stream().filter(r -> starts(r, words)).forEach(out::add);
        fit.stream().filter(r -> !starts(r, words)).forEach(out::add);
        return out;
    }

    private static boolean starts(NewTabRow r, List<String> words) {
        var n = r.name().toLowerCase(Locale.ROOT);
        return words.stream().anyMatch(n::startsWith);
    }

    /** True when the text is meant as a path: a drive or root, a separator, or ~. */
    static boolean pathLike(String q) {
        var s = q.strip();
        return s.startsWith("~") || s.matches("^[A-Za-z]:.*") || s.startsWith("/") || s.startsWith("\\") || s.contains("\\") || s.contains("/");
    }

    /** The rows for a typed path (disk work: not on the FX thread). The folder itself first when it exists; when the text
     *  ends with a separator its sub-folders; otherwise the sub-folders of the parent whose name starts with what follows
     *  the last separator. */
    static List<NewTabRow> typed(String q) {
        var s = q.strip();
        if (s.startsWith("~")) s = System.getProperty("user.home") + s.substring(1);
        if (s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        var out = new ArrayList<NewTabRow>();
        try {
            var endsWithSep = s.endsWith("\\") || s.endsWith("/");
            var p = Path.of(s);
            if (!p.isAbsolute()) return out;
            if (Files.isDirectory(p)) out.add(new NewTabRow(p.normalize().toString(), "typed", false));
            if (endsWithSep) {
                if (Files.isDirectory(p)) NewTabScan.children(p).forEach(c -> out.add(new NewTabRow(c.toString(), "typed", false)));
            } else if (p.getParent() != null) {
                var prefix = p.getFileName().toString().toLowerCase(Locale.ROOT);
                NewTabScan.children(p.getParent()).stream().filter(c -> c.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(prefix))
                        .filter(c -> !c.equals(p)).forEach(c -> out.add(new NewTabRow(c.toString(), "typed", false)));
            }
        } catch (InvalidPathException ignored) { }
        return out;
    }

    private NewTabRows() { }
}
