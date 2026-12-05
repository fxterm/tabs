package fxterm.tabs;

import module java.base;

/** PRP 000W: a resume gets claude's options back, never its first prompt and never the old session choice.
 *  Compiled against the jar under test (run.sh). Prints ok/FAIL lines; exit 1 on any failure. */
public class ResumeArgsTest {
    static int fails;

    public static void main(String[] a) {
        check("options kept, @prompt dropped", "--dangerously-skip-permissions --model sonnet --name cfg-S @notes/plan.md",
                "--dangerously-skip-permissions --model sonnet --name cfg-S");
        check("a quoted prompt with dashes inside is dropped", "--model opus --name orch \"@notes/a.md then run `make check --jobs 4`\"",
                "--model opus --name orch");
        check("old session choices go", "--resume 1234 --dangerously-skip-permissions --session-id abcd -c --fork-session",
                "--dangerously-skip-permissions");
        check("--resume with no id (the picker) takes no prompt with it by mistake", "-r --model opus", "--model opus");
        check("several values for --add-dir, then a flag", "--add-dir C:/a C:/b --verbose hello", "--add-dir C:/a C:/b --verbose");
        check("an optional value is a value, as claude reads it", "--debug api hello", "--debug api");
        check("--name=value form", "--name=tab-1 --model=opus \"the prompt\"", "--name=tab-1 --model=opus");
        check("everything after -- is the prompt", "--model opus -- --not-a-flag", "--model opus");
        check("a value that starts with a dash stays with its option", "--system-prompt -terse- prompt", "--system-prompt -terse-");
        check("no options, only a prompt", "\"just a prompt\"", "");
        var s = new SavedTab();
        s.claudeSessionId = "00000000-1111-4222-8333-444444444444";
        s.claudeArgs = new ArrayList<>(List.of("--dangerously-skip-permissions", "--model", "sonnet", "--name", "cfg-S", "@notes/plan.md"));
        eq("a tab saved before the fix resumes without its prompt", String.join(" ", s.claudeCommand()),
                "claude --dangerously-skip-permissions --model sonnet --name cfg-S --resume 00000000-1111-4222-8333-444444444444");
        eq("flags() from a Windows command line skips the program", String.join(" ",
                ClaudeProbe.flags("claude  --dangerously-skip-permissions --model sonnet @notes/x.md --resume 0000")),
                "--dangerously-skip-permissions --model sonnet");
        System.exit(fails == 0 ? 0 : 1);
    }

    static void check(String what, String args, String want) {
        eq(what, String.join(" ", ClaudeArgs.resumable(ClaudeProbe.tokens(args))), want);
    }

    static void eq(String what, String got, String want) {
        if (got.equals(want)) System.out.println("ok   " + what);
        else { System.out.println("FAIL " + what + ": expected [" + want + "] got [" + got + "]"); fails++; }
    }
}
