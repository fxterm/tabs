package fxterm.tabs;

import module java.base;

/** claude's command line read the way claude reads it (its options as `claude --help` lists them, 2.1.x), so a resume
 *  gets the same options and never the first prompt again (PRP 000W). An option that is not listed is taken as a flag. */
final class ClaudeArgs {
    static final Set<String>
            ONE = Set.of("--agent", "--agents", "--append-system-prompt", "--append-system-prompt-file", "--autocompact",
                    "--debug-file", "--effort", "--environment", "--fallback-model", "--input-format", "--json-schema",
                    "--max-budget-usd", "--model", "-n", "--name", "--output-format", "--permission-mode", "--permission-prompts",
                    "--permission-prompt-tool", "--plugin-dir", "--plugin-url", "--remote-control-session-name-prefix",
                    "--session-id", "--setting-sources", "--settings", "--system-prompt", "--system-prompt-file",
                    "--system-prompt-snapshot"),
            MANY = Set.of("--add-dir", "--allowedTools", "--allowed-tools", "--betas", "--disallowedTools", "--disallowed-tools",
                    "--file", "--mcp-config", "--tools"),
            MAYBE = Set.of("--cloud", "-d", "--debug", "--from-pr", "--prompt-suggestions", "--remote-control", "-r", "--resume",
                    "--teleport", "-w", "--worktree"),
            SESSION = Set.of("-r", "--resume", "--session-id", "-c", "--continue", "--fork-session", "--from-pr", "--teleport");

    /** The options to start it again with: each with its values, minus the prompt and whatever chose the session (the
     *  resume adds its own). */
    static List<String> resumable(List<String> args) {
        var out = new ArrayList<String>();
        for (var i = 0; i < args.size(); i++) {
            var t = args.get(i);
            if (t.equals("--")) break;
            if (!t.startsWith("-") || t.equals("-")) continue;
            var eq = t.indexOf('=');
            var name = eq > 0 ? t.substring(0, eq) : t;
            var option = new ArrayList<>(List.of(t));
            if (eq < 0) {
                if (ONE.contains(name) && i + 1 < args.size()) option.add(args.get(++i));
                else if (MAYBE.contains(name) && value(args, i + 1)) option.add(args.get(++i));
                else if (MANY.contains(name)) while (value(args, i + 1)) option.add(args.get(++i));
            }
            if (!SESSION.contains(name)) out.addAll(option);
        }
        return out;
    }

    static boolean value(List<String> args, int i) {
        return i < args.size() && !args.get(i).startsWith("-");
    }
}
