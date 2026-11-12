package fxterm.tabs;

import com.techsenger.jeditermfx.core.model.TerminalLine;

/** One entry of a tab's contents: a message the user sent or a reply of Claude's, with the buffer line it starts at (the line object, so it is found again wherever output has pushed it). */
record Turn(TerminalLine line, boolean user, String text) { }
