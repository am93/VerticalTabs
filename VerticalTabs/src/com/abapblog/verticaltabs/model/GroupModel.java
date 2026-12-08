package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A group of tabs. Instances returned by {@link GroupRegistry} are snapshots:
 * mutating them has no effect on the registry.
 */
public final class GroupModel {
	private final String id;
	private String name;
	private String projectScope;
	private GroupSortMode sortMode;
	private boolean userCreated;
	private boolean expanded;
	private int order;
	/**
	 * Only true for groups restored from an old-format file (no FormatVersion):
	 * such an unscoped group accepts tabs of any project. Everything created
	 * by this version is scoped and strict.
	 */
	private boolean acceptsAnyProject;
	private final Set<String> members = new LinkedHashSet<String>();

	public GroupModel(String id, String name, String projectScope, GroupSortMode sortMode, boolean userCreated,
			boolean expanded, int order) {
		this.id = id;
		this.name = name == null ? "" : name;
		this.projectScope = projectScope == null ? "" : projectScope;
		this.sortMode = sortMode == null ? GroupSortMode.DEFAULT : sortMode;
		this.userCreated = userCreated;
		this.expanded = expanded;
		this.order = order;
	}

	public String getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name == null ? "" : name;
	}

	/** Project name; "" = unscoped (legacy group, or a group for tabs without project). */
	public String getProjectScope() {
		return projectScope;
	}

	public void setProjectScope(String projectScope) {
		this.projectScope = projectScope == null ? "" : projectScope;
	}

	public GroupSortMode getSortMode() {
		return sortMode;
	}

	public void setSortMode(GroupSortMode sortMode) {
		this.sortMode = sortMode == null ? GroupSortMode.DEFAULT : sortMode;
	}

	/**
	 * false = legacy / drag-created group (follows the global sorting in MANUAL
	 * mode). Says nothing about persistence: every group is persisted and removed
	 * only by an explicit delete.
	 */
	public boolean isUserCreated() {
		return userCreated;
	}

	public void setUserCreated(boolean userCreated) {
		this.userCreated = userCreated;
	}

	public boolean isExpanded() {
		return expanded;
	}

	public void setExpanded(boolean expanded) {
		this.expanded = expanded;
	}

	public int getOrder() {
		return order;
	}

	public void setOrder(int order) {
		this.order = order;
	}

	/** Ordered, unmodifiable copy of the member tab ids. */
	public List<String> getMembers() {
		return Collections.unmodifiableList(new ArrayList<String>(members));
	}

	public boolean hasMember(String tabId) {
		return members.contains(tabId);
	}

	public boolean isEmpty() {
		return members.isEmpty();
	}

	/** True only for groups restored from an old-format file; see field comment. */
	public boolean isAcceptsAnyProject() {
		return acceptsAnyProject;
	}

	public void setAcceptsAnyProject(boolean acceptsAnyProject) {
		this.acceptsAnyProject = acceptsAnyProject;
	}

	/** Legacy = not user created (drag created or restored from an old file); still persistent. */
	public boolean isLegacy() {
		return !userCreated;
	}

	/** Used by the registry / codec only; adds a member id preserving order. */
	void addMemberInternal(String tabId) {
		members.add(tabId);
	}

	boolean removeMemberInternal(String tabId) {
		return members.remove(tabId);
	}

	/** Adds a member id (for building snapshots/DTOs, e.g. in the codec). */
	public void addMember(String tabId) {
		if (tabId != null && !tabId.isEmpty()) {
			members.add(tabId);
		}
	}

	public GroupModel copy() {
		GroupModel g = new GroupModel(id, name, projectScope, sortMode, userCreated, expanded, order);
		g.acceptsAnyProject = acceptsAnyProject;
		g.members.addAll(members);
		return g;
	}

	@Override
	public String toString() {
		return "GroupModel[" + name + ", scope=" + projectScope + ", " + members.size() + " tabs]";
	}
}
