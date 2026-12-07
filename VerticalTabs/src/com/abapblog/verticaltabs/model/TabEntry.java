package com.abapblog.verticaltabs.model;

/** SWT free, immutable view of a tab used for sorting. */
public final class TabEntry {
	private final String displayName;
	private final TabKey key;
	private final String id;
	private final long lastAccessTime;
	private final Long modificationTime;
	private final int manualIndex;

	/**
	 * @param displayName      clean name, without a leading "*"
	 * @param lastAccessTime   0 = never
	 * @param modificationTime null = unknown
	 */
	public TabEntry(String displayName, TabKey key, String id, long lastAccessTime, Long modificationTime,
			int manualIndex) {
		this.displayName = displayName == null ? "" : displayName;
		this.key = key;
		this.id = id == null ? "" : id;
		this.lastAccessTime = lastAccessTime;
		this.modificationTime = modificationTime;
		this.manualIndex = manualIndex;
	}

	public String getDisplayName() {
		return displayName;
	}

	public TabKey getKey() {
		return key;
	}

	public String getId() {
		return id;
	}

	public long getLastAccessTime() {
		return lastAccessTime;
	}

	/** null = unknown. */
	public Long getModificationTime() {
		return modificationTime;
	}

	public int getManualIndex() {
		return manualIndex;
	}

	@Override
	public String toString() {
		return "TabEntry[" + displayName + ", " + id + "]";
	}
}
