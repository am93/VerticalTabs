package com.abapblog.verticaltabs.tree;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;

import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerComparator;
import org.eclipse.swt.SWT;

import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabEntryComparators;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.NodeType;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

public class Sorter extends ViewerComparator {
	private TreeSorting treeSorting;
	private static final int DESCENDING = 1;
	private static final int ASCENDING = -1;
	private int direction = ASCENDING;
	/** Entries computed once per sort run (file time stamps are not cheap). */
	private Map<TabNode, TabEntry> entryCache;

	public Sorter() {
		this.treeSorting = TreeSorting.MANUAL;
		direction = ASCENDING;
	}

	public int getDirection() {
		return direction == 1 ? SWT.DOWN : SWT.UP;
	}

	public void setSorting(TreeSorting sorting) {
		this.treeSorting = sorting;
	}

	@Override
	public void sort(Viewer viewer, Object[] elements) {
		entryCache = new IdentityHashMap<TabNode, TabEntry>();
		try {
			super.sort(viewer, elements);
		} finally {
			entryCache = null;
		}
	}

	/**
	 * The group both tabs are members of, if that group is sorted by its own
	 * (not MANUAL) mode and the group view is shown; otherwise null and the global
	 * sorting applies.
	 */
	private GroupNode commonSelfSortedGroup(ITreeNode p1, ITreeNode p2) {
		if (!(p1 instanceof TabNode) || !(p2 instanceof TabNode))
			return null;
		if (TreeContentProvider.getInvisibleRoot() == null
				|| !TreeContentProvider.getInvisibleRoot().equals(TreeContentProvider.getManualRoot()))
			return null;
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		if (nf == null)
			return null;
		GroupNode g1 = nf.getGroupNodes().get(p1);
		if (g1 == null || g1 != nf.getGroupNodes().get(p2))
			return null;
		// MANUAL legacy groups follow the global sorting (old behaviour); a user created group in
		// MANUAL mode always orders by its own manual index, whatever the global sorting is
		if (g1.getSortMode() == GroupSortMode.MANUAL && !g1.isUserCreated())
			return null;
		return g1;
	}

	private TabEntry entryOf(TabNode tab) {
		if (entryCache == null)
			return tab.toEntry();
		TabEntry e = entryCache.get(tab);
		if (e == null) {
			e = tab.toEntry();
			entryCache.put(tab, e);
		}
		return e;
	}

	@Override
	public int compare(Viewer viewer, Object e1, Object e2) {
		ITreeNode p1 = (ITreeNode) e1;
		ITreeNode p2 = (ITreeNode) e2;
		GroupNode group = commonSelfSortedGroup(p1, p2);
		if (group != null) {
			Comparator<TabEntry> cmp = TabEntryComparators.forMode(group.getSortMode());
			return cmp.compare(entryOf((TabNode) p1), entryOf((TabNode) p2));
		}
		String p1Title = cleanDirtyTitle(p1.getTitle());
		String p2Title = cleanDirtyTitle(p2.getTitle());
		int rc = 0;
		switch (treeSorting) {
		case MANUAL:
			if (p1.getNodeType().equals(p2.getNodeType())) {
				rc = p1.getSortIndex().compareTo(p2.getSortIndex());
				break;
			}

			else {
				rc = sortWhenOneIsGroupNode(p1, p2, rc);
			}

			break;
		case NAME:
			if (p1.getNodeType().equals(p2.getNodeType())) {
				rc = (p1Title + "_" + p1.getProjectName()).toUpperCase()
						.compareTo((p2Title + "_" + p2.getProjectName()).toUpperCase());
				break;
			} else {
				rc = sortWhenOneIsGroupNode(p1, p2, rc);
			}

			break;

		case PROJECT:
			if (p1.getNodeType().equals(p2.getNodeType())) {
				rc = (p1.getProjectName() + "_" + p1Title).toUpperCase()
						.compareTo((p2.getProjectName() + "_" + p2Title).toUpperCase());
				break;
			} else {
				rc = sortWhenOneIsGroupNode(p1, p2, rc);
			}

			break;
		case EDITOR:
			if (p1.getNodeType().equals(p2.getNodeType()) && p1.getNodeType().equals(NodeType.TAB)) {
				TabNode t1 = (TabNode) p1;
				TabNode t2 = (TabNode) p2;
				rc = (t1.getEditorId() + "_" + t1.getProjectName() + "_" + p1Title).toUpperCase()
						.compareTo((t2.getEditorId() + "_" + t2.getProjectName() + "_" + p2Title)
								.toUpperCase());
				break;
			} else {
				rc = sortWhenOneIsGroupNode(p1, p2, rc);
			}

			break;

		default:
			rc = 0;
		}
		// If descending order, flip the direction
		if (direction == DESCENDING) {
			rc = -rc;
		}
		return rc;
	}

	private String cleanDirtyTitle(String title) {
		if (title.startsWith("*")) {
			title = title.substring(1);
		}
		return title;
	}

	/** Fixed rank of a node type: groups first, then projects, then tabs, then the rest. */
	private static int typeRank(ITreeNode node) {
		switch (node.getNodeType()) {
		case GROUP:
			return 0;
		case PROJECT:
			return 1;
		case TAB:
			return 2;
		default:
			return 3;
		}
	}

	/**
	 * Order of two nodes of different types: by {@link #typeRank(ITreeNode)}, so
	 * the comparison stays a total order over mixed node types.
	 */
	private int sortWhenOneIsGroupNode(ITreeNode p1, ITreeNode p2, int rc) {
		return Integer.compare(typeRank(p1), typeRank(p2));
	}

}
