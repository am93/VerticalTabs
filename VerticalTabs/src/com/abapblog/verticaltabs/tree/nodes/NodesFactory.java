package com.abapblog.verticaltabs.tree.nodes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.ICoreRunnable;
import org.eclipse.core.runtime.RegistryFactory;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.icons.Icons;
import com.abapblog.verticaltabs.model.ClosedTabPolicy;
import com.abapblog.verticaltabs.model.CoalescedSaver;
import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.memento.MementoConverter;
import com.abapblog.verticaltabs.tree.memento.MementoWriter;

public class NodesFactory {

	/** Bound tab nodes only (live editor reference). */
	HashMap<IEditorReference, TabNode> tabNodes = new HashMap<IEditorReference, TabNode>();
	HashMap<IProject, ProjectNode> projectNodes = new HashMap<IProject, ProjectNode>();
	HashMap<TabNode, GroupNode> groupNodes = new HashMap<TabNode, GroupNode>();
	/** Every tab node, bound or unbound (closed pinned). */
	private final List<TabNode> allTabNodes = new ArrayList<TabNode>();
	/** Index by logical identity; one node per key (a bound node never replaces another bound one). */
	private final Map<TabKey, TabNode> keyIndex = new LinkedHashMap<TabKey, TabNode>();
	private final Map<String, GroupNode> groupNodeById = new HashMap<String, GroupNode>();
	/** Source of truth for group membership and rules. */
	private final GroupRegistry groupRegistry = new GroupRegistry();
	private HashMap<TabNode, TabNode> splitTabNodes = new HashMap<>(); // Cloned/Parent
	/** Editors that are being closed by the Vertical Tabs view itself (their rows are not kept as closed rows). */
	private final Set<IEditorReference> closingFromView = Collections
			.newSetFromMap(new IdentityHashMap<IEditorReference, Boolean>());
	private MementoConverter memento;
	private final TreeContentProvider contentProvider;
	private final static IPreferenceStore store = Activator.getDefault().getPreferenceStore();
	/**
	 * Coalesces save requests (500 ms) and can flush the pending one
	 * synchronously. Disabled while the persisted state is still being restored:
	 * saving then would overwrite it with a partial state.
	 */
	private final CoalescedSaver saver;
	private final Job saveJob;

	public NodesFactory(TreeContentProvider contentProvider) {
		this.contentProvider = contentProvider;
		memento = new MementoConverter(contentProvider);
		saveJob = createSaveJob();
		saver = new CoalescedSaver(this::writeState, new CoalescedSaver.Scheduler() {
			@Override
			public void schedule(long delayMillis) {
				saveJob.schedule(delayMillis);
			}

			@Override
			public void cancel() {
				saveJob.cancel();
			}
		}, 500);
	}

	private Job createSaveJob() {
		Job job = Job.create("Save Vertical Tabs state", (ICoreRunnable) monitor -> {
			final Display display = Display.getDefault();
			if (display == null || display.isDisposed())
				return; // shutdown: the pending save is flushed by dispose()/Activator.stop()
			// the nodes belong to the UI thread: build and write the state there
			display.asyncExec(() -> saver.flush());
		});
		job.setSystem(true);
		return job;
	}

	/** Called once the persisted state is fully restored; saves are ignored before. */
	public void enablePersistence() {
		saver.enable();
	}

	public boolean isPersistenceEnabled() {
		return saver.isEnabled();
	}

	/**
	 * Schedules a (coalesced) save of groups, pins and tab state. Safe to call from
	 * any thread; the state is written on the UI thread shortly after the last
	 * request, or synchronously by {@link #flushPendingSave()} / {@link #dispose()}
	 * on shutdown, so the last changes are not lost.
	 */
	public void requestSave() {
		saver.request();
	}

	/** Writes the state now (UI thread). Never throws; failures go to the plug-in log. */
	public void saveNow() {
		saver.saveNow();
	}

	/** Writes the state only if a requested save is still pending (shutdown, plug-in stop). */
	public void flushPendingSave() {
		saver.flush();
	}

