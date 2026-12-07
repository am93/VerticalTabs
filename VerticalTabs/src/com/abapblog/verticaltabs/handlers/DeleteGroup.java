package com.abapblog.verticaltabs.handlers;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.MessageDialog;

import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;

/** Deletes the selected groups after confirmation; their tabs are kept and become ungrouped. */
public class DeleteGroup extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		List<GroupNode> groups = GroupActions.groupsOf(GroupActions.selectedNodes());
		if (nodesFactory == null || groups.isEmpty())
			return null;
		int tabCount = 0;
		for (GroupNode g : groups)
			tabCount += g.getChildren().length;
		String what = groups.size() == 1 ? "group '" + groups.get(0).getTitle() + "'" : groups.size() + " groups";
		String message = "Delete " + what + "?\n\n" + (tabCount == 0 ? "The group is empty."
				: tabCount + " tab(s) are kept and become ungrouped.");
		if (!MessageDialog.openConfirm(GroupActions.shell(), "Delete Group", message))
			return null;
		for (GroupNode g : groups) {
			nodesFactory.deleteGroup(g.getID().toString());
			if (TreeContentProvider.getManualRoot().contains(g)) {
				// group was unknown to the factory: detach it by hand, keep its tabs
				for (ITreeNode child : g.getChildren())
					nodesFactory.moveTabNodeFromGroupToRoot(child);
				TreeContentProvider.getManualRoot().removeChild(g);
				TreeContentProvider.getExpandedGroups().remove(g);
			}
		}
		TreeContentProvider.refreshTree();
		return null;
	}

}
