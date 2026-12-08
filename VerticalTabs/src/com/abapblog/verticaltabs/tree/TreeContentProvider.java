package com.abapblog.verticaltabs.tree;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map.Entry;
import java.util.concurrent.TimeUnit;

import org.eclipse.core.runtime.ICoreRunnable;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.viewers.ITreeContentProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.handlers.GroupByProject;
import com.abapblog.verticaltabs.model.ClosedTabPolicy;
import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.tree.filters.LinkedWithProjectFilter;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.ProjectNode;
import com.abapblog.verticaltabs.tree.nodes.RootNode;
import com.abapblog.verticaltabs.tree.nodes.SplittedEditorTabNotAllowedException;
import com.abapblog.verticaltabs.tree.nodes.TabNode;
import com.abapblog.verticaltabs.tree.nodes.TreeNode;
import com.abapblog.verticaltabs.views.VTView;

public class TreeContentProvider implements ITreeContentProvider, IPartListener2, IWorkbenchListener {
	private static RootNode invisibleRoot;
	private static RootNode projectsRoot;
	private static RootNode manualRoot;
	private static List<Object> expandedProjects = new ArrayList<>();
	private static List<Object> expandedGroups = new ArrayList<>();
	private static TreeViewer treeViewer;
	private static NodesFactory nodesFactory;
	private static TreeContentProvider contentProvider;
	private final static IPreferenceStore store = Activator.getDefault().getPreferenceStore();
	public static TabNode tabNodeToSelect = null;

	/** Job of the delayed Close All safety net (a single instance, re-scheduled). */
	private static Job closeAllJob;
	/** A full refresh is already queued; further requests are coalesced into it. */
	private static boolean refreshPending = false;
	/** Tree on which the expand/collapse listeners were installed (once per tree). */
	private static Tree listenedTree;
	private IWorkbenchWindow partWindow;
	private boolean listenersActive = false;
	private boolean workbenchListenerAdded = false;

	private TreeContentProvider(TreeViewer treeViewer) {
		setTreeViewer(treeViewer);
		registerListeners();
		addExpandCollapseListeners(treeViewer);

	}

	private static void setTreeViewer(TreeViewer treeViewer) {
		TreeContentProvider.treeViewer = treeViewer;
	}

	public static TreeContentProvider getTreeContentProvider(TreeViewer treeViewer) {
		if (contentProvider == null) {
			contentProvider = new TreeContentProvider(treeViewer);
			nodesFactory = new NodesFactory(contentProvider);
			contentProvider.initialize();
		} else {
			setTreeViewer(treeViewer);
			addExpandCollapseListeners(treeViewer);
			if (!contentProvider.listenersActive) {
				// view was closed and is opened again: listen again and catch up with the workbench
				contentProvider.registerListeners();
				contentProvider.resyncWithWorkbench();
			}
		}
		return contentProvider;

	}

	private static void addExpandCollapseListeners(TreeViewer treeViewer) {
		final Tree tree = treeViewer.getTree();
		if (tree == null || tree.isDisposed() || tree == listenedTree)
			return;
		listenedTree = tree;
		tree.addListener(SWT.Expand, event -> {
			final TreeItem item = (TreeItem) event.item;
			ITreeNode treeNode = (ITreeNode) item.getData();
			if (treeNode instanceof GroupNode)
				getExpandedGroups().add(treeNode);
			if (treeNode instanceof ProjectNode)
				expandedProjects.add(treeNode);

		});
		tree.addListener(SWT.Collapse, event -> {
			final TreeItem item = (TreeItem) event.item;
			ITreeNode treeNode = (ITreeNode) item.getData();
			if (treeNode instanceof GroupNode)
				getExpandedGroups().remove(treeNode);
			if (treeNode instanceof ProjectNode)
				expandedProjects.remove(treeNode);

		});
	}

	private void registerListeners() {
		if (listenersActive)
			return;
		try {
			if (!workbenchListenerAdded) {
				PlatformUI.getWorkbench().addWorkbenchListener(this);
				workbenchListenerAdded = true;
			}
			// the active window can still be null while the workbench is restoring (e.g. in an RCP
			// product): without a part listener no editor would ever be tracked, so try again later
			IWorkbenchWindow window = getAnyWindow();
			if (window != null) {
				window.getPartService().addPartListener(this);
				partWindow = window;
				listenersActive = true;
			}
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot register the part listener", e);
		}
	}

