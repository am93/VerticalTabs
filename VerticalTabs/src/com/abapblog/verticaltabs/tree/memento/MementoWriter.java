package com.abapblog.verticaltabs.tree.memento;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.XMLMemento;
import org.eclipse.ui.internal.IWorkbenchConstants;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.INodeWithDescription;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.ProjectNode;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

public class MementoWriter extends MementoOperations {
	private NodesFactory nodesFactory;
	private TreeContentProvider contentProvider;

	public MementoWriter(NodesFactory nodesFactory, TreeContentProvider contentProvider) {
		this.nodesFactory = nodesFactory;
		this.contentProvider = contentProvider;
	}

	private void saveMementoToFile(XMLMemento memento) throws IOException {
		writeAtomically(memento, getMementoFile());
	}

	/** Writes to a temp file next to the target and renames it over the target. */
	public static void writeAtomically(XMLMemento memento, File target) throws IOException {
		File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
		try (FileOutputStream out = new FileOutputStream(tmp);
				OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
			memento.save(writer);
			writer.flush();
			out.getFD().sync(); // data is on disk before the rename makes it the state file
		}
		try {
			Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
					StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Snapshot of everything the codec persists (tabs incl. closed pinned ones, groups incl. empty user groups). */
	public GroupsState buildState() {
		GroupsState state = new GroupsState();
		List<TabNode> sortedTabs = new ArrayList<TabNode>(nodesFactory.getAllTabNodes());
		Collections.sort(sortedTabs);
		int i = 0;
		for (TabNode tn : sortedTabs) {
			PersistedTab t = new PersistedTab();
			t.id = tn.getID().toString();
			t.name = tn.getOriginalTitle();
			t.manualTitle = tn.getManualTitle();
			t.editorId = tn.getEditorId();
			t.project = tn.getProjectName();
			t.path = tn.getPath();
			t.keyInstance = tn.getKey().getInstance();
			t.sortIndex = i;
			t.pinned = tn.isPinned();
			t.closedPinned = !tn.isBound();
			t.lastAccess = tn.getLastAccessTime();
			if (tn.isPinned() && tn.hasRestoreData()) {
				t.factoryId = tn.getFactoryId();
				t.factoryState = tn.getFactoryState();
			}
			String description = null;
			if (tn instanceof INodeWithDescription) {
				description = ((INodeWithDescription) tn).getObjectDescription();
			}
			if ((description == null || description.isEmpty()) && !tn.getPersistedDescription().isEmpty()) {
				description = tn.getPersistedDescription(); // closed (unbound) or plain node
			}
			t.description = description;
			state.tabs.add(t);
			i++;
		}
		List<GroupModel> groups = new ArrayList<GroupModel>(nodesFactory.getGroupRegistry().getAllGroups());
		final NodesFactory nf = nodesFactory;
		Collections.sort(groups, new java.util.Comparator<GroupModel>() {
			@Override
			public int compare(GroupModel a, GroupModel b) {
				GroupNode na = nf.findGroupNode(a.getId());
				GroupNode nb = nf.findGroupNode(b.getId());
				int ia = na == null ? a.getOrder() : na.getSortIndex();
				int ib = nb == null ? b.getOrder() : nb.getSortIndex();
				return Integer.compare(ia, ib);
			}
		});
		int g = 0;
		for (GroupModel gm : groups) {
			GroupNode node = nodesFactory.findGroupNode(gm.getId());
			gm.setOrder(g++);
			gm.setExpanded(node != null && contentProvider.getExpandedGroups().contains(node));
			if (node != null) {
				gm.setName(node.getTitle());
			}
			state.groups.add(gm);
		}
		return state;
	}

	private void saveProjectNodes(IMemento treeNodesMememento) {
		IMemento projectNodesMememento = treeNodesMememento.createChild(MementoConstants.Types.ProjectNodes,
				MementoConstants.Ids.ProjectNodes);

		Collection<ProjectNode> pnMementos = nodesFactory.getProjectNodes().values();
		List<ProjectNode> sortedList = new ArrayList<ProjectNode>(pnMementos);
		Collections.sort(sortedList);
		int i = 0;
		for (ProjectNode pn : sortedList) {
			IMemento projectNodeMememento = projectNodesMememento.createChild(MementoConstants.Types.ProjectNode,
					pn.getID().toString());
			projectNodeMememento.putString(MementoConstants.Keys.NodeName, pn.getTitle());
			projectNodeMememento.putString(MementoConstants.Keys.NodeProject, pn.getProjectName());
			projectNodeMememento.putString(MementoConstants.Keys.NodePath, pn.getPath());
			projectNodeMememento.putInteger(MementoConstants.Keys.NodeSortIndex, i);
			projectNodeMememento.putBoolean(MementoConstants.Keys.NodeExpanded,
					contentProvider.getExpandedProjects().contains(pn));
			i++;
		}
	}

	public void saveState() throws IOException {

		XMLMemento memento = XMLMemento.createWriteRoot(IWorkbenchConstants.TAG_VIEW_STATE);
		IMemento contentProviderMemento = memento.createChild(MementoConstants.Types.TreeContentProvider,
				MementoConstants.Ids.TreeContentProvider);
		IMemento treeNodesMememento = contentProviderMemento.createChild(MementoConstants.Types.TreeNodes,
				MementoConstants.Ids.TreeNodes);
		GroupsStateCodec.write(treeNodesMememento, buildState());
		saveProjectNodes(treeNodesMememento);

		saveMementoToFile(memento);

	}

}
