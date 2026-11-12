package com.techsenger.jeditermfx.ui;

import com.techsenger.jeditermfx.core.model.TerminalLine;
import com.techsenger.jeditermfx.core.model.TerminalTextBuffer;
import java.util.OptionalInt;

/** fxterm-tabs fork (PRP 27): keeps what the user is reading where it is. The view is remembered as the line object at its top, not as a
 *  number: the buffer moves the same line objects from the screen into history, so the line is found again wherever output has pushed it,
 *  however many lines arrived and whatever the program did to the screen (Claude Code erases, inserts and rewrites rows, and flushes a
 *  whole reply into history at once; counting scrolls, as the original did, drifted by the wrong amount each time). */
final class ViewAnchor {

    TerminalLine line;
    boolean dirty = true, locked;

    void drop() { line = null; dirty = false; }

    boolean active() { return line != null || dirty; }

    /** Remembers the line at the top of the view; `origin` is the view's top row counted from the screen's first row (0 or negative). */
    void capture(TerminalTextBuffer b, int origin) {
        dirty = false;
        var history = b.getHistoryBuffer();
        var h = history.getLineCount();
        var top = h + origin;
        var screen = b.getScreenBuffer();
        line = top < 0 ? null : top < h ? history.getLine(top) : top - h < screen.getLineCount() ? screen.getLine(top - h) : null;
    }

    /** The origin that puts the remembered line at the top of the view again, or empty when it is gone (scrolled out of the history). */
    OptionalInt resolve(TerminalTextBuffer b) {
        if (line == null) return OptionalInt.empty();
        var history = b.getHistoryBuffer();
        var screen = b.getScreenBuffer();
        var h = history.getLineCount();
        for (var i = screen.getLineCount() - 1; i >= 0; i--) if (screen.getLine(i) == line) return OptionalInt.of(i);
        for (var i = h - 1; i >= 0; i--) if (history.getLine(i) == line) return OptionalInt.of(i - h);
        return OptionalInt.empty();
    }
}