	private boolean writeState() {
		try {
			new MementoWriter(this, contentProvider).saveState();
			return true;
		} catch (Throwable e) {
			Activator.log("Vertical Tabs: saving groups and tabs failed", e);
			return false;
		}
	}

	public GroupRegistry getGroupRegistry() {
		return groupRegistry;
	}

	/** All tab nodes including unbound (closed pinned) ones. Snapshot. */
	public List<TabNode> getAllTabNodes() {
		return Collections.unmodifiableList(new ArrayList<TabNode>(allTabNodes));
	}

	/** Node with this key (bound or unbound) or null. */
	public TabNode findByKey(TabKey key) {
		return keyIndex.get(key);
	}

	/** Re-indexes a node whose key changed ({@link TabNode#refreshKey()}). */
	public void reindex(TabNode tabNode) {
		keyIndex.values().remove(tabNode);
		indexNode(tabNode);
	}

	private void indexNode(TabNode tabNode) {
		TabKey k = tabNode.getKey();
		TabNode existing = keyIndex.get(k);
		if (existing == null || existing == tabNode || !existing.isBound())
			keyIndex.put(k, tabNode);
	}

	public GroupNode findGroupNode(String groupId) {
		return groupNodeById.get(groupId);
	}

	/** Removes a node by its editor reference (no-op if unknown). */
	public void removeTabNode(IEditorReference editorReference) throws PartInitException {
		TabNode tabNode = getTabNodes().get(editorReference);
		if (tabNode != null)
			removeTabNode(tabNode);
	}

	/**
	 * Removes a tab node (bound or unbound) from all structures. Groups are kept
	 * even if they become empty: only {@link #deleteGroup(String)} removes one.
	 */
	public void removeTabNode(TabNode tabNode) {
		if (tabNode == null)
			return;
		IEditorReference er = tabNode.getEditorReference();
		if (er != null && getTabNodes().get(er) == tabNode)
			getTabNodes().remove(er);
		allTabNodes.remove(tabNode);
		keyIndex.values().remove(tabNode);
		ProjectNode projectNode = getProjectNodes().get(tabNode.getProject());
		if (projectNode != null) {
			projectNode.removeChild(tabNode);
			if (!projectNode.hasChildren()) {
				TreeContentProvider.getProjectsRoot().removeChild(projectNode);
			}
		}
		GroupNode groupNode = getGroupNodes().get(tabNode);
		if (groupNode != null) {
			groupNode.removeChild(tabNode);
			getGroupNodes().remove(tabNode);
		}
		groupRegistry.unassign(idOf(tabNode));
		if (getSplitTabNodes().containsKey(tabNode))
			getSplitTabNodes().remove(tabNode);

		if (tabNode.getParent() != null)
			tabNode.getParent().removeChild(tabNode);
		TreeContentProvider.getManualRoot().removeChild(tabNode);
		tabNode.unbind();
	}

	/**
	 * "Remove all closed tabs": removes closed rows that are not pinned. Pinned
	 * closed rows, open tabs and groups are never touched.
	 *
	 * @return number of removed rows
	 */
	public int removeUnpinnedClosedNodes() {
		int n = 0;
		for (TabNode tn : new ArrayList<TabNode>(allTabNodes)) {
			if (ClosedTabPolicy.isRemovableClosed(tn.isBound(), tn.isPinned())) {
				removeTabNode(tn);
				n++;
			}
		}
		if (n > 0)
			requestSave();
		return n;
	}

	/**
	 * "Remove from list": removes the given rows if they are closed and not
	 * pinned (others are ignored).
	 *
	 * @return number of removed rows
	 */
	public int removeClosedNodes(Collection<TabNode> nodes) {
		int n = 0;
		for (TabNode tn : new ArrayList<TabNode>(nodes)) {
			if (tn != null && ClosedTabPolicy.isRemovableClosed(tn.isBound(), tn.isPinned())) {
				removeTabNode(tn);
				n++;
			}
		}
		if (n > 0)
			requestSave();
		return n;
	}

	/** Marks editors that the view is about to close itself; see {@link #isClosingFromView(IEditorReference)}. */
	public void markClosingFromView(Collection<IEditorReference> editors) {
		for (IEditorReference er : editors)
			if (er != null)
				closingFromView.add(er);
	}

