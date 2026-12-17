package fxterm.tabs;

/** One line of the switcher's list. `number` is a tab's number (the key that reaches it) or, on a window line, the window's. */
final class SwitcherRow {

    enum Kind { SECTION, WINDOW, GROUP, SUBGROUP, TAB }

    final Kind kind;
    final String text, colour;
    final TerminalTab tab;
    final int number;
    /** How deep the line sits in the tree (TreeLines); set where the list is built. */
    int depth;

    SwitcherRow(Kind kind, String text, String colour, TerminalTab tab, int number) {
        this.kind = kind;
        this.text = text;
        this.colour = colour;
        this.tab = tab;
        this.number = number;
    }
}
