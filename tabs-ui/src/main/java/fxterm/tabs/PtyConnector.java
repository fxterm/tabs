package fxterm.tabs;

import module java.base;
import fxterm.pty4jffm.*;
import com.techsenger.jeditermfx.core.TtyConnector;
import com.techsenger.jeditermfx.core.util.TermSize;

/** A shell on a ConPTY, as the widget's connector. Reads straight off the process, no queue in between. */
public final class PtyConnector implements TtyConnector {

    /** Set by a claude-code session for its own children. A terminal started from one must not pass them on, or
     *  every claude in its tabs runs as a child session with transcript saving off. */
    /** By rule, not by list, because each claude version adds markers (AI_AGENT made claude draw itself as a
     *  subagent): every CLAUDE* variable, AI_AGENT, and cmd's NoDefaultCurrentDirectoryInExePath that claude sets for
     *  its own shells - except a variable the user defined in Windows (HKCU/HKLM Environment), which is theirs. */
    static boolean inheritedFromClaude(String name) {
        var n = name.toUpperCase(Locale.ROOT);
        return (n.startsWith("CLAUDE") || n.equals("AI_AGENT") || n.equals("NODEFAULTCURRENTDIRECTORYINEXEPATH"))
                && !userDefined().contains(n);
    }

    static Set<String> userDefined;

    /** Names set in the registry's Environment keys, read once with reg.exe. */
    static synchronized Set<String> userDefined() {
        if (userDefined != null) return userDefined;
        var names = new HashSet<String>();
        if (!Os.WIN) return userDefined = names;
        for (var key : List.of("HKCU\\Environment", "HKLM\\SYSTEM\\CurrentControlSet\\Control\\Session Manager\\Environment")) {
            try {
                var p = new ProcessBuilder("reg", "query", key).redirectErrorStream(true).start();
                for (var line : new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                    var m = Pattern.compile("^\\s{4}(\\S+)\\s+REG_").matcher(line);
                    if (m.find()) names.add(m.group(1).toUpperCase(Locale.ROOT));
                }
                p.waitFor(10, TimeUnit.SECONDS);
            } catch (IOException | InterruptedException e) {
                System.err.println("fxterm-tabs: could not read " + key + ": " + e);
            }
        }
        return userDefined = names;
    }

    /** cmd's prompt also sends its folder as OSC 9;9 (what Windows Terminal uses), invisible on screen; that is how a
     *  plain shell's folder after `cd` is known and saved. */
    static final String CWD_PROMPT = "$E]9;9;$P$E\\";
    static final Pattern OSC_CWD = Pattern.compile("\u001b]9;9;([^\u0007\u001b]*)(?:\u0007|\u001b\\\\)");

    final PtyProcess process;
    final Reader reader;
    final String name;
    final StringBuilder tail = new StringBuilder();
    volatile String promptCwd;

