package com.abapblog.verticaltabs.model;

/** How the tabs inside one group are ordered. */
public enum GroupSortMode {
	NAME, ACCESS_TIME, MODIFICATION_TIME, MANUAL;

	public static final GroupSortMode DEFAULT = NAME;

	/** Persistence safe parse: null, blank or unknown values yield {@link #NAME}. */
	public static GroupSortMode fromString(String value) {
		if (value == null) {
			return DEFAULT;
		}
		String v = value.trim();
		for (GroupSortMode m : values()) {
			if (m.name().equalsIgnoreCase(v)) {
				return m;
			}
		}
		return DEFAULT;
	}
}
