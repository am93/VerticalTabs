package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure logic of group management. Not thread safe (UI thread only).
 * <p>
 * Rules: a tab belongs to at most one group; a tab may only join a group whose
 * project scope equals the tab's project scope, or a legacy group (not user
 * created, scope "") which accepts any tab; names are unique case-insensitively
 * within one project scope; user created groups survive being empty, legacy
 * groups are pruned with {@link #pruneEmptyLegacyGroups()}. All getters return
 * snapshots.
 */
public final class GroupRegistry {
	private final Map<String, GroupModel> groups = new LinkedHashMap<String, GroupModel>();
	private final Map<String, String> tabToGroup = new LinkedHashMap<String, String>();
	private int nextOrder = 0;

	/**
	 * Creates a user created group.
	 *
	 * @throws IllegalArgumentException blank name or duplicate name in the scope
	 */
	public GroupModel createGroup(String projectScope, String name) {
		String scope = projectScope == null ? "" : projectScope;
		String n = requireName(name);
		requireUniqueName(scope, n, null);
		GroupModel g = new GroupModel(UUID.randomUUID().toString(), n, scope, GroupSortMode.DEFAULT, true, true,
				nextOrder++);
		groups.put(g.getId(), g);
		return g.copy();
	}

	/**
	 * Creates a legacy group as found in an old-format file: unscoped, MANUAL,
	 * prunable, and accepting tabs of ANY project (that is how old files behaved).
	 * No name uniqueness check. New groups must use
	 * {@link #createDragGroup(String, String, String, int)}.
	 */
	public GroupModel createLegacyGroup(String id, String name, int order) {
		String gid = id == null || id.isEmpty() ? UUID.randomUUID().toString() : id;
		GroupModel g = new GroupModel(gid, name, "", GroupSortMode.MANUAL, false, false, order);
		g.setAcceptsAnyProject(true);
		groups.put(gid, g);
		nextOrder = Math.max(nextOrder, order + 1);
		return g.copy();
	}

	/**
	 * Creates a drag-created group: not user created (pruned when empty), MANUAL
	 * sorted, but bound to the project scope of the tab it was created for, so it
	 * never mixes projects. No name uniqueness check.
	 */
	public GroupModel createDragGroup(String id, String name, String projectScope, int order) {
		String gid = id == null || id.isEmpty() ? UUID.randomUUID().toString() : id;
		GroupModel g = new GroupModel(gid, name, projectScope, GroupSortMode.MANUAL, false, false, order);
		groups.put(gid, g);
		nextOrder = Math.max(nextOrder, order + 1);
		return g.copy();
	}

	/**
	 * Adds (or replaces) a group exactly as persisted, including its members.
	 * Member tabs already assigned to another group are moved here.
	 */
	public GroupModel restoreGroup(GroupModel persisted) {
		GroupModel g = persisted.copy();
		GroupModel old = groups.put(g.getId(), g);
		if (old != null) {
			for (String t : old.getMembers()) {
				if (g.getId().equals(tabToGroup.get(t))) {
					tabToGroup.remove(t);
				}
			}
		}
		for (String t : g.getMembers()) {
			String prev = tabToGroup.put(t, g.getId());
			if (prev != null && !prev.equals(g.getId())) {
				GroupModel pg = groups.get(prev);
				if (pg != null) {
					pg.removeMemberInternal(t);
				}
			}
		}
		nextOrder = Math.max(nextOrder, g.getOrder() + 1);
		return g.copy();
	}

	/** @throws IllegalArgumentException unknown group, blank or duplicate name */
	public GroupModel renameGroup(String groupId, String newName) {
		GroupModel g = require(groupId);
		String n = requireName(newName);
		requireUniqueName(g.getProjectScope(), n, groupId);
		g.setName(n);
		return g.copy();
	}

	/** Deletes the group and returns its member tab ids (now ungrouped); empty if unknown. */
	public List<String> deleteGroup(String groupId) {
		GroupModel g = groups.remove(groupId);
		if (g == null) {
			return Collections.emptyList();
		}
		List<String> members = g.getMembers();
		for (String t : members) {
			tabToGroup.remove(t);
		}
		return members;
	}

	/** Whether a tab with this project scope may join the group. */
	public boolean canAssign(String groupId, String tabProjectScope) {
		GroupModel g = groups.get(groupId);
		if (g == null) {
			return false;
		}
		String tabScope = tabProjectScope == null ? "" : tabProjectScope;
		if (g.isAcceptsAnyProject()) {
			return true;
		}
		return g.getProjectScope().equals(tabScope);
	}

	/**
	 * Assigns the tab to the group, moving it out of any previous group.
	 *
	 * @return false (and changes nothing) for an unknown group or a cross-project
	 *         assignment
	 */
	public boolean assign(String groupId, String tabId, String tabProjectScope) {
		if (tabId == null || tabId.isEmpty() || !canAssign(groupId, tabProjectScope)) {
			return false;
		}
		String prev = tabToGroup.get(tabId);
		if (prev != null && !prev.equals(groupId)) {
			GroupModel pg = groups.get(prev);
			if (pg != null) {
				pg.removeMemberInternal(tabId);
			}
		}
		groups.get(groupId).addMemberInternal(tabId);
		tabToGroup.put(tabId, groupId);
		return true;
	}

	/** Moves the tab from one group to another; false if it is not in {@code fromGroupId} or the move is not allowed. */
	public boolean moveTab(String fromGroupId, String toGroupId, String tabId, String tabProjectScope) {
		if (fromGroupId == null || !fromGroupId.equals(tabToGroup.get(tabId))) {
			return false;
		}
		return assign(toGroupId, tabId, tabProjectScope);
	}

	/** Removes the tab from its group; returns the id of the group it was in or null. Never deletes a group. */
	public String unassign(String tabId) {
		String gid = tabToGroup.remove(tabId);
		if (gid != null) {
			GroupModel g = groups.get(gid);
			if (g != null) {
				g.removeMemberInternal(tabId);
			}
		}
		return gid;
	}

	/** Removes empty non user created groups; returns the ids removed. */
	public List<String> pruneEmptyLegacyGroups() {
		List<String> removed = new ArrayList<String>();
		for (GroupModel g : new ArrayList<GroupModel>(groups.values())) {
			if (g.isLegacy() && g.isEmpty()) {
				groups.remove(g.getId());
				removed.add(g.getId());
			}
		}
		return removed;
	}

	/** Groups of one project scope, ordered by order then name. */
	public List<GroupModel> getGroups(String projectScope) {
		String scope = projectScope == null ? "" : projectScope;
		List<GroupModel> out = new ArrayList<GroupModel>();
		for (GroupModel g : groups.values()) {
			if (g.getProjectScope().equals(scope)) {
				out.add(g.copy());
			}
		}
		Collections.sort(out, ORDER);
		return Collections.unmodifiableList(out);
	}

	public List<GroupModel> getAllGroups() {
		List<GroupModel> out = new ArrayList<GroupModel>();
		for (GroupModel g : groups.values()) {
			out.add(g.copy());
		}
		Collections.sort(out, ORDER);
		return Collections.unmodifiableList(out);
	}

	/** Group containing the tab or null. */
	public GroupModel getGroupOf(String tabId) {
		String gid = tabToGroup.get(tabId);
		GroupModel g = gid == null ? null : groups.get(gid);
		return g == null ? null : g.copy();
	}

	public GroupModel findGroup(String groupId) {
		GroupModel g = groups.get(groupId);
		return g == null ? null : g.copy();
	}

	public void setSortMode(String groupId, GroupSortMode mode) {
		require(groupId).setSortMode(mode);
	}

	public void setExpanded(String groupId, boolean expanded) {
		require(groupId).setExpanded(expanded);
	}

	public void setOrder(String groupId, int order) {
		require(groupId).setOrder(order);
	}

	private static final Comparator<GroupModel> ORDER = new Comparator<GroupModel>() {
		@Override
		public int compare(GroupModel a, GroupModel b) {
			int c = Integer.compare(a.getOrder(), b.getOrder());
			if (c != 0) {
				return c;
			}
			c = String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName());
			return c != 0 ? c : a.getId().compareTo(b.getId());
		}
	};

	private GroupModel require(String groupId) {
		GroupModel g = groups.get(groupId);
		if (g == null) {
			throw new IllegalArgumentException("Unknown group: " + groupId);
		}
		return g;
	}

	private static String requireName(String name) {
		if (name == null || name.trim().isEmpty()) {
			throw new IllegalArgumentException("Group name must not be blank");
		}
		return name.trim();
	}

	private void requireUniqueName(String scope, String name, String exceptId) {
		for (GroupModel g : groups.values()) {
			if (!g.getId().equals(exceptId) && g.getProjectScope().equals(scope)
					&& g.getName().equalsIgnoreCase(name)) {
				throw new IllegalArgumentException(
						"A group named '" + name + "' already exists" + (scope.isEmpty() ? "" : " in project " + scope));
			}
		}
	}
}
