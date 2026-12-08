package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.ClosedTabPolicy;
import com.abapblog.verticaltabs.model.ReopenSupport;
import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.model.TabStateTracker;
import com.abapblog.verticaltabs.model.TabStatus;

/**
 * Tabs closed from the editor area stay as closed rows. Model level only (the
 * decisions are taken by {@link ClosedTabPolicy}, the tracker mirrors the node
 * lifecycle); the workbench wiring is not covered here.
 */
class ClosedTabsTest {
	private static final boolean FROM_EDITOR_AREA = false;
	private static final boolean FROM_VIEW = true;
	private static final boolean PREF_ON = true;
	private static final boolean PREF_OFF = false;

	private TabStateTracker tracker;
	private final TabKey a = TabKey.of("ed", "P", "/P/a.txt");
	private final TabKey b = TabKey.of("ed", "P", "/P/b.txt");
	private final TabKey c = TabKey.of("ed", "P", "/P/c.txt");

	@BeforeEach
	void setUp() {
		tracker = new TabStateTracker();
	}

	/** What TreeContentProvider.removeClosedTab does with a closed editor. */
	private boolean close(TabKey key, boolean pinned, boolean fromView, boolean pref) {
		return tracker.onClosed(key, pinned, ClosedTabPolicy.keepWhenClosed(pinned, fromView, pref));
	}

	@Test
	void keepPolicyMatrix() {
		assertTrue(ClosedTabPolicy.keepWhenClosed(false, FROM_EDITOR_AREA, PREF_ON));
		assertFalse(ClosedTabPolicy.keepWhenClosed(false, FROM_VIEW, PREF_ON));
		assertFalse(ClosedTabPolicy.keepWhenClosed(false, FROM_EDITOR_AREA, PREF_OFF));
		assertFalse(ClosedTabPolicy.keepWhenClosed(false, FROM_VIEW, PREF_OFF));
		for (boolean fromView : new boolean[] { false, true })
			for (boolean pref : new boolean[] { false, true })
				assertTrue(ClosedTabPolicy.keepWhenClosed(true, fromView, pref), "pinned always stays");
	}

