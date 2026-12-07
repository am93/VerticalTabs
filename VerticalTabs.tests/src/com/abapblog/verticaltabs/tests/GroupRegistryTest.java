package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.GroupSortMode;

class GroupRegistryTest {
	private GroupRegistry reg;

	@BeforeEach
	void setUp() {
		reg = new GroupRegistry();
	}

	@Test
	void createGroupInProject() {
		GroupModel g = reg.createGroup("ProjA", "Backend");
		assertNotNull(g.getId());
		assertEquals("Backend", g.getName());
		assertEquals("ProjA", g.getProjectScope());
		assertTrue(g.isUserCreated());
		assertFalse(g.isLegacy());
		assertEquals(GroupSortMode.NAME, g.getSortMode());
		assertTrue(g.isEmpty());
		assertEquals(1, reg.getGroups("ProjA").size());
	}

	@Test
	void createGroupTrimsNameAndNullScopeIsUnscoped() {
		GroupModel g = reg.createGroup(null, "  Trim me ");
		assertEquals("Trim me", g.getName());
		assertEquals("", g.getProjectScope());
	}

	@Test
	void renameGroup() {
		GroupModel g = reg.createGroup("ProjA", "Old");
		GroupModel r = reg.renameGroup(g.getId(), "New");
		assertEquals("New", r.getName());
		assertEquals("New", reg.findGroup(g.getId()).getName());
	}

	@Test
	void renameToOwnNameDifferentCaseIsAllowed() {
		GroupModel g = reg.createGroup("ProjA", "abc");
		assertEquals("ABC", reg.renameGroup(g.getId(), "ABC").getName());
	}

	@Test
	void renameToDuplicateInSameProjectRejected() {
		reg.createGroup("ProjA", "One");
		GroupModel two = reg.createGroup("ProjA", "Two");
		assertThrows(IllegalArgumentException.class, () -> reg.renameGroup(two.getId(), "one"));
		assertEquals("Two", reg.findGroup(two.getId()).getName());
	}

	@Test
	void renameToBlankOrUnknownRejected() {
		GroupModel g = reg.createGroup("ProjA", "One");
		assertThrows(IllegalArgumentException.class, () -> reg.renameGroup(g.getId(), "  "));
		assertThrows(IllegalArgumentException.class, () -> reg.renameGroup(g.getId(), null));
		assertThrows(IllegalArgumentException.class, () -> reg.renameGroup("nope", "x"));
	}

	@Test
	void deleteGroupFreesMembers() {
		GroupModel g = reg.createGroup("ProjA", "G");
		assertTrue(reg.assign(g.getId(), "t1", "ProjA"));
		assertTrue(reg.assign(g.getId(), "t2", "ProjA"));
		List<String> freed = reg.deleteGroup(g.getId());
		assertEquals(Arrays.asList("t1", "t2"), freed);
		assertNull(reg.findGroup(g.getId()));
		assertNull(reg.getGroupOf("t1"));
		assertNull(reg.getGroupOf("t2"));
		assertTrue(reg.getAllGroups().isEmpty());
	}

	@Test
	void deleteUnknownGroupIsNoop() {
		assertEquals(Collections.emptyList(), reg.deleteGroup("missing"));
	}

