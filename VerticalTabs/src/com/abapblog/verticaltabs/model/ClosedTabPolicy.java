package com.abapblog.verticaltabs.model;

/**
 * Pure rules about tabs whose editor is closed (SWT / workbench free):
 * whether the row stays in the list, whether it is written to the state file,
 * and the label that is shown for it. The label is never empty.
 */
public final class ClosedTabPolicy {
	private ClosedTabPolicy() {
	}

	/**
	 * Does a tab whose editor was closed stay in the list (as a closed row)?
	 * Pinned tabs always stay. An unpinned tab stays only if it was closed from
	 * the editor area (not from the Vertical Tabs view) and the preference
	 * "Keep tabs closed from the editor area in the list" is on.
	 */
	public static boolean keepWhenClosed(boolean pinned, boolean closedFromView, boolean keepEditorClosedTabs) {
		return pinned || (!closedFromView && keepEditorClosedTabs);
	}

	/** Closed, not pinned: a session only row that "Remove from list" / "Remove all closed tabs" may drop. */
	public static boolean isRemovableClosed(boolean bound, boolean pinned) {
		return !bound && !pinned;
	}

	/** Open tabs and pinned tabs are written to the state file; closed unpinned rows are session only. */
	public static boolean isPersisted(boolean bound, boolean pinned) {
		return bound || pinned;
	}

	/**
	 * The editor input of a closed row is only kept if it is the last way to
	 * reopen the tab: pinned tabs (existing behaviour), or an unpinned tab that has
	 * neither a file location nor persisted restore data. Otherwise the input
	 * (which may hold heavy resources) is released.
	 */
	public static boolean retainClosedInput(boolean pinned, boolean hasFileLocation, boolean hasRestoreData) {
		return pinned || (!hasFileLocation && !hasRestoreData);
	}

	public static boolean hasText(String s) {
		return s != null && !stripDirty(s).trim().isEmpty();
	}

	private static String stripDirty(String s) {
		return s.startsWith("*") ? s.substring(1) : s;
	}

	/**
	 * A title candidate from a (possibly closing / disposed) editor reference is
	 * only accepted if it has text; otherwise the last good title is kept.
	 */
	public static String acceptTitle(String candidate, String lastGood) {
		if (hasText(candidate))
			return candidate;
		return lastGood == null ? "" : lastGood;
	}

	/**
	 * Label of a tab, never empty: the manual title, else the cached original
	 * title, else the last segment of the location, else the project, else the
	 * editor id, else "(untitled)".
	 */
	public static String displayName(String manualTitle, String cachedTitle, String path, String project,
			String editorId) {
		if (hasText(manualTitle))
			return manualTitle;
		if (hasText(cachedTitle))
			return cachedTitle;
		if (path != null && !path.trim().isEmpty()) {
			String p = path.trim().replace('\\', '/');
			while (p.endsWith("/") && p.length() > 1)
				p = p.substring(0, p.length() - 1);
			int i = p.lastIndexOf('/');
			String last = i >= 0 ? p.substring(i + 1) : p;
			if (!last.trim().isEmpty())
				return last;
		}
		if (project != null && !project.trim().isEmpty())
			return project;
		if (editorId != null && !editorId.trim().isEmpty())
			return editorId;
		return "(untitled)";
	}
}
