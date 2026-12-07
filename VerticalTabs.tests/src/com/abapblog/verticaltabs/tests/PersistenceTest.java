package com.abapblog.verticaltabs.tests;

import static com.abapblog.verticaltabs.tests.Fixtures.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.model.TabStateTracker;
import com.abapblog.verticaltabs.model.TabStatus;

class PersistenceTest {

	// ---------- restart round trips ----------

	@Test
	void restartRestoresGroupsMembershipSortModeExpandedOrderAndEmptyGroups() throws Exception {
		GroupRegistry reg = new GroupRegistry();
		GroupModel a = reg.createGroup("P1", "Alpha");
		GroupModel b = reg.createGroup("P1", "Beta (empty)");
		GroupModel c = reg.createGroup("P2", "Alpha"); // same name, other project
		reg.createLegacyGroup("legacy-1", "Old drag group", 10);
		reg.assign(a.getId(), "tab-1", "P1");
		reg.assign(a.getId(), "tab-3", "P1");
		reg.assign(a.getId(), "tab-2", "P1");
		reg.assign(c.getId(), "tab-9", "P2");
		reg.assign("legacy-1", "tab-7", "P1");
		reg.setSortMode(a.getId(), GroupSortMode.MODIFICATION_TIME);
		reg.setSortMode(c.getId(), GroupSortMode.ACCESS_TIME);
		reg.setExpanded(a.getId(), false);
		reg.setExpanded(b.getId(), true);
		reg.setOrder(b.getId(), 5);

		List<PersistedTab> tabs = new ArrayList<PersistedTab>();
		tabs.add(tab("tab-1", "A.java", "P1", "/P1/A.java", false, false));
		tabs.add(tab("tab-2", "B.java", "P1", "/P1/B.java", true, true));
		GroupsState before = stateOf(reg, tabs);

		GroupsState after = roundTrip(before);
		GroupRegistry restored = rebuild(after);

		assertEquals(GroupsState.CURRENT_VERSION, after.formatVersion);
		assertEquals(reg.getAllGroups().size(), restored.getAllGroups().size());
		for (GroupModel g : reg.getAllGroups()) {
			GroupModel r = restored.findGroup(g.getId());
			assertNotNull(r, g.getName());
			assertEquals(g.getName(), r.getName());
			assertEquals(g.getProjectScope(), r.getProjectScope());
			assertEquals(g.getMembers(), r.getMembers(), "member order of " + g.getName());
			assertEquals(g.getSortMode(), r.getSortMode());
			assertEquals(g.isExpanded(), r.isExpanded());
			assertEquals(g.getOrder(), r.getOrder());
			assertEquals(g.isUserCreated(), r.isUserCreated());
		}
		assertTrue(restored.findGroup(b.getId()).isEmpty(), "empty user group survives restart");
		assertTrue(restored.pruneEmptyLegacyGroups().isEmpty());
		assertNotNull(restored.findGroup(b.getId()));
		assertEquals(Arrays.asList("Alpha", "Beta (empty)"),
				Arrays.asList(restored.getGroups("P1").get(0).getName(), restored.getGroups("P1").get(1).getName()));
		assertEquals(a.getId(), restored.getGroupOf("tab-3").getId());
		assertEquals("legacy-1", restored.getGroupOf("tab-7").getId());
		assertFalse(restored.findGroup("legacy-1").isUserCreated());
	}

	@Test
	void restartKeepsClosedPinnedTabsAndPinnedFlags() throws Exception {
		PersistedTab open = tab("t-open", "Open.txt", "P", "/P/Open.txt", true, false);
		open.lastAccess = 1700000000123L;
		open.sortIndex = 0;
		PersistedTab closed = tab("t-closed", "*Closed.txt", "P", "/P/Closed.txt", true, true);
		closed.manualTitle = "My title";
		closed.description = "desc <&> \"quoted\"";
		closed.keyInstance = "2";
		closed.sortIndex = 1;
		PersistedTab plain = tab("t-plain", "Plain.txt", "P", "", false, false);
		GroupsState s = new GroupsState();
		s.tabs.addAll(Arrays.asList(open, closed, plain));

		GroupsState r = roundTrip(s);
		assertEquals(3, r.tabs.size());
		PersistedTab ro = r.tabs.get(0);
		PersistedTab rc = r.tabs.get(1);
		PersistedTab rp = r.tabs.get(2);
		assertTrue(ro.pinned);
		assertFalse(ro.closedPinned);
		assertEquals(1700000000123L, ro.lastAccess);
		assertEquals("t-open", ro.id);
		assertTrue(rc.pinned);
		assertTrue(rc.closedPinned);
		assertEquals("*Closed.txt", rc.name);
		assertEquals("Closed.txt", rc.cleanName());
		assertEquals("My title", rc.manualTitle);
		assertEquals("desc <&> \"quoted\"", rc.description);
		assertEquals("2", rc.keyInstance);
		assertEquals(1, rc.sortIndex);
		assertEquals("/P/Closed.txt", rc.path);
		assertEquals("org.eclipse.ui.DefaultTextEditor", rc.editorId);
		assertFalse(rp.pinned);
		assertFalse(rp.closedPinned);
		assertEquals(rc.toKey(), closed.toKey());
	}

