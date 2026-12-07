package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.model.TabStateTracker;
import com.abapblog.verticaltabs.model.TabStatus;

class TabLifecycleTest {
	private TabStateTracker tracker;
	private final TabKey key = TabKey.of("ed.text", "P", "/P/a.txt");

	@BeforeEach
	void setUp() {
		tracker = new TabStateTracker();
	}

	@Test
	void openCleanIsOpenClean() {
		assertTrue(tracker.onOpened(key));
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(key));
	}

	@Test
	void modifyMakesDirtyAndSaveMakesClean() {
		tracker.onOpened(key);
		tracker.onDirtyChanged(key, true);
		assertEquals(TabStatus.OPEN_DIRTY, tracker.computeStatus(key));
		tracker.onDirtyChanged(key, false);
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(key));
	}

	@Test
	void untrackedKeyHasNoStatus() {
		assertNull(tracker.computeStatus(key));
		assertFalse(tracker.contains(key));
		tracker.onDirtyChanged(key, true); // must not create an entry
		assertEquals(0, tracker.size());
	}

	@Test
	void closeUnpinnedRemovesEntry() {
		tracker.onOpened(key);
		assertTrue(tracker.onClosed(key, false));
		assertFalse(tracker.contains(key));
		assertNull(tracker.computeStatus(key));
		assertEquals(0, tracker.size());
	}

	@Test
	void closeDirtyUnpinnedRemovesEntry() {
		tracker.onOpened(key);
		tracker.onDirtyChanged(key, true);
		assertTrue(tracker.onClosed(key, false));
		assertEquals(0, tracker.size());
	}

	@Test
	void closePinnedKeepsEntryAsClosedPinned() {
		tracker.onOpened(key);
		tracker.setPinned(key, true);
		assertFalse(tracker.onClosed(key, true));
		assertTrue(tracker.contains(key));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void closePinnedIgnoresDirtyFlag() {
		tracker.onOpened(key);
		tracker.setPinned(key, true);
		tracker.onDirtyChanged(key, true);
		assertEquals(TabStatus.OPEN_DIRTY, tracker.computeStatus(key));
		tracker.onClosed(key, true);
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void dirtyChangeOnClosedEntryIsIgnored() {
		tracker.onOpened(key);
		tracker.onClosed(key, true);
		tracker.onDirtyChanged(key, true);
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void reopenClosedPinnedReusesSameEntryAsClean() {
		tracker.onOpened(key);
		tracker.onClosed(key, true);
		assertFalse(tracker.onOpened(key), "existing entry must be reused");
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(key));
		assertEquals(1, tracker.size());
	}

	@Test
	void reopenedPinnedTabCanBecomeDirty() {
		tracker.onOpened(key);
		tracker.onClosed(key, true);
		tracker.onOpened(key);
		tracker.onDirtyChanged(key, true);
		assertEquals(TabStatus.OPEN_DIRTY, tracker.computeStatus(key));
	}

	@Test
	void reopenedPinnedTabStaysPinnedAcrossUnpinnedClose() {
		tracker.onOpened(key);
		tracker.onClosed(key, true);
		tracker.onOpened(key);
		// closed again with the pinned flag the user still has
		assertFalse(tracker.onClosed(key, true));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void repeatedCloseReopenNeverCreatesDuplicates() {
		TabKey other = TabKey.of("ed.text", "P", "/P/b.txt");
		tracker.onOpened(other);
		tracker.onOpened(key);
		for (int i = 0; i < 100; i++) {
			tracker.onClosed(key, true);
			assertEquals(2, tracker.size());
			assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
			assertFalse(tracker.onOpened(key));
			assertEquals(2, tracker.size());
			assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(key));
		}
		assertEquals(2, tracker.snapshot().size());
	}

	@Test
	void openingAlreadyOpenKeyDoesNotDuplicate() {
		tracker.onOpened(key);
		assertFalse(tracker.onOpened(key));
		assertEquals(1, tracker.size());
	}

	@Test
	void differentInputsWithSameEditorIdAreDifferentKeys() {
		TabKey a = TabKey.of("ed.text", "P", "/P/a.txt");
		TabKey b = TabKey.of("ed.text", "P", "/P/b.txt");
		assertNotEquals(a, b);
		tracker.onOpened(a);
		tracker.onOpened(b);
		assertEquals(2, tracker.size());
		tracker.onClosed(a, false);
		assertTrue(tracker.contains(b));
		assertFalse(tracker.contains(a));
	}

	@Test
	void sameInputDifferentEditorIdAreDifferentKeys() {
		TabKey a = TabKey.of("ed.text", "P", "/P/a.txt");
		TabKey b = TabKey.of("ed.hex", "P", "/P/a.txt");
		assertNotEquals(a, b);
		tracker.onOpened(a);
		tracker.onOpened(b);
		assertEquals(2, tracker.size());
	}

	@Test
	void sameFileInDifferentProjectsAreDifferentKeys() {
		assertNotEquals(TabKey.of("e", "P1", "/x"), TabKey.of("e", "P2", "/x"));
	}

	@Test
	void splitCloneInstanceIsDistinguished() {
		TabKey a = TabKey.of("e", "P", "/x", "");
		TabKey clone = TabKey.of("e", "P", "/x", "2");
		assertNotEquals(a, clone);
		assertEquals(a, TabKey.of("e", "P", "/x"));
	}

	@Test
	void keyNormalisation() {
		assertEquals(TabKey.of(" e ", "P", "C:\\dir\\a.txt"), TabKey.of("e", "P", "C:/dir/a.txt"));
		assertEquals(TabKey.of(null, null, null), TabKey.of("", "", ""));
		assertEquals(TabKey.of("e", "P", "/x").hashCode(), TabKey.of("e", "P", "/x").hashCode());
		assertEquals("", TabKey.of(null, null, null).getScope());
	}

	@Test
	void pinAndUnpinTransitions() {
		tracker.onOpened(key);
		tracker.setPinned(key, true);
		assertEquals(TabStatus.OPEN_CLEAN, tracker.computeStatus(key));
		tracker.setPinned(key, false);
		assertTrue(tracker.onClosed(key, false));
		assertEquals(0, tracker.size());

		tracker.onOpened(key);
		tracker.setPinned(key, true);
		assertFalse(tracker.onClosed(key, true));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void unpinningAClosedPinnedTabRemovesItInsteadOfCorruptingState() {
		tracker.onOpened(key);
		tracker.onClosed(key, true);
		tracker.setPinned(key, false);
		assertFalse(tracker.contains(key));
		assertEquals(0, tracker.snapshot().size()); // snapshot must not throw
	}

	@Test
	void setPinnedOnUnknownKeyIsIgnored() {
		tracker.setPinned(key, true);
		assertEquals(0, tracker.size());
	}

	@Test
	void closePinnedOfUntrackedKeyCreatesClosedPinnedEntry() {
		assertFalse(tracker.onClosed(key, true));
		assertEquals(TabStatus.CLOSED_PINNED, tracker.computeStatus(key));
	}

	@Test
	void activationTimeIsTracked() {
		assertEquals(0L, tracker.getLastAccess(key));
		tracker.onOpened(key);
		assertEquals(0L, tracker.getLastAccess(key));
		tracker.onActivated(key, 1234L);
		assertEquals(1234L, tracker.getLastAccess(key));
		tracker.onClosed(key, true);
		assertEquals(1234L, tracker.getLastAccess(key));
	}

	@Test
	void snapshotReflectsAllStatesAndIsUnmodifiable() {
		TabKey b = TabKey.of("e", "P", "/b");
		TabKey c = TabKey.of("e", "P", "/c");
		tracker.onOpened(key);
		tracker.onOpened(b);
		tracker.onDirtyChanged(b, true);
		tracker.onOpened(c);
		tracker.onClosed(c, true);
		Map<TabKey, TabStatus> snap = tracker.snapshot();
		assertEquals(TabStatus.OPEN_CLEAN, snap.get(key));
		assertEquals(TabStatus.OPEN_DIRTY, snap.get(b));
		assertEquals(TabStatus.CLOSED_PINNED, snap.get(c));
		assertThrows(UnsupportedOperationException.class, () -> snap.put(key, TabStatus.OPEN_DIRTY));
	}

	// ---- TabStatus ----

	@Test
	void exactlyThreeStates() {
		assertEquals(3, TabStatus.values().length);
	}

	@Test
	void computeCoversAllValidCombinations() {
		assertEquals(TabStatus.OPEN_CLEAN, TabStatus.compute(true, false, false));
		assertEquals(TabStatus.OPEN_CLEAN, TabStatus.compute(true, false, true));
		assertEquals(TabStatus.OPEN_DIRTY, TabStatus.compute(true, true, false));
		assertEquals(TabStatus.OPEN_DIRTY, TabStatus.compute(true, true, true));
		assertEquals(TabStatus.CLOSED_PINNED, TabStatus.compute(false, false, true));
		assertEquals(TabStatus.CLOSED_PINNED, TabStatus.compute(false, true, true));
	}

	@Test
	void computeRejectsClosedUnpinned() {
		assertThrows(IllegalArgumentException.class, () -> TabStatus.compute(false, false, false));
		assertThrows(IllegalArgumentException.class, () -> TabStatus.compute(false, true, false));
	}

	@Test
	void tooltipsAreNonEmptyAndDistinct() {
		Set<String> seen = new HashSet<String>();
		for (TabStatus s : TabStatus.values()) {
			assertTrue(s.tooltip() != null && !s.tooltip().trim().isEmpty(), s + " tooltip");
			assertTrue(seen.add(s.tooltip()), "duplicate tooltip for " + s);
		}
		assertEquals(3, seen.size());
	}
}
