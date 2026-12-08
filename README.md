# VerticalTabs
  [![Eclipse](https://img.shields.io/badge/Eclipse-FE7A16.svg?logo=Eclipse&logoColor=white)](#)  [![Eclipse Marketplace](https://img.shields.io/eclipse-marketplace/favorites/vertical-tabs)](https://marketplace.eclipse.org/content/vertical-tabs)
[![Downloads](https://img.shields.io/eclipse-marketplace/dt/vertical-tabs)](https://marketplace.eclipse.org/content/vertical-tabs)

  [![fidley - VerticalTabs](https://img.shields.io/static/v1?label=fidley&message=VerticalTabs&color=blue&logo=github)](https://github.com/fidley/VerticalTabs "Go to GitHub repo")
[![stars - VerticalTabs](https://img.shields.io/github/stars/fidley/VerticalTabs?style=social)](https://github.com/fidley/VerticalTabs)
[![forks - VerticalTabs](https://img.shields.io/github/forks/fidley/VerticalTabs?style=social)](https://github.com/fidley/VerticalTabs)
[![License](https://img.shields.io/badge/License-MIT-blue)](#license)
[![issues - HelpdeskLinks](https://img.shields.io/github/issues/fidley/VerticalTabs)](https://github.com/fidley/VerticalTabs/issues)


Should work with all editors.

![image](https://github.com/fidley/VerticalTabs/assets/7912195/7340d070-fb69-402e-9019-4780b584b14b)

[Latest Release Notes](https://raw.githack.com/fidley/VerticalTabs/main/VerticalTabsReleaseNotes/html/changelog/latestReleaseNotes.html)


What is working:
- Sorting -> manual (drag & drop), by project, by name, editor ID
- Pin tab - even if editor is closed the tab will not disappear from the view and on press the editor will be re-opened
- saving sorting at close of eclipse
- grouping like in Edge cards and restoring groups at startup
- custom project-scoped groups (New Group..., rename, delete, Move to Group, empty groups persist)
- per-group sorting: Name, Access time, Modification time, Manual
- Status column (dirty / open / closed pinned)
- renaming of groups and tabs
- filtering by text, dirty state or linked project

## Custom groups

- **Create:** context menu > *New Group...* (on a tab, project or group). The group is scoped to the project of the selected tab; you are offered to move the selected tabs of that project into it.
- **Rename:** F2, inline edit or *Rename*. **Delete:** *Delete Group* (asks for confirmation; the tabs are kept and become ungrouped).
- **Assign tabs:** drag & drop, context menu > *Move to Group* > group name / *New Group...*, and *Move to Group* > *Remove from Group*.
- **Project scope:** a tab can only join groups of its own project. Editors without a project (e.g. external files) use groups that have no project. Groups created by older versions are "legacy": they stay unscoped and accept any tab, but like every group they are only removed by *Delete Group*.
- Group names are unique per project, case-insensitively. Groups you create are never removed automatically, even when empty, and are persisted across restarts.

## Pinned tabs and tab status

- A pinned tab stays in the list when its editor is closed (shown as closed); clicking it re-opens the editor (best effort for non-file editors). Unpinned tabs disappear when their editor closes.
- **Behaviour change:** closed unpinned tabs are no longer remembered across sessions; only open and pinned tabs are restored.
- **Tabs closed from the editor area** (close, Close All, Close Others, keyboard, window close) are not removed any more: the row stays in the list with its original name and icon and the grey *closed* status icon, and a click re-opens the editor. Tabs closed from the Vertical Tabs view itself (close button, *Close*, *Pin and Close All*) are removed as before (unless pinned). The preference *Keep tabs closed from the editor area in the list* (default on) switches this off; the old behaviour (remove) then applies. Unpinned closed rows are session only (not written to the state file); pinned closed rows persist as before. If the same editor is opened again (File > Open, Open Resource, click), the existing closed row is reused, no duplicate is created.
- **Remove from list** (context menu, works for several selected rows) removes closed, unpinned rows; **Remove all closed tabs** (view menu) removes all of them. Pinned closed rows, open tabs and groups are never removed by these actions.
- The **Status** column (visible by default, rightmost; can be hidden in the preferences) shows:

| Icon | Meaning | Tooltip |
|---|---|---|
| amber square with pencil | editor open, unsaved changes | `Open, unsaved changes` |
| green circle with check | editor open, saved | `Open` |
| grey pushpin | closed, pinned | `Closed (pinned) - double click to reopen` |
| grey pushpin | closed, not pinned (closed from the editor area, kept in the list) | `Closed - click to reopen` |

## Create groups from projects

View menu or context menu > *Create Groups from Projects...*: for every project that has ungrouped tabs, a user group named like the project is created (an existing group of that name in the project scope is reused) and those tabs are moved into it. Tabs without a project and tabs that are in a group already are not touched. A dialog shows the counts before anything changes.

## Tabs with identical names

When several tabs show the same name (case-insensitive), a muted qualifier is appended in the name column, e.g. `Flow.xml - pkgA/sub`: the shortest trailing part of the parent folder path that tells the tabs apart, or the project name if there is no path. Switch it off in the preferences (*Show qualifier for tabs with identical names*, default on). Sorting uses the name only and manual rename titles are unchanged. The qualifier is computed over all tabs in the list and refreshed with the tree.

## Editors that are not workspace file editors (best effort)

Not verified against webMethods Designer or any other specific product; this is based on standard Eclipse mechanisms that editors commonly implement. Use *Copy Tab Diagnostics* to report issues.

- **Project resolution:** file editor input -> its project; otherwise the `IProject` adapter; otherwise the project of an `IFile` / `IResource` adapter; otherwise no project (such tabs use the groups without a project). A resource adapter also provides the tab's location (workspace path).
- **Reopening pinned tabs:** for a closed pinned tab the plugin tries, in this order: the workspace file / file system file; the editor input kept in this session (with the editor state); the input recreated from the persisted `IPersistableElement` data (factory id + saved state, stored in the tab record when the editor input is persistable, so it also works after a restart). If every attempt fails, a hint appears in the status line, the problem is logged and the tab stays closed (pinned).
- **Pin guidance:** pinning is always allowed. If a tab has no file location, no saved restore data and (while closed) no kept input, the status tooltip adds *May not reopen automatically*. The status icon is unchanged (three states).
- **Copy Tab Diagnostics** (view menu): copies a plain text report of the selected tabs (all tabs if none is selected) to the clipboard: editor id, editor input class, `IProject` / `IResource` / `IFile` adapter results, resource path, resolved project, tab key, title, tooltip, dirty / status / pinned, whether the input is persistable (factory id), plugin version and Eclipse build id. It contains no file contents and no editor state.

## Sorting inside a group

Context menu on a group > *Sort Group By*:

- **Name** (default) - case-insensitive, ascending
- **Access time** - most recently activated editor first (updated when the editor is activated; persisted)
- **Modification time** - the file's local timestamp, most recent first, tabs with unknown time last
- **Manual (drag & drop)**

Ties are broken deterministically (name, key, id). The global sort modes (manual, project, name, editor ID) are unchanged.
Limitations: the modification time is unknown for editors that are not backed by a file; it is re-read on save/activation and there is no live file-system watcher.

## Requirements and building

Java 17 is the maximum supported (bundle execution environment `JavaSE-17`, class files major 61). See [BUILD.md](BUILD.md) for building, running tests and installing a local build.

## Known limitations

Nothing here was verified in a live Eclipse workbench: the unit tests cover the model/persistence logic only (no UI tests).

<h1>Vertical Tabs plugin update Site</h1>
<p>Please use this link https://fidley.github.io/VerticalTabs/ to install it manually in Eclipse</p>
<P>or https://marketplace.eclipse.org/content/vertical-tabs for Eclipse Marketplace installation</P>

[![Drag to your running Eclipse* workspace. *Requires Eclipse Marketplace Client](https://marketplace.eclipse.org/sites/all/themes/solstice/public/images/marketplace/btn-install.svg) ](https://marketplace.eclipse.org/marketplace-client-intro?mpc_install=5651642 "Drag to your running Eclipse* workspace. *Requires Eclipse Marketplace Client")

