package fxterm.tabs;

import module java.base;
import javafx.scene.text.*;

/** What a plain shell's row is called when its program gave it no real name (cmd's title is its own exe path): where it
 *  is. The home-relative path (~\code\app) or the full path when that fits the row without an ellipsis, else just the
 *  last folder's name. Fit is measured in the row's own font against the name column's width. */
final class TabName {

    static final Pattern SHELL = Pattern.compile("(?i)^(?:.*[\\\\/])?(?:cmd|powershell|pwsh|bash|wsl|zsh|fish|sh)(?:\\.exe)?$|^(?:shell|windows powershell|command prompt)$");
    static final Font FONT = Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, 15);

    /** True when the title is only the shell's own name or exe path (or empty): a program that sets a real title keeps it. */
    static boolean isShellTitle(String title) {
        return title == null || title.isBlank() || SHELL.matcher(title.strip()).matches();
    }

    /** The folder name that fits in px pixels, the most informative form first. */
    static String forWidth(String where, double px) {
        var last = last(where);
        var best = shorter(where);
        return best.equals(last) || width(best) > px - 4 ? last : best;
    }

    /** Under the home folder: ~ plus the rest; elsewhere the path as it is. */
    static String shorter(String where) {
        try {
            var home = Path.of(System.getProperty("user.home"));
            var p = Path.of(where);
            if (p.equals(home)) return "~";
            if (p.startsWith(home)) return "~" + File.separator + home.relativize(p);
        } catch (InvalidPathException e) { }
        return where;
    }

    static String last(String where) {
        try {
            var name = Path.of(where).getFileName();
            return name == null ? where : name.toString();
        } catch (InvalidPathException e) {
            return where;
        }
    }

    static double width(String s) {
        var t = new Text(s);
        t.setFont(FONT);
        return t.getLayoutBounds().getWidth();
    }

    private TabName() { }
}
