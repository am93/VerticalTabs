package com.abapblog.verticaltabs.handlers;

import java.util.List;

import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.ui.actions.CompoundContributionItem;

import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

/**
 * Dynamic "Move to Group" submenu of the tree context menu. Lists the groups
 * whose project scope fits all selected tabs, plus "New Group...".
 */
public class MoveToGroupMenu extends CompoundContributionItem {

	public MoveToGroupMenu() {
		super();
	}

	public MoveToGroupMenu(String id) {
		super(id);
	}

	@Override
	protected IContributionItem[] getContributionItems() {
		final List<ITreeNode> selection = GroupActions.selectedNodes();
		final List<TabNode> tabs = GroupActions.tabsOf(selection);
		if (tabs.isEmpty() || tabs.size() != selection.size())
			return new IContributionItem[0];
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return new IContributionItem[0];

		MenuManager subMenu = new MenuManager("Move to Group");
		for (final GroupNode group : GroupActions.targetGroupsFor(tabs)) {
			subMenu.add(new Action(group.getTitle()) {
				@Override
				public void run() {
					GroupActions.moveTabs(tabs, group);
				}
			});
		}
		boolean anyGrouped = false;
		for (TabNode t : tabs) {
			if (nodesFactory.getGroupNodes().get(t) != null)
				anyGrouped = true;
		}
		if (!subMenu.isEmpty())
			subMenu.add(new Separator());
		subMenu.add(new Action("New Group...") {
			@Override
			public void run() {
				GroupActions.newGroup(selection);
			}
		});
		if (anyGrouped) {
			subMenu.add(new Action("Remove from Group") {
				@Override
				public void run() {
					GroupActions.ungroupTabs(tabs);
				}
			});
		}
		return new IContributionItem[] { subMenu };
	}
}
