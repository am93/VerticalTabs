package com.abapblog.verticaltabs.handlers;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;

import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.TabNode;
import com.abapblog.verticaltabs.views.VTView;

/**
 * "Remove from list": removes the selected closed, unpinned rows. Open tabs,
 * pinned rows and groups in the selection are ignored.
 */
public class RemoveFromList extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		TreeViewer viewer = VTView.getTreeViewer();
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (viewer == null || nodesFactory == null)
			return null;
		List<TabNode> selected = new ArrayList<TabNode>();
		for (Object o : (IStructuredSelection) viewer.getSelection()) {
			if (o instanceof TabNode)
				selected.add((TabNode) o);
		}
		if (nodesFactory.removeClosedNodes(selected) > 0)
			TreeContentProvider.refreshTree();
		return null;
	}
}
