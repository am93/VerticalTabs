package com.abapblog.verticaltabs.tests;

import static com.abapblog.verticaltabs.tests.Fixtures.stateOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.abapblog.verticaltabs.model.CoalescedSaver;
import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.StateFileStore;
import com.abapblog.verticaltabs.tree.memento.MementoConstants;

/**
 * Groups must survive IDE restarts: pending delayed saves are flushed on
 * shutdown, nothing is saved before the restore, groups are never dropped on
 * restore, and a damaged state file falls back to the backup. Pure logic only;
 * the wiring to the workbench (IWorkbenchListener, Activator.stop, view dispose)
 * cannot be tested without a live workbench.
 */
class StatePersistenceSafetyTest {

	/** Scheduler that never fires by itself: like a delayed Job that is killed at shutdown. */
	private static final class ManualScheduler implements CoalescedSaver.Scheduler {
		int scheduled;
		int cancelled;

		@Override
		public void schedule(long delayMillis) {
			scheduled++;
		}

		@Override
		public void cancel() {
			cancelled++;
		}
	}

	private final List<String> logged = new ArrayList<String>();
	private final StateFileStore.Log log = (m, t) -> logged.add(m);

	// ---------- coalesced save ----------

	@Test
	void pendingDelayedSaveIsFlushedOnShutdown() {
		AtomicInteger saves = new AtomicInteger();
		ManualScheduler timer = new ManualScheduler();
		CoalescedSaver saver = new CoalescedSaver(() -> {
			saves.incrementAndGet();
			return true;
		}, timer, 500);
		saver.enable();
		saver.request(); // e.g. group created; the 500 ms timer has not fired yet
		assertEquals(0, saves.get(), "delayed: nothing written yet");
		assertTrue(saver.isDirty());
		saver.flush(); // shutdown
		assertEquals(1, saves.get(), "the last change is not lost");
		assertFalse(saver.isDirty());
	}

	@Test
	void manyRequestsAreCoalescedIntoOneSave() {
		AtomicInteger saves = new AtomicInteger();
		CoalescedSaver saver = new CoalescedSaver(() -> {
			saves.incrementAndGet();
			return true;
		}, new ManualScheduler(), 500);
		saver.enable();
		for (int i = 0; i < 10; i++)
			saver.request();
		saver.flush();
		saver.flush(); // timer fires after the flush: nothing left to do
		assertEquals(1, saves.get());
	}

	@Test
	void nothingIsSavedBeforeTheRestoreIsComplete() {
		AtomicInteger saves = new AtomicInteger();
		ManualScheduler timer = new ManualScheduler();
		CoalescedSaver saver = new CoalescedSaver(() -> {
			saves.incrementAndGet();
			return true;
		}, timer, 500);
		saver.request();
		saver.flush();
		saver.saveNow();
		assertEquals(0, saves.get(), "a partial state must not overwrite the persisted one");
		assertEquals(0, timer.scheduled);
		saver.enable();
		saver.saveNow();
		assertEquals(1, saves.get());
	}

	@Test
	void failedSaveStaysPendingAndIsRetriedByNextFlush() {
		AtomicInteger saves = new AtomicInteger();
		boolean[] ok = { false };
		CoalescedSaver saver = new CoalescedSaver(() -> {
			saves.incrementAndGet();
			return ok[0];
		}, new ManualScheduler(), 500);
		saver.enable();
		saver.request();
		saver.flush();
		assertTrue(saver.isDirty());
		ok[0] = true;
		saver.flush();
		assertEquals(2, saves.get());
		assertFalse(saver.isDirty());
	}

	@Test
	void throwingSaveDoesNotEscapeAndStaysPending() {
		CoalescedSaver saver = new CoalescedSaver(() -> {
			throw new IllegalStateException("disk");
		}, new ManualScheduler(), 500);
		saver.enable();
		saver.request();
		saver.flush();
		assertTrue(saver.isDirty());
	}

	// ---------- restore keeps every group ----------

