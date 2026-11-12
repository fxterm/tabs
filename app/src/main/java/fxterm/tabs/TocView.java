package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.node.*;

/** `ctl toc id= [go=<n>] [profile=<name>]`: the turns of a tab (user messages and Claude's replies, oldest first) as {n, user, text}; go=<n> takes the tab's view to turn n and holds it
 *  there (the same as clicking it in the contents panel). A read except for go. */
final class TocView {

    static void read(TerminalTab t, int go, String profile, ObjectNode out) {
        if (!t.live()) throw new IllegalArgumentException("tab " + t.id + " is not running");
        var chosen = TocProfiles.pick(t, TocProfiles.load(), profile);
        var turns = TurnIndex.scan(t.widget.getTerminalTextBuffer(), TocMatcher.of(chosen));
        out.put("profile", chosen.name);
        var list = out.putArray("turns");
        for (var i = 0; i < turns.size(); i++) list.addObject().put("n", i).put("user", turns.get(i).user()).put("text", turns.get(i).text());
        if (go >= 0) out.put("shown", go < turns.size() && t.widget.getTerminalPanel().showLine(turns.get(go).line()));
        var v = t.widget.getTerminalPanel().viewTop();
        out.put("top", v[0]).put("history", v[1]).put("locked", t.widget.getTerminalPanel().isViewLocked());
    }
}
