package fxterm.tabs;

import module java.base;

/** Hibernation settings, kept in ~/fxterm/tabs/settings.json beside window.json. Automatic hibernation is OFF unless
 *  the user turns it on; --hibernate-free-mb / --hibernate-idle-min on the command line win over the file. */
public final class Settings {

    static final Path FILE = Home.of("settings.json");

    public boolean autoHibernate, onlyWhenRamShort = true;
    /** The + button and Ctrl+Shift+T ask for a folder first (off: a tab opens at once, as before). */
    public boolean newTabAsks = true;
    public int ramShortMb = 2048, idleMin = 30, warnSeconds = 10;
    /** A new tab goes to the group of its folder when that lies in a workspace; and a plain shell's tab goes along after a cd. */
    public boolean placeByFolder = true, followFolder;
    /** When the last tab leaves a group: "ask" (a row under the list), "close" the label by itself, or "keep" it. */
    public String emptyGroups = "ask";

    static Settings cur = new Settings();
    static boolean persist;

    static void init(boolean persistent) {
        persist = persistent;
        if (!persist || !Files.isReadable(FILE)) return;
        try {
            cur = WindowState.JSON.readValue(FILE.toFile(), Settings.class);
        } catch (IOException e) {
            System.err.println("fxterm-tabs: settings.json unreadable: " + e);
        }
    }

    /** What the hibernator uses now: the file's values, over which an explicit command-line flag wins. */
    static Settings effective(Options o) {
        var s = new Settings();
        s.autoHibernate = cur.autoHibernate;
        s.onlyWhenRamShort = cur.onlyWhenRamShort;
        s.ramShortMb = cur.ramShortMb;
        s.idleMin = cur.idleMin;
        s.warnSeconds = cur.warnSeconds;
        if (o.hibernateFreeMb != null) {
            s.autoHibernate = o.hibernateFreeMb > 0;
            s.onlyWhenRamShort = true;
            s.ramShortMb = o.hibernateFreeMb;
        }
        if (o.hibernateIdleMin != null) s.idleMin = o.hibernateIdleMin;
        return s;
    }

    static synchronized void save() {
        if (!persist) return;
        try {
            Files.createDirectories(FILE.getParent());
            WindowState.JSON.writerWithDefaultPrettyPrinter().writeValue(FILE.toFile(), cur);
        } catch (IOException e) {
            System.err.println("fxterm-tabs: settings not saved: " + e);
        }
    }

    private Settings() { }
}
