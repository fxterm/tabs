package fxterm.tabs;

import module java.base;
import java.lang.management.ManagementFactory;
import javafx.application.Platform;

/** Puts idle Claude tabs to sleep, like a browser's tab hibernation, only when Settings say so (off by default).
 *  Once a minute it picks the hidden live tab whose claude has been idle longest (at least idleMin), never a pinned one,
 *  never one that was just cancelled, and only when RAM is short if that is asked for. With a warning set the tab first
 *  shows a countdown (TerminalTab.warnUntil) in its row; selecting the tab, Cancel or Pin ends it. One tab at a time. */
public final class Hibernator {

    final Supplier<List<TerminalTab>> hidden;
    final Options o;
    final Consumer<SavedTab> slept;
    final Runnable refresh;
    long lastCheck;
    TerminalTab warned;

    Hibernator(Supplier<List<TerminalTab>> hidden, Options o, Consumer<SavedTab> slept, Runnable refresh) {
        this.hidden = hidden;
        this.o = o;
        this.slept = slept;
        this.refresh = refresh;
    }

    void start() {
        Thread.ofPlatform().daemon().name("hibernator").start(() -> {
            while (true) {
                try { Thread.sleep(1_000); } catch (InterruptedException e) { return; }
                try { tick(); } catch (RuntimeException e) { System.err.println("fxterm-tabs: hibernator: " + e); }
            }
        });
    }

    static long freeMb() {
        if (Os.MAC) return Os.freeMb();
        var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return os.getFreeMemorySize() / (1024 * 1024);
    }

    void tick() {
        var s = Settings.effective(o);
        var now = System.currentTimeMillis();
        if (warned != null) { step(s, now); return; }
        if (!s.autoHibernate || now - lastCheck < 60_000) return;
        lastCheck = now;
        if (s.onlyWhenRamShort && freeMb() >= s.ramShortMb) return;
        pick(s, now, null).ifPresent(c -> {
            if (s.warnSeconds <= 0) { go(c.tab(), c.claude()); return; }
            c.tab().warnUntil = now + s.warnSeconds * 1000L;
            warned = c.tab();
            refresh.run();
        });
    }

    /** One second of a countdown: ended by the user, still valid, or due. */
    void step(Settings s, long now) {
        var t = warned;
        var wanted = s.autoHibernate && t.warnUntil != 0;
        if (wanted && now < t.warnUntil && hiddenNow().contains(t) && !t.pinned) { Platform.runLater(refresh); return; }
        var due = wanted && now >= t.warnUntil;
        var again = due ? pick(s, now, t) : Optional.<Candidate>empty();
        warned = null;
        t.warnUntil = 0;
        if (again.isPresent()) go(t, again.get().claude());
        else {
            t.snoozeUntil = now + s.idleMin * 60_000L;
            Platform.runLater(refresh);
        }
    }

    record Candidate(TerminalTab tab, ClaudeProbe claude) { }

    List<TerminalTab> hiddenNow() {
        var tabs = new CompletableFuture<List<TerminalTab>>();
        Platform.runLater(() -> tabs.complete(List.copyOf(hidden.get())));
        return tabs.join();
    }

    Optional<Candidate> pick(Settings s, long now, TerminalTab only) {
        var cutoff = now - s.idleMin * 60_000L;
        return hiddenNow().stream()
                .filter(t -> t.connector != null && !t.pinned && t.snoozeUntil <= now && (only == null || t == only))
                .flatMap(t -> ClaudeProbe.of(t.connector.process.pid()).map(c -> new Candidate(t, c)).stream())
                .filter(c -> c.claude().idle() && c.claude().statusUpdatedAt < cutoff)
                .min(Comparator.comparingLong(c -> c.claude().statusUpdatedAt));
    }

    void go(TerminalTab tab, ClaudeProbe claude) {
        var saved = tab.decorate(claude.withArgs(ClaudeProbe.commandLines()).saved(tab.title.get()));
        Platform.runLater(() -> {
            if (!tab.live() || tab.pinned) return;
            slept.accept(saved);
            tab.sleep(saved);
            refresh.run();
        });
    }
}
