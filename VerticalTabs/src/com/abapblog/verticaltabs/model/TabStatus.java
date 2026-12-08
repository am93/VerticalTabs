package com.abapblog.verticaltabs.model;

/**
 * Visual / lifecycle status of a tab. SWT free.
 */
public enum TabStatus {
	/** Editor is open and has unsaved changes. */
	OPEN_DIRTY("Open, unsaved changes"),
	/** Editor is open and saved. */
	OPEN_CLEAN("Open"),
	/** Editor is closed, but the tab is pinned and stays in the list. */
	CLOSED_PINNED("Closed (pinned) - double click to reopen");

	private final String tooltip;

	TabStatus(String tooltip) {
		this.tooltip = tooltip;
	}

	/** Short human readable description usable as a tooltip. */
	public String tooltip() {
		return tooltip;
	}

	/** True for the closed status. */
	public boolean isClosed() {
		return this == CLOSED_PINNED;
	}

	/**
	 * Like {@link #compute(boolean, boolean, boolean)}, but a closed tab that is
	 * not pinned is representable: it is kept in the list as a closed row
	 * (closed from the editor area), shown with the same closed status
	 * ({@link #CLOSED_PINNED}, the closed icon); only its tooltip differs, see
	 * {@link ReopenSupport#tooltip(TabStatus, boolean, boolean)}.
	 */
	public static TabStatus computeKeepingClosed(boolean open, boolean dirty, boolean pinned) {
		if (!open && !pinned) {
			return CLOSED_PINNED;
		}
		return compute(open, dirty, pinned);
	}

	/**
	 * Computes the status from the three facts about a tab.
	 *
	 * @throws IllegalArgumentException for {@code !open && !pinned}: such a tab is
	 *                                  not representable, it must be removed from
	 *                                  the list. (A closed tab is never dirty; the
	 *                                  dirty flag is ignored when {@code !open}.)
	 */
	public static TabStatus compute(boolean open, boolean dirty, boolean pinned) {
		if (open) {
			return dirty ? OPEN_DIRTY : OPEN_CLEAN;
		}
		if (pinned) {
			return CLOSED_PINNED;
		}
		throw new IllegalArgumentException("A closed tab that is not pinned has no status; it must be removed");
	}
}
