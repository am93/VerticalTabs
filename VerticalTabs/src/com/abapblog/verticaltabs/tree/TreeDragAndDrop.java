package com.abapblog.verticaltabs.tree;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DragSourceListener;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.DropTargetListener;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TreeItem;

import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodeType;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

public class TreeDragAndDrop implements DragSourceListener, DropTargetListener {

	protected IStructuredSelection dndSourceSelection;
	private final TreeViewer treeViewer;

	public TreeDragAndDrop(TreeViewer treeViewer) {
		final Transfer[] types = new Transfer[] { TextTransfer.getInstance() };
		final int operations = DND.DROP_MOVE | DND.DROP_COPY;
		this.treeViewer = treeViewer;
		treeViewer.addDragSupport(operations, types, this);
		treeViewer.addDropSupport(operations, types, this);
	}

	/**
	 * Same mapping on every drag event (DROP_DEFAULT means "group", i.e. COPY),
	 * then the grouping drop is rejected (DROP_NONE: "not allowed" cursor, no
	 * highlight) if it would break the project scope rules of the groups. The
	 * result is recomputed on every event, never remembered.
	 */
	private void applyOperationAndValidation(final DropTargetEvent event) {
		if (event.detail == DND.DROP_DEFAULT) {
			if ((event.operations & DND.DROP_COPY) != 0) {
				event.detail = DND.DROP_COPY;
			} else {
				event.detail = DND.DROP_NONE;
			}
		}
		event.feedback = DND.FEEDBACK_SCROLL | DND.FEEDBACK_SELECT | DND.FEEDBACK_EXPAND;
		if (event.detail == DND.DROP_COPY && validateGrouping(event.item) != null) {
			event.detail = DND.DROP_NONE;
			event.feedback = DND.FEEDBACK_SCROLL;
		}
	}

	@Override
	public void dragEnter(final DropTargetEvent event) {
		applyOperationAndValidation(event);
	}

	@Override
	public void dragOver(final DropTargetEvent event) {
		applyOperationAndValidation(event);
	}

	@Override
	public void dragOperationChanged(final DropTargetEvent event) {
		applyOperationAndValidation(event);
	}

	/**
	 * Checks whether the dragged tabs may be grouped by dropping them on the item.
	 *
	 * @return null if allowed, otherwise the reason
	 */
	private String validateGrouping(org.eclipse.swt.widgets.Widget item) {
		if (TreeContentProvider.getManualRoot() == null
				|| !TreeContentProvider.getManualRoot().equals(TreeContentProvider.getInvisibleRoot()))
			return "Groups are only available in the flat list (not grouped by project).";
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return "Not ready.";
		if (item == null)
			return null; // empty area: removes the tabs from their groups
		Object data = item.getData();
		GroupNode targetGroup = null;
		if (data instanceof GroupNode) {
			targetGroup = (GroupNode) data;
		} else if (data instanceof TabNode) {
			targetGroup = nodesFactory.getGroupNodes().get(data); // null: a new unscoped group would be created
		} else {
			return "Tabs can only be dropped on a group or another tab.";
		}
		IStructuredSelection selection = (IStructuredSelection) treeViewer.getSelection();
		if (targetGroup == null) {
			// a new group is created for the target tab: it is bound to that tab's project
			TabNode targetTab = (TabNode) data;
			for (Object o : selection) {
				if (o instanceof TabNode && o != data
						&& !((TabNode) o).getProjectName().equals(targetTab.getProjectName()))
					return "'" + ((TabNode) o).getTitle() + "' belongs to another project than '" + targetTab.getTitle()
							+ "'; a group only holds tabs of one project.";
			}
			return null;
		}
		for (Object o : selection) {
			if (o instanceof TabNode && o != data) {
				TabNode tab = (TabNode) o;
				if (!nodesFactory.getGroupRegistry().canAssign(targetGroup.getID().toString(), tab.getProjectName()))
					return "'" + tab.getTitle() + "' (project "
							+ (tab.getProjectName().isEmpty() ? "none" : tab.getProjectName())
							+ ") cannot be added to group '" + targetGroup.getTitle() + "' of project "
							+ (targetGroup.getProjectScope().isEmpty() ? "none" : targetGroup.getProjectScope())
							+ ".";
			}
		}
		return null;
	}

	private void showWarningLater(final String message) {
		final Shell shell = treeViewer.getControl().getShell();
		Display d = Display.getDefault();
		if (d == null || d.isDisposed())
			return;
		// not from inside the drop callback: a modal dialog there can wedge the drag session
		d.asyncExec(() -> {
			if (!shell.isDisposed())
				MessageDialog.openWarning(shell, "Group", message);
		});
	}

	@Override
	public void dragLeave(final DropTargetEvent event) {
		// Not needed at the moment

	}

	@Override
	public void dropAccept(final DropTargetEvent event) {
		// Not needed at the moment
	}

	@Override
	public void drop(final DropTargetEvent event) {
		switch (event.detail) {
		case DND.DROP_MOVE:
			resortNodes(event);
			break;
		case DND.DROP_COPY:
			groupNodes(event);
			break;
		default:
			break;
		}
	}

