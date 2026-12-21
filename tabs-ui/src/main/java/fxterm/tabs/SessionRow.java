package fxterm.tabs;

import module java.base;

/** One line of the Last session and Asleep now views: a saved session, the groups it was in, when it was alive (or
 *  asleep since), and the badge that says whether it is open now. `tab` is the sleeping tab itself (Asleep now). */
final class SessionRow {

    static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    final SavedTab saved;
    final List<String> groups;
    final long at;
    final TerminalTab tab;
    /** The text of the right-hand column's top line, e.g. "2026-12-21 14:03 · 3 h ago". */
    String when = "";
    /** The badge: its text and which of open / asleep / pinned / none it is (colour). */
    String badge = "";
    SessionIndex.State state;
    boolean pinned;

    SessionRow(SavedTab saved, List<String> groups, long at, TerminalTab tab) {
        this.saved = saved;
        this.groups = groups;
        this.at = at;
        this.tab = tab;
    }

    String name() {
        var n = SessionIndex.nameOf(saved);
        return n == null || n.isBlank() ? "shell" : TabCell.plain(n);
    }

    String kind() {
        return saved.claude() ? "claude" : saved.shell != null ? saved.shell : "shell";
    }

    /** "in Work > Alpha" and the folder. */
    String where() {
        return (groups.isEmpty() ? "" : String.join(" > ", groups) + "  ·  ") + (saved.cwd == null ? "" : saved.cwd);
    }

    static String stamp(long ms) {
        return WHEN.format(Instant.ofEpochMilli(ms)) + " · " + ago(System.currentTimeMillis() - ms);
    }

    /** "just now", "5 min ago", "3 h ago", "12 days ago". */
    static String ago(long ms) {
        var min = ms / 60_000;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        if (min < 48 * 60) return min / 60 + " h ago";
        return min / (24 * 60) + " days ago";
    }

    /** How long, without "ago": "5 min", "3 h", "12 days". */
    static String span(long ms) {
        return ago(ms).replace(" ago", "");
    }
}
