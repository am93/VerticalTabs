package com.abapblog.verticaltabs.model;

import java.util.Comparator;

/**
 * Comparators for the group sort modes. Every comparator ends with
 * deterministic tie breakers (name case-insensitive, key, id, exact name) so two
 * distinct entries never compare as equal.
 */
public final class TabEntryComparators {
	private TabEntryComparators() {
	}

	private static String keyString(TabEntry e) {
		return e.getKey() == null ? "" : e.getKey().toString();
	}

	private static final Comparator<TabEntry> TIE_BREAK = Comparator
			.comparing(TabEntry::getDisplayName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(TabEntryComparators::keyString).thenComparing(TabEntry::getId)
			.thenComparing(TabEntry::getDisplayName);

	public static Comparator<TabEntry> forMode(GroupSortMode mode) {
		GroupSortMode m = mode == null ? GroupSortMode.DEFAULT : mode;
		switch (m) {
		case ACCESS_TIME:
			return ((Comparator<TabEntry>) (a, b) -> Long.compare(b.getLastAccessTime(), a.getLastAccessTime()))
					.thenComparing(TIE_BREAK);
		case MODIFICATION_TIME:
			return ((Comparator<TabEntry>) TabEntryComparators::compareModification).thenComparing(TIE_BREAK);
		case MANUAL:
			return Comparator.comparingInt(TabEntry::getManualIndex).thenComparing(TIE_BREAK);
		case NAME:
		default:
			return TIE_BREAK;
		}
	}

	private static int compareModification(TabEntry a, TabEntry b) {
		Long x = a.getModificationTime();
		Long y = b.getModificationTime();
		if (x == null && y == null) {
			return 0;
		}
		if (x == null) {
			return 1;
		}
		if (y == null) {
			return -1;
		}
		return Long.compare(y, x);
	}
}
