package fxterm.tabs;

import module java.base;

/** PRP 27: the saved TOC profiles (~/fxterm/tabs/toc-profiles.json) and the choice of one for a tab: the one the user chose in that tab,
 *  else the first automatic one whose command pattern matches the tab, else "claude-code". */
final class TocProfiles {

    static final Path FILE = WindowState.FILE.resolveSibling("toc-profiles.json");

    /** The saved profiles, with the built-in claude-code one added when the file has none by that name. */
    static List<TocProfile> load() {
        var all = new ArrayList<TocProfile>();
        try {
            if (Files.isReadable(FILE)) all.addAll(WindowState.JSON.readerForListOf(TocProfile.class).<List<TocProfile>>readValue(FILE.toFile()));
        } catch (IOException e) {
            System.err.println("fxterm-tabs: toc-profiles.json unreadable, kept as toc-profiles.json.unreadable: " + e);
            try { Files.copy(FILE, FILE.resolveSibling("toc-profiles.json.unreadable"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) { }
        }
        if (named(all, TocProfile.CLAUDE).isEmpty()) all.addFirst(TocProfile.claude());
        return all;
    }

    static void save(List<TocProfile> all) {
        try {
            Files.createDirectories(FILE.getParent());
            WindowState.JSON.writerWithDefaultPrettyPrinter().writeValue(FILE.toFile(), all);
        } catch (IOException e) {
            System.err.println("fxterm-tabs: toc profiles not saved: " + e);
        }
    }

    static Optional<TocProfile> named(List<TocProfile> all, String name) {
        return name == null ? Optional.empty() : all.stream().filter(p -> p.name.equals(name)).findFirst();
    }

    /** `forced` (a name, may be empty), else what the user chose in the tab, else the automatic pick, else claude-code. */
    static TocProfile pick(TerminalTab tab, List<TocProfile> all, String forced) {
        return named(all, forced).or(() -> named(all, tab.tocProfile)).or(() -> auto(tab, all)).orElseGet(() -> named(all, TocProfile.CLAUDE).orElseThrow());
    }

    /** The first profile that picks itself and whose command pattern matches the tab's start command or any process running in it. */
    static Optional<TocProfile> auto(TerminalTab tab, List<TocProfile> all) {
        var commands = commands(tab);
        return all.stream().filter(p -> p.auto && !p.command.isBlank()).filter(p -> matches(p.command, commands)).findFirst();
    }

    static boolean matches(String regex, List<String> commands) {
        try {
            var p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            return commands.stream().anyMatch(c -> p.matcher(c).find());
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    /** The tab's start command and the command of every process under its shell, `\` read as `/`. Windows does not give the arguments of a
     *  running process, only its program's path; Linux and Mac give both. */
    static List<String> commands(TerminalTab tab) {
        var out = new ArrayList<String>();
        if (tab.argv != null) out.add(String.join(" ", tab.argv));
        if (tab.connector != null) ProcessHandle.of(tab.connector.process.pid()).ifPresent(root -> Stream.concat(Stream.of(root), root.descendants())
                .forEach(h -> h.info().commandLine().or(() -> h.info().command()).ifPresent(out::add)));
        return out.stream().map(c -> c.replace('\\', '/')).toList();
    }
}
