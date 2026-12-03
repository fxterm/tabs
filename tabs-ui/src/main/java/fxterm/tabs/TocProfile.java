package fxterm.tabs;

/** PRP 27: a named recipe for finding the contents points of a tab's text: which lines are things the user typed, which are replies, and for
 *  which program it is picked by itself. All patterns are Java regular expressions, so they mean the same on Windows, Linux and Mac. Kept
 *  in ~/fxterm/tabs/toc-profiles.json; "claude-code" is built in, is the default, and doubles as the sample to copy from. */
public final class TocProfile {

    public static final String CLAUDE = "claude-code";

    /** The profile's name. */
    public String name = "";
    /** A line matching this is a point of the user's; group 1 (else the whole match) is the text shown. */
    public String userRegex = "";
    /** The point is skipped when the line above matches this (Claude Code's input box is a `❯` line under a `─` rule). */
    public String userNotAfter = "";
    /** A line matching this is a point of the program's own (a reply); group 1 (else the whole match) is the text shown. */
    public String aiRegex = "";
    /** A reply whose shown text matches this is skipped (Claude Code's tool calls, `Bash(...)`). */
    public String aiIgnore = "";
    /** Speed: only lines starting with one of these characters are tested; empty tests every line. */
    public String firstChars = "";
    /** Picked by itself for a tab whose start command or running processes match this (case ignored, `\` read as `/`). */
    public String command = "";
    /** Whether `command` picks this profile by itself when the contents open. */
    public boolean auto;

    static TocProfile claude() {
        var p = new TocProfile();
        p.name = CLAUDE;
        p.userRegex = "^❯ +(.+)$";
        p.userNotAfter = "^─";
        p.aiRegex = "^[●⏺] +(.+)$";
        p.aiIgnore = "^[\\w.:-]+\\(|\\(MCP\\)\\(";
        p.firstChars = "❯●⏺";
        p.command = "(^|[/ \"'])(claude|fclaude|pclaude|claude-code)(\\.exe|\\.cmd|\\.bat|\\.js)?([\"' ]|$)";
        p.auto = true;
        return p;
    }

    TocProfile copy() {
        var c = new TocProfile();
        c.name = name; c.userRegex = userRegex; c.userNotAfter = userNotAfter; c.aiRegex = aiRegex; c.aiIgnore = aiIgnore;
        c.firstChars = firstChars; c.command = command; c.auto = auto;
        return c;
    }
}
