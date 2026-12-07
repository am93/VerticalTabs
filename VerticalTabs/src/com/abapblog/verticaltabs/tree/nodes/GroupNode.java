package com.abapblog.verticaltabs.tree.nodes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.swt.graphics.Image;

import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabEntryComparators;

public class GroupNode extends TreeNode implements Comparable<GroupNode> {
	private static int nextGroupNumber = 0;
	private static Integer biggestIndex = Integer.valueOf(9999);
	private String projectScope = "";
	private GroupSortMode sortMode = GroupSortMode.MANUAL;
	private boolean userCreated = false;

	public GroupNode(String title, Image image) {
		super(title, image, title);
		setSortIndex(getNextSortIndex());
	}

	@Override
	public NodeType getNodeType() {
		return NodeType.GROUP;
	}

	@Override
	public boolean isOpenable() {
		return false;
	}

	@Override
	public boolean isExpandable() {
		return true;
	}

	@Override
	public <T> T getAdapter(Class<T> adapter) {
		return null;
	}

	@Override
	public boolean isPinable() {
		return false;
	}

	@Override
	public void pin() {
		super.pin();
	}

	public static String getNextGroupName() {
		return "Group " + getNextGroupNumber();
	}

	private static int getNextGroupNumber() {
		nextGroupNumber += 1;
		return nextGroupNumber;
	}

	@Override
	public String getTooltip() {
		return super.getTitle();
	}

	@Override
	public void setTitle(String title) {
		super.setTitle(title);
		super.setTooltip(title);
	}

	public static Integer getNextSortIndex() {
		biggestIndex += 1;
		return biggestIndex;
	}

	@Override
	public int compareTo(GroupNode o) {
		if (o == null)
			return 0;
		return getSortIndex().compareTo(o.getSortIndex());
	}

	/** "" = unscoped (legacy group). */
	public String getProjectScope() {
		return projectScope;
	}

	public void setProjectScope(String projectScope) {
		this.projectScope = projectScope == null ? "" : projectScope;
	}

	/** Legacy (drag created) groups default to MANUAL, user created ones to NAME. */
	public GroupSortMode getSortMode() {
		return sortMode;
	}

	public void setSortMode(GroupSortMode sortMode) {
		this.sortMode = sortMode == null ? GroupSortMode.DEFAULT : sortMode;
	}

	public boolean isUserCreated() {
		return userCreated;
	}

	public void setUserCreated(boolean userCreated) {
		this.userCreated = userCreated;
	}

	/**
	 * Children ordered according to {@link #getSortMode()}: tab children sorted by
	 * the mode's comparator, non-tab children keep their relative order at the
	 * end. Returns a new list; the node itself is not changed.
	 */
	public List<ITreeNode> sortedChildren() {
		List<TabNode> tabs = new ArrayList<TabNode>();
		List<ITreeNode> others = new ArrayList<ITreeNode>();
		for (ITreeNode c : getChildren()) {
			if (c instanceof TabNode) {
				tabs.add((TabNode) c);
			} else {
				others.add(c);
			}
		}
		final java.util.Comparator<TabEntry> cmp = TabEntryComparators.forMode(sortMode);
		java.util.Map<TabNode, TabEntry> entries = new java.util.IdentityHashMap<TabNode, TabEntry>();
		for (TabNode t : tabs) {
			entries.put(t, t.toEntry());
		}
		Collections.sort(tabs, (a, b) -> cmp.compare(entries.get(a), entries.get(b)));
		List<ITreeNode> out = new ArrayList<ITreeNode>(tabs);
		out.addAll(others);
		return out;
	}

}
