# Security notes

Summary of a static security audit of the plug-in (no workbench was run for it) and of the fixes applied afterwards.

## Verified facts

- The plug-in code contains no network code: no `java.net` connections, no HTTP client, sockets, telemetry, update checks or process execution. `java.net.URL`/`URI` are only used as value types.
- Nothing contacts an external URL on its own. The Release Notes editor no longer opens at startup and cannot navigate to http(s) or any other non-local location.
- State (tabs, groups) is stored locally in the workspace plug-in state location, or in `~/.verticaltabs/state` as a fallback.
- `XMLMemento` is the only XML parser used; malformed state files fall back to the `.bak` copy or an empty state.

## Changes made

| Finding | Change |
|---|---|
| F-01 | The `org.eclipse.ui.startup` extension and `release.notes.Startup` were removed. Release notes no longer open after an upgrade and the plug-in is no longer activated eagerly. |
| F-03 | `ReleaseNotesLocationListener` cancels every navigation except local content of the Release Notes bundle (`LocalContentPolicy`). The external browser is never launched. The Buy Me a Beer anchor and `media/beer32.png` were removed from the release notes. |
| F-02 | `EditorInputPersistant` only restores `.html` URLs inside the Release Notes bundle (file URLs inside the bundle directory, `bundleentry`/`bundleresource` of that bundle); anything else yields `null`. |
| F-04/F-05 | `RestoreValidator` (pure, unit tested) is applied when state is read (`GroupsStateCodec`) and when a closed tab is reopened (`TabNode`): paths with UNC prefixes, `..` segments, control characters or URI schemes are rejected; persisted paths are only stat-ed/opened if absolute local paths; the editor id must be well formed, not a system/external editor id, and registered in `IEditorRegistry` (not `isOpenExternal`/`isOpenInPlace`); `Pinned`/`ClosedPinned` are strictly parsed; the factory id must be well formed and resolve to a registered element factory; factory state is bounded (nodes, depth, text size). |
| F-06 | The fallback state directory is created owner-only (`rwx------`) where POSIX is supported. The temp file now has a unique random name, is created with CREATE_NEW and `rw-------`, and is opened with NOFOLLOW_LINKS (a pre-planted `*.tmp` symlink is never written through). State and `.bak` files are `rw-------` (best effort). |
| F-09 | The Buy Me a Beer `<discovery>` entry was removed from `VerticalTabs Feature/feature.xml`. |
| F-13 | The release notes editor input is named "Vertical Tabs Release Notes" instead of "TEST". |

The Release Notes editor class, factory and bundle remain in the build. There is no entry point to open the editor any more (no menu item, no startup hook); it can only appear through restoring an old workbench state. The release notes remain readable through the Eclipse Help table of contents (`VerticalTabsReleaseNotes/toc.xml`).

## Remaining static URLs

- `VerticalTabs Feature/feature.xml`: `<update>` (`https://fidley.github.io/VerticalTabs/`) and `<discovery>` (`https://github.com/fidley/VerticalTabs`). Metadata only, used by Eclipse/p2, never by plug-in code.
- Release notes HTML (shown in the Help system): GitHub project and issue links. They are only followed when the user clicks them in the Help browser.
- `VerticalTabsBranding/about.ini` and `README.md`: text only. Build time: Eclipse and Orbit p2 repositories (`VerticalTabsTarget`).

## Residual accepted risks

- F-07: XML parsing relies on the platform `XMLMemento`; whether older Eclipse releases block external DTDs was not verified. Tampering requires write access to the user's workspace metadata or home directory.
- F-10: the repository tracks historic jars in `VerticalTabs Update Site/` (released versions up to 0.0.9 do open the Buy Me a Beer / GitHub URLs on a menu click) and compiled `bin/` classes. Neither is part of the current build.
- F-11: GitHub Actions are pinned by tag, not by commit SHA.
- The p2 update site is not signed.
- UI behaviour (editor restore, browser navigation cancel) is covered by unit tests of the pure logic only and was not exercised in a running workbench.