	public void unmarkClosingFromView(Collection<IEditorReference> editors) {
		for (IEditorReference er : editors)
			closingFromView.remove(er);
	}

	/** True while the view closes this editor (close button, context menu, Pin and Close All). */
	public boolean isClosingFromView(IEditorReference er) {
		return er != null && closingFromView.contains(er);
	}

	/**
	 * A tab's editor was closed and the row stays (pinned: CLOSED_PINNED, else
	 * CLOSED): keeps the node but detaches it from the stale editor reference.
	 */
	public void unbindTabNode(TabNode tabNode) {
		// the key must be what a reopened editor will compute, so refresh it before unbinding
		if (tabNode.refreshKey())
			reindex(tabNode);
		getSplitTabNodes().remove(tabNode);
		getSplitTabNodes().values().remove(tabNode);
		IEditorReference er = tabNode.getEditorReference();
		if (er != null && getTabNodes().get(er) == tabNode)
			getTabNodes().remove(er);
		tabNode.unbind();
		tabNode.releaseClosedState();
	}

	private static String idOf(ITreeNode node) {
		return node.getID().toString();
	}

	/**
	 * Moves the tab into the group. Rejected (returns false, nothing changes) if
	 * the group belongs to another project than the tab, see
	 * {@link GroupRegistry#canAssign(String, String)}.
	 */
	public boolean moveTabNodeToGroup(TabNode tabNode, GroupNode groupNode) {
		ensureRegistered(groupNode);
		ITreeNode oldParent = tabNode.getParent();
		if (oldParent == groupNode && getGroupNodes().get(tabNode) == groupNode)
			return true;
		if (!groupRegistry.assign(idOf(groupNode), idOf(tabNode), tabNode.getProjectName()))
			return false;
		if (oldParent != null)
			oldParent.removeChild(tabNode);

		if (oldParent instanceof GroupNode) {
			getGroupNodes().remove(tabNode);
		}
		getGroupNodes().put(tabNode, groupNode);
		groupNode.addChild(tabNode);
		requestSave();
		return true;
	}

	public void moveTabNodeFromGroupToRoot(ITreeNode tabNode) {
		GroupNode groupNode = getGroupNodes().get(tabNode);
		if (groupNode == null)
			return;
		getGroupNodes().remove(tabNode);
		groupRegistry.unassign(idOf(tabNode));
		groupNode.removeChild(tabNode);
		TreeContentProvider.getManualRoot().addChild(tabNode);
		requestSave();
	}

	/**
	 * Lookup order: by editor reference, then an UNBOUND node with the same
	 * {@link TabKey} (it is rebound to the reference), then a new node is
	 * created. Never creates a second node for one key.
	 */
	public TabNode getTabNode(IEditorReference editorReference) throws PartInitException {
		TabNode existing = getTabNodes().get(editorReference);
		if (existing != null)
			return existing;

		TabKey key = TabNode.keyFor(editorReference);
		TabNode unbound = keyIndex.get(key);
		if (unbound == null || unbound.isBound())
			unbound = findUnboundByLocation(key);
		if (unbound != null && !unbound.isBound()) {
			return rebindOrReplace(unbound, editorReference);
		}

		return createTabNode(editorReference);
	}

	/**
	 * Fallback when the exact key differs (e.g. a split clone, whose key carries an
	 * instance suffix): an unbound node of the same editor and file. A node with
	 * an instance suffix is only taken if the plain (not split) tab of that file is
	 * open already, i.e. the new editor is most likely the clone.
	 */
	private TabNode findUnboundByLocation(TabKey key) {
		if (key.getLocation().isEmpty() || key.getLocation().startsWith("title:"))
			return null;
		TabNode plainBound = keyIndex.get(TabKey.of(key.getEditorId(), key.getScope(), key.getLocation()));
		boolean plainIsOpen = plainBound != null && plainBound.isBound();
		for (TabNode n : allTabNodes) {
			if (n.isBound())
				continue;
			TabKey nk = n.getKey();
			if (!nk.getEditorId().equals(key.getEditorId()) || !nk.getLocation().equals(key.getLocation()))
				continue;
			if (nk.getInstance().isEmpty() || plainIsOpen)
				return n;
		}
		return null;
	}

