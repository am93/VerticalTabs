package com.abapblog.verticaltabs.model;

/** Persistence DTO of a tab (bound or closed pinned). Plain data holder. */
public final class PersistedTab {
	public String id = "";
	/** Original (editor) title, possibly with a leading "*" in old files. */
	public String name = "";
	public String manualTitle = "";
	public String editorId = "";
	public String project = "";
	public String path = "";
	/** Split/clone suffix of the {@link TabKey}, "" normally. */
	public String keyInstance = "";
	public String description = "";
	public boolean pinned;
	/** Written for tabs that were closed (no live editor) when saved. */
	public boolean closedPinned;
	/** 0 = never. */
	public long lastAccess;
	/** -1 = unknown. */
	public int sortIndex = -1;

	/** Name without a leading "*". */
	public String cleanName() {
		return name != null && name.startsWith("*") ? name.substring(1) : (name == null ? "" : name);
	}

	/**
	 * Same rule as TabNode: location is the path, or "title:&lt;clean name&gt;" if
	 * there is no path.
	 */
	public TabKey toKey() {
		String loc = path == null || path.isEmpty() ? "title:" + cleanName() : path;
		return TabKey.of(editorId, project, loc, keyInstance);
	}
}
