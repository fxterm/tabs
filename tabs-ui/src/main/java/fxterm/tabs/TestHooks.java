package fxterm.tabs;

import module java.base;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.input.*;

/** Everything only unattended tests use: benchmark, scripted keys, a scene snapshot, a timed quit. */
public final class TestHooks {

    static void start(TabsWindow app, Scene scene, Options o) {
        if (o.bench > 0) new Bench(app.selected(), o).run();
        // selection: type a fixture (o.testSelect + ".txt"), report the links found on screen, drag a selection over
        // rows 2..5 with mouse events, report the popup, the quote and the reply file, then right-click
        if (o.testSelect != null) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            Platform.runLater(() -> app.selected().widget.getTerminalPanel().sendText("cls & type \"" + o.testSelect + ".txt\"\r"));
            Bench.sleep(2500);
            Platform.runLater(() -> {
                var panel = app.selected().widget.getTerminalPanel();
                var b = panel.getTerminalTextBuffer();
                for (var y = 0; y < 8; y++) {
                    var r = new Links().apply(b.getLine(y).getText());
                    if (r != null) for (var i : r.getItems())
                        System.err.println("test-select: link row " + y + ": " + b.getLine(y).getText().substring(i.getStartOffset(), i.getEndOffset()));
                }
                var canvas = scene.getFocusOwner();
                var cell = panel.getFontSizeCell();
                Event.fireEvent(canvas, mouse(MouseEvent.MOUSE_PRESSED, 2, 2 * cell[1] + 2, MouseButton.PRIMARY, 1));
                Event.fireEvent(canvas, mouse(MouseEvent.MOUSE_DRAGGED, 60 * cell[0], 4 * cell[1] + 2, MouseButton.PRIMARY, 1));
                Event.fireEvent(canvas, mouse(MouseEvent.MOUSE_DRAGGED, 79 * cell[0], 5 * cell[1] + 2, MouseButton.PRIMARY, 1));
                Event.fireEvent(canvas, mouse(MouseEvent.MOUSE_RELEASED, 79 * cell[0], 5 * cell[1] + 2, MouseButton.PRIMARY, 1));
                System.err.println("test-select: popup shown " + (app.selectionBar != null && app.selectionBar.isShowing()));
                var sel = panel.getSelection();
                System.err.println("test-select: plain\n" + Quote.plain(b, sel));
                System.err.println("test-select: quote\n" + Quote.markdown(b, sel));
                System.err.println("test-select: reply file for " + app.selected().where() + " -> " + Quote.replyFile(app.selected().where(), null));
                if (app.selectionBar != null) Snapshot.write(app.selectionBar.getScene(), o.testSelect + "-popup.png");
                Snapshot.write(scene, o.testSelect + "-selected.png");
                // read aloud, without a voice: the words are stepped through by hand and each is lit in the terminal
                if (o.testRead) {
                    ReadTerminal.silent = true;
                    var reader = app.app.reader;
                    reader.start(app.selected(), b, sel);
                    var s = reader.spoken;
                    System.err.println("test-read: reading " + reader.reading() + ", bar shown " + app.footer.readBar.isVisible() + ", selection after " + panel.getSelection());
                    System.err.println("test-read: text [" + (s == null ? null : s.text().replace("\n", "|")) + "]");
                    if (s != null) Thread.ofPlatform().daemon().start(() -> {
                        var m = Pattern.compile("\\S+").matcher(s.text());
                        for (var n = 1; m.find() && n <= 9; n++) {
                            var from = m.start();
                            var to = m.end();
                            Platform.runLater(() -> reader.speaking(from, to, true));
                            Bench.sleep(450);
                            var word = s.text().substring(from, to);
                            if (n == 3 || n == 9) {
                                var shot = o.testSelect + "-reading" + n + ".png";
                                Platform.runLater(() -> {
                                    System.err.println("test-read: word " + word + " at row " + s.rows()[from] + " col " + s.cols()[from]);
                                    Snapshot.write(scene, shot);
                                });
                                Bench.sleep(300);
                            }
                        }
                        Platform.runLater(() -> { reader.stop(); System.err.println("test-read: stopped, bar shown " + app.footer.readBar.isVisible()); });
                    });
                }
            });
            Bench.sleep(1500);
            Platform.runLater(() -> {
                var panel = app.selected().widget.getTerminalPanel();
                Event.fireEvent(scene.getFocusOwner(), mouse(MouseEvent.MOUSE_CLICKED, 10, 10, MouseButton.SECONDARY, 1));
                System.err.println("test-select: after right-click, selection " + panel.getSelection() + ", popup " + (app.selectionBar != null));
            });
        });
        // what closing asks about: a bare shell (nothing), a shell running a program (ping), a sleeping tab (nothing); then the
        // hover on a sleeping tab's moon, and the update answer
        // PRP 10: tab 1 pinned, tab 2 shows a 7 s warning; the settings window open. Pictures: <snapshot>.rows.png and .settings.png
        if (o.testHibernation) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            Platform.runLater(() -> {
                app.tabs.get(0).pinned = true;
                app.tabs.get(1).warnUntil = System.currentTimeMillis() + 7000;
                Settings.cur.autoHibernate = true;
                app.app.refreshAll();
                SettingsWindow.show(app);
            });
            Bench.sleep(1500);
            Platform.runLater(() -> {
                Snapshot.write(scene, o.snapshot.replace(".png", ".rows.png"));
                Snapshot.write(SettingsWindow.open.getScene(), o.snapshot.replace(".png", ".settings.png"));
            });
        });
        if (o.testRunning) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            Platform.runLater(() -> {
                app.wake(app.tabs.get(1));
                try { app.tabs.get(1).connector.write("ping -n 40 127.0.0.1\r"); } catch (IOException e) { System.err.println("test-running: " + e); }
            });
            Bench.sleep(3500);
            Platform.runLater(() -> {
                for (var t : app.tabs) System.err.println("test-running: " + t.shown() + " live " + t.live() + " -> " + TabsWindow.running(t));
                // the hover on a sleeping tab's moon: a yellow sun
                for (var n : app.list.lookupAll(".list-cell")) {
                    if (n instanceof TabCell c && c.getItem() == app.tabs.get(2)) {
                        Event.fireEvent(c.wakeNow.getParent(), new MouseEvent(MouseEvent.MOUSE_ENTERED, 5, 5, 5, 5, MouseButton.NONE, 0,
                                false, false, false, false, false, false, false, false, false, false, null));
                        System.err.println("test-running: sun shown " + c.wakeNow.isVisible() + ", moon hidden " + !c.state.isVisible());
                    }
                }
                Platform.runLater(() -> Snapshot.write(scene, o.snapshot != null ? o.snapshot : "running.png"));
                System.err.println("test-running: update status [" + app.app.updates.status() + "] available " + app.app.updates.available() + " latest " + app.app.updates.latest + " error " + app.app.updates.error);
            });
        });
        // a scripted demo, for screenshots: one step per line of the file, tabs counted from 1 as listed
        //   wake N | select N | send N text (\r is Enter) | sleep MS | compose text | history | close-panel | key ctrl+v | selectall | shot FILE.png
        if (o.demo != null) Thread.ofPlatform().daemon().start(() -> {
            try {
                for (var line : Files.readAllLines(Path.of(o.demo))) {
                    var p = line.strip().split(" ", 3);
                    if (p[0].isEmpty() || p[0].startsWith("#")) continue;
                    if (p[0].equals("sleep")) { Bench.sleep(Long.parseLong(p[1])); continue; }
                    Platform.runLater(() -> {
                        try {
                            switch (p[0]) {
                                case "wake" -> app.wake(app.tabs.get(Integer.parseInt(p[1]) - 1));
                                case "select" -> app.list.getSelectionModel().select(Integer.parseInt(p[1]) - 1);
                                case "send" -> app.tabs.get(Integer.parseInt(p[1]) - 1).connector.write(p[2].replace("\\r", "\r").replace("\\e", "\u001b"));
                                case "compose" -> { app.toggleCompose(); app.composer.setText(line.strip().substring(8).replace("\\n", "\n")); }
                                case "history" -> app.showHistory();
                                case "close-panel" -> { app.hideHistory(); if (app.bottom.getChildren().contains(app.composer)) app.toggleCompose(); }
                                case "shot" -> Snapshot.write(scene, p[1]);
                                case "key" -> pressKeys(scene, p[1]);
                                case "selectall" -> app.selected().widget.getTerminalPanel().selectAll();
                                default -> System.err.println("demo: unknown step " + line);
                            }
                        } catch (Exception e) {
                            System.err.println("demo: " + line + ": " + e);
                        }
                    });
                }
            } catch (IOException e) {
                System.err.println("demo: " + e);
            }
        });
        // font size: Ctrl+= twice, Ctrl+- once, Ctrl+wheel up one notch, Ctrl+0; the size and the shown grid after each
        if (o.testFont != null) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            Runnable show = () -> {
                var t = app.selected();
                var grid = t != null && t.widget != null ? t.widget.getTerminalPanel().getTerminalSizeFromComponent() : null;
                System.err.println("test-font: size " + FontSize.get() + ", grid " + (grid == null ? "-" : grid.getColumns() + "x" + grid.getRows()));
            };
            Platform.runLater(show);
            for (var k : List.of(KeyCode.EQUALS, KeyCode.EQUALS, KeyCode.MINUS)) {
                Bench.sleep(600);
                Platform.runLater(() -> { press(scene, k, true, false); show.run(); });
            }
            Bench.sleep(600);
            Platform.runLater(() -> {
                var c = app.content;
                var b = c.localToScene(c.getLayoutBounds());
                Event.fireEvent(c, new ScrollEvent(ScrollEvent.SCROLL, b.getCenterX(), b.getCenterY(), b.getCenterX(), b.getCenterY(),
                        false, true, false, false, false, false, 0, 40, 0, 40, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                        ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, new PickResult(c, b.getCenterX(), b.getCenterY())));
                show.run();
            });
            Bench.sleep(1500);
            Platform.runLater(() -> Snapshot.write(scene, o.testFont + "-big.png"));
            Bench.sleep(600);
            Platform.runLater(() -> { press(scene, KeyCode.DIGIT0, true, false); show.run(); });
        });
        if (o.testKeys) Thread.ofPlatform().daemon().start(() -> {
            for (var k : List.of(KeyCode.T, KeyCode.T, KeyCode.TAB, KeyCode.W, KeyCode.W)) {
                Bench.sleep(1500);
                Platform.runLater(() -> press(scene, k, true, k != KeyCode.TAB));
                Bench.sleep(500);
                Platform.runLater(() -> System.err.println("test-keys: after " + k + " tab " + (app.tabs.indexOf(app.selected()) + 1)
                        + "/" + app.tabs.size() + ", focus on " + (scene.getFocusOwner() == null ? "nothing" : scene.getFocusOwner().getClass().getSimpleName())));
            }
        });
        // pictures: the window with the compose box open, and a tab's menu
        if (o.testLook != null) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(1000);
            Platform.runLater(() -> wakeAll(app));
            Bench.sleep(4500);
            Platform.runLater(() -> {
                app.toggleCompose();
                app.composer.setText("A message written in the compose box,\nsent to the tab with Ctrl+Enter.");
                // the figures from the user's example, so the badge colours can be seen side by side
                var mb = new long[] {266, 318, 398, 17};
                for (var i = 0; i < Math.min(4, app.tabs.size()); i++) app.tabs.get(i).ramBytes = mb[i] * 1024 * 1024;
                app.refresh();
            });
            Bench.sleep(800);
            Platform.runLater(() -> Snapshot.write(scene, o.testLook + "-main.png"));
            Platform.runLater(() -> {
                var menu = app.sidebar.menu(app.tabs.get(0));
                menu.show(app.stage);
                Platform.runLater(() -> Snapshot.write(menu.getScene(), o.testLook + "-menu.png"));
            });
        });
        // the compose box types into the tab: echo a marker, then read the screen
        if (o.testCompose) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            Platform.runLater(() -> {
                app.toggleCompose();
                app.composer.setText("echo COMPOSE-" + "OK");
                app.composer.send(true);
            });
            Bench.sleep(1500);
            Platform.runLater(() -> {
                var text = app.selected().screenText();
                System.err.println("test-compose: last lines:\n" + String.join("\n", text.lines().toList().subList(Math.max(0, (int) text.lines().count() - 4), (int) text.lines().count())));
                System.err.println("test-compose: output seen " + text.lines().anyMatch(l -> l.strip().equals("COMPOSE-OK"))
                        + ", box closed " + !app.bottom.getChildren().contains(app.composer) + ", focus on "
                        + (scene.getFocusOwner() == null ? "nothing" : scene.getFocusOwner().getClass().getSimpleName()));
            });
        });
        // windows: a tab out into a new window (still the same process), back again (the empty window vanishes), split
        // again for the save
        if (o.testWindows) Thread.ofPlatform().daemon().start(() -> {
            var a = app.app;
            Runnable state = () -> System.err.println("test-windows:   " + a.windows.size() + " windows "
                    + a.windows.stream().map(w -> w.tabs.stream().map(TerminalTab::where).toList()).toList());
            Bench.sleep(1500);
            Platform.runLater(() -> {
                wakeAll(app);
                var second = app.tabs.get(1);
                var pid = second.connector.process.pid();
                a.newWindow(second, 300, 300, app);
                System.err.println("test-windows: tab 2 to a new window; same process " + (second.live() && second.connector.process.pid() == pid));
                state.run();
            });
            Bench.sleep(2000);
            Platform.runLater(() -> {
                var w2 = a.windows.get(1);
                a.moveTo(w2.tabs.getFirst(), a.windows.getFirst(), Integer.MAX_VALUE);
                System.err.println("test-windows: moved back");
                state.run();
            });
            Bench.sleep(1500);
            Platform.runLater(() -> {
                a.newWindow(app.tabs.get(2), 400, 400, app);
                System.err.println("test-windows: split again");
                state.run();
            });
        });
        // history: a tab that printed a marker is closed, another hibernated; History finds the marker, previews it,
        // resumes it
        if (o.testHistory != null) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(1500);
            Platform.runLater(() -> wakeAll(app));
            Bench.sleep(2500);
            Platform.runLater(() -> app.tabs.getFirst().widget.getTerminalPanel().pasteText("echo HISTORY-MARKER-" + "ONE\r"));
            Bench.sleep(1500);
            Platform.runLater(() -> {
                app.close(app.tabs.getFirst());
                app.hibernate(app.tabs.getFirst());
            });
            Bench.sleep(3000);
            Platform.runLater(() -> {
                app.showHistory();
                app.historyPane.search.setText("history-marker-one");
            });
            Bench.sleep(2500);
            Platform.runLater(() -> {
                var p = app.historyPane;
                var e = p.chosen();
                System.err.println("test-history: all " + p.all.size() + " entries " + p.all.stream().map(x -> x.event + ":" + x.cwd).toList());
                System.err.println("test-history: search found " + p.results.getItems().size() + (e == null ? "" : ", first " + e.cwd
                        + ", preview has marker " + p.preview.getText().contains("HISTORY-MARKER-ONE")
                        + ", selection " + p.preview.getSelectedText()));
                Snapshot.write(scene, o.testHistory);
                var before = app.tabs.size();
                p.resume();
                System.err.println("test-history: resumed, tabs " + before + " -> " + app.tabs.size() + ", new tab live "
                        + app.selected().live() + " in " + app.selected().where() + ", history view closed " + !app.historyShown());
            });
        });
        // the order of rows: drops before or after a row, a new tab placed after the shown one
        if (o.testOrder) Thread.ofPlatform().daemon().start(() -> {
            Runnable order = () -> System.err.println("test-order:   " + app.tabs.stream().map(t -> t.separator ? "[" + t.shown() + "]" : t.shown()).toList());
            Bench.sleep(1200);
            Platform.runLater(() -> {
                System.err.println("test-order: start"); order.run();
                var a = app.tabs.get(1); var code = app.tabs.get(2); var b = app.tabs.get(3);
                app.drop(b, app.tabs.indexOf(code), false); System.err.println("test-order: b dropped on the top half of CODE"); order.run();
                app.drop(b, app.tabs.indexOf(code), true); System.err.println("test-order: b back under CODE"); order.run();
                app.drop(a, app.tabs.indexOf(code), true); System.err.println("test-order: a dropped on the bottom half of CODE"); order.run();
                app.drop(code, app.tabs.indexOf(a), false); System.err.println("test-order: CODE dropped on the top half of a"); order.run();
                app.list.getSelectionModel().select(a); app.add(); System.err.println("test-order: new tab from a"); order.run();
            });
        });
        // PRP 21: closing a tab beside hibernated tabs that their group hides must not bring one of them into sight, and
        // Ctrl+Shift+Z with such a tab shown must hide it. Tab 1 (live) is above every label; the group "g" hides its
        // hibernated tabs and holds a live tab L and two hibernated tabs h1, h2 right below it.
        if (o.testCloseAsleep) Thread.ofPlatform().daemon().start(() -> {
            var top = app.tabs.getFirst();
            var head = new TerminalTab[1];
            var live = new TerminalTab[1];
            var h = new TerminalTab[2];
            Runnable report = () -> {
                var sel = app.selected();
                var hs = sel == null ? null : app.headOf(sel);
                var selHidden = sel != null && !sel.live() && hs != null && hs.hideAsleep;
                System.err.println("test-close-asleep:   selected " + (sel == null ? "none" : sel.shown()) + ", group hides " + head[0].hideAsleep
                        + ", h1 hidden " + app.folded(h[0]) + ", h2 hidden " + app.folded(h[1])
                        + ", terminal shows selected " + (sel != null && app.content.getChildren().contains(sel.host)));
                System.err.println("test-close-asleep:   no hidden tab selected " + (sel != null && !selHidden));
            };
            Bench.sleep(1500);
            Platform.runLater(() -> {
                head[0] = app.adopt(app.app.wire(TerminalTab.separator(o, app.theme, "g")));
                head[0].hideAsleep = true;
                live[0] = app.adopt(app.app.wire(TerminalTab.fresh(o, app.theme)));
                live[0].custom.set("L");
                for (var i = 0; i < 2; i++) {
                    var s = new SavedTab();
                    s.title = "h" + (i + 1);
                    s.customTitle = s.title;
                    h[i] = app.adopt(app.app.wire(TerminalTab.restored(o, app.theme, s)));
                }
                app.list.getSelectionModel().select(live[0]);
                app.refresh();
            });
            Bench.sleep(2500);
            Platform.runLater(() -> {
                System.err.println("test-close-asleep: before: L shown, h1 and h2 asleep and hidden"); report.run();
                app.close(live[0]);
                System.err.println("test-close-asleep: L closed"); report.run();
            });
            Bench.sleep(800);
            Platform.runLater(() -> {
                System.err.println("test-close-asleep: a moment later"); report.run();
                var sel = app.selected();
                var ok = sel != null && !(sel.live() ? false : head[0].hideAsleep) && app.folded(h[0]) && app.folded(h[1]) && sel == top;
                System.err.println("test-close-asleep: PART 1 " + (ok ? "PASS" : "FAIL"));
                // the switcher can choose a hibernated tab of a hiding group; Ctrl+Shift+Z then hides it too
                app.list.getSelectionModel().select(h[0]);
            });
            Bench.sleep(500);
            Platform.runLater(() -> {
                System.err.println("test-close-asleep: h1 shown (chosen from the switcher)"); report.run();
                press(app.scene, KeyCode.Z, true, true);
            });
            Bench.sleep(500);
            Platform.runLater(() -> {
                System.err.println("test-close-asleep: after Ctrl+Shift+Z"); report.run();
                var ok = head[0].hideAsleep && app.folded(h[0]) && app.selected() != h[0] && app.selected() != null && !app.folded(app.selected());
                System.err.println("test-close-asleep: PART 2 " + (ok ? "PASS" : "FAIL"));
                Snapshot.write(app.scene, o.snapshot != null ? o.snapshot : "close-asleep.png");
            });
        });
        // separators: never chosen, not counted, skipped by Ctrl+Tab, kept on save
        if (o.testSeparators) Thread.ofPlatform().daemon().start(() -> {
            Runnable chosen = () -> System.err.println("test-separators:   chosen " + (app.selected() == null ? "none" : app.selected().where()));
            Bench.sleep(1500);
            Platform.runLater(() -> { System.err.println("test-separators: at start"); chosen.run(); });
            Platform.runLater(() -> { app.select(2); System.err.println("test-separators: Ctrl+3"); chosen.run(); });
            Platform.runLater(() -> { app.step(1); System.err.println("test-separators: Ctrl+Tab"); chosen.run(); });
            Platform.runLater(() -> { app.step(1); System.err.println("test-separators: Ctrl+Tab (wraps)"); chosen.run(); });
            Platform.runLater(() -> app.list.getSelectionModel().select(app.tabs.stream().filter(t -> t.separator).findFirst().orElseThrow()));
            Bench.sleep(500);
            Platform.runLater(() -> { System.err.println("test-separators: clicked a separator"); chosen.run(); });
            Platform.runLater(() -> { app.select(2); app.close(app.selected()); System.err.println("test-separators: closed tab 3"); chosen.run(); });
            Bench.sleep(800);
            Platform.runLater(() -> { System.err.println("test-separators: a moment later"); chosen.run(); });
            Platform.runLater(() -> Snapshot.write(scene, o.snapshot != null ? o.snapshot : "separators.png"));
        });
        // the tab menu's actions, on plain shells
        if (o.testMenu) Thread.ofPlatform().daemon().start(() -> {
            Runnable state = () -> System.err.println("test-menu:   " + app.tabs.stream()
                    .map(t -> (t.live() ? "live " : "asleep ") + t.where() + (t.sleeping != null && t.sleeping.screen != null ? " [text]" : ""))
                    .toList());
            Bench.sleep(1500);
            Platform.runLater(() -> { wakeAll(app); System.err.println("test-menu: restore all"); });
            Bench.sleep(3000);
            Platform.runLater(() -> { app.hibernate(app.tabs.get(1)); System.err.println("test-menu: hibernate tab 2"); });
            Bench.sleep(3000);
            Platform.runLater(state);
            Platform.runLater(() -> { app.duplicate(app.tabs.get(0)); System.err.println("test-menu: duplicate tab 1"); state.run(); });
            Bench.sleep(2000);
            Platform.runLater(() -> { app.closeTabs(List.copyOf(app.tabs.subList(0, 2))); System.err.println("test-menu: close above tab 3"); state.run(); });
            Bench.sleep(1500);
            Platform.runLater(() -> { app.closeTabs(List.copyOf(app.tabs.subList(1, app.tabs.size()))); System.err.println("test-menu: close below tab 1"); state.run(); });
            Bench.sleep(1000);
            Platform.runLater(() -> app.copyCommand(app.tabs.get(0)));
            Bench.sleep(3000);
            Platform.runLater(() -> System.err.println("test-menu: clipboard = " + javafx.scene.input.Clipboard.getSystemClipboard().getString()));
        });
        // Ctrl+2 jumps to tab 2, then waking all every sleeping tab
        if (o.testWakeAll) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(1500);
            Platform.runLater(() -> {
                Event.fireEvent(scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot(),
                        new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", KeyCode.DIGIT2, false, true, false, false));
                System.err.println("test-wakeall: after Ctrl+2 tab " + (app.tabs.indexOf(app.selected()) + 1));
                wakeAll(app);
            });
            Bench.sleep(2500);
            Platform.runLater(() -> System.err.println("test-wakeall: live " + app.tabs.stream().filter(TerminalTab::live).count()
                    + " of " + app.tabs.size() + ", button enabled " + !app.sidebar.toolbar.sessions.isDisabled() + ", focus on "
                    + (scene.getFocusOwner() == null ? "nothing" : scene.getFocusOwner().getClass().getSimpleName())));
        });
        // a restored tab: shown asleep, Enter wakes it, its shell starts in the saved folder, a cd is noticed
        if (o.testWake) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(1200);
            // as if the tab list had been clicked: the keys must come back to the tab
            Platform.runLater(() -> app.list.requestFocus());
            Bench.sleep(300);
            Platform.runLater(() -> report(app, scene, "before Enter, after a click on the list"));
            Platform.runLater(() -> press(scene, KeyCode.ENTER, false, false));
            Bench.sleep(4000);
            Platform.runLater(() -> report(app, scene, "after Enter"));
            Platform.runLater(() -> { try { app.selected().connector.write("cd /d C:\\Windows\\System32\r"); } catch (IOException e) { System.err.println(e); } });
            Bench.sleep(2500);
            Platform.runLater(() -> report(app, scene, "after cd"));
        });
        // Esc reaches the program: cmd clears the line on Esc, so "abc<Esc>x" must leave only "x"
        if (o.testEsc) Thread.ofPlatform().daemon().start(() -> {
            Bench.sleep(2500);
            var canvas = app.selected().widget.getTerminalPanel().getCanvas();
            Platform.runLater(() -> {
                typeText(canvas, "abc");
                fire(canvas, KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", KeyCode.ESCAPE);
                fire(canvas, KeyEvent.KEY_TYPED, "\u001b", "", KeyCode.UNDEFINED);
                fire(canvas, KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, "", KeyCode.ESCAPE);
                typeText(canvas, "x");
            });
            Bench.sleep(1500);
            Platform.runLater(() -> {
                var b = app.selected().widget.getTerminalTextBuffer();
                b.lock();
                try { System.err.println("test-esc screen:\n" + b.getScreenLines().strip()); } finally { b.unlock(); }
            });
        });
        if (o.snapshot != null) Snapshot.later(scene, o.snapshot, o.snapshotWait);
        if (o.quitAfter > 0) Thread.ofPlatform().daemon().start(() -> { Bench.sleep(o.quitAfter); Platform.runLater(app.app::quit); });
    }

    /** What the toolbar's sun used to do, for the test hooks: starts every sleeping tab, the shown one stays shown. */
    static void wakeAll(TabsWindow w) {
        for (var t : List.copyOf(w.tabs)) if (t.sleeping != null) w.start(t);
        var shown = w.selected();
        if (shown != null) {
            w.content.getChildren().setAll(shown.host);
            w.paint();
        }
        w.refresh();
        w.focusSoon();
    }

    static void typeText(javafx.scene.Node n, String s) {
        for (var c : s.toCharArray()) {
            var code = KeyCode.getKeyCode(String.valueOf(Character.toUpperCase(c)));
            fire(n, KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, String.valueOf(c), code);
            fire(n, KeyEvent.KEY_TYPED, String.valueOf(c), "", KeyCode.UNDEFINED);
            fire(n, KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, String.valueOf(c), code);
        }
    }

    static void fire(javafx.scene.Node n, javafx.event.EventType<KeyEvent> type, String ch, String text, KeyCode code) {
        Event.fireEvent(n, new KeyEvent(type, ch, text, code, false, false, false, false));
    }

    static void report(TabsWindow app, Scene scene, String when) {
        var t = app.selected();
        System.err.println("test-wake: " + when + ": " + (t.live() ? "live" : "asleep") + ", where " + t.where()
                + ", focus on " + (scene.getFocusOwner() == null ? "nothing" : scene.getFocusOwner().getClass().getSimpleName()));
    }

    /** `key meta+shift+e`: modifiers (ctrl, alt, shift, meta) and a KeyCode name, as one press to the focused node. */
    static void pressKeys(Scene scene, String spec) {
        var parts = List.of(spec.toLowerCase().split("[+]"));
        var mods = new HashSet<>(parts);
        var code = KeyCode.valueOf(parts.getLast().toUpperCase());
        var target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
        Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", code, mods.contains("shift"), mods.contains("ctrl"), mods.contains("alt"), mods.contains("meta")));
        // a real keyboard follows Ctrl+letter with the control character, which is what reaches the program
        if (mods.contains("ctrl") && !mods.contains("shift") && code.isLetterKey())
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_TYPED, String.valueOf((char) (code.getName().charAt(0) - 64)), "", KeyCode.UNDEFINED, false, true, false, false));
    }

    /** A key press as the keyboard would deliver it, sent to the focused node through the scene. */
    static void press(Scene scene, KeyCode code, boolean ctrl, boolean shift) {
        var target = scene.getFocusOwner() != null ? scene.getFocusOwner() : scene.getRoot();
        Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, "", code, shift, ctrl, false, false));
    }

    static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y, MouseButton button, int clicks) {
        return new MouseEvent(type, x, y, x + 300, y + 300, button, clicks, false, false, false, false,
                button == MouseButton.PRIMARY, false, button == MouseButton.SECONDARY, false, false, true, null);
    }

    private TestHooks() { }
}
