# Embedding Tabs in another JavaFX application

The Tabs window is a library, `io.github.fxterm:fxterm-tabs-ui`. An embedding app opens it on a stage of its own, adds tabs whose terminal is fed by its own `TtyConnector` (a remote shell, a relay, an SSH channel), opens ordinary local shell tabs as Tabs does, rings the attention bell, and adds its own side panel and menu entries. Whatever Tabs gains reaches the embedding app with a version bump.

```xml
<dependency>
    <groupId>io.github.fxterm</groupId>
    <artifactId>fxterm-tabs-ui</artifactId>
    <version>0.2.0</version>
</dependency>
```

JavaFX is a `provided` dependency of the library: the embedding app brings its own JavaFX (26 or later), for its platform. `TtyConnector` comes from `com.techsenger.jeditermfx:jeditermfx-core`, which the library brings along.

## Settings: the embedding app's own

`Tabs.start(stage, home, options...)` keeps everything Tabs saves (the open tabs, window places, font size, default folder, history, the control socket) in `home`, a folder the embedding app chooses, for example `~/<org>/<app>/tabs`. So the embedding app never reads or changes the settings of a Tabs installed on the same machine, and the other way round. Themes are Tabs' own, chosen by name with `--theme` (`tabby`, `vscode`, `builtin`). Call `Tabs.start` once per process.

The options are Tabs' command line options. Useful ones here: `--tabs 0` (no local shell at first; the default is one), `--restore false` (do not reopen the last session's tabs), `--theme vscode`, `--shell <command>` (the shell of local tabs).

## The API

All calls are on the JavaFX thread.

- `Tabs.start(Stage, Path home, String... options)`: opens the window; returns a `Tabs`.
- `tabs.open(TtyConnector, title, group, colour)`: a tab fed by the connector, under the group label `group` (made at the end if missing; `null` for none), with a colour mark (`#rrggbb` or `null`); selected. Returns a `Tab`. Such a tab is never saved, slept or restored: when the connector ends, close the tab.
- `tabs.openShell(cwd, group)`: an ordinary local shell tab (`cwd` `null` for the default folder).
- `tabs.addSidePanel(Node)`: the embedding app's panel to the right of the terminal, in the first window.
- `tabs.addMenuItem(Supplier<MenuItem>)`: an entry at the end of every window's gear menu (made fresh each time the menu opens).
- `tabs.stage()`: the first window's stage (title, icon, close events). `tabs.close()`: saves and closes every window; the process goes on.
- `Tab`: `title(String)`, `colour(String)`, `attention(boolean)` (the bell, as `fxterm-tabs ctl attention on|off`: rings once, asks the user whether to switch to the tab, switches by itself after 20 seconds), `focus()`, `close()`, `open()` (false once closed).

The updater of Tabs is off in an embedded window: the embedding app updates itself.

## A minimal example

The full source is `tabs-ui/src/test/java/example/` (`EmbedExample`, and `EchoConnector`, a stand-in for a remote shell).

```java
public final class EmbedExample extends Application {

    @Override
    public void start(Stage stage) {
        var home = Path.of(System.getProperty("user.home"), "example-org", "example-app", "tabs");
        var tabs = Tabs.start(stage, home, getParameters().getRaw().toArray(String[]::new));
        stage.setOnHidden(e -> Platform.exit());

        var remote = tabs.open(new EchoConnector(), "a friend's server", "Remote", "#3fb950");
        tabs.openShell(null, "Local");
        tabs.addSidePanel(new Label("  the embedding app's own panel  "));
        tabs.addMenuItem(() -> {
            var i = new MenuItem("Example: ring the remote tab");
            i.setOnAction(e -> remote.attention(true));
            return i;
        });
        remote.focus();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
```

Run it from this repository:

```
mvn install -DskipTests
mvn -pl tabs-ui exec:java -Dexec.mainClass=example.EmbedExample -Dexec.classpathScope=test
```

## What is not there yet

The API holds what the first embedding app needs, and grows when one asks for more. Known gaps: a tab fed by a connector shows the local user and folder in its second and third lines; the side panel goes to the first window only.