	@Test
	void editorAreaCloseKeepsUnpinnedTabAsClosed() {
		tracker.onOpened(a);
		assertFalse(close(a, false, FROM_EDITOR_AREA, PREF_ON), "entry must be kept");
		assertTrue(tracker.contains(a));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(a));
	}

	@Test
	void viewCloseRemovesUnpinnedTab() {
		tracker.onOpened(a);
		assertTrue(close(a, false, FROM_VIEW, PREF_ON));
		assertFalse(tracker.contains(a));
	}

	@Test
	void settingOffRemovesEditorAreaClosedTab() {
		tracker.onOpened(a);
		assertTrue(close(a, false, FROM_EDITOR_AREA, PREF_OFF));
		assertFalse(tracker.contains(a));
	}

	@Test
	void pinnedTabStaysClosedPinnedWhateverTheCloseSource() {
		tracker.onOpened(a);
		tracker.setPinned(a, true);
		assertFalse(close(a, true, FROM_VIEW, PREF_OFF));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(a));
	}

	@Test
	void closeAllKeepsEveryUnpinnedRow() {
		for (TabKey k : new TabKey[] { a, b, c })
			tracker.onOpened(k);
		for (TabKey k : new TabKey[] { a, b, c })
			close(k, false, FROM_EDITOR_AREA, PREF_ON);
		assertEquals(3, tracker.size());
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(b));
	}

	@Test
	void removeClosedOnlyRemovesClosedUnpinned() {
		tracker.onOpened(a); // open
		tracker.onOpened(b);
		close(b, false, FROM_EDITOR_AREA, PREF_ON); // closed, unpinned
		tracker.onOpened(c);
		tracker.setPinned(c, true);
		close(c, true, FROM_EDITOR_AREA, PREF_ON); // closed, pinned

		assertFalse(tracker.removeClosed(a), "open tab untouched");
		assertFalse(tracker.removeClosed(c), "pinned closed row untouched");
		assertTrue(tracker.removeClosed(b));
		assertTrue(tracker.contains(a));
		assertTrue(tracker.contains(c));
		assertFalse(tracker.contains(b));
	}

	@Test
	void removeAllClosedKeepsOpenAndPinnedRows() {
		TabKey d = TabKey.of("ed", "P", "/P/d.txt");
		tracker.onOpened(a);
		for (TabKey k : new TabKey[] { b, c, d })
			tracker.onOpened(k);
		tracker.setPinned(c, true);
		close(b, false, FROM_EDITOR_AREA, PREF_ON);
		close(c, true, FROM_EDITOR_AREA, PREF_ON);
		close(d, false, FROM_EDITOR_AREA, PREF_ON);

		assertEquals(2, tracker.removeAllClosedUnpinned());
		assertEquals(2, tracker.size());
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(a));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(c));
		assertEquals(0, tracker.removeAllClosedUnpinned());
	}

	@Test
	void reopenBindsBackToTheSameRow() {
		tracker.onOpened(a);
		tracker.onActivated(a, 42L);
		close(a, false, FROM_EDITOR_AREA, PREF_ON);
		assertFalse(tracker.onOpened(a), "no duplicate: the existing closed row is reused");
		assertEquals(1, tracker.size());
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(a));
		assertEquals(42L, tracker.getLastAccess(a));
		// closed again and opened by other means (File > Open): still one row
		close(a, false, FROM_EDITOR_AREA, PREF_ON);
		assertFalse(tracker.onOpened(a));
		assertEquals(1, tracker.size());
	}

	@Test
	void closedRowCanBePinnedAndUnpinned() {
		tracker.onOpened(a);
		close(a, false, FROM_EDITOR_AREA, PREF_ON);
		tracker.setPinned(a, true);
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(a));
		tracker.setPinned(a, false); // unpin of a closed row drops it (existing rule)
		assertFalse(tracker.contains(a));
	}

	@Test
	void closedUnpinnedRowsAreSessionOnly() {
		tracker.onOpened(a);
		tracker.onOpened(b);
		tracker.onOpened(c);
		tracker.setPinned(c, true);
		close(b, false, FROM_EDITOR_AREA, PREF_ON);
		close(c, true, FROM_EDITOR_AREA, PREF_ON);
		assertEquals(3, tracker.size());
		assertEquals(2, tracker.persistedCount(), "open and pinned rows only");
		assertTrue(ClosedTabPolicy.isPersisted(true, false)); // open
		assertTrue(ClosedTabPolicy.isPersisted(false, true)); // closed pinned
		assertFalse(ClosedTabPolicy.isPersisted(false, false)); // closed unpinned
	}

	@Test
	void statusComputationStaysStrictWithoutKeepFlag() {
		assertThrows(IllegalArgumentException.class, () -> TabStatus.compute(false, false, false));
		assertEquals(TabStatus.CLOSED_PINNED, TabStatus.computeKeepingClosed(false, true, false), "closed row, same icon");
		assertEquals(TabStatus.CLOSED_PINNED, TabStatus.computeKeepingClosed(false, false, true));
		assertEquals(TabStatus.OPEN_DIRTY, TabStatus.computeKeepingClosed(true, true, false));
		assertTrue(TabStatus.CLOSED_PINNED.isClosed());
		assertTrue(TabStatus.CLOSED_PINNED.isClosed());
		assertFalse(TabStatus.OPEN_CLEAN.isClosed());
	}

	@Test
	void closedStatusTooltipAndReopenNote() {
		String tip = ReopenSupport.tooltip(TabStatus.CLOSED_PINNED, false, true);
		assertEquals(ReopenSupport.CLOSED_UNPINNED_TOOLTIP, tip);
		assertFalse(tip.contains("pinned"));
		assertEquals(TabStatus.CLOSED_PINNED.tooltip(), ReopenSupport.tooltip(TabStatus.CLOSED_PINNED, true, true));
		assertTrue(ReopenSupport.tooltip(TabStatus.CLOSED_PINNED, false, false).contains(ReopenSupport.NOT_REOPENABLE_NOTE));
	}

	// ------------------------------------------------------------------ labels

	@Test
	void labelIsNeverEmpty() {
		assertEquals("Manual", ClosedTabPolicy.displayName("Manual", "Orig", "/P/a.txt", "P", "ed"));
		assertEquals("Orig", ClosedTabPolicy.displayName("", "Orig", "/P/a.txt", "P", "ed"));
		assertEquals("Orig", ClosedTabPolicy.displayName(null, "*Orig", "/P/a.txt", "P", "ed").replace("*", ""));
		assertEquals("a.txt", ClosedTabPolicy.displayName("", "", "/P/a.txt", "P", "ed"));
		assertEquals("a.txt", ClosedTabPolicy.displayName(null, "  ", "C:\\dir\\a.txt", "", "ed"));
		assertEquals("dir", ClosedTabPolicy.displayName("", "", "/P/dir/", "P", "ed"));
		assertEquals("P", ClosedTabPolicy.displayName("", "", "", "P", "ed"));
		assertEquals("ed", ClosedTabPolicy.displayName("", "", null, "", "ed"));
		assertEquals("(untitled)", ClosedTabPolicy.displayName(null, null, null, null, null));
		assertFalse(ClosedTabPolicy.displayName("*", "*", "", "", "").isEmpty());
	}

	@Test
	void emptyTitleOfADisposedReferenceDoesNotOverwriteTheCachedOne() {
		assertEquals("a.txt", ClosedTabPolicy.acceptTitle("", "a.txt"));
		assertEquals("a.txt", ClosedTabPolicy.acceptTitle(null, "a.txt"));
		assertEquals("a.txt", ClosedTabPolicy.acceptTitle("  ", "a.txt"));
		assertEquals("*", ClosedTabPolicy.acceptTitle("*", "*")); // nothing better known
		assertEquals("b.txt", ClosedTabPolicy.acceptTitle("b.txt", "a.txt"));
		assertEquals("", ClosedTabPolicy.acceptTitle(null, null));
		assertNotNull(ClosedTabPolicy.acceptTitle(null, null));
	}

	// ------------------------------------------------------------------ memory

	@Test
	void closedInputIsOnlyRetainedWhenItIsTheLastWayToReopen() {
		// pinned: kept (existing behaviour)
		assertTrue(ClosedTabPolicy.retainClosedInput(true, true, true));
		// unpinned with a file location or restore data: released
		assertFalse(ClosedTabPolicy.retainClosedInput(false, true, false));
		assertFalse(ClosedTabPolicy.retainClosedInput(false, false, true));
		// unpinned with nothing else: the input is the only way to reopen
		assertTrue(ClosedTabPolicy.retainClosedInput(false, false, false));
	}

	@Test
	void removableClosedRule() {
		assertTrue(ClosedTabPolicy.isRemovableClosed(false, false));
		assertFalse(ClosedTabPolicy.isRemovableClosed(false, true));
		assertFalse(ClosedTabPolicy.isRemovableClosed(true, false));
		assertFalse(ClosedTabPolicy.isRemovableClosed(true, true));
	}
}
