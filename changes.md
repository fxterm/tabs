New: **easier typing and copy/paste**. Ctrl+C copies selected text and Ctrl+V pastes. cmd tabs get a two-line prompt (with Clink: the git branch, the time, and a red mark after a failure). Text has a little more room between rows and uses Cascadia Mono.

New: **right-click a tab that is running a PRP** to open that PRP in notepadfx, or to make a new sub-file of it (it asks what the file is, takes the next free number and opens it). The PRP comes from the tab title (`billing-7-…`), else from the claude session in the tab; a tab that names no PRP has no such entries. For scripts: `ctl prp id=<tab> [new=<name>] [open=true]`.

New: **groups inside groups, as deep as needed**: workspace, org, project. **▤ organize** puts every tab under the headings of its folder and asks about the ones whose folder does not tell (a claude started in the home folder), with the likely places to choose from. **Undo organizing** gives the old list back. Where a claude started in the home folder has no telling title, the project its own tool calls worked in is offered too.

New: **a new tab lands in its group**. The + button, `run`, `open`, `ctl new` and a restored session go to the group of their folder (inside a workspace, a folder with a `wsinfo.json`), and missing headings are made. A launch whose script changes folder is followed there. `run --dir <folder>`, and `--group "code/org/repo"` names a group by its way down.

New: **a group with no tab left** asks whether to close its label, or closes by itself, or stays, as you choose; **Close empty groups** removes all of them.
New: the **new-tab popup**. The + button and Ctrl+Shift+T no longer open a tab in one fixed folder: a popup lists the shown tab's folder (chosen, so Enter alone opens there), the default folder (F2 from anywhere), the folders of the open tabs, recent folders from History and the projects of the workspaces, with their icons and `workspace › org › repo` paths. Type to filter or paste a path (Tab completes it), F3 opens the system's folder chooser, Esc opens nothing. Folders are read off the window's thread, so a slow drive never freezes it. The gear menu's **New tab asks for a folder** turns it off (a tab then opens at once, as before). `ctl new-tab-popup`, `new-tab-popup-rows`, `new-tab-popup-key`, `new-tab-popup-shot`, `new-tab-asks`.


New: **Sessions**. The sun button ("Restore all") is gone, because one stray click woke up to 50 tabs without a question. In its place a layers button opens **Last session**: the tabs that were alive the last time Tabs ran (also after a crash or a Windows restart; Tabs now keeps a record of each run once a minute), last alive first with date and time, each badged open, asleep here or not open. Restore them one by one (Enter) or mark several (Space) and restore them with F2; the view stays open meanwhile. **Asleep now** (F7) lists the sleeping tabs by how long they slept, and Delete closes the ones nobody opens (they stay in History; pinned tabs are never closed). History (F8) shows the same badges, a mark for what was alive last session, a filter and a sort. New `ctl runs`, `last-session`, `restore`, `stale`, `close-stale`.

New for scripts: `ctl tree`, `place`, `move group=`, `organize`, `level`, `close-group`, `close-empty-groups`, `setting`; `list` gives a label's level and folder, `whoami` the way down.

**Icons**: a project's picture is found by the path in its `proj.json` too, else its org's is shown, else its first letter on a colour; headings carry the icon of the workspace, org or project. They are read in the background, so a slow network drive no longer holds up the list. Headings made by hand or by an older version get theirs too, and a group without a colour is grey instead of blue.

New look of the list: the project icon is larger and carries the tab's number as a small badge; a group's colour shows on its label and on the shown tab, and a tab given a colour of its own keeps a bar. **Colour…** opens twelve calm colours in three shades, none, your own last ones and any hex value, all by keyboard.

**The session is saved every few minutes**, not only when Tabs quits: after a crash or a Windows restart the tabs and groups come back as they were.

Fixed: a tab started as `cmd /k ...` (without `.exe`) did not report its folder after a `cd`. A session resumed from History keeps its Claude Code folder.

Fixed: a claude started with `CLAUDE_CONFIG_DIR` (another Claude Code folder) is now seen by its tab: status, hibernate and wake work, and a woken tab sets `CLAUDE_CONFIG_DIR` again so the session resumes under the same login. The folders are `~/.claude`, this process's `CLAUDE_CONFIG_DIR` and those listed in `~/fxterm/tabs/claude-homes.json` (`{"homes": ["C:\\folder", "C:\\parent\\*"]}`).