	/**
	 * Binds the unbound node to the new editor. Nodes restored from the file are
	 * plain TabNodes; if a TabNode extension wants another node class
	 * for this editor, the plain node is replaced by the extension's node, which
	 * takes over id, group, pin, titles, order, access time and description.
	 */
	private TabNode rebindOrReplace(TabNode unbound, IEditorReference editorReference) {
		if (unbound.getClass() == TabNode.class) {
			TabNode extended = getTabNodeFromExtension(editorReference);
			if (extended != null) {
				if (extended.getClass() != TabNode.class)
					return replaceNode(unbound, extended, editorReference);
				extended.unbind(); // not needed: drop its property listener
			}
		}
		rebind(unbound, editorReference);
		return unbound;
	}

	private TabNode replaceNode(TabNode old, TabNode extended, IEditorReference editorReference) {
		extended.setID(old.getID());
		if (old.isPinned())
			extended.pin();
		extended.setManualTitle(old.getManualTitle());
		extended.setSortIndex(old.getSortIndex());
		extended.setLastAccessTime(old.getLastAccessTime());
		String description = old.getPersistedDescription();
		if (extended instanceof INodeWithDescription && description != null && !description.isEmpty())
			((INodeWithDescription) extended).setObjectDescription(description);
		extended.setPersistedDescription(description);

		int index = allTabNodes.indexOf(old);
		if (index >= 0)
			allTabNodes.set(index, extended);
		else
			allTabNodes.add(extended);
		for (Map.Entry<TabKey, TabNode> e : keyIndex.entrySet()) {
			if (e.getValue() == old)
				e.setValue(extended);
		}
		getTabNodes().put(editorReference, extended);
		getSplitTabNodes().remove(old);

		ProjectNode oldProjectNode = getProjectNodes().get(old.getProject());
		if (oldProjectNode != null) {
			oldProjectNode.removeChild(old);
			if (!oldProjectNode.hasChildren())
				TreeContentProvider.getProjectsRoot().removeChild(oldProjectNode);
		}
		addToProjectNode(extended);

		GroupNode group = getGroupNodes().remove(old);
		ITreeNode parent = old.getParent();
		if (parent != null)
			parent.removeChild(old);
		if (group != null) {
			getGroupNodes().put(extended, group);
			group.addChild(extended); // registry membership is by id, which was copied
		} else {
			TreeContentProvider.getManualRoot().addChild(extended);
		}
		if (extended.refreshKey())
			reindex(extended);
		keyIndex.put(extended.getKey(), extended);
		old.unbind();
		return extended;
	}

	private void rebind(TabNode tabNode, IEditorReference editorReference) {
		IProject oldProject = tabNode.getProject();
		tabNode.bind(editorReference); // may throw SplittedEditorTabNotAllowedException, node stays unbound
		getTabNodes().put(editorReference, tabNode);
		if (tabNode.getProject() != oldProject) {
			ProjectNode old = getProjectNodes().get(oldProject);
			if (old != null) {
				old.removeChild(tabNode);
				if (!old.hasChildren())
					TreeContentProvider.getProjectsRoot().removeChild(old);
			}
			addToProjectNode(tabNode);
		}
		if (tabNode.refreshKey())
			reindex(tabNode);
	}

	private void addToProjectNode(TabNode tabNode) {
		ProjectNode projectNode = getProjectNode(tabNode.getProject());
		projectNode.addChild(tabNode);
		if (!TreeContentProvider.getProjectsRoot().contains(projectNode)) {
			TreeContentProvider.getProjectsRoot().addChild(projectNode);
		}
	}

	private TabNode createTabNode(IEditorReference editorReference) throws PartInitException {
		TabNode tabNode = null;
		tabNode = getTabNodeFromExtension(editorReference);
		if (tabNode == null) {
			tabNode = new TabNode(editorReference);
		}
		updateTabNodeFromMemento(tabNode);
		getTabNodes().put(editorReference, tabNode);
		allTabNodes.add(tabNode);
		indexNode(tabNode);
		addToProjectNode(tabNode);
		return tabNode;
	}

