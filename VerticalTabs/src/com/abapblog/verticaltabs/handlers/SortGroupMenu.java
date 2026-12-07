package com.abapblog.verticaltabs.handlers;

import java.util.List;

import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.ui.actions.CompoundContributionItem;

import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;

/**
 * Dynamic "Sort Group By" submenu for group nodes: Name / Access time /
 * Modification time (and Manual for drag &amp; drop order). The current mode is
 * checked.
 */
public class SortGroupMenu extends CompoundContributionItem {

	public SortGroupMenu() {
		super();
	}

	public SortGroupMenu(String id) {
		super(id);
	}

	@Override
	protected IContributionItem[] getContributionItems() {
		final List<GroupNode> groups = GroupActions.groupsOf(GroupActions.selectedNodes());
		if (groups.isEmpty() || groups.size() != GroupActions.selectedNodes().size())
			return new IContributionItem[0];

		MenuManager subMenu = new MenuManager("Sort Group By");
		subMenu.add(createAction("Name", GroupSortMode.NAME, groups));
		subMenu.add(createAction("Access time", GroupSortMode.ACCESS_TIME, groups));
		subMenu.add(createAction("Modification time", GroupSortMode.MODIFICATION_TIME, groups));
		subMenu.add(createAction("Manual (drag && drop)", GroupSortMode.MANUAL, groups));
		return new IContributionItem[] { subMenu };
	}

	private static Action createAction(String label, final GroupSortMode mode, final List<GroupNode> groups) {
		boolean checked = true;
		for (GroupNode g : groups) {
			if (g.getSortMode() != mode)
				checked = false;
		}
		Action action = new Action(label, IAction.AS_RADIO_BUTTON) {
			@Override
			public void run() {
				if (!isChecked())
					return; // the item being deselected also reports a selection
				apply(groups, mode);
			}
		};
		action.setChecked(checked);
		return action;
	}

	private static void apply(List<GroupNode> groups, GroupSortMode mode) {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return;
		for (GroupNode g : groups) {
			try {
				nodesFactory.setGroupSortMode(g.getID().toString(), mode);
			} catch (IllegalArgumentException e) {
				g.setSortMode(mode); // group unknown to the registry: keep the node consistent
			}
		}
		TreeContentProvider.refreshTree();
	}
}
