package com.abapblog.verticaltabs.tree.memento;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.ui.IMemento;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.INodeWithDescription;
import com.abapblog.verticaltabs.tree.nodes.ProjectNode;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

/**
 * Matches the persisted state (read once at startup) with live nodes. Old files
 * (no FormatVersion) are read as legacy: groups are not user created, unscoped
 * and MANUAL sorted.
 */
public class MementoConverter {
	private IMemento memento = new MementoReader().loadMemento();
	private GroupsState state = new GroupsState();
	private List<PersistedTab> pendingTabs = new ArrayList<PersistedTab>();
	private ArrayList<IMemento> projectsMemento = new ArrayList<IMemento>();
	private HashMap<String, String> tabIDGroupIDMap = new HashMap<String, String>();
	private HashMap<IProject, IMemento> projectMementoMap = new HashMap<IProject, IMemento>();
	private HashMap<TabNode, PersistedTab> tabsMementoMap = new HashMap<TabNode, PersistedTab>();
	private HashMap<String, GroupModel> groupsById = new HashMap<String, GroupModel>();
	private TreeContentProvider contentProvider;

	public MementoConverter(TreeContentProvider contentProvider) {
		this.contentProvider = contentProvider;
		readNodesMemento();
		mapTabsWithGroup();
		getAndMapProjects();
	}

	private void readNodesMemento() {
		IMemento mtreeNodes = null;
		try {
			IMemento mtcp = memento.getChild(MementoConstants.Types.TreeContentProvider);
			mtreeNodes = mtcp.getChild(MementoConstants.Types.TreeNodes);
		} catch (Exception e) {
			// no or broken file: empty state
		}
		try {
			state = GroupsStateCodec.read(mtreeNodes);
		} catch (Exception e) {
			state = new GroupsState();
			state.formatVersion = 0;
		}
		pendingTabs = new ArrayList<PersistedTab>(state.tabs);
		try {
			projectsMemento = new ArrayList<>(Arrays.asList(mtreeNodes.getChild(MementoConstants.Types.ProjectNodes)
					.getChildren(MementoConstants.Types.ProjectNode)));
		} catch (Exception e) {
			// no projects
		}
	}

	private void mapTabsWithGroup() {
		for (GroupModel g : state.groups) {
			groupsById.put(g.getId(), g);
			for (String tabId : g.getMembers()) {
				tabIDGroupIDMap.put(tabId, g.getId());
			}
		}
	}

	private void getAndMapProjects() {
		IWorkspaceRoot workspaceRoot = ResourcesPlugin.getWorkspace().getRoot();
		IProject[] projects = workspaceRoot.getProjects();
		for (int i = 0; i < projects.length; i++) {
			IProject project = projects[i];
			if (project.isOpen()) {
				for (IMemento pm : projectsMemento) {
					String name = pm.getString(MementoConstants.Keys.NodeName);
					if (name == null)
						continue;
					if (name.equals("Not linked") && projectMementoMap.get(null) == null) {
						projectMementoMap.put(null, pm);
					}
					if (name.equals(project.getName())) {
						projectMementoMap.put(project, pm);
						continue;
					}
				}
			}
		}
	}

	public void updateProjectFromMemento(ProjectNode pn) {
		IMemento pm = projectMementoMap.get(pn.getProject());
		if (pm != null) {
			try {
				Integer sortIndex = pm.getInteger(MementoConstants.Keys.NodeSortIndex);
				pn.setSortIndex(sortIndex);
			} catch (Exception e) {

			}
			try {
				Boolean expanded = pm.getBoolean(MementoConstants.Keys.NodeExpanded);
				if (expanded)
					contentProvider.getExpandedProjects().add(pn);
			} catch (Exception e) {

			}

		}
	}

	public Boolean isProjectInMemento(IProject project) {
		return projectMementoMap.containsKey(project);

	}

	private static String clean(String s) {
		return s != null && s.startsWith("*") ? s.substring(1) : (s == null ? "" : s);
	}

	/** Finds (and consumes) the persisted tab matching name + path + project + editor id. */
	public Boolean isTabInMemento(TabNode tabNode) {
		PersistedTab found = null;
		// identity first: same key (editor, project, path/title, instance)
		for (PersistedTab tm : pendingTabs) {
			if (tm.toKey().equals(tabNode.getKey())) {
				found = tm;
				break;
			}
		}
		// then the old rule: name + path + project + editor id
		for (PersistedTab tm : found != null ? new ArrayList<PersistedTab>() : pendingTabs) {
			if (clean(tm.name).equals(clean(tabNode.getOriginalTitle())) && tm.path.equals(tabNode.getPath())
					&& tm.project.equals(tabNode.getProjectName()) && tm.editorId.equals(tabNode.getEditorId())) {
				found = tm;
				break;
			}
		}
		if (found == null)
			return false;
		tabsMementoMap.put(tabNode, found);
		pendingTabs.remove(found);
		return true;
	}

	public void updateTabFromMemento(TabNode tabNode) {
		PersistedTab tm = tabsMementoMap.get(tabNode);
		if (tm == null)
			return;
		if (tm.sortIndex >= 0)
			tabNode.setSortIndex(tm.sortIndex);
		try {
			tabNode.setID(java.util.UUID.fromString(tm.id));
		} catch (Exception e) {
			// keep generated id
		}
		if (tm.pinned)
			tabNode.pin();
		if (!tm.manualTitle.isEmpty())
			tabNode.setManualTitle(tm.manualTitle);
		tabNode.setLastAccessTime(tm.lastAccess);
		if (!tm.description.isEmpty() && tabNode instanceof INodeWithDescription) {
			((INodeWithDescription) tabNode).setObjectDescription(tm.description);
		}
	}

	/**
	 * Pinned tabs of the file that were not matched by an open editor (they were
	 * closed at last shutdown). Consumes them. Tabs without an editor id cannot be
	 * reopened and are skipped.
	 */
	public List<PersistedTab> takeClosedPinnedTabs() {
		List<PersistedTab> out = new ArrayList<PersistedTab>();
		for (Iterator<PersistedTab> it = pendingTabs.iterator(); it.hasNext();) {
			PersistedTab t = it.next();
			if ((t.pinned || t.closedPinned) && !t.editorId.isEmpty()) {
				out.add(t);
				it.remove();
			}
		}
		return out;
	}

	public Boolean isTabInGroup(TabNode tabNode) {
		return tabIDGroupIDMap.containsKey(tabNode.getID().toString());
	}

	/** Persisted group (snapshot incl. persisted member ids) of the tab, or null. */
	public GroupModel getPersistedGroupFor(TabNode tabNode) {
		String gid = tabIDGroupIDMap.get(tabNode.getID().toString());
		return gid == null ? null : groupsById.get(gid);
	}

	/** All persisted groups. */
	public List<GroupModel> getPersistedGroups() {
		return new ArrayList<GroupModel>(state.groups);
	}

	public Map<String, GroupModel> getPersistedGroupsById() {
		return groupsById;
	}

}