	@Test
	void persistedTabKeyUsesTitleWhenNoPath() {
		PersistedTab t = tab("i", "*Untitled", "P", "", false, false);
		assertEquals(TabKey.of("org.eclipse.ui.DefaultTextEditor", "P", "title:Untitled"), t.toKey());
	}

	@Test
	void pinningAndGroupMembershipSurviveRoundTripAndReopenReusesEntry() throws Exception {
		// session 1
		TabStateTracker t1 = new TabStateTracker();
		TabKey k = key("P", "pinned.txt");
		t1.onOpened(k);
		t1.setPinned(k, true);
		t1.onClosed(k, true);
		GroupRegistry reg = new GroupRegistry();
		GroupModel g = reg.createGroup("P", "G");
		reg.assign(g.getId(), "tab-pinned", "P");
		PersistedTab pt = tab("tab-pinned", "pinned.txt", "P", "/P/pinned.txt", true,
				t1.computeStatus(k) == TabStatus.CLOSED_PINNED);
		// restart
		GroupsState back = roundTrip(stateOf(reg, Collections.singletonList(pt)));
		GroupRegistry reg2 = rebuild(back);
		assertEquals(g.getId(), reg2.getGroupOf("tab-pinned").getId());
		PersistedTab p = back.tabs.get(0);
		assertTrue(p.pinned && p.closedPinned);
		TabStateTracker t2 = new TabStateTracker();
		t2.onClosed(p.toKey(), p.pinned); // restore a closed pinned entry
		assertEquals(TabStatus.CLOSED_PINNED, t2.computeStatus(p.toKey()));
		assertFalse(t2.onOpened(p.toKey()));
		assertEquals(TabStatus.OPEN_CLEAN, t2.computeStatus(p.toKey()));
		assertEquals(1, t2.size());
	}

	@Test
	void unicodeAndXmlSpecialCharactersSurvive() throws Exception {
		GroupRegistry reg = new GroupRegistry();
		GroupModel g = reg.createGroup("Proj äö", "Grüße <b> & \"q\"");
		reg.assign(g.getId(), "id-1", "Proj äö");
		GroupsState r = roundTrip(stateOf(reg, Collections.<PersistedTab>emptyList()));
		assertEquals("Grüße <b> & \"q\"", r.groups.get(0).getName());
		assertEquals("Proj äö", r.groups.get(0).getProjectScope());
	}

	@Test
	void writeIsIdempotentAcrossTwoRoundTrips() throws Exception {
		GroupRegistry reg = new GroupRegistry();
		GroupModel g = reg.createGroup("P", "G");
		reg.assign(g.getId(), "t1", "P");
		GroupsState s1 = roundTrip(stateOf(reg, Collections.singletonList(tab("t1", "a", "P", "/P/a", true, true))));
		String x1 = toXml(s1);
		String x2 = toXml(roundTrip(s1));
		assertEquals(x1, x2);
	}

	// ---------- legacy / robustness ----------