	/**
	 * Startup: creates UNBOUND nodes for pinned tabs that were closed when the
	 * state was saved. Call after the nodes of the open editors were created.
	 */
	public void restoreClosedPinnedTabs() {
		for (PersistedTab p : memento.takeClosedPinnedTabs()) {
			try {
				if (keyIndex.containsKey(p.toKey()))
					continue;
				TabNode tabNode = new TabNode(p);
				restoreGroupMembership(tabNode);
				allTabNodes.add(tabNode);
				indexNode(tabNode);
				addToProjectNode(tabNode);
				if (tabNode.getParent() == null && !TreeContentProvider.getManualRoot().contains(tabNode))
					TreeContentProvider.getManualRoot().addChild(tabNode);
			} catch (Exception e) {
				Activator.log("Vertical Tabs: cannot restore closed pinned tab " + p.name, e);
			}
		}
	}

	/**
	 * Startup: recreates every persisted group (user created, drag created and
	 * legacy ones), also empty ones and those whose project is not open or whose
	 * editors are closed. Nothing is dropped here.
	 */
	public void restoreUserGroups() {
		for (GroupModel gm : memento.getPersistedGroups()) {
			if (groupNodeById.containsKey(gm.getId()))
				continue;
			try {
				restoreGroupNode(gm);
			} catch (Exception e) {
				Activator.log("Vertical Tabs: cannot restore group " + gm.getName(), e);
			}
		}
	}

	private GroupNode restoreGroupNode(GroupModel gm) {
		GroupNode groupNode = new GroupNode(gm.getName(), Icons.getIcon(Icons.ICON_FOLDER_OPEN));
		try {
			groupNode.setID(UUID.fromString(gm.getId()));
		} catch (IllegalArgumentException e) {
			// not a UUID: keep the generated node id, the registry uses the node id
		}
		String id = groupNode.getID().toString();
		// members are re-assigned one by one as their tabs appear
		GroupModel restored = new GroupModel(id, gm.getName(), gm.getProjectScope(), gm.getSortMode(),
				gm.isUserCreated(), gm.isExpanded(), gm.getOrder());
		restored.setAcceptsAnyProject(gm.isAcceptsAnyProject());
		groupRegistry.restoreGroup(restored);
		groupNode.setSortIndex(gm.getOrder());
		groupNode.setProjectScope(gm.getProjectScope());
		groupNode.setSortMode(gm.getSortMode());
		groupNode.setUserCreated(gm.isUserCreated());
		groupNodeById.put(gm.getId(), groupNode);
		groupNodeById.put(id, groupNode);
		TreeContentProvider.getManualRoot().addChild(groupNode);
		if (gm.isExpanded())
			TreeContentProvider.getExpandedGroups().add(groupNode);
		return groupNode;
	}

	private void ensureRegistered(GroupNode groupNode) {
		String id = idOf(groupNode);
		if (groupRegistry.findGroup(id) == null) {
			GroupModel unknown = new GroupModel(id, groupNode.getTitle(), groupNode.getProjectScope(),
					groupNode.getSortMode(), groupNode.isUserCreated(), false, groupNode.getSortIndex());
			unknown.setAcceptsAnyProject(!groupNode.isUserCreated() && groupNode.getProjectScope().isEmpty());
			groupRegistry.restoreGroup(unknown);
		}
		groupNodeById.put(id, groupNode);
	}

	private void updateTabNodeFromMemento(TabNode tabNode) {
		if (memento.isTabInMemento(tabNode)) {
			memento.updateTabFromMemento(tabNode);
			restoreGroupMembership(tabNode);
		}
	}

	private void restoreGroupMembership(TabNode tabNode) {
		GroupModel gm = memento.getPersistedGroupFor(tabNode);
		if (gm == null)
			return;
		GroupNode groupNode = groupNodeById.get(gm.getId());
		if (groupNode == null)
			groupNode = restoreGroupNode(gm);
		moveTabNodeToGroup(tabNode, groupNode);
	}

	// ------------------------------------------------------------------ user
	// groups

