package com.techsenger.jeditermfx.ui;

import com.techsenger.jeditermfx.core.StyledTextConsumer;
import com.techsenger.jeditermfx.core.TextStyle;
import com.techsenger.jeditermfx.core.model.CharBuffer;
import java.util.function.ToIntFunction;

/** fxterm-tabs fork (PRP 27): walks the visible rows the way the drawing does, but only fingerprints them into a RowDamage. `extra` says
 *  what else changes how a style looks right now (a hovered link, a blink phase). */
final class RowHasher implements StyledTextConsumer {

    final RowDamage damage;
    final int columns;
    final ToIntFunction<TextStyle> extra;

    RowHasher(RowDamage damage, int columns, ToIntFunction<TextStyle> extra) {
        this.damage = damage;
        this.columns = columns;
        this.extra = extra;
    }

    @Override
    public void consume(int x, int y, TextStyle style, CharBuffer characters, int startRow) {
        var h = 31L * x + style.hashCode() * 17L + extra.applyAsInt(style);
        var buf = characters.getBuf();
        for (int i = characters.getStart(), end = i + characters.length(); i < end; i++) h = h * 31 + buf[i];
        damage.add(y - startRow, h);
    }

    @Override
    public void consumeNul(int x, int y, int nulIndex, TextStyle style, CharBuffer characters, int startRow) {
        damage.add(y - startRow, (31L * x + nulIndex) * 131 + characters.length() * 7L + style.hashCode() + 0x5bd1e995L);
    }

    @Override
    public void consumeQueue(int x, int y, int nulIndex, int startRow) {
        if (x < columns) damage.add(y - startRow, (31L * x + nulIndex) * 257 + columns - x + 0x1b873593L);
    }
}
