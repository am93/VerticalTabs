package com.abapblog.verticaltabs.handlers;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;

/**
 * "Remove all closed tabs": removes every closed row that is not pinned. Pinned
 * closed rows, open tabs and groups are kept.
 */
public class RemoveAllClosedTabs extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory != null && nodesFactory.removeUnpinnedClosedNodes() > 0)
			TreeContentProvider.refreshTree();
		return null;
	}
}