	/**
	 * Creates a user group for the given project ("" = tabs without project).
	 *
	 * @throws IllegalArgumentException blank or duplicate name in that project
	 */
	public GroupNode createUserGroup(String projectScope, String name) {
		GroupModel gm = groupRegistry.createGroup(projectScope, name);
		GroupNode groupNode = new GroupNode(gm.getName(), Icons.getIcon(Icons.ICON_FOLDER_OPEN));
		groupNode.setID(UUID.fromString(gm.getId()));
		groupNode.setProjectScope(gm.getProjectScope());
		groupNode.setSortMode(gm.getSortMode());
		groupNode.setUserCreated(true);
		groupNodeById.put(gm.getId(), groupNode);
		TreeContentProvider.getManualRoot().addChild(groupNode);
		TreeContentProvider.getExpandedGroups().add(groupNode);
		requestSave();
		return groupNode;
	}

	/** @throws IllegalArgumentException blank / duplicate name or unknown group */
	public void renameGroup(String groupId, String newName) {
		GroupModel gm = groupRegistry.renameGroup(groupId, newName);
		GroupNode node = groupNodeById.get(groupId);
		if (node != null)
			node.setTitle(gm.getName());
		requestSave();
	}

	/** Deletes the group; its tabs stay open/pinned and become ungrouped. Returns those tabs. */
	public List<TabNode> deleteGroup(String groupId) {
		List<TabNode> freed = new ArrayList<TabNode>();
		GroupNode node = groupNodeById.remove(groupId);
		List<String> members = groupRegistry.deleteGroup(groupId);
		for (TabNode tn : allTabNodes) {
			if (members.contains(idOf(tn))) {
				getGroupNodes().remove(tn);
				if (node != null)
					node.removeChild(tn);
				if (tn.getParent() == null)
					TreeContentProvider.getManualRoot().addChild(tn);
				freed.add(tn);
			}
		}
		if (node != null) {
			TreeContentProvider.getManualRoot().removeChild(node);
			TreeContentProvider.getExpandedGroups().remove(node);
		}
		requestSave();
		return freed;
	}

	public void setGroupSortMode(String groupId, GroupSortMode mode) {
		groupRegistry.setSortMode(groupId, mode);
		GroupNode node = groupNodeById.get(groupId);
		if (node != null)
			node.setSortMode(mode);
		requestSave();
	}

	public ProjectNode getProjectNode(IProject project) {
		if (getProjectNodes().containsKey(project))
			return getProjectNodes().get(project);

		ProjectNode projectNode = createProjectNode(project);
		return projectNode;

	}

	private ProjectNode createProjectNode(IProject project) {
		ProjectNode projectNode;
		try {
			projectNode = new ProjectNode(project);

		} catch (Exception e) {
			projectNode = new ProjectNode();
		}
		if (memento.isProjectInMemento(project)) {
			memento.updateProjectFromMemento(projectNode);
		} else {
			TreeContentProvider.getExpandedProjects().add(projectNode);
		}
		getProjectNodes().put(project, projectNode);
		TreeContentProvider.getProjectsRoot().addChild(projectNode);

		return projectNode;
	}

	/** Drag created group: bound to the project of the tab, MANUAL sorted, persistent like every group. */
	public GroupNode createGroupNode(TabNode tabNode) {
		GroupNode groupNode = new GroupNode(GroupNode.getNextGroupName(), Icons.getIcon(Icons.ICON_FOLDER_OPEN));
		// drag created groups are bound to the project scope of the tab they were created for
		groupRegistry.createDragGroup(idOf(groupNode), groupNode.getTitle(), tabNode.getProjectName(),
				groupNode.getSortIndex());
		groupNode.setProjectScope(tabNode.getProjectName());
		groupNode.setSortMode(GroupSortMode.MANUAL);
		groupNodeById.put(idOf(groupNode), groupNode);
		requestSave();
		TreeContentProvider.getManualRoot().addChild(groupNode);
		TreeContentProvider.getManualRoot().removeChild(tabNode);
		groupNode.addChild(tabNode);
		groupRegistry.assign(idOf(groupNode), idOf(tabNode), tabNode.getProjectName());

		getGroupNodes().put(tabNode, groupNode);
		return groupNode;

	}

	public GroupNode createGroupNode(String name, Integer sortIndex, String id) {
		GroupNode groupNode = new GroupNode(name, Icons.getIcon(Icons.ICON_FOLDER_OPEN));
		TreeContentProvider.getManualRoot().addChild(groupNode);
		groupNode.setID(UUID.fromString(id));
		groupNode.setSortIndex(sortIndex);
		ensureRegistered(groupNode);
		return groupNode;

	}

	public HashMap<IEditorReference, TabNode> getTabNodes() {
		return tabNodes;
	}

	public HashMap<IProject, ProjectNode> getProjectNodes() {
		return projectNodes;
	}

	public HashMap<TabNode, GroupNode> getGroupNodes() {
		return groupNodes;
	}

	public void dispose() {
		// uses the provider this factory was created with, never the (possibly already disposed) view;
		// not before the persisted state was restored, or it would be overwritten with a partial one
		saveNow();
	}

	/**
	 * Map of Nodes with Splitted Editor ClonnedNode/OriginalNode
	 */
	public HashMap<TabNode, TabNode> getSplitTabNodes() {
		return splitTabNodes;
	}

	public void setSplitTabNodes(HashMap<TabNode, TabNode> splitTabNodes) {
		this.splitTabNodes = splitTabNodes;
	}

	public void addEditorReferenceToNodesAndGroups(IEditorReference editorReference) {
		try {
			TabNode tabNode = getTabNode(editorReference);
			if (!TreeContentProvider.getManualRoot().contains(tabNode) && tabNode.getParent() == null)
				TreeContentProvider.getManualRoot().addChild(tabNode);
		} catch (PartInitException e) {
			e.printStackTrace();
		} catch (SplittedEditorTabNotAllowedException e) {

		}

	}

	public void removeSplittedEditorNodes() {
		if (!store.getBoolean(PreferenceConstants.SEPARATE_TABS_FOR_SPLITTED_EDITORS)) {
			Set<TabNode> keys = getSplitTabNodes().keySet();
			for (TabNode tn : keys.toArray(new TabNode[keys.size()])) {
				try {
					removeTabNode(tn);
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
			TreeContentProvider.refreshTree();
		}
	}

	public void AddSplittedEditorNodes() {
		if (store.getBoolean(PreferenceConstants.SEPARATE_TABS_FOR_SPLITTED_EDITORS)) {
			IEditorReference[] editorReferences = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage()
					.getEditorReferences();
			for (int i = 0; i < editorReferences.length; i++) {
				try {
					editorReferences[i].getEditor(false);
				} catch (Exception e) {
				}
				addEditorReferenceToNodesAndGroups(editorReferences[i]);
			}
			TreeContentProvider.refreshTree();
		}
	}

	private TabNode getTabNodeFromExtension(IEditorReference editorReference) {
		TabNode extendedTab = null;
		IConfigurationElement[] config = RegistryFactory.getRegistry()
				.getConfigurationElementsFor(ITabNodeExtension.TAB_NODE_EXTENSION_ID);
		try {
			for (IConfigurationElement ce : config) {
				final Object o = ce.createExecutableExtension("class");
				if (o instanceof ITabNodeExtension) {
					ITabNodeExtension tabNodeExtension = (ITabNodeExtension) o;
					return tabNodeExtension.createExtendedTabNode(editorReference);
//					ISafeRunnableWithResult runnable = new ISafeRunnableWithResult<TabNode>() {
//						@Override
//						public void handleException(Throwable er) {
//							System.out.println("Exception in client");
//						}
//
//						@Override
//						public TabNode runWithResult() throws Exception {
//
//							TabNode extendedTab = ((ITabNodeExtension) o).createExtendedTabNode(editorReference);
//							return extendedTab;
//
//						}
//					};
//
//					extendedTab = (TabNode) SafeRunner.run(runnable);
//					if (handled != null && handled == true) {
//						extendedTab = ((ITabNodeExtension) o).getExtendedTabNode();
//						return extendedTab;
//					}
				}
			}
		} catch (Exception ex) {
			System.out.println(ex.getMessage());
		}
		return extendedTab;
	}

}