	private static final String LEGACY_XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" //
			+ "<TreeNodes>\n" //
			+ "<TabNodes IMemento.internal.id=\"com.abapblog.verticalTabs.TabNodesMemento\">\n" //
			+ "<TabNode IMemento.internal.id=\"11111111-1111-1111-1111-111111111111\" Name=\"*Foo.java\" ManualName=\"\" "
			+ "EditorID=\"org.eclipse.jdt.ui.CompilationUnitEditor\" Project=\"MyProj\" Path=\"/MyProj/src/Foo.java\" "
			+ "SortIndex=\"0\" Expanded=\"false\" Pinned=\"true\"/>\n" //
			+ "<TabNode IMemento.internal.id=\"22222222-2222-2222-2222-222222222222\" Name=\"bar.txt\" ManualName=\"Renamed\" "
			+ "EditorID=\"org.eclipse.ui.DefaultTextEditor\" Project=\"\" Path=\"\" SortIndex=\"1\" Expanded=\"false\" "
			+ "Pinned=\"false\" ObjectDescription=\"d\"/>\n" //
			+ "</TabNodes>\n" //
			+ "<GroupNodes IMemento.internal.id=\"com.abapblog.verticalTabs.GroupNodesMemento\">\n" //
			+ "<GroupNode IMemento.internal.id=\"g-1\" Name=\"Legacy One\" SortIndex=\"0\" Expanded=\"true\">\n" //
			+ "<GroupNodeChild IMemento.internal.id=\"11111111-1111-1111-1111-111111111111\"/>\n" //
			+ "<GroupNodeChild IMemento.internal.id=\"22222222-2222-2222-2222-222222222222\"/>\n" //
			+ "</GroupNode>\n" //
			+ "<GroupNode IMemento.internal.id=\"g-2\" Name=\"Legacy Empty\" SortIndex=\"1\" Expanded=\"false\"/>\n" //
			+ "</GroupNodes>\n" //
			+ "<ProjectNodes IMemento.internal.id=\"com.abapblog.verticalTabs.ProjectNodesMemento\">\n" //
			+ "<ProjectNode IMemento.internal.id=\"p-1\" Name=\"MyProj\" Project=\"MyProj\" Path=\"/MyProj\" SortIndex=\"0\" Expanded=\"true\"/>\n" //
			+ "</ProjectNodes>\n" //
			+ "</TreeNodes>\n";

	@Test
	void legacyFileLoadsAsLegacyGroups() throws Exception {
		GroupsState s = GroupsStateCodec.read(parse(LEGACY_XML));
		assertEquals(0, s.formatVersion);
		assertEquals(2, s.groups.size());
		GroupModel g1 = s.groups.get(0);
		assertEquals("g-1", g1.getId());
		assertEquals("Legacy One", g1.getName());
		assertFalse(g1.isUserCreated());
		assertTrue(g1.isLegacy());
		assertEquals("", g1.getProjectScope());
		assertEquals(GroupSortMode.MANUAL, g1.getSortMode());
		assertTrue(g1.isExpanded());
		assertEquals(0, g1.getOrder());
		assertEquals(Arrays.asList("11111111-1111-1111-1111-111111111111", "22222222-2222-2222-2222-222222222222"),
				g1.getMembers());
		GroupModel g2 = s.groups.get(1);
		assertEquals("Legacy Empty", g2.getName());
		assertFalse(g2.isExpanded());
		assertEquals(1, g2.getOrder());
		assertTrue(g2.isEmpty());
		assertEquals(GroupSortMode.MANUAL, g2.getSortMode());
	}

	@Test
	void legacyTabsKeepPinnedFlagAndFields() throws Exception {
		GroupsState s = GroupsStateCodec.read(parse(LEGACY_XML));
		assertEquals(2, s.tabs.size());
		PersistedTab a = s.tabs.get(0);
		assertEquals("11111111-1111-1111-1111-111111111111", a.id);
		assertEquals("*Foo.java", a.name);
		assertEquals("Foo.java", a.cleanName());
		assertEquals("org.eclipse.jdt.ui.CompilationUnitEditor", a.editorId);
		assertEquals("MyProj", a.project);
		assertEquals("/MyProj/src/Foo.java", a.path);
		assertEquals(0, a.sortIndex);
		assertTrue(a.pinned);
		assertFalse(a.closedPinned);
		assertEquals(0L, a.lastAccess);
		assertEquals("", a.keyInstance);
		PersistedTab b = s.tabs.get(1);
		assertFalse(b.pinned);
		assertEquals("Renamed", b.manualTitle);
		assertEquals("d", b.description);
		assertEquals(1, b.sortIndex);
		assertEquals("title:bar.txt", b.toKey().getLocation());
	}

	@Test
	void legacyGroupsLoadIntoRegistryAndEmptyOnesArePruned() throws Exception {
		GroupRegistry reg = rebuild(GroupsStateCodec.read(parse(LEGACY_XML)));
		assertEquals(2, reg.getAllGroups().size());
		assertEquals("g-1", reg.getGroupOf("11111111-1111-1111-1111-111111111111").getId());
		assertEquals(Collections.singletonList("g-2"), reg.pruneEmptyLegacyGroups());
		assertNull(reg.findGroup("g-2"));
		assertNotNull(reg.findGroup("g-1"));
	}