	private void groupNodes(DropTargetEvent event) {
		GroupNode groupNode = null;
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (!TreeContentProvider.getInvisibleRoot().equals(TreeContentProvider.getManualRoot())) {
			return;
		}
		final TreeItem targetItem = (TreeItem) event.item;
		String problem = validateGrouping(targetItem);
		if (problem != null) {
			showWarningLater(problem + "\nNothing was changed.");
			return;
		}
		try {
			ITreeNode targetNode = (ITreeNode) targetItem.getData();
			for (Object selectedNode : dndSourceSelection) {
				ITreeNode sourceNode = (ITreeNode) selectedNode;
				if (targetNode.equals(selectedNode)) {
					continue;
				}
				groupNode = addTabToNewGroup(groupNode, nodesFactory, targetNode, sourceNode);
				addTabToExistingGroup(nodesFactory, targetNode, sourceNode);
				addTabToTargetParentGroup(nodesFactory, targetNode, sourceNode);

			}
			TreeContentProvider.refreshTree();
		} catch (Exception e) {
			moveTabsFromGroupToRoot(nodesFactory);
			TreeContentProvider.refreshTree();
		}
	}

	private void addTabToExistingGroup(NodesFactory nodesFactory, ITreeNode targetNode, ITreeNode sourceNode) {
		if (targetNode.getNodeType().equals(NodeType.GROUP) && sourceNode.getNodeType().equals(NodeType.TAB)) {
			nodesFactory.moveTabNodeToGroup((TabNode) sourceNode, (GroupNode) targetNode);
		}
	}

	private GroupNode addTabToNewGroup(GroupNode groupNode, NodesFactory nodesFactory, ITreeNode targetNode,
			ITreeNode sourceNode) {
		if (targetNode.getNodeType().equals(sourceNode.getNodeType()) && targetNode.getNodeType().equals(NodeType.TAB)
				&& !(targetNode.getParent() instanceof GroupNode)) {

			if (groupNode == null) {
				groupNode = nodesFactory.createGroupNode((TabNode) targetNode);
			}
			nodesFactory.moveTabNodeToGroup((TabNode) sourceNode, groupNode);
		}
		return groupNode;
	}

	private void addTabToTargetParentGroup(NodesFactory nodesFactory, ITreeNode targetNode, ITreeNode sourceNode) {
		if (targetNode.getNodeType().equals(sourceNode.getNodeType()) && targetNode.getNodeType().equals(NodeType.TAB)
				&& (targetNode.getParent() instanceof GroupNode)) {
			nodesFactory.moveTabNodeToGroup((TabNode) sourceNode, (GroupNode) targetNode.getParent());
		}
	}

	private void moveTabsFromGroupToRoot(NodesFactory nodesFactory) {
		for (Object selectedNode : dndSourceSelection) {
			ITreeNode sourceNode = (ITreeNode) selectedNode;
			if (sourceNode.getNodeType().equals(NodeType.TAB)) {
				nodesFactory.moveTabNodeFromGroupToRoot(sourceNode);
			}

		}
	}

	private void resortNodes(final DropTargetEvent event) {
		final TreeItem targetItem = (TreeItem) event.item;
		try {
			ITreeNode targetNode = (ITreeNode) targetItem.getData();
			for (Object selectedNode : dndSourceSelection) {
				ITreeNode sourceNode = (ITreeNode) selectedNode;
				if (targetNode.getNodeType().equals(sourceNode.getNodeType())) {
					if (TreeContentProvider.getInvisibleRoot().equals(TreeContentProvider.getProjectsRoot())
							&& targetNode.getProjectName().equals(sourceNode.getProjectName())
							|| TreeContentProvider.getInvisibleRoot().equals(TreeContentProvider.getManualRoot())) {
						manualSort(targetNode, sourceNode);
					}
				} else if (TreeContentProvider.getInvisibleRoot().equals(TreeContentProvider.getManualRoot())) {
					manualSort(targetNode, sourceNode);
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private void manualSort(ITreeNode targetNode, ITreeNode sourceNode) {
		Integer targetIndex = targetNode.getSortIndex();
		for (ITreeNode tn : getNodesColection(targetNode.getNodeType())) {
			if (!tn.equals(sourceNode)) {
				if (tn.getSortIndex() >= targetIndex) {
					tn.setSortIndex(tn.getSortIndex() + 1);
				}
			} else {
				tn.setSortIndex(targetIndex);
			}
		}
		TreeContentProvider.refreshTree();
	}

	private ITreeNode[] getNodesColection(NodeType nodeType) {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		switch (nodeType) {
		case PROJECT:
			return new LinkedHashSet<ITreeNode>(nodesFactory.getProjectNodes().values()).toArray(new ITreeNode[0]);
		case TAB:
			// all tabs, also closed (unbound) ones
			return nodesFactory.getAllTabNodes().toArray(new ITreeNode[0]);
		case GROOT:
			break;
		case GROUP:
			// every group shown in the list (also empty ones), each once
			List<ITreeNode> groups = new ArrayList<ITreeNode>();
			for (ITreeNode n : TreeContentProvider.getManualRoot().getChildren()) {
				if (n instanceof GroupNode)
					groups.add(n);
			}
			return groups.toArray(new ITreeNode[0]);
		default:
			break;
		}
		return new ITreeNode[0];
	}

	@Override
	public void dragStart(DragSourceEvent event) {
		final TreeItem[] selection = treeViewer.getTree().getSelection();
		if (selection.length > 0) {
			dndSourceSelection = (IStructuredSelection) treeViewer.getSelection();
			event.doit = true;
		} else {
			event.doit = false;
		}

	}

	@Override
	public void dragSetData(DragSourceEvent event) {
		dndSourceSelection = (IStructuredSelection) treeViewer.getSelection();
		event.data = "Data";

	}

	@Override
	public void dragFinished(DragSourceEvent event) {
		// Not needed at the moment

	}
}