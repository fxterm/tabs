package fxterm.tabs;

import module java.base;
import com.techsenger.jeditermfx.core.model.TerminalLine;

/** PRP 27: a TocProfile with its patterns compiled. A pattern that does not compile is left out and named in `error`, so a profile being
 *  typed never breaks the contents: it just finds fewer points until the pattern is whole. */
final class TocMatcher {

    static final int SHOWN = 110;

    final Pattern user, userNotAfter, ai, aiIgnore;
    final String firstChars;
    final String error;

    private TocMatcher(TocProfile p, List<String> errors) {
        user = compile("Your lines", p.userRegex, errors);
        userNotAfter = compile("Not under", p.userNotAfter, errors);
        ai = compile("Replies", p.aiRegex, errors);
        aiIgnore = compile("Not when", p.aiIgnore, errors);
        firstChars = p.firstChars == null ? "" : p.firstChars;
        error = errors.isEmpty() ? null : String.join("\n", errors);
    }

    static TocMatcher of(TocProfile p) { return new TocMatcher(p, new ArrayList<>()); }

    static Pattern compile(String what, String regex, List<String> errors) {
        if (regex == null || regex.isBlank()) return null;
        try {
            return Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            errors.add(what + ": " + e.getDescription() + (e.getIndex() >= 0 ? " at " + e.getIndex() : ""));
            return null;
        }
    }

    /** Cheap test before the line's text is built. */
    boolean hint(char first) { return firstChars.isEmpty() || firstChars.indexOf(first) >= 0; }

    Optional<Turn> turn(TerminalLine line, TerminalLine above) {
        var text = line.getText().stripTrailing();
        var mine = pick(user, text);
        if (mine != null && !(userNotAfter != null && above != null && userNotAfter.matcher(above.getText().stripTrailing()).find()))
            return Optional.of(new Turn(line, true, cut(mine)));
        var reply = pick(ai, text);
        if (reply != null && !(aiIgnore != null && aiIgnore.matcher(reply).find())) return Optional.of(new Turn(line, false, cut(reply)));
        return Optional.empty();
    }

    /** Group 1 when the pattern has one, else the whole match; null when the line does not match or nothing is left of it. */
    static String pick(Pattern p, String text) {
        if (p == null) return null;
        var m = p.matcher(text);
        if (!m.find()) return null;
        var s = (m.groupCount() > 0 && m.group(1) != null ? m.group(1) : m.group()).strip();
        return s.isEmpty() ? null : s;
    }

    static String cut(String s) { return s.length() > SHOWN ? s.substring(0, SHOWN) + "…" : s; }
}