	@Test
	void everyKindOfGroupIsRestoredWhateverItsContent() throws Exception {
		GroupRegistry reg = new GroupRegistry();
		GroupModel user = reg.createGroup("ClosedProject", "Scoped to a project that is not open");
		GroupModel empty = reg.createGroup("", "Empty");
		GroupModel drag = reg.createDragGroup("drag-1", "Group 1", "P", 3);
		GroupModel legacy = reg.createLegacyGroup("legacy-1", "Old", 7);
		GroupModel withClosedTab = reg.createGroup("P", "Editors closed");
		reg.assign(withClosedTab.getId(), "tab-not-open", "P");
		GroupsState back = Fixtures.roundTrip(stateOf(reg, Collections.<PersistedTab>emptyList()));
		List<String> ids = new ArrayList<String>();
		for (GroupModel g : back.groupsToRestore())
			ids.add(g.getId());
		assertEquals(5, ids.size(), "five groups were created");
		for (GroupModel g : new GroupModel[] { user, empty, drag, legacy, withClosedTab })
			assertTrue(ids.contains(g.getId()), g.getName());
	}

	@Test
	void restoreSkipsOnlyEntriesWithoutIdAndDuplicateIds() {
		GroupsState s = new GroupsState();
		s.groups.add(new GroupModel("a", "A", "", GroupSortMode.NAME, true, false, 0));
		s.groups.add(new GroupModel("a", "A again", "", GroupSortMode.NAME, true, false, 1));
		s.groups.add(new GroupModel("", "No id", "", GroupSortMode.NAME, true, false, 2));
		s.groups.add(new GroupModel("b", "A", "", GroupSortMode.NAME, false, false, 3)); // same name, other id
		assertEquals(2, s.groupsToRestore().size());
	}

	@Test
	void closingTheLastTabNeverRemovesAGroup() {
		GroupRegistry reg = new GroupRegistry();
		GroupModel drag = reg.createDragGroup("d", "Group 1", "P", 0);
		GroupModel legacy = reg.createLegacyGroup("l", "Old", 1);
		GroupModel user = reg.createGroup("P", "Mine");
		reg.assign("d", "t1", "P");
		reg.assign("l", "t2", "P");
		reg.assign(user.getId(), "t3", "P");
		reg.unassign("t1");
		reg.unassign("t2");
		reg.unassign("t3");
		assertNotNull(reg.findGroup(drag.getId()));
		assertNotNull(reg.findGroup(legacy.getId()));
		assertNotNull(reg.findGroup(user.getId()));
		assertEquals(3, reg.getAllGroups().size());
	}

	@Test
	void onlyDeleteGroupRemovesAGroup() {
		GroupRegistry reg = new GroupRegistry();
		GroupModel g = reg.createGroup("P", "Mine");
		reg.assign(g.getId(), "t1", "P");
		reg.deleteGroup(g.getId());
		assertNull(reg.findGroup(g.getId()));
	}

	@Test
	void groupsAndPinnedMembershipSurviveSaveAndLoadOnDisk(@TempDir File dir) throws Exception {
		GroupRegistry reg = new GroupRegistry();
		GroupModel g = reg.createGroup("P", "With closed pinned tab");
		GroupModel e = reg.createGroup("", "Empty");
		reg.assign(g.getId(), "pinned-1", "P");
		PersistedTab pinned = Fixtures.tab("pinned-1", "a.txt", "P", "/P/a.txt", true, true);
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		store.save(treeMemento(stateOf(reg, Collections.singletonList(pinned))));

		GroupsState loaded = GroupsStateCodec.read(treeNodes(store.load()));
		assertEquals(2, loaded.groupsToRestore().size());
		GroupRegistry restored = new GroupRegistry();
		for (GroupModel m : loaded.groupsToRestore())
			restored.restoreGroup(m);
		assertEquals(g.getId(), restored.getGroupOf("pinned-1").getId());
		assertNotNull(restored.findGroup(e.getId()));
		assertEquals(1, loaded.tabs.size());
		assertTrue(loaded.tabs.get(0).closedPinned);
		assertTrue(logged.isEmpty(), logged.toString());
	}

	// ---------- state file safety net ----------

