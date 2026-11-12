package com.techsenger.jeditermfx.ui;

import java.util.Arrays;

/** fxterm-tabs fork (PRP 27): which screen rows changed since they were last drawn. A Canvas keeps what was drawn on it, so a frame
 *  only needs the rows whose fingerprint differs; the row below a changed one is drawn too, so a glyph that spills into it is covered
 *  the way a full draw covers it. Anything that is not a plain row (a selection, a find, read-aloud, composed input), a new size or font,
 *  and every few seconds as a safety net, draw everything. */
final class RowDamage {

    static final long SAFETY_NANOS = 3_000_000_000L;

    long[] last = new long[0], now = new long[0];
    boolean[] redraw = new boolean[0];
    boolean all = true, lastOverlay;
    double w, h, cw, ch;
    long fullAt;

    void invalidate() { all = true; }

    /** Starts a frame. */
    void begin(int rows, double w, double h, double cw, double ch, boolean overlay) {
        var t = System.nanoTime();
        if (rows != now.length) { now = new long[rows]; last = new long[rows]; redraw = new boolean[rows]; all = true; }
        if (w != this.w || h != this.h || cw != this.cw || ch != this.ch || overlay || lastOverlay || t - fullAt > SAFETY_NANOS) all = true;
        this.w = w; this.h = h; this.cw = cw; this.ch = ch; lastOverlay = overlay;
        Arrays.fill(now, 0);
    }

    void add(int row, long v) {
        if (row < 0 || row >= now.length) return;
        var m = (now[row] + v) * 0x9E3779B97F4A7C15L;
        now[row] = m ^ (m >>> 29);
    }

    /** After every row has been added: decides what to draw. */
    void decide() {
        var prev = false;
        for (var r = 0; r < now.length; r++) {
            var changed = now[r] != last[r];
            redraw[r] = all || changed || prev;
            prev = changed;
        }
        if (all) fullAt = System.nanoTime();
    }

    boolean redraw(int row) { return all || row < 0 || row >= redraw.length || redraw[row]; }

    /** After the frame is drawn. */
    void commit() {
        System.arraycopy(now, 0, last, 0, now.length);
        all = false;
    }
}
