package fxterm.tabs;

import module java.base;

/** The folder Tabs keeps its settings, session, history and control socket in: ~/fxterm/tabs. An embedding app moves it
 *  to a folder of its own (Tabs.start) before anything is read, so it never shares or changes Tabs' own settings. */
final class Home {
    static Path dir = Path.of(System.getProperty("user.home"), "fxterm", "tabs");

    static Path of(String first, String... more) {
        return dir.resolve(Path.of(first, more));
    }
}
