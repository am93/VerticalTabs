package com.abapblog.verticaltabs.model;

/**
 * Pure rules about whether a pinned tab can be expected to reopen after its
 * editor was closed (or after a restart). Best effort: only the information the
 * plugin has is considered. SWT free.
 */
public final class ReopenSupport {
	private ReopenSupport() {
	}

	/** Tooltip of a closed row that is not pinned (closed from the editor area, kept in the list). */
	public static final String CLOSED_UNPINNED_TOOLTIP = "Closed - click to reopen";

	/** Suffix of the tooltip of tabs that may not reopen. */
	public static final String NOT_REOPENABLE_NOTE = "May not reopen automatically (no file location or restore data)";

	/**
	 * True if the tab has a file location: a workspace path ("/Project/...") with a
	 * project, or a file system path without a project.
	 */
	public static boolean hasFileLocation(String projectName, String path) {
		if (path == null || path.trim().isEmpty()) {
			return false;
		}
		boolean hasProject = projectName != null && !projectName.trim().isEmpty();
		return hasProject ? path.startsWith("/") : true;
	}

	/**
	 * @param hasFileLocation  see {@link #hasFileLocation(String, String)}
	 * @param hasRestoreData   persisted element factory id and state are available
	 * @param hasClosedInput   the input of the closed editor is still held in this session
	 */
	public static boolean canReopen(boolean hasFileLocation, boolean hasRestoreData, boolean hasClosedInput) {
		return hasFileLocation || hasRestoreData || hasClosedInput;
	}

	/** Status tooltip, extended by a note for pinned tabs that may not reopen. */
	public static String tooltip(TabStatus status, boolean pinned, boolean canReopen) {
		String tip = status == TabStatus.CLOSED_PINNED && !pinned ? CLOSED_UNPINNED_TOOLTIP : status.tooltip();
		if (status != TabStatus.CLOSED_PINNED && pinned) {
			tip += " - pinned";
		}
		if ((pinned || status == TabStatus.CLOSED_PINNED) && !canReopen) {
			tip += "\n" + NOT_REOPENABLE_NOTE;
		}
		return tip;
	}
}