	@Test
	void corruptStateFileFallsBackToBackupAndLogs(@TempDir File dir) throws Exception {
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		GroupRegistry reg = new GroupRegistry();
		reg.createGroup("P", "Keep me");
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		reg.createGroup("P", "Second");
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList()))); // first state becomes .bak
		assertTrue(store.getBackupFile().isFile());

		Files.write(store.getFile().toPath(), "<TreeContentProvider><broken".getBytes(StandardCharsets.UTF_8));
		XMLMemento loaded = store.load();
		assertNotNull(loaded, "fell back to the backup");
		assertEquals(1, GroupsStateCodec.read(treeNodes(loaded)).groups.size());
		assertFalse(logged.isEmpty(), "the failure is reported, not swallowed");
	}

	@Test
	void missingStateFileFallsBackToBackup(@TempDir File dir) throws Exception {
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		GroupRegistry reg = new GroupRegistry();
		reg.createGroup("P", "A");
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		assertTrue(store.getFile().delete());
		assertNotNull(store.load());
	}

	@Test
	void noFilesMeansNoStateAndNoError(@TempDir File dir) {
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		assertNull(store.load());
		assertTrue(logged.isEmpty());
	}

	@Test
	void emptyStateNeverReplacesAGoodBackup(@TempDir File dir) throws Exception {
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		GroupRegistry reg = new GroupRegistry();
		reg.createGroup("P", "Precious");
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		// a startup bug writes an empty state twice
		store.save(treeMemento(new GroupsState()));
		store.save(treeMemento(new GroupsState()));
		assertEquals(0, GroupsStateCodec.read(treeNodes(store.load())).groups.size(), "main file is the empty one");
		XMLMemento bak = readBackup(store);
		assertEquals(1, GroupsStateCodec.read(treeNodes(bak)).groups.size(), "the good state is still on disk");
	}

	/** The 0.2.0 writer did save(writer); writer.flush(): XMLMemento closes the writer, so every save threw. */
	@Test
	void xmlMementoClosesTheWriterItIsGiven() throws Exception {
		java.io.OutputStreamWriter w = new java.io.OutputStreamWriter(new java.io.ByteArrayOutputStream(),
				StandardCharsets.UTF_8);
		XMLMemento.createWriteRoot("X").save(w);
		boolean flushFailed = false;
		try {
			w.flush();
		} catch (java.io.IOException e) {
			flushFailed = true;
		}
		assertTrue(flushFailed, "flushing after XMLMemento.save is not possible: the store must not do it");
	}

	@Test
	void savedFileIsCompleteAndNoTempFileRemains(@TempDir File dir) throws Exception {
		StateFileStore store = new StateFileStore(new File(dir, "state.xml"), log);
		GroupRegistry reg = new GroupRegistry();
		reg.createGroup("P", "A");
		store.save(treeMemento(stateOf(reg, Collections.<PersistedTab>emptyList())));
		assertTrue(store.getFile().isFile());
		assertFalse(new File(dir, "state.xml.tmp").exists());
		assertEquals(1, GroupsStateCodec.read(treeNodes(store.load())).groups.size());
	}

	@Test
	void saveCreatesMissingStateDirectory(@TempDir File dir) throws Exception {
		StateFileStore store = new StateFileStore(new File(new File(dir, "a/b"), "state.xml"), log);
		store.save(treeMemento(new GroupsState()));
		assertTrue(store.getFile().isFile());
	}

	@Test
	void unwritableLocationFailsLoudly(@TempDir File dir) throws Exception {
		File blocker = new File(dir, "file");
		assertTrue(blocker.createNewFile());
		StateFileStore store = new StateFileStore(new File(blocker, "state.xml"), log);
		boolean threw = false;
		try {
			store.save(treeMemento(new GroupsState()));
		} catch (java.io.IOException e) {
			threw = true; // the caller logs it; it is not swallowed here
		}
		assertTrue(threw);
	}

	// ---------- helpers ----------

	private static XMLMemento readBackup(StateFileStore store) throws Exception {
		try (java.io.Reader r = new java.io.InputStreamReader(new java.io.FileInputStream(store.getBackupFile()),
				StandardCharsets.UTF_8)) {
			return XMLMemento.createReadRoot(r);
		}
	}

	/** The same document layout MementoWriter produces. */
	private static XMLMemento treeMemento(GroupsState state) {
		XMLMemento root = XMLMemento.createWriteRoot("ViewState");
		IMemento provider = root.createChild(MementoConstants.Types.TreeContentProvider,
				MementoConstants.Ids.TreeContentProvider);
		IMemento nodes = provider.createChild(MementoConstants.Types.TreeNodes, MementoConstants.Ids.TreeNodes);
		GroupsStateCodec.write(nodes, state);
		return root;
	}

	private static IMemento treeNodes(XMLMemento root) {
		return root.getChild(MementoConstants.Types.TreeContentProvider).getChild(MementoConstants.Types.TreeNodes);
	}
}
