package fxterm.tabs;

import com.techsenger.jeditermfx.core.*;
import com.techsenger.jeditermfx.core.emulator.ColorPalette;
import com.techsenger.jeditermfx.ui.TerminalActionPresentation;
import com.techsenger.jeditermfx.ui.settings.DefaultSettingsProvider;
import java.util.List;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.text.Font;

/** The widget's settings: Tabby's colours, a capped scrollback, no bell. */
public final class Theme extends DefaultSettingsProvider {

    final String family;
    final int scrollback, fps;
    final TerminalColor fg, bg;
    final ColorPalette palette;

    Theme(TabbyTheme t, Options o) {
        this.family = o.family;
        this.scrollback = o.scrollback;
        this.fps = o.fps;
        this.fg = color(t.foreground);
        this.bg = color(t.background);
        this.palette = new Palette(t.colors);
    }

    static TerminalColor color(String hex) {
        var rgb = TabbyTheme.rgb(hex);
        return new TerminalColor((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff);
    }

    /** The size is read each time, so a change with Ctrl+= / Ctrl+- or pinch reaches every tab (see FontSize). */
    @Override public Font getTerminalFont() { return Font.font(family, FontSize.get()); }
    @Override public float getTerminalFontSize() { return (float) FontSize.get(); }
    /** A little air between rows; full-screen programs keep the exact grid. */
    @Override public float getLineSpacing() { return 1.15f; }
    @Override public boolean shouldDisableLineSpacingForAlternateScreenBuffer() { return true; }

    /** Off a Mac, Ctrl+C copies when text is selected (else it interrupts, see TerminalPanel.handleCopy) and Ctrl+V
     *  pastes (with no text on the clipboard the key goes to the program). The Ctrl+Shift and Insert keys work too. */
    @Override public TerminalActionPresentation getCopyActionPresentation() {
        return Os.MAC ? super.getCopyActionPresentation() : new TerminalActionPresentation("Copy", List.of(
                new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_DOWN),
                new KeyCodeCombination(KeyCode.C, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN),
                new KeyCodeCombination(KeyCode.INSERT, KeyCombination.CONTROL_DOWN)));
    }
    @Override public TerminalActionPresentation getPasteActionPresentation() {
        return Os.MAC ? super.getPasteActionPresentation() : new TerminalActionPresentation("Paste", List.of(
                new KeyCodeCombination(KeyCode.V, KeyCombination.CONTROL_DOWN),
                new KeyCodeCombination(KeyCode.V, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN),
                new KeyCodeCombination(KeyCode.INSERT, KeyCombination.SHIFT_DOWN)));
    }
    @Override public ColorPalette getTerminalColorPalette() { return palette; }
    @Override public TextStyle getDefaultStyle() { return new TextStyle(fg, bg); }
    @Override public TerminalColor getDefaultBackground() { return bg; }
    @Override public TerminalColor getDefaultForeground() { return fg; }
    @Override public boolean useInverseSelectionColor() { return false; }
    @Override public TextStyle getSelectionColor() { return new TextStyle(new TerminalColor(255, 255, 255), new TerminalColor(38, 79, 120)); }
    @Override public int getBufferMaxLinesCount() { return scrollback; }
    @Override public boolean audibleBell() { return false; }
    @Override public int maxRefreshRate() { return fps; }
    /** Copying is the Copy button of the popup a selection brings up (as in Windows Terminal), not automatic. */
    @Override public boolean copyOnSelect() { return false; }
    /** Links are underlined all the time, so it shows what can be clicked. */
    @Override public com.techsenger.jeditermfx.core.HyperlinkStyle.HighlightMode getHyperlinkHighlightingMode() {
        return com.techsenger.jeditermfx.core.HyperlinkStyle.HighlightMode.ALWAYS_WITH_ORIGINAL_COLOR;
    }
}