	@Test
	void freedTabCanJoinAnotherGroup() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		reg.assign(a.getId(), "t1", "P");
		reg.deleteGroup(a.getId());
		assertTrue(reg.assign(b.getId(), "t1", "P"));
		assertEquals(b.getId(), reg.getGroupOf("t1").getId());
	}

	@Test
	void assignEditorToGroup() {
		GroupModel g = reg.createGroup("P", "G");
		assertTrue(reg.assign(g.getId(), "t1", "P"));
		assertTrue(reg.findGroup(g.getId()).hasMember("t1"));
		assertEquals(g.getId(), reg.getGroupOf("t1").getId());
	}

	@Test
	void assignTwiceKeepsSingleMembership() {
		GroupModel g = reg.createGroup("P", "G");
		reg.assign(g.getId(), "t1", "P");
		reg.assign(g.getId(), "t1", "P");
		assertEquals(Collections.singletonList("t1"), reg.findGroup(g.getId()).getMembers());
	}

	@Test
	void assignRejectsNullEmptyIdAndUnknownGroup() {
		GroupModel g = reg.createGroup("P", "G");
		assertFalse(reg.assign(g.getId(), null, "P"));
		assertFalse(reg.assign(g.getId(), "", "P"));
		assertFalse(reg.assign("unknown", "t1", "P"));
		assertTrue(reg.findGroup(g.getId()).isEmpty());
	}

	@Test
	void moveBetweenGroups() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		reg.assign(a.getId(), "t1", "P");
		assertTrue(reg.moveTab(a.getId(), b.getId(), "t1", "P"));
		assertFalse(reg.findGroup(a.getId()).hasMember("t1"));
		assertTrue(reg.findGroup(b.getId()).hasMember("t1"));
		assertEquals(b.getId(), reg.getGroupOf("t1").getId());
	}

	@Test
	void assignToOtherGroupMovesTab() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		reg.assign(a.getId(), "t1", "P");
		reg.assign(b.getId(), "t1", "P");
		assertTrue(reg.findGroup(a.getId()).isEmpty());
		assertEquals(Collections.singletonList("t1"), reg.findGroup(b.getId()).getMembers());
	}

	@Test
	void moveFromWrongGroupFailsAndChangesNothing() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		GroupModel c = reg.createGroup("P", "C");
		reg.assign(a.getId(), "t1", "P");
		assertFalse(reg.moveTab(b.getId(), c.getId(), "t1", "P"));
		assertFalse(reg.moveTab(null, c.getId(), "t1", "P"));
		assertEquals(a.getId(), reg.getGroupOf("t1").getId());
	}

	@Test
	void moveAcrossProjectsRejectedAndTabStays() {
		GroupModel a = reg.createGroup("P1", "A");
		GroupModel b = reg.createGroup("P2", "B");
		reg.assign(a.getId(), "t1", "P1");
		assertFalse(reg.moveTab(a.getId(), b.getId(), "t1", "P1"));
		assertEquals(a.getId(), reg.getGroupOf("t1").getId());
		assertTrue(reg.findGroup(b.getId()).isEmpty());
	}

	@Test
	void multipleGroupsInSameProject() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		GroupModel c = reg.createGroup("P", "C");
		reg.assign(a.getId(), "t1", "P");
		reg.assign(b.getId(), "t2", "P");
		reg.assign(b.getId(), "t3", "P");
		List<GroupModel> gs = reg.getGroups("P");
		assertEquals(3, gs.size());
		assertEquals(Arrays.asList("A", "B", "C"), Arrays.asList(gs.get(0).getName(), gs.get(1).getName(), gs.get(2).getName()));
		assertEquals(Arrays.asList("t2", "t3"), reg.findGroup(b.getId()).getMembers());
		assertTrue(reg.findGroup(c.getId()).isEmpty());
	}

	@Test
	void getGroupsOnlyReturnsOwnProject() {
		reg.createGroup("P1", "A");
		reg.createGroup("P1", "B");
		reg.createGroup("P2", "C");
		assertEquals(2, reg.getGroups("P1").size());
		assertEquals(1, reg.getGroups("P2").size());
		assertEquals("C", reg.getGroups("P2").get(0).getName());
		assertTrue(reg.getGroups("P3").isEmpty());
		assertEquals(3, reg.getAllGroups().size());
	}

	@Test
	void crossProjectAssignRejected() {
		GroupModel g = reg.createGroup("P1", "A");
		assertFalse(reg.canAssign(g.getId(), "P2"));
		assertFalse(reg.assign(g.getId(), "t1", "P2"));
		assertFalse(reg.assign(g.getId(), "t1", null));
		assertTrue(reg.findGroup(g.getId()).isEmpty());
		assertNull(reg.getGroupOf("t1"));
	}

	@Test
	void sameNameAllowedInDifferentProjects() {
		GroupModel a = reg.createGroup("P1", "Same");
		GroupModel b = reg.createGroup("P2", "Same");
		assertEquals("Same", a.getName());
		assertEquals("Same", b.getName());
		assertFalse(a.getId().equals(b.getId()));
	}

	@Test
	void duplicateNameInSameProjectRejectedCaseInsensitively() {
		reg.createGroup("P1", "Docs");
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", "Docs"));
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", "dOCS"));
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", "  docs  "));
		assertEquals(1, reg.getGroups("P1").size());
	}

	@Test
	void blankNameRejected() {
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", ""));
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", "   "));
		assertThrows(IllegalArgumentException.class, () -> reg.createGroup("P1", null));
		assertTrue(reg.getAllGroups().isEmpty());
	}

	@Test
	void emptyUserCreatedGroupRemainsAfterMembersUnassigned() {
		GroupModel g = reg.createGroup("P", "G");
		reg.assign(g.getId(), "t1", "P");
		assertEquals(g.getId(), reg.unassign("t1"));
		assertNotNull(reg.findGroup(g.getId()));
		assertTrue(reg.findGroup(g.getId()).isEmpty());
		assertTrue(reg.pruneEmptyLegacyGroups().isEmpty());
		assertNotNull(reg.findGroup(g.getId()));
	}

	@Test
	void emptyUserCreatedGroupRemainsAfterMembersMovedOut() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		reg.assign(a.getId(), "t1", "P");
		reg.moveTab(a.getId(), b.getId(), "t1", "P");
		reg.pruneEmptyLegacyGroups();
		assertNotNull(reg.findGroup(a.getId()));
	}

	@Test
	void unassignUngroupedTabReturnsNull() {
		assertNull(reg.unassign("ghost"));
	}

	@Test
	void emptyLegacyGroupsArePruned() {
		GroupModel legacyEmpty = reg.createLegacyGroup("L1", "Legacy empty", 0);
		GroupModel legacyFull = reg.createLegacyGroup("L2", "Legacy full", 1);
		GroupModel user = reg.createGroup("P", "Mine");
		assertTrue(reg.assign(legacyFull.getId(), "t1", "AnyProject"));
		assertEquals(Collections.singletonList(legacyEmpty.getId()), reg.pruneEmptyLegacyGroups());
		assertNull(reg.findGroup(legacyEmpty.getId()));
		assertNotNull(reg.findGroup(legacyFull.getId()));
		assertNotNull(reg.findGroup(user.getId()));
	}

	@Test
	void legacyGroupShape() {
		GroupModel g = reg.createLegacyGroup("L", "Old", 5);
		assertTrue(g.isLegacy());
		assertFalse(g.isUserCreated());
		assertEquals("", g.getProjectScope());
		assertEquals(GroupSortMode.MANUAL, g.getSortMode());
	}

	@Test
	void legacyGroupAcceptsAnyProject() {
		GroupModel g = reg.createLegacyGroup("L", "Old", 0);
		assertTrue(reg.assign(g.getId(), "t1", "P1"));
		assertTrue(reg.assign(g.getId(), "t2", "P2"));
		assertTrue(reg.assign(g.getId(), "t3", null));
	}

	@Test
	void unscopedUserGroupOnlyAcceptsUnscopedTabs() {
		GroupModel g = reg.createGroup(null, "Loose");
		assertTrue(reg.assign(g.getId(), "t1", ""));
		assertFalse(reg.assign(g.getId(), "t2", "P1"));
	}

	@Test
	void sortModeExpandedOrderSetters() {
		GroupModel g = reg.createGroup("P", "G");
		reg.setSortMode(g.getId(), GroupSortMode.ACCESS_TIME);
		reg.setExpanded(g.getId(), false);
		reg.setOrder(g.getId(), 42);
		GroupModel s = reg.findGroup(g.getId());
		assertEquals(GroupSortMode.ACCESS_TIME, s.getSortMode());
		assertFalse(s.isExpanded());
		assertEquals(42, s.getOrder());
		assertThrows(IllegalArgumentException.class, () -> reg.setSortMode("x", GroupSortMode.NAME));
	}

	@Test
	void independentSortModesPerGroup() {
		GroupModel a = reg.createGroup("P", "A");
		GroupModel b = reg.createGroup("P", "B");
		reg.setSortMode(a.getId(), GroupSortMode.MODIFICATION_TIME);
		assertEquals(GroupSortMode.MODIFICATION_TIME, reg.findGroup(a.getId()).getSortMode());
		assertEquals(GroupSortMode.NAME, reg.findGroup(b.getId()).getSortMode());
	}

	@Test
	void returnedGroupsAreSnapshots() {
		GroupModel g = reg.createGroup("P", "G");
		g.setName("hacked");
		g.addMember("sneaky");
		assertEquals("G", reg.findGroup(g.getId()).getName());
		assertTrue(reg.findGroup(g.getId()).isEmpty());
		assertThrows(UnsupportedOperationException.class, () -> reg.getAllGroups().add(g));
		assertThrows(UnsupportedOperationException.class, () -> reg.findGroup(g.getId()).getMembers().add("x"));
	}

	@Test
	void groupsOrderedByOrderThenName() {
		GroupModel b = reg.createGroup("P", "b");
		GroupModel a = reg.createGroup("P", "a");
		GroupModel c = reg.createGroup("P", "c");
		reg.setOrder(c.getId(), -1);
		List<GroupModel> gs = reg.getGroups("P");
		assertEquals(c.getId(), gs.get(0).getId());
		assertEquals(b.getId(), gs.get(1).getId());
		assertEquals(a.getId(), gs.get(2).getId());
		reg.setOrder(a.getId(), 0);
		reg.setOrder(b.getId(), 0);
		reg.setOrder(c.getId(), 0);
		assertEquals(Arrays.asList("a", "b", "c"), Arrays.asList(reg.getGroups("P").get(0).getName(),
				reg.getGroups("P").get(1).getName(), reg.getGroups("P").get(2).getName()));
	}

	@Test
	void restoreGroupMovesMembersFromOtherGroup() {
		GroupModel a = reg.createGroup("P", "A");
		reg.assign(a.getId(), "t1", "P");
		GroupModel persisted = new GroupModel("fixed", "B", "P", GroupSortMode.NAME, true, true, 7);
		persisted.addMember("t1");
		reg.restoreGroup(persisted);
		assertTrue(reg.findGroup(a.getId()).isEmpty());
		assertEquals("fixed", reg.getGroupOf("t1").getId());
	}

	@Test
	void restoreGroupDoesNotReuseOrderOfExistingGroups() {
		reg.restoreGroup(new GroupModel("g1", "X", "P", GroupSortMode.NAME, true, true, 10));
		GroupModel next = reg.createGroup("P", "Y");
		assertTrue(next.getOrder() > 10);
	}

	@Test
	void dragGroupIsScopedAndRejectsOtherProjects() {
		GroupModel g = reg.createDragGroup("D", "Dragged", "P1", 0);
		assertTrue(g.isLegacy());
		assertFalse(g.isUserCreated());
		assertFalse(g.isAcceptsAnyProject());
		assertEquals("P1", g.getProjectScope());
		assertEquals(GroupSortMode.MANUAL, g.getSortMode());
		assertTrue(reg.assign("D", "t1", "P1"));
		assertFalse(reg.assign("D", "t2", "P2"));
		assertFalse(reg.assign("D", "t3", ""));
		// still pruned when empty
		reg.unassign("t1");
		assertEquals(Collections.singletonList("D"), reg.pruneEmptyLegacyGroups());
	}

	@Test
	void legacyGroupFlagIsCopiedWithSnapshots() {
		GroupModel g = reg.createLegacyGroup("L", "Old", 0);
		assertTrue(g.isAcceptsAnyProject());
		assertTrue(reg.findGroup("L").isAcceptsAnyProject());
		assertTrue(reg.getAllGroups().get(0).isAcceptsAnyProject());
	}
}
