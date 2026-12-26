<p align="center"><img src="docs/icon.png" width="96" alt=""></p>

# Tabs

Full name **FxTerminalTabs**; we simply call it **Tabs**. The project and its files are named `fxterm-tabs` (organisation [fxterm](https://fxterm.github.io)).

A terminal for Windows and macOS with vertical tabs, made for long sessions with AI coding agents such as Claude Code. Tabs sleep and wake like a browser's, every session can be found again in History, and several windows share one process. An idle window uses a few tens of MB.

Status: 0.3, early releases. Windows is the main platform; macOS (Apple silicon and Intel) is new in 0.1.4 and tested far less.

![Tabs with two groups of tabs, the title bar at the top of the list, and a blue wash around the terminal](docs/screenshots/main.png)

## What it does, with examples

### The title bar is at the top of the tab list

There is no title strip across the window, so the terminal gets the full height. The icon, the name and the minimise, maximise and close buttons sit at the top of the tab list (on a Mac they are drawn as the coloured lights, in the same places, and green maximises). Drag the window by that row or by the empty space under "+"; double-click maximises, and the Windows 11 snap layouts work on the maximise button. In a narrow list the name hides. The row comes from [vertbar](https://github.com/littlejlib/vertbar). A host that embeds the Tabs window keeps the system's title bar.

### Vertical tabs, grouped

Each tab shows three lines: its title, its folder's name, and the full path. A number in the corner is the key that reaches it (Ctrl+1 or Alt+1 for the first). In the picture above, **Backend**, **Frontend** and **Later** are separators: labels that group the tabs under them. Add one with the "⎯ label" button under the list, or with "Insert separator above" in a tab's menu. Separators are never selected and are skipped by Ctrl+Tab and the number keys.

Click a label to fold its group. Each label also has a **Zz** button at its right end for the group's sleeping tabs: it shows how many there are ("Zz 3"); click it and the sleeping tabs are hidden, leaving the live ones, and the button turns solid and counts what is hidden ("Zz 3 hidden"), so nothing is ever silently gone. Click again to show them. Hidden tabs keep their places, so the order of your list does not change; the tab you are looking at always stays in view, and a tab you wake appears at once. Ctrl+Shift+Z does the same for the group of the shown tab, and the label's menu has it too. The choice is saved with the label.

Give a tab a colour from its menu (right-click, Colour) and the colour shows as a strip at its left edge. The active tab is a lighter row with white text. If you prefer the whole row in the tab's colour, start Tabs with `--tab-fill full`.

A tab that is running a PRP (of the [proj](https://littlejlib.github.io/proj/) tool) has two more entries at the top of that menu: open the PRP in notepadfx, and make a new sub-file of it.

Drag a tab to reorder it (or press Ctrl+Shift+PgUp / PgDn). A new tab opens just after the current one.

### Groups inside groups: workspace, org, project

Labels can sit inside each other: a group, a sub-group in it, another in that, as deep as needed. Three levels cover most work: the **workspace** (the nearest folder that holds a `wsinfo.json`), the **org** (the first folder below it) and the **project** (the second), so a tab in `C:\code\org\repo` stands under `code`, `org`, `repo`. A project nested deeper (a folder with its own `prp/proj.json`) is one level more. The workspace and org headings are always there; a project gets a heading only when its org holds tabs of more than one place, so the list does not fill with headings that say nothing. Headings carry the icon of the workspace, org or project where it has one; a tab whose project has no picture shows the project's first letter on a colour of its own.

**A new tab goes to its place by itself.** The + button, `fxterm-tabs run` and `open`, `ctl new` and a session restored from History all put the tab in the group of its folder and make the headings that are missing. A launcher may start a tab in one folder and change to another in a script: for two minutes after the launch the tab follows. Outside every workspace nothing changes: the tab goes to the group of the tab it was launched from, else to the end.

**▤ organize**, under the list, has:

- **Organize all tabs**: every tab goes under the headings of its folder. When a tab's folder does not tell what it is about (a claude started in your home folder), Tabs asks, with the likely places to choose from: the project its title names (`billing-7-refunds`), the group it is in now, or a folder you pick (F3); it remembers a place you chose. F2 organizes, Esc leaves everything as it is.
- **Undo organizing**: the tabs, their order and the labels as they were before, however often you organized since.
- **Close empty groups**: every label that holds no tab at any depth. When the last tab leaves a group, a row under the list asks whether to close the label; **When a group is left with no tab** changes that to closing it by itself, or keeping it.
- **Move the shown tab to its folder's group** (also in every tab's menu, beside **Move to group**, which lists them all).
- **A shell's tab follows its folder**: off at first; when on, a plain shell's tab moves along after a `cd`. A tab you dragged somewhere yourself stays there.
- **Organize in one or two levels**: org then repo, workspace then org, by the parent folder, or by the tab's own folder.

Nothing is started, stopped or moved to another window by any of this, and the tab you are looking at stays shown. A label you renamed is still found by its folder. In a label's menu, **Put it inside the group above** and **Take it one level out** change its level by hand, its inner groups along; a tab's menu inserts labels.

Folding a group folds what is in it, and each inner group keeps its own fold; hiding hibernated tabs, colour, dragging and closing work on every level. **Fold more** and **Hibernate**, in a label's menu, are about that group or everything outside it; the ▤ organize menu has the same for the whole list (collapse all, headings only, headings down to the projects, expand all). Hibernating many asks first, and leaves awake pinned tabs, a claude in the middle of a reply and a shell with a program running.

The box over the list filters it (Ctrl+Shift+F): type words from a name, folder or group, or a tab's number. Up and Down go through the matches, Enter stays on one, Esc leaves. What you type is a regular expression when it has a regex character and compiles (`^api`, `a1|a3`), else words that must all be found. Folded groups are searched too.

### Opening and moving tabs from a script

`fxterm-tabs run --dir <folder> <command...>`, `fxterm-tabs open <folder>` and `fxterm-tabs ctl new dir=<folder>` need nothing else: the tab lands in its folder's group. To say another group, name its label or its way down: `--group "code/org/repo"` after `run` or `open`, `group="code/org/repo"` for `ctl new`; labels that do not exist are made. The tab goes at the end of the group's own tabs, so tabs launched one after another stay in launch order. Write `--group` and `--dir` right after `run` or `open` and before the command, so a command that itself starts with `--` still works.

- `ctl tree`: the groups inside each other, with their folders and how many tabs they hold.
- `ctl move id=<tab> group="code/org"`: a tab to the end of a group; a label's id takes its whole group along, inside that one.
- `ctl place id=<tab> [dir=<folder>]`: a tab to the group of its folder, or of this one.
- `ctl organize [dry=true]`: all of them; the answer names the tabs whose folder does not tell and what was assumed.
- `ctl close-empty-groups [dry=true]`, `ctl close-group id=<label> [tabs=true]`, `ctl level id=<label> by=1|-1`, `ctl separator title= level=`.
- `ctl fold how=all|headings|projects|none|focus|inside|open [id=]`, `ctl hibernate-many [id=] [others=true]`, `ctl undo-grouping`.
- `ctl setting name=placeByFolder|followFolder|emptyGroups [value=]`.

Without a group or a folder that tells, the tab goes into the group of the tab the launch came from. Every tab's programs have `FXTERM_TABS_TAB=<tab id>` in their environment, and every process below the tab inherits it (claude, its shell tool, a launcher), so this works however many levels down, even when a process in between has already ended.

A group that is in another window is found there. A folded group opens for the new tab, and a new tab is never hidden by a group's Zz. `fxterm-tabs ctl whoami`, run inside a tab, answers that tab's id, window index, the way down to it (`path`) and its folder.

Tabs listens on no TCP port. A second launch (`open`, `run`, or none at all, which only brings the window forward) and every `ctl` command reach the running window through one Unix-domain socket file, `~/fxterm/tabs/run/ctl.sock`, which only this Windows user's processes can open; a socket file left by a crashed Tabs has nobody listening, so the launch then opens a window of its own.

Text on a `ctl` command line can be damaged before Tabs sees it: Java decodes its arguments with the ANSI code page (a bell 🔔 becomes `??`), and PowerShell 5.1 removes the quotes inside an argument. Tabs reads the Windows command line itself, so non-ASCII text arrives intact; words after the first space of an unquoted `name=value` are kept as part of the value; replies print non-ASCII characters as JSON escapes, so they survive any console code page. For text with quotes, send the request on stdin, which nothing mangles: `'{"cmd":"rename","id":"t1","title":"say \"hi\""}' | fxterm-tabs ctl -` (from PowerShell 5.1 set `$OutputEncoding = [Text.UTF8Encoding]::new($false)` first). `ctl --json '<request>'` does the same from a shell that keeps quotes (bash, cmd).

### Tabs that sleep and wake

![A sleeping tab: the moon in the list, and its saved text with a Restore button](docs/screenshots/asleep.png)

When Tabs closes it saves every tab. When it starts again, every tab comes back **asleep**: no process runs, and the tab shows the text it had, so you can read or copy it. Press Enter or F2 (or click Restore) to wake it.

- A shell wakes in its last folder.
- A Claude Code tab wakes as the same conversation with the same flags (`claude ... --resume <id>`).
- If a shell had been running Claude Code before Tabs closed, F3 resumes that last conversation instead.
- The layers button in the row above the tab list opens **Sessions** (below): the tabs that were alive the last time Tabs ran, to restore one by one.

A sleeping tab is dulled in the list and carries a grey moon; hover the moon and it turns into a yellow sun, and one click wakes the tab. To put a tab to sleep yourself, hover its RAM figure and click Zz, or choose Hibernate in its menu. When memory runs short, hidden Claude tabs that have been idle are put to sleep for you.

Closing a tab (its x, Ctrl+Shift+W, or its menu) closes a bare shell at once. When Claude Code or any other program is running in it, Tabs asks first: **Close** (F2), **Hibernate** (F3) or cancel (Esc).

### RAM at a glance

Each live tab shows the RAM of its shell and everything it runs: blue under 100 MB, yellow from 100, orange from 200, and the heaviest tab red. The footer shows all tabs together ("All tabs 70 MB (4 live, 1 asleep)") and Tabs' own share.

### Several windows, one process

Drag a tab out of the window and it opens in a new window, with its program still running. Drop it on another window's list to move it there, or use "Move to window" in its menu. Ctrl+Shift+N opens a new window. A window left without tabs closes. Every window, with its place on the screen and its tabs, comes back after a restart.

### Window names and colours

Each window has its own colour, never one that another open window wears, and can be given a name. A wash of the colour lies behind everything around the terminal (title bar, tab list, footer), and the icon wears it too, so windows tell apart at a glance. The row above the tab list has flat icon buttons, with colour when the mouse is over one: History, the window's colour, its name, Sessions (the layers) and Settings (the gear). Name and colour are kept across restarts. "No colour" in the colour menu gives the plain dark look and the untinted icon, and "Default name (Window N)" in the gear menu clears the name; `ctl window-colour colour=none` and `ctl window-name name=` do the same. The gear menu's "Default folder for new tabs…" sets where a new tab opens (kept in `folder.json`, one setting for every window; a folder given with `open <dir>`, `ctl new dir=` or `--cwd` still wins, and empty means the home folder).

### The tab switcher

Ctrl+Tab opens a popup that goes to a tab in any window. The list on the left holds every awake tab, under its group, under its window, and then the same again for the hibernated tabs; the right side shows what the highlighted tab shows now, or its saved text when it sleeps. Type to filter: a tab's number, part of its name or folder, a window's or group's name, several words at once. Up and Down move, Enter goes there, Backspace takes back what was typed, Esc closes.

### The new-tab popup

The + button and Ctrl+Shift+T ask where the new tab should open. A popup with a box on top lists folders: the shown tab's folder first and already chosen (so Enter alone opens a tab there), then the default folder, the folders of the other open tabs (most used first), recent folders from History, and the projects of every workspace (its folders two levels down, without dot folders, `target`, `node_modules`, `prp`, `dist` and `build`). Each row shows the project's icon, the folder's name and its path (`workspace › org › repo` inside a workspace). Type to filter (every word must be in the path; a folder whose name starts with a word comes first). A pasted or typed path that exists is the first row, and a path ending with a separator lists its sub-folders. Tab puts the chosen row into the box, F2 opens the default folder whatever is typed, F3 asks the system for any folder, Esc opens nothing. The legend at the bottom is clickable. Disk work (History, workspaces, a slow network drive) runs off the window's thread, is cached for a few minutes, and its rows join the list without moving the chosen one. The gear menu's "New tab asks for a folder" turns it off, and a tab then opens at once as before. From a script: `ctl new-tab-popup [query=]`, `new-tab-popup-rows`, `new-tab-popup-key spec=`, `new-tab-popup-shot file=`, `new-tab-asks [on=]`.

### A tab that asks for you

A program in a tab that is blocked on you (Claude Code, say) runs `fxterm-tabs ctl attention on`; Tabs finds that tab by itself. Its row turns amber with a softly glowing bell, Tabs plays one quiet sound, and a small popup asks whether to switch to that tab: Yes (F2), No (Esc), and with no answer in 20 seconds Tabs switches there by itself. Keys are ignored for the first moments, so what you were typing cannot answer it. `fxterm-tabs ctl attention off` takes the bell away, and so does typing in that tab. A title that starts with a bell, a warning sign, a siren or an exclamation mark does the same, and keeps the mark in the window title and tooltip. Only the animated marks programs cycle through (claude's stars, braille dots, the spinning bar) are replaced by Tabs' own activity ring. Only the bell glows; no row moves or changes size, so the tab list never shakes.

### History

![History: a saved session, with its text in the preview](docs/screenshots/history.png)

Every tab that closes or goes to sleep is kept, with its text, and so is every tab that was open when Tabs closed. Ctrl+Shift+H opens History. Search finds words in titles, folders and the saved text. Filter by date and kind, preview the text, copy it, copy the command that resumes it, or press Enter to resume it in a new tab.


### Sessions: what was alive, and what sleeps

The layers button (or F6 inside History) shows **Last session**: the tabs that were alive the last time Tabs ran, last alive first, with date, time and "3 h ago", their groups and folder, claude or shell, and a badge: **open** (a live tab has that claude session, or a shell of that name and folder), **asleep here**, or **not open**. Tabs keeps this record itself, once a minute while it runs (`runs/` in its folder, the newest 20), so it survives a crash or a Windows restart. Enter restores the chosen row, Space (or Insert) marks rows and F2 restores the marked ones, one after another (more than 5 asks first). The view stays open and the badge changes as you go. A restored tab opens in the background; the tab you were on stays shown.

**Asleep now** (F7) lists every sleeping tab of every window, the longest asleep first, with a choice of 3, 7, 14 or 30 days. Delete closes the marked (or chosen) tabs after one question; they stay in History. Pinned tabs are listed and never closed there, and a window always keeps one tab. **All history** (F8) is the History above, with the same badge on each entry, a mark on those alive in the last run, a *Show* filter (all, open now, not open, alive last session), a *Sort* (last active, name, folder), and *every save* (otherwise only the newest entry of a claude session is shown). Every key is in the legend at the bottom of the view, and every item in it can be clicked.

From outside: `ctl runs`, `ctl last-session`, `ctl restore session=<claude id>|index=<n>`, `ctl stale [days=7]` and `ctl close-stale days=<n> [dry=true]`.

### Compose box

![The compose box open under the terminal](docs/screenshots/compose.png)

Ctrl+Shift+E opens an editor under the terminal for writing what a terminal makes awkward, such as a request of several lines for an AI agent. It takes the terminal's own colours, and has an editor's tools (bold, italic, headings, lists) and a writer bar for dictation (F3) and spelling. Ctrl+Enter sends it to the tab as one paste followed by Enter; "Type only" sends it without Enter.

### Select, read aloud, quote

Select text in the terminal and a small bar appears beside it: **Copy**, **Read aloud**, **Quote & reply** (into the compose box) and **Quote in notepadfx**. Read aloud speaks the selection and lights each word in the terminal as it is said, scrolling to keep it in sight; while it reads, the footer shows Pause, Stop, speed and Voice. Claude's own markers and the box-drawing characters are not read.

### Font size

Ctrl+= makes the text bigger, Ctrl+- smaller, and Ctrl+0 goes back to the default. Ctrl+mouse wheel and pinching on a touchpad or touch screen do the same. The size applies to every tab in every window and is remembered.

### Reading a long conversation: the view stays put, and Contents

Scrolling up to read stays where you put it, however much the program prints meanwhile (Claude Code flushes a whole reply at once, and used to drag the view away). The scroll bar is always there, with a track and a thumb you can see. Scroll to the bottom to follow the output again.

**Files** (F5, or the Files button in the footer) opens a side panel with the folder tree of where the tab is working now. Folders open one level at a time, so a big folder costs nothing until you look into it. Right-click a row to copy its path or to show only that folder; ↻ reads the folder again after the tab moved. Esc closes it. It is off until you open it.

**Contents** (F4, or the Contents button in the footer beside Find) opens a side panel listing the points of the tab: for Claude Code, each message you sent and each reply it gave. Up and Down, or a click, take the terminal to that point and keep the view there while the agent keeps working. "Hold view" keeps the view where it is even at the bottom, "Follow live" goes back. Esc closes the panel. It is off until you open it.

How the points are found is a **profile**: a set of regular expressions (Java syntax, so the same on Windows, Linux and Mac) kept in `~/fxterm/tabs/toc-profiles.json`. The panel has two tabs, **Contents** (F2) and **Profile settings** (F3), and a profile chooser above them. A profile has:

- *Your lines* and *Replies*: a line that matches is a point of that kind. Group 1, when the pattern has one, is the text shown; otherwise the whole match.
- *but not right under a line matching*: skips a match when the line above matches (Claude Code's input box is a `❯` line under a `─` rule). *but not when its text matches*: skips some replies (Claude Code's tool calls, `Bash(...)`).
- *First characters (speed)*: only lines starting with one of these are tested; empty tests every line.
- *Program (regex)* and *Pick this profile by itself*: when the panel opens, the first profile that picks itself and whose Program pattern matches the tab's start command or one of the processes running in it (case ignored, `\` read as `/`) is used. Windows reports a running process's program path but not its arguments; Linux and Mac report both. Choosing a profile in the chooser overrides this for that tab.

`claude-code` is built in, is the default, and is the sample to copy from: edit it, change the Name and Save to make your own. Changes show in the Contents tab as you type, a pattern that does not compile is named and never breaks the list, and Revert and Delete (the built-in one comes back as shipped) undo. A file that cannot be read is kept as `toc-profiles.json.unreadable` before anything is saved over it.

From another program: `fxterm-tabs ctl toc id=<tab> [profile=<name>] [go=<n>]` answers the points (`go` takes the view to one and holds it), and `ctl lag id=<tab>` answers how long keys take to appear (key to echo, key to drawn, frame cost).

### Reading a tab from another program

Another program on the same Windows user (a dashboard, a script, an AI agent that supervises others) can look at a tab through the control socket, without typing into it or changing anything:

- `fxterm-tabs ctl list` lists the tabs, windows and groups.
- `fxterm-tabs ctl screen id=<tab>` answers what the tab shows now, with its colours: each row's text and styling (bold, italic, underline, inverse), the cursor, the default colours and a `version` number. Ask again with `since=<version>` and an unchanged tab answers `unchanged` at the cost of a number comparison, so a viewer can poll several times a second. A sleeping tab answers its saved text with `asleep: true`.
- `fxterm-tabs ctl tail id=<tab> [n=40]` answers the last n rows the tab printed, scrollback included, as plain text.
- `fxterm-tabs ctl wait id=<tab> text=<words>` (or `regex=<pattern>`, and `timeout=<ms>`, 30 seconds by default) answers as soon as the visible screen contains it, or with a timeout. It waits on its own connection, so other requests are not held up.

These are reads. `ctl screen` and `ctl tail` polls are not written to the log.

### Also

- Ctrl+C copies when text is selected and otherwise interrupts, as before; Ctrl+V pastes (with no text on the clipboard the key goes to the program). The right mouse button also pastes (Ctrl+right-click keeps the menu).
- A cmd tab with the plain default prompt gets two lines: the folder, then `❯` to type after. With [Clink](https://github.com/chrisant996/clink) installed the first line also has the git branch and time, `❯` turns red after a failed command, and Clink suggests from your history as you type. A `%PROMPT%` of your own is kept.
- The footer tells whether a newer Tabs is released: it checks when Tabs starts and every 24 hours, and the small button beside the status checks now. Nothing is downloaded by itself. When one is out, click "Update ... available": Tabs asks, downloads it (checked against its SHA-256), replaces itself, and offers to restart, with every tab saved and waking where it was. The same on a Mac. From a terminal: `fxterm-tabs -Xjr:update` (a copy not started through the release exe opens the release page instead).
- The footer shows the tab's folder; click it to copy. Copy text copies the whole tab, Find (Ctrl+F) searches it.
- A tab's menu: copy folder path, copy command (the line that brings the tab back in any cmd window), rename, colour, duplicate, hibernate or restore, move to window, insert separator above, close, close tabs above / below / others.
- Colours and font size are read from an existing Tabby configuration, so moving over looks the same.
- Tabby-compatible command line: `fxterm-tabs open <dir>` opens a shell there, `fxterm-tabs run <command...>` opens a tab running a command. A second launch adds a tab to the running window. `--group "<label>"` puts the new tab in a group (next section).

### On a Mac

Install in Terminal (curl sets no download mark, so macOS does not block the file; a browser download would be blocked until you choose Open Anyway in System Settings, Privacy & Security):

```
curl -fLo /tmp/fxterm-tabs https://github.com/fxterm/tabs/releases/latest/download/fxterm-tabs-macos-$(uname -m) && chmod +x /tmp/fxterm-tabs && /tmp/fxterm-tabs -Xjr:install
```

That puts `Tabs.app` in `~/Applications` and a command `fxterm-tabs` in `~/.local/bin`; no administrator rights. It needs Java 25 (jr offers to download one if none is found). Update later by clicking the footer's "Update ... available", or with `fxterm-tabs -Xjr:update`.

What differs from Windows:

- The Command key does what Ctrl does on Windows: Cmd+T new tab, Cmd+N new window, Cmd+W close, Cmd+1..9 go to a tab, Cmd+= / Cmd+- / Cmd+0 font size, Cmd+Shift+E compose, Cmd+Shift+H history, Cmd+C / Cmd+V copy and paste. Ctrl+Tab and Ctrl+Shift+Tab still open the tab switcher, and every Ctrl key goes to the program in the tab.
- New tabs run your login shell (`$SHELL -l`, zsh by default). A tab that ran Claude Code wakes as `claude ... --resume <id>` inside a login shell, and drops back to a shell when claude ends.
- The look is VS Code's terminal in its Dark Modern theme, in Menlo. `--theme tabby` uses an existing Tabby configuration instead (`~/Library/Application Support/tabby/config.yaml`).
- Not on a Mac yet: dragging a tab out of the window into a new window, clickable file paths (web links work), and dictation (it needs speech keys; the build now writes the microphone permission text, since jr-maven-plugin 1.5.0, but it has not been tried on a Mac yet). Read aloud works with the Deepgram voices when `~/speechfx/keys/deepgram_keys.xml` holds a key; the free system voices are not connected. Everything else in this README works on a Mac.

## Keys

- Ctrl+Shift+T new tab (asks for a folder first: see the new-tab popup), Ctrl+Shift+N new window, Ctrl+Shift+W close tab
- Ctrl+Tab opens the tab switcher (Ctrl+Shift+Tab opens it one up): type a number or part of a name, Up/Down, Enter; Ctrl+1..9 or Alt+1..9 go straight to a tab
- Ctrl+Shift+PgUp / PgDn move the tab up / down
- Ctrl+Shift+E compose, Ctrl+Shift+H history, Ctrl+F find, F4 contents (F2 / F3 switch its tabs), F5 files
- Ctrl+= / Ctrl+- / Ctrl+0 font size
- On a sleeping tab: Enter or F2 wake, F3 resume its last Claude conversation
- F11 full screen

Everything else goes to the program in the tab.

## Install

Download `fxterm-tabs.exe` from the [latest release](https://github.com/fxterm/tabs/releases/latest) and run it. It needs Java 25 (the exe finds an installed JDK 25 or later). On first run it downloads `fxterm-tabs.jar` from the same release and checks it against the SHA-256 built into the exe. `fxterm-tabs.exe -Xjr:update` moves to a newer release.

Settings and saved state live in `%USERPROFILE%\fxterm\tabs`: open tabs, window places, font size, history and the log. The log (`fxterm-tabs.log`) stops at 10 MB and keeps one older file beside it; a stack trace that repeats is counted, not written again and again.

## Options

- `--tab-fill strip|full` a tab's colour as the strip at its edge (the default), or filling the row
- `--font N`, `--family NAME` the terminal font (Cascadia Mono on Windows, else Consolas; Menlo on a Mac)
- `--theme tabby|vscode` colours from an existing Tabby configuration (the default on Windows), or VS Code's Dark Modern terminal (the default on a Mac)
- `--shell CMD` the shell for new tabs (cmd.exe on Windows, your login shell on a Mac)
- `--restore false` start with a fresh tab instead of the saved ones

## Build

JDK 25 and Maven:

```
mvn verify
app\target\jr\fxterm-tabs.exe
```

`mvn -Djr.source=url verify` builds the release files in `app\target\jr\release`.

## Credits and licences

Tabs is Apache-2.0 (see LICENSE). The terminal widget is a modified copy of [JediTermFX](https://github.com/techsenger/jeditermfx) 1.1.0 (module `jeditermfx-ui`), itself a JavaFX port of JetBrains' JediTerm, dual-licensed Apache-2.0 / LGPL-3.0; the licence texts are in that module. Process handling uses [pty4jffm](https://github.com/fxterm/pty4jffm), our pseudo-terminal library over Java's foreign function API (no JNA); the exe is made with [jr](https://github.com/jarrunner/jr).
