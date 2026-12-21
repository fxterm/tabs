package fxterm.tabs;

import module java.base;

/** Which saved sessions are open right now: a claude session by its id, a shell by its name and folder. Built on the FX
 *  thread from the tabs in every window (no disk, no process work: a live tab's claude is the one RamWatch noted), read
 *  by the sessions views, History and the commands. */
final class SessionIndex {

    enum State {
        OPEN("open"), ASLEEP("asleep here"), NOT_OPEN("not open");

        final String text;

        State(String text) {
            this.text = text;
        }
    }

    final Map<String, TerminalTab> bySession = new HashMap<>(), byShell = new HashMap<>();

    static SessionIndex of(TabsApp app) {
        var x = new SessionIndex();
        for (var t : app.allTabs()) {
            if (t.separator || t.remote != null) continue;
            var id = t.sleeping != null ? t.sleeping.claudeSessionId : t.lastClaude != null ? t.lastClaude.claudeSessionId : null;
            if (id != null) x.bySession.merge(id, t, SessionIndex::awake);
            else x.byShell.merge(shellKey(t.shown(), t.where()), t, SessionIndex::awake);
        }
        return x;
    }

    private static TerminalTab awake(TerminalTab a, TerminalTab b) {
        return a.live() ? a : b;
    }

    /** The name the tab had: what the user called it, else its program's title. */
    static String nameOf(SavedTab s) {
        return s.customTitle != null && !s.customTitle.isBlank() ? s.customTitle : s.title;
    }

    static String shellKey(String name, String folder) {
        var f = (folder == null ? System.getProperty("user.home") : folder).replace('\\', '/').replaceAll("/+$", "");
        return (name == null ? "" : name) + "\n" + (Os.WIN ? f.toLowerCase(Locale.ROOT) : f);
    }

    /** The tab that holds this saved session, awake or asleep; null when none does. */
    TerminalTab tab(SavedTab s) {
        return s.claude() ? bySession.get(s.claudeSessionId) : byShell.get(shellKey(nameOf(s), s.cwd));
    }

    /** The identity of a saved session across runs: its claude session id, or a shell's name and folder. */
    static String key(SavedTab s) {
        return s.claude() ? "s:" + s.claudeSessionId : "h:" + shellKey(nameOf(s), s.cwd);
    }

    State state(SavedTab s) {
        var t = tab(s);
        return t == null ? State.NOT_OPEN : t.live() ? State.OPEN : State.ASLEEP;
    }
}