	/** The active window, else the first open one, else null. */
	private static IWorkbenchWindow getAnyWindow() {
		try {
			IWorkbench workbench = PlatformUI.getWorkbench();
			IWorkbenchWindow w = workbench.getActiveWorkbenchWindow();
			if (w == null) {
				IWorkbenchWindow[] all = workbench.getWorkbenchWindows();
				if (all.length > 0)
					w = all[0];
			}
			return w;
		} catch (Exception e) {
			return null;
		}
	}

	private void unregisterListeners() {
		removePartListener();
		partWindow = null;
		try {
			PlatformUI.getWorkbench().removeWorkbenchListener(this);
		} catch (Exception e) {
			// workbench already gone
		}
		workbenchListenerAdded = false;
		listenersActive = false;
	}

	/** Catches up with editors opened/closed while no listener was registered. */
	private void resyncWithWorkbench() {
		try {
			reconcileClosedEditors();
			IWorkbenchPage page = getActivePage();
			if (page != null)
				createEntriesForOpenedEditors(page.getEditorReferences());
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private static IWorkbenchPage getActivePage() {
		try {
			IWorkbenchWindow w = getAnyWindow();
			return w == null ? null : w.getActivePage();
		} catch (Exception e) {
			return null;
		}
	}

	private static boolean isUsable(TreeViewer viewer) {
		return viewer != null && viewer.getControl() != null && !viewer.getControl().isDisposed();
	}

	/** Runs on the UI thread: immediately if already there, else queued. */
	private static void runOnUi(Runnable runnable) {
		Display display = Display.getDefault();
		if (display == null || display.isDisposed())
			return;
		if (Display.getCurrent() == display)
			runnable.run();
		else
			display.asyncExec(runnable);
	}

	/**
	 * Localized label update of one element (status icon, title, ...). Does not
	 * rebuild the tree. Safe to call from any thread.
	 */
	public static void updateNode(Object element) {
		if (element == null)
			return;
		runOnUi(() -> {
			TreeViewer viewer = treeViewer;
			if (!isUsable(viewer))
				return;
			try {
				viewer.update(element, null);
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
	}

	/**
	 * Re-reads and re-sorts the children of one element (and its label). Always
	 * queued (never inline) so it cannot reorder rows in the middle of a mouse
	 * event.
	 */
	public static void refreshElement(Object element) {
		if (element == null) {
			refreshTree();
			return;
		}
		Display display = Display.getDefault();
		if (display == null || display.isDisposed())
			return;
		display.asyncExec(() -> {
			TreeViewer viewer = treeViewer;
			if (!isUsable(viewer))
				return;
			try {
				viewer.refresh(element);
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
	}

	/**
	 * Refreshes only the group of the tab, and only if that group is sorted by
	 * {@code mode}. Does nothing for ungrouped tabs.
	 */
	public static void refreshGroupOf(TabNode tab, GroupSortMode mode) {
		if (tab == null || nodesFactory == null)
			return;
		GroupNode group = nodesFactory.getGroupNodes().get(tab);
		if (group != null && group.getSortMode() == mode)
			refreshElement(group);
	}

	/** The editor of the tab became dirty or clean (e.g. after a save). */
	public static void nodeDirtyStateChanged(TabNode node) {
		if (store.getBoolean(PreferenceConstants.SHOW_ONLY_DIRTY_EDITORS)) {
			// the dirty filter decides visibility: a label update is not enough
			refreshTree();
			return;
		}
		updateNode(node);
		if (!node.isDirty())
			refreshGroupOf(node, GroupSortMode.MODIFICATION_TIME);
	}

	/** Title (or image) of the tab changed: it may change its position. */
	public static void nodeTitleChanged(TabNode node) {
		if (nodesFactory == null)
			return;
		GroupNode group = nodesFactory.getGroupNodes().get(node);
		if (group != null && invisibleRoot != null && invisibleRoot.equals(manualRoot))
			refreshElement(group);
		else
			refreshTree();
	}

	@Override
	public Object[] getElements(Object inputElement) {
		if (getInvisibleRoot() == null)
			initialize();
		else
			completeRestoreIfPossible();
		return getChildren(getInvisibleRoot());
	}

	@Override
	public Object[] getChildren(Object parent) {
		if (parent instanceof ITreeNode) {
			return ((ITreeNode) parent).getChildren();
		}
		return new Object[0];
	}

	@Override
	public Object getParent(Object child) {
		if (child instanceof ITreeNode) {
			return ((ITreeNode) child).getParent();
		}
		return null;
	}

	@Override
	public boolean hasChildren(Object parent) {
		if (parent instanceof ITreeNode)
			return ((ITreeNode) parent).hasChildren();
		return false;
	}

	public void initialize() {

		// every step on its own: a failing step (e.g. no active page) must not skip the others
		try {
			createRootNodes();
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot create the root nodes", e);
		}
		try {
			nodesFactory.restoreUserGroups();
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot restore the groups", e);
		}
		try {
			createTabNodes();
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot read the open editors", e);
		}
		try {
			nodesFactory.restoreClosedPinnedTabs();
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot restore the closed pinned tabs", e);
		}
		try {
			setInitialRootNode();
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot set the initial root node", e);
		}
		// Restoring is done once the open editors were seen: from now on changes are saved. Without a
		// page (workbench still restoring) saving would drop the memberships of the not yet seen tabs,
		// so it is enabled later (completeRestoreIfPossible) or at the latest on shutdown.
		completeRestoreIfPossible();
	}

	/** Enables saving as soon as the open editors can be enumerated (a page exists). */
	private static void completeRestoreIfPossible() {
		if (nodesFactory == null || nodesFactory.isPersistenceEnabled())
			return;
		IWorkbenchPage page = getActivePage();
		if (page == null)
			return;
		try {
			if (contentProvider != null)
				contentProvider.createEntriesForOpenedEditors(page.getEditorReferences());
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot read the open editors", e);
		}
		nodesFactory.enablePersistence();
	}

	/**
	 * Writes a still pending (delayed) save. Used by the plug-in stop; the
	 * workbench shutdown goes through {@link #preShutdown(IWorkbench, boolean)}.
	 */
	public static void flushPendingState() {
		NodesFactory nf = nodesFactory;
		if (nf != null)
			nf.flushPendingSave();
	}

	public static void setInitialRootNode() {
		if (Boolean.TRUE.equals(GroupByProject.getGroupByProjectPreference())) {
			invisibleRoot = getProjectsRoot();
			GroupByProject.setToggleStatus(true);
			return;
		}
		GroupByProject.setToggleStatus(false);
		invisibleRoot = getManualRoot();
	}

	private void createTabNodes() {
		IWorkbenchPage page = getActivePage();
		if (page == null)
			return; // workbench still restoring: see completeRestoreIfPossible
		createEntriesForOpenedEditors(page.getEditorReferences());
	}

	private static void createRootNodes() {
		invisibleRoot = new RootNode();
		setProjectsRoot(new RootNode());
		setManualRoot(new RootNode());
	}

	private void createEntriesForOpenedEditors(IEditorReference[] editorReferences) {
		for (int i = 0; i < editorReferences.length; i++) {
			try {
				editorReferences[i].getEditor(false);
			} catch (Exception e) {

			}
			nodesFactory.addEditorReferenceToNodesAndGroups(editorReferences[i]);
		}
	}

	public static TreeNode getInvisibleRoot() {
		return invisibleRoot;
	}

	@Override
	public void partOpened(IWorkbenchPartReference partRef) {
		addOpenOrActivatedEditor(partRef);
		completeRestoreIfPossible();
	}

	@Override
	public void partClosed(IWorkbenchPartReference partRef) {
		removeClosedTab(partRef);

	}

	public static void removeClosedTab(IWorkbenchPartReference partRef) {
		if (nodesFactory == null)
			return;
		if (!(partRef instanceof IEditorReference))
			return;
		IEditorReference er = (IEditorReference) partRef;
		try {
			TabNode tn = nodesFactory.getTabNodes().get(er);
			if (tn != null) {
				if (keepClosed(tn, er)) {
					// Keep the row as CLOSED_PINNED / CLOSED: detach from the dead editor reference.
					resetSplitOfOrigin(tn);
					if (tn.isPinned() || !tn.canReopenWithoutClosedInput()) {
						try {
							tn.atClose(partRef);
						} catch (Exception e) {
							// closed state is best effort
						}
					}
					unbindClosed(tn);
					if (store.getBoolean(PreferenceConstants.SHOW_ONLY_DIRTY_EDITORS))
						refreshTree(); // the dirty filter decides visibility
					else
						updateNode(tn);
				} else {
					GroupNode group = nodesFactory.getGroupNodes().get(tn);
					nodesFactory.removeTabNode(tn);
					resetSplitOfOrigin(tn);
					if (group != null && invisibleRoot != null && invisibleRoot.equals(manualRoot)
							&& manualRoot.contains(group))
						refreshElement(group);
					else
						refreshTree();
				}
			}
		} catch (SplittedEditorTabNotAllowedException e) {
			// split clone not shown by configuration
		} catch (Exception e) {
			e.printStackTrace();
		}
		HandleCloseAll();
	}

	/**
	 * Does the row of this closed editor stay in the list? Pinned rows always;
	 * unpinned rows if the editor was closed from the editor area (not by the
	 * view itself) and the preference is on.
	 */
	private static boolean keepClosed(TabNode tn, IEditorReference er) {
		return ClosedTabPolicy.keepWhenClosed(tn.isPinned(), nodesFactory.isClosingFromView(er),
				store.getBoolean(PreferenceConstants.KEEP_EDITOR_CLOSED_TABS));
	}

	/** The origin of a closed split clone is a normal (not split) tab again. */
	private static void resetSplitOfOrigin(TabNode tn) {
		if (tn.getClonedFrom() != null) {
			TabNode cn = nodesFactory.getTabNodes().get(tn.getClonedFrom());
			if (cn != null) {
				cn.setSplitIndex(TabNode.SPLIT_INDEX_NONE);
				cn.setSplitTag("");
			}
		}
	}

	/** Detaches a node from its closed editor (it stays as closed row) and drops the dirty markers of its titles. */
	private static void unbindClosed(TabNode tn) {
		nodesFactory.unbindTabNode(tn);
		String original = tn.getOriginalTitle();
		if (original != null && original.startsWith("*"))
			tn.setOriginalTitle(original.substring(1));
		String manual = tn.getManualTitle();
		if (manual.startsWith("*"))
			tn.setManualTitle(manual.substring(1));
	}

	private static void HandleCloseAll() {
		removeClosedTabs();
	}

	/**
	 * Safety net for Close All / Close Others: three seconds after the last
	 * close, drops every node whose editor is gone (pinned ones become
	 * CLOSED_PINNED). A single job is re-scheduled, not one per close.
	 */
	public static void removeClosedTabs() {
		if (closeAllJob == null) {
			closeAllJob = Job.create("Update Vertical Tabs At Close", (ICoreRunnable) monitor -> {
				Display display = Display.getDefault();
				if (display == null || display.isDisposed())
					return;
				display.asyncExec(() -> {
					try {
						if (nodesFactory == null)
							return;
						int before = nodesFactory.getAllTabNodes().size();
						boolean changed = reconcileClosedEditors();
						if (changed || nodesFactory.getAllTabNodes().size() != before)
							refreshTree();
					} catch (Exception e) {
						e.printStackTrace();
					}
				});
			});
			closeAllJob.setSystem(true);
		}
		closeAllJob.cancel();
		closeAllJob.schedule(3000);
	}

	/**
	 * Removes bound nodes whose editor is no longer open (pinned ones are
	 * unbound instead). Returns true if something changed.
	 */
	private static boolean reconcileClosedEditors() {
		IWorkbenchPage page = getActivePage();
		if (page == null || nodesFactory == null)
			return false;
		List<IEditorReference> open = new ArrayList<IEditorReference>(Arrays.asList(page.getEditorReferences()));
		boolean changed = false;
		for (Entry<IEditorReference, TabNode> set : new ArrayList<>(nodesFactory.getTabNodes().entrySet())) {
			if (open.contains(set.getKey()))
				continue;
			if (keepClosed(set.getValue(), set.getKey()))
				unbindClosed(set.getValue());
			else
				nodesFactory.removeTabNode(set.getValue());
			changed = true;
		}
		return changed;
	}

	@Override
	public void partActivated(IWorkbenchPartReference partRef) {
		addOpenOrActivatedEditor(partRef);
		if (partRef instanceof IEditorReference && nodesFactory != null) {
			TabNode activated = nodesFactory.getTabNodes().get(partRef);
			if (activated != null) {
				activated.touch();
				// only a group sorted by access time has to be re-sorted
				refreshGroupOf(activated, GroupSortMode.ACCESS_TIME);
			}
		}
	}

	private TabNode findUnboundNodeFor(IEditorReference er) {
		try {
			TabNode node = nodesFactory.findByKey(TabNode.keyFor(er));
			return node != null && !node.isBound() ? node : null;
		} catch (Exception e) {
			return null;
		}
	}

	private void addOpenOrActivatedEditor(IWorkbenchPartReference partRef) {
		boolean partInTabs = false;
		if (partRef instanceof IEditorReference) {
			IEditorReference er = (IEditorReference) partRef;
			Boolean needsRefresh = updateLinkingWithProject(er);
			partInTabs = nodesFactory.getTabNodes().containsKey(er);
			if (!partInTabs) {
				TabNode reopened = findUnboundNodeFor(er);
				nodesFactory.addEditorReferenceToNodesAndGroups(er);
				try {
					tabNodeToSelect = nodesFactory.getTabNode(er);
				} catch (PartInitException e) {
					e.printStackTrace();
				} catch (SplittedEditorTabNotAllowedException e) {
					// split clone not shown by configuration
				}
				if (reopened != null && reopened.isBound() && invisibleRoot != null
						&& invisibleRoot.equals(manualRoot) && !needsRefresh) {
					// a closed pinned tab was reopened: only its status changes
					updateNode(reopened);
					refreshGroupOf(reopened, GroupSortMode.ACCESS_TIME);
				} else {
					refreshTree();
				}
			} else {
				try {
					tabNodeToSelect = nodesFactory.getTabNode(er);
				} catch (PartInitException e) {
					e.printStackTrace();
				}
				try {
					TabNode updated = nodesFactory.getTabNode(er);
					updated.updateFromEditorReferenece();
					if (updated.refreshKey())
						nodesFactory.reindex(updated);
				} catch (PartInitException e) {
					e.printStackTrace();
				} catch (SplittedEditorTabNotAllowedException e) {

				}
				if (needsRefresh) {
					refreshTree();
				}
			}

			selectTabInTreeViewer(er);

		}
	}

	private Boolean updateLinkingWithProject(IEditorReference er) {
		if (store.getBoolean(PreferenceConstants.LING_WITH_PROJECT)) {
			return LinkedWithProjectFilter.setLinkedProjectName(er);
		}
		return false;
	}

	private void selectTabInTreeViewer(IEditorReference er) {
		if (!isUsable(treeViewer))
			return;
		if (store.getBoolean(PreferenceConstants.SELECT_ACTIVE_TAB_IN_TREE) == true) {
			try {
				TabNode activatedNode = nodesFactory.getTabNode(er);
				treeViewer.expandToLevel(activatedNode, 0);
				treeViewer.setSelection(new StructuredSelection(activatedNode));
			} catch (PartInitException e) {
				e.printStackTrace();
			} catch (SplittedEditorTabNotAllowedException e) {
				// split clone not shown by configuration
			}
		}
	}

	private static void selectTabInTreeViewer() {
		if (tabNodeToSelect == null || !isUsable(treeViewer))
			return;
		if (store.getBoolean(PreferenceConstants.SELECT_ACTIVE_TAB_IN_TREE) == true) {
			treeViewer.expandToLevel(tabNodeToSelect, 0);
			treeViewer.setSelection(new StructuredSelection(tabNodeToSelect));
		}
	}

	private static void getExpandedElementsIntoList(List<Object> list) {
		if (!store.getBoolean(PreferenceConstants.LING_WITH_PROJECT)) {
			list.clear();
		}
		for (Object expanded : treeViewer.getExpandedElements()) {
			if (!list.contains(list))
				list.add(expanded);
		}
	}

	public static void refreshTree() {
		if (!isUsable(treeViewer))
			return;
		if (refreshPending)
			return; // a queued full refresh will see the latest state
		Display display = Display.getDefault();
		if (display == null || display.isDisposed())
			return;
		refreshPending = true;
		display.asyncExec(() -> {
			refreshPending = false;
			TreeViewer viewer = treeViewer;
			if (!isUsable(viewer))
				return;
			Control redrawFalseControl = viewer.getControl();
			try {
				redrawFalseControl.setRedraw(false);
				viewer.refresh();
				if (contentProvider != null)
					contentProvider.setExpandedElementsForTreeViewer();
				selectTabInTreeViewer();
			} catch (Exception e) {
				e.printStackTrace();
			} finally {
				if (!redrawFalseControl.isDisposed())
					redrawFalseControl.setRedraw(true);
			}

		});
	}

	public void setExpandedElementsForTreeViewer() {
		try {
			if (invisibleRoot.equals(projectsRoot) && getExpandedProjects() != null)
				treeViewer.setExpandedElements(getExpandedProjects().toArray());
			if (invisibleRoot.equals(manualRoot) && getExpandedGroups() != null)
				treeViewer.setExpandedElements(getExpandedGroups().toArray());
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	@Override
	public void inputChanged(Viewer viewer, Object oldInput, Object newInput) {
//https://stackoverflow.com/questions/12480402/adding-a-remove-button-to-a-column-in-a-table
		TreeViewer tv = (TreeViewer) viewer;
		// This will dispose of all the control button that were created previously
		if (tv.getTree() != null && tv.getTree().getChildren() != null) {
			for (Control item : tv.getTree().getChildren()) {
				// at this point there are no other controls embedded in the viewer, however
				// different instances may require more checking of the controls here.
				if ((item != null) && (!item.isDisposed())) {
					item.dispose();
				}

			}
		}
	}

	@Override
	public void dispose() {
		try {
			nodesFactory.dispose();
		} catch (Exception e) {
			e.printStackTrace();
		}
		unregisterListeners();
		if (closeAllJob != null)
			closeAllJob.cancel();
		listenedTree = null;
		clearTreeViewer();
	}

	private static void clearTreeViewer() {
		TreeContentProvider.treeViewer = null;
	}

	private void removePartListener() {
		try {
			IWorkbenchWindow window = partWindow != null ? partWindow
					: PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window != null)
				window.getPartService().removePartListener(this);
		} catch (Exception e) {
			// window already closed
		}
	}

	private static void setInvisibleRoot(RootNode root) {
		if (invisibleRoot.equals(projectsRoot))
			getExpandedElementsIntoList(expandedProjects);
		if (invisibleRoot.equals(manualRoot))
			getExpandedElementsIntoList(getExpandedGroups());
		if (root.equals(projectsRoot) && getExpandedProjects() != null)
			treeViewer.setExpandedElements(getExpandedProjects());
		if (root.equals(manualRoot) && getExpandedGroups() != null)
			treeViewer.setExpandedElements(getExpandedGroups());
		invisibleRoot = root;

		VTView.changeColumnsVisibility();

		if (invisibleRoot.equals(projectsRoot)) {
			VTView.hideProjectColumn();
		}

	}

	public static RootNode getProjectsRoot() {
		return projectsRoot;
	}

	private static void setProjectsRoot(RootNode projectsRoot) {
		TreeContentProvider.projectsRoot = projectsRoot;
	}

	public static RootNode getManualRoot() {
		return manualRoot;
	}

	private static void setManualRoot(RootNode manualRoot) {
		TreeContentProvider.manualRoot = manualRoot;
	}

	public static NodesFactory getNodesFactory() {
		return nodesFactory;
	}

	public void toggleGrouping(Boolean groupByProject) {
		if (Boolean.TRUE.equals(groupByProject)) {
			if (!invisibleRoot.equals(projectsRoot)) {
				setInvisibleRoot(projectsRoot);
				refreshTree();
			}
		} else {
			if (invisibleRoot.equals(projectsRoot)) {
				setInvisibleRoot(manualRoot);
				refreshTree();
			}
		}
	}

	@Override
	public boolean preShutdown(IWorkbench workbench, boolean forced) {
		removePartListener();
		// keep user groups and pins even if the shutdown does not complete cleanly; this is the
		// synchronous flush of a pending delayed save. If the restore never got to see a page, the
		// groups are still complete, so save anyway (the previous file is kept as .bak).
		if (nodesFactory != null) {
			nodesFactory.enablePersistence();
			nodesFactory.dispose();
		}
		// Closed pinned tabs are persisted by the memento (NodesFactory.dispose) and
		// restored as unbound nodes, so they no longer have to be reopened here.
		return true;
	}

	@Override
	public void postShutdown(IWorkbench workbench) {
		// Not Needed at the moment
	}

	public static List<Object> getExpandedProjects() {
		return expandedProjects;
	}

	public static List<Object> getExpandedGroups() {
		return expandedGroups;
	}

}