	@Test
	void legacyFileUpgradesToCurrentFormatOnNextSave() throws Exception {
		GroupsState legacy = GroupsStateCodec.read(parse(LEGACY_XML));
		GroupsState upgraded = roundTrip(legacy);
		assertEquals(GroupsState.CURRENT_VERSION, upgraded.formatVersion);
		assertEquals(2, upgraded.groups.size());
		assertFalse(upgraded.groups.get(0).isUserCreated());
		assertEquals(GroupSortMode.MANUAL, upgraded.groups.get(0).getSortMode());
		assertTrue(upgraded.tabs.get(0).pinned);
	}

	@Test
	void nullMementoYieldsEmptyLegacyState() {
		GroupsState s = GroupsStateCodec.read(null);
		assertEquals(0, s.formatVersion);
		assertTrue(s.groups.isEmpty());
		assertTrue(s.tabs.isEmpty());
	}

	@Test
	void emptyRootYieldsEmptyState() {
		GroupsState s = GroupsStateCodec.read(XMLMemento.createWriteRoot("TreeNodes"));
		assertTrue(s.groups.isEmpty());
		assertTrue(s.tabs.isEmpty());
		assertEquals(0, s.formatVersion);
	}

	@Test
	void missingKeysFallBackToSafeDefaults() throws Exception {
		String xml = "<TreeNodes><TabNodes><TabNode IMemento.internal.id=\"t\"/></TabNodes>"
				+ "<GroupNodes><GroupNode IMemento.internal.id=\"g\"><GroupNodeChild IMemento.internal.id=\"t\"/></GroupNode></GroupNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		PersistedTab t = s.tabs.get(0);
		assertEquals("t", t.id);
		assertEquals("", t.name);
		assertEquals("", t.editorId);
		assertEquals("", t.project);
		assertEquals("", t.path);
		assertEquals(-1, t.sortIndex);
		assertFalse(t.pinned);
		assertFalse(t.closedPinned);
		assertEquals(0L, t.lastAccess);
		GroupModel g = s.groups.get(0);
		assertEquals("", g.getName());
		assertEquals("", g.getProjectScope());
		assertFalse(g.isExpanded());
		assertFalse(g.isUserCreated());
		assertEquals(GroupSortMode.MANUAL, g.getSortMode());
		assertEquals(0, g.getOrder());
	}

	@Test
	void garbageValuesDoNotThrow() throws Exception {
		String xml = "<TreeNodes FormatVersion=\"abc\">"
				+ "<TabNodes><TabNode IMemento.internal.id=\"t\" SortIndex=\"x\" Pinned=\"maybe\" ClosedPinned=\"1\" LastAccess=\"not-a-number\"/></TabNodes>"
				+ "<GroupNodes><GroupNode IMemento.internal.id=\"g\" SortIndex=\"zzz\" Expanded=\"yes\" UserCreated=\"yes\" SortMode=\"???\" ProjectScope=\"P\"/>"
				+ "<GroupNode Name=\"no id\"/></GroupNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		assertEquals(0, s.formatVersion);
		PersistedTab t = s.tabs.get(0);
		assertEquals(-1, t.sortIndex);
		assertFalse(t.pinned);
		assertEquals(0L, t.lastAccess);
		assertEquals(1, s.groups.size(), "group without id is dropped");
		GroupModel g = s.groups.get(0);
		assertEquals(GroupSortMode.NAME, g.getSortMode());
		assertEquals(0, g.getOrder());
		assertEquals("P", g.getProjectScope());
	}

	@Test
	void unknownFormatVersionStillReadsKnownKeys() throws Exception {
		String xml = "<TreeNodes FormatVersion=\"99\">"
				+ "<TabNodes><TabNode IMemento.internal.id=\"t\" Name=\"x\" Pinned=\"true\" FutureKey=\"zzz\"/></TabNodes>"
				+ "<GroupNodes><GroupNode IMemento.internal.id=\"g\" Name=\"G\" UserCreated=\"true\" ProjectScope=\"P\" SortMode=\"ACCESS_TIME\" Expanded=\"true\" SortIndex=\"3\">"
				+ "<GroupNodeChild IMemento.internal.id=\"t\"/></GroupNode>"
				+ "<GroupNode IMemento.internal.id=\"g2\" Name=\"G2\" UserCreated=\"true\" ProjectScope=\"P\"/></GroupNodes>"
				+ "<FutureSection/></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		assertEquals(99, s.formatVersion);
		assertTrue(s.tabs.get(0).pinned);
		GroupModel g = s.groups.get(0);
		assertEquals(GroupSortMode.ACCESS_TIME, g.getSortMode());
		assertEquals(3, g.getOrder());
		assertEquals(Collections.singletonList("t"), g.getMembers());
		assertEquals(GroupSortMode.NAME, s.groups.get(1).getSortMode(), "user created without mode defaults to NAME");
	}

	@Test
	void version1UserGroupWithoutSortModeDefaultsToNameButLegacyGroupToManual() throws Exception {
		String xml = "<TreeNodes FormatVersion=\"1\"><GroupNodes>"
				+ "<GroupNode IMemento.internal.id=\"u\" Name=\"U\" UserCreated=\"true\" ProjectScope=\"P\"/>"
				+ "<GroupNode IMemento.internal.id=\"l\" Name=\"L\" UserCreated=\"false\"/></GroupNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		assertEquals(GroupSortMode.NAME, s.groups.get(0).getSortMode());
		assertEquals(GroupSortMode.MANUAL, s.groups.get(1).getSortMode());
	}

	@Test
	void writeStampsFormatVersionAndKeysOnTheMemento() {
		GroupsState s = new GroupsState();
		s.groups.add(new GroupModel("g", "G", "P", GroupSortMode.MODIFICATION_TIME, true, true, 2));
		XMLMemento root = XMLMemento.createWriteRoot("TreeNodes");
		GroupsStateCodec.write(root, s);
		assertEquals(Integer.valueOf(1), root.getInteger("FormatVersion"));
		IMemento g = root.getChild("GroupNodes").getChild("GroupNode");
		assertEquals("g", g.getID());
		assertEquals("MODIFICATION_TIME", g.getString("SortMode"));
		assertEquals("P", g.getString("ProjectScope"));
		assertEquals(Boolean.TRUE, g.getBoolean("UserCreated"));
	}

	@Test
	void duplicateMemberIdsCollapseAndBlankChildIgnored() throws Exception {
		String xml = "<TreeNodes><GroupNodes><GroupNode IMemento.internal.id=\"g\" Name=\"G\">"
				+ "<GroupNodeChild IMemento.internal.id=\"t\"/><GroupNodeChild IMemento.internal.id=\"t\"/><GroupNodeChild/></GroupNode></GroupNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		assertEquals(Collections.singletonList("t"), s.groups.get(0).getMembers());
	}

	// ---------- M1: "accepts any project" only for old-format groups ----------

	@Test
	void oldFormatGroupsAcceptAnyProjectButNewFormatGroupsDoNot() throws Exception {
		GroupsState old = GroupsStateCodec.read(parse(LEGACY_XML));
		assertEquals(0, old.formatVersion);
		assertTrue(old.groups.get(0).isAcceptsAnyProject());
		GroupRegistry reg = new GroupRegistry();
		reg.restoreGroup(old.groups.get(0));
		assertTrue(reg.canAssign("g-1", "SomeOtherProject"));

		String v1 = "<TreeNodes FormatVersion=\"1\"><GroupNodes>"
				+ "<GroupNode IMemento.internal.id=\"d\" Name=\"Dragged\" ProjectScope=\"P\" UserCreated=\"false\"/>"
				+ "<GroupNode IMemento.internal.id=\"e\" Name=\"Unscoped\" UserCreated=\"false\"/>"
				+ "</GroupNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(v1));
		assertFalse(s.groups.get(0).isAcceptsAnyProject());
		assertFalse(s.groups.get(1).isAcceptsAnyProject());
		GroupRegistry reg2 = new GroupRegistry();
		reg2.restoreGroup(s.groups.get(0));
		reg2.restoreGroup(s.groups.get(1));
		assertTrue(reg2.canAssign("d", "P"));
		assertFalse(reg2.canAssign("d", "Q"));
		assertFalse(reg2.canAssign("e", "P"));
		assertTrue(reg2.canAssign("e", ""));
	}

	@Test
	void acceptsAnyFlagSurvivesUpgradeOnSave() throws Exception {
		GroupsState upgraded = roundTrip(GroupsStateCodec.read(parse(LEGACY_XML)));
		assertEquals(GroupsState.CURRENT_VERSION, upgraded.formatVersion);
		assertTrue(upgraded.groups.get(0).isAcceptsAnyProject());
		GroupRegistry reg = new GroupRegistry();
		GroupModel drag = reg.createDragGroup("d", "Dragged", "P", 0);
		GroupsState s = new GroupsState();
		s.groups.add(drag);
		assertFalse(roundTrip(s).groups.get(0).isAcceptsAnyProject());
		assertEquals("P", roundTrip(s).groups.get(0).getProjectScope());
	}
}
