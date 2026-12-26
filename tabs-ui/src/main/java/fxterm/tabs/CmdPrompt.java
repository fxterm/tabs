package fxterm.tabs;

import module java.base;

/** The prompt of a cmd tab. A prompt the user set in %PROMPT% is kept; the plain default becomes two lines (folder,
 *  then the mark you type after), and with Clink also the git branch and time (prompt.lua, next to this class). */
final class CmdPrompt {

    static final String TWO_LINES = "$E[1;36m$P$E[0m$_$E[32m\u276f$E[0m$S";

    static void apply(Map<String, String> env) {
        // Clink leaves its tag in the variable, a backspace after each letter so that cmd does not show it
        var own = env.getOrDefault("PROMPT", "$P$G").replace(PtyConnector.CWD_PROMPT, "").replaceFirst("^(?:[CLINK ]\\x08)+|^CLINK ", "");
        var plain = own.equalsIgnoreCase("$P$G") || own.equals(TWO_LINES);
        env.put("PROMPT", PtyConnector.CWD_PROMPT + (plain ? TWO_LINES : own));
        if (!plain) return;
        try (var in = CmdPrompt.class.getResourceAsStream("prompt.lua")) {
            var dir = Files.createDirectories(Home.of("clink"));
            var file = dir.resolve("prompt.lua");
            var script = in.readAllBytes();
            if (!Files.exists(file) || !Arrays.equals(Files.readAllBytes(file), script)) Files.write(file, script);
            env.merge("CLINK_PATH", dir.toString(), (old, ours) -> old.contains(ours) ? old : old + ";" + ours);
        } catch (IOException e) {
            System.err.println("fxterm-tabs: no Clink prompt: " + e);
        }
    }

    private CmdPrompt() { }
}
