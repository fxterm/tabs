package fxterm.tabs;

import module java.base;
import com.techsenger.jeditermfx.core.model.*;

/** PRP 27: the turns of a tab, read from the buffer (history, then screen, oldest first) with a profile's patterns. For Claude Code that is
 *  the `claude-code` profile: a message of the user is `❯ text`, a reply `● text` (`⏺` on a Mac); a tool call is `● Name(...)` and the input
 *  box is the `❯` line under a rule of `─`, so neither is a turn. Looks at a line's first character before building its text. */
final class TurnIndex {

    static List<Turn> scan(TerminalTextBuffer b, TocMatcher m) {
        var turns = new ArrayList<Turn>();
        b.lock();
        try {
            var above = (TerminalLine) null;
            for (var buffer : List.of(b.getHistoryBuffer(), b.getScreenBuffer())) {
                for (var i = 0; i < buffer.getLineCount(); i++) {
                    var line = buffer.getLine(i);
                    if (m.hint(first(line))) m.turn(line, above).ifPresent(turns::add);
                    above = line;
                }
            }
        } finally {
            b.unlock();
        }
        return turns;
    }

    /** The first character actually written on the line (a line can start with empty entries or unwritten cells), without building its text; 0 when there is none. */
    static char first(TerminalLine line) {
        for (var entry : line.getEntries()) {
            var text = entry.getText();
            for (var j = 0; j < text.length(); j++) {
                var c = text.getBuf()[text.getStart() + j];
                if (c != 0) return c;
            }
        }
        return 0;
    }
}
