package fxterm.tabs;

import module java.base;
import com.fasterxml.jackson.databind.node.*;
import com.techsenger.jeditermfx.ui.Lag;

/** `ctl lag id=`: how long typing takes in a tab, from its last 256 samples (PRP 27). echo: key until the program's answer is in the
 *  buffer (the program's and the pty's share); drawn: key until the repaint after it finished; frame: what one repaint costs the FX
 *  thread. In milliseconds. A read: nothing is typed or changed. */
final class LagView {

    static void read(TerminalTab t, ObjectNode out) {
        if (!t.live()) throw new IllegalArgumentException("tab " + t.id + " is not running");
        var lag = t.widget.getTerminalPanel().lag;
        out.set("echo", stats(lag.ms(Lag.ECHO)));
        out.set("drawn", stats(lag.ms(Lag.DRAWN)));
        out.set("frame", stats(lag.ms(Lag.FRAME)));
    }

    static ObjectNode stats(double[] s) {
        var o = Control.JSON.createObjectNode().put("n", s.length);
        if (s.length == 0) return o;
        return o.put("p50", round(s[s.length / 2])).put("p95", round(s[(int) (s.length * 0.95)])).put("max", round(s[s.length - 1]));
    }

    static double round(double ms) { return Math.round(ms * 10) / 10.0; }
}
