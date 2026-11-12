package fxterm.tabs;

import module java.base;
import com.techsenger.jeditermfx.core.model.*;

/** PRP 27: the turns of a Claude Code conversation, read from the buffer, history and screen, oldest first. Claude Code draws a message
 *  of the user as `❯ text` and a reply as `● text` (`⏺` on a Mac) at the start of a line; a tool call is `● Name(...)`, and the input
 *  box is the `❯` line under a rule of `─`, so neither is a turn. Looks at the first character of a line before building its text. */
final class TurnIndex {

    static final int SHOWN = 110;

    static List<Turn> scan(TerminalTextBuffer b) {
        var turns = new ArrayList<Turn>();
        b.lock();
        try {
            var rule = false;
            for (var buffer : List.of(b.getHistoryBuffer(), b.getScreenBuffer())) {
                for (var i = 0; i < buffer.getLineCount(); i++) {
                    var line = buffer.getLine(i);
                    var c = first(line);
                    if ((c == '❯' && !rule) || c == '●' || c == '⏺') add(turns, line, c == '❯');
                    rule = c == '─';
                }
            }
        } finally {
            b.unlock();
        }
        return turns;
    }

    static void add(List<Turn> turns, TerminalLine line, boolean user) {
        var text = line.getText().stripTrailing();
        if (text.length() < 3 || text.charAt(1) != ' ') return;
        text = text.substring(2).strip();
        if (text.isEmpty() || !user && tool(text)) return;
        turns.add(new Turn(line, user, text.length() > SHOWN ? text.substring(0, SHOWN) + "…" : text));
    }

    static final Pattern TOOL = Pattern.compile("^[\\w.:-]+\\(|\\(MCP\\)\\(");

    /** `Bash(...)`, `Update(...)`, an MCP call: a name straight into an opening bracket. */
    static boolean tool(String text) { return TOOL.matcher(text).find(); }

    static char first(TerminalLine line) {
        var entries = line.getEntries();
        if (entries.isEmpty()) return 0;
        var text = entries.getFirst().getText();
        return text.length() == 0 ? 0 : text.getBuf()[text.getStart()];
    }
}
