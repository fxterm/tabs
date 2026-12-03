package example;

import module java.base;
import javafx.application.*;
import javafx.scene.control.*;
import javafx.stage.Stage;
import fxterm.tabs.Tabs;

/** The example of docs/embedding.md: an embedding app opens the Tabs window, a remote tab in a group, a local shell,
 *  its own side panel and gear menu entry, and rings the attention bell on the remote tab.
 *  mvn -pl tabs-ui exec:java -Dexec.mainClass=example.EmbedExample -Dexec.classpathScope=test [-Dexec.args="--offscreen true ..."] */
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