    /** `tabId` goes into the environment of everything the tab runs, so a program anywhere below it can say which tab it is in
     *  (a launch of `fxterm-tabs run`, `ctl whoami`), however many levels down and even when a process between has gone. */
    PtyConnector(List<String> argv, String cwd, int columns, int rows, String tabId, Map<String, String> extra) throws IOException {
        argv = batchViaCmd(argv, cwd);
        var env = new HashMap<>(System.getenv());
        env.put("TERM", "xterm-256color");
        env.put("FXTERM_TABS_TAB", tabId);
        env.putAll(extra);
        if (!Os.WIN) {
            env.put("COLORTERM", "truecolor");
            env.putIfAbsent("LANG", "en_US.UTF-8");
        }
        env.keySet().removeIf(PtyConnector::inheritedFromClaude);
        // the launcher's own settings (jr) are for this process, not for every program run in a tab
        env.computeIfPresent("JAVA_TOOL_OPTIONS", (k, v) -> v.contains("io.github.jarrunner") ? null : v);
        // `cmd` as well as `cmd.exe`: launchers write it either way, and without this the tab's folder stays where it was started
        if (!argv.isEmpty() && Path.of(argv.getFirst()).getFileName().toString().toLowerCase(Locale.ROOT).matches("cmd(\\.exe)?"))
            env.put("PROMPT", CWD_PROMPT + env.getOrDefault("PROMPT", "$P$G").replaceFirst("^CLINK ", ""));
        name = String.join(" ", argv);
        var dir = cwd != null && Files.isDirectory(Path.of(cwd)) ? cwd : System.getProperty("user.home");
        process = new PtyProcessBuilder().setCommand(argv.toArray(String[]::new)).setEnvironment(env)
                .setDirectory(dir).setInitialColumns(columns).setInitialRows(rows)
                .setConsole(false).setUseWinConPty(Os.WIN).start();
        reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8);
    }

    /** CreateProcessW tries only `name.exe` for a bare name, so `tool` (tool.bat) died with error 2; a bare name that
     *  PATH holds only as .bat or .cmd is run through cmd.exe /c. An argument cmd would read as a command of its own is
     *  refused (the tab says why) rather than run. */
    static List<String> batchViaCmd(List<String> argv, String cwd) throws IOException {
        if (!Os.WIN || argv.isEmpty()) return argv;
        var first = argv.getFirst();
        if (first.isEmpty() || first.contains("/") || first.contains("\\") || first.contains(".")) return argv;
        var dirs = new ArrayList<String>(List.of(System.getenv().getOrDefault("PATH", "").split(";")));
        dirs.addFirst(cwd != null ? cwd : System.getProperty("user.home"));
        for (var entry : dirs) {
            var d = entry.replace("\"", "");
            if (d.isBlank()) continue;
            if (Files.isRegularFile(Path.of(d, first + ".exe"))) return argv;
            if (Files.isRegularFile(Path.of(d, first + ".bat")) || Files.isRegularFile(Path.of(d, first + ".cmd"))) {
                for (var a : argv.subList(1, argv.size()))
                    if (!safeForCmd(a)) throw new IOException("Cannot run \"" + first + "\": it is a batch file, and cmd.exe would read part of the argument \""
                            + a + "\" as a command of its own (& | < > outside quotes, or a line break)");
                var out = new ArrayList<String>(List.of("cmd.exe", "/c"));
                out.addAll(argv);
                return out;
            }
        }
        return argv;
    }

    /** Whether cmd.exe takes the argument as text once it is quoted for CreateProcessW (quoted when it holds a space,
     *  tab or quote, an inner quote written \"): cmd knows no backslash escape, so every quote opens or closes its own
     *  quoting, and & | < > outside it act. */
    static boolean safeForCmd(String a) {
        if (a.indexOf('\n') >= 0 || a.indexOf('\r') >= 0) return false;
        var quoted = a.isEmpty() || a.chars().anyMatch(c -> c == ' ' || c == '\t' || c == '"');
        var inside = quoted;
        for (var c : a.toCharArray()) {
            if (c == '"') inside = !inside;
            else if (!inside && "&|<>".indexOf(c) >= 0) return false;
        }
        // an odd number of quotes inside would leave the next argument's quoting turned round
        return inside == quoted;
    }

    @Override public int read(char[] buf, int offset, int length) throws IOException {
        var n = reader.read(buf, offset, length);
        if (n > 0) watchCwd(buf, offset, n);
        return n;
    }

    /** Looks for the folder report in what was just read, keeping a short tail so one split across reads is found. */
    void watchCwd(char[] buf, int offset, int n) {
        tail.append(buf, offset, n);
        if (tail.indexOf("\u001b]9;9;") >= 0) {
            var m = OSC_CWD.matcher(tail);
            var end = -1;
            while (m.find()) { promptCwd = m.group(1); end = m.end(); }
            if (end > 0) tail.delete(0, end);
        }
        if (tail.length() > 1024) tail.delete(0, tail.length() - 512);
    }

    @Override public void write(byte[] b) throws IOException {
        var out = process.getOutputStream();
        out.write(b);
        out.flush();
    }

    @Override public void write(String s) throws IOException { write(s.getBytes(StandardCharsets.UTF_8)); }

    @Override public boolean isConnected() { return process.isAlive(); }

    @Override public void resize(TermSize size) { if (process.isAlive()) process.setWinSize(new WinSize(size.getColumns(), size.getRows())); }

    @Override public int waitFor() throws InterruptedException { return process.waitFor(); }

    @Override public boolean ready() throws IOException { return reader.ready(); }

    @Override public String getName() { return name; }

    /** Ends the shell and, on a Mac, everything it started: a ConPTY takes its whole tree with it on Windows, but closing a
     *  Unix pty only hangs up the shell, which can outlive it with its children (a claude kept running after its tab
     *  was hibernated, and was then resumed a second time). Stragglers are killed after two seconds. */
    @Override public void close() {
        var tree = Os.WIN ? List.<ProcessHandle>of() : ProcessHandle.of(process.pid()).map(h -> h.descendants().toList()).orElse(List.of());
        process.destroy();
        tree.forEach(ProcessHandle::destroy);
        if (!tree.isEmpty()) Thread.ofPlatform().daemon().start(() -> {
            try { Thread.sleep(2_000); } catch (InterruptedException e) { return; }
            tree.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
            if (process.isAlive()) process.destroyForcibly();
        });
    }
}
