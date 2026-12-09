package com.abapblog.verticaltabs.model;

import org.eclipse.ui.IMemento;

import com.abapblog.verticaltabs.tree.memento.MementoConstants;

/**
 * Reads/writes {@link GroupsState} from/to the "TreeNodes" memento of the
 * existing file format (TabNodes/TabNode, GroupNodes/GroupNode/GroupNodeChild),
 * extended with optional version 1 keys. Only IMemento is used, so
 * XMLMemento.createReadRoot/createWriteRoot work in plain tests. Project nodes
 * are not handled here.
 */
public final class GroupsStateCodec {
	private GroupsStateCodec() {
	}

	public static void write(IMemento treeNodes, GroupsState state) {
		treeNodes.putInteger(MementoConstants.Keys.FormatVersion, GroupsState.CURRENT_VERSION);
		IMemento tabs = treeNodes.createChild(MementoConstants.Types.TabNodes, MementoConstants.Ids.TabNodes);
		for (PersistedTab t : state.tabs) {
			IMemento m = tabs.createChild(MementoConstants.Types.TabNode, t.id);
			m.putString(MementoConstants.Keys.NodeName, nz(t.name));
			m.putString(MementoConstants.Keys.NodeManualName, nz(t.manualTitle));
			m.putString(MementoConstants.Keys.NodeEditorId, nz(t.editorId));
			m.putString(MementoConstants.Keys.NodeProject, nz(t.project));
			m.putString(MementoConstants.Keys.NodePath, nz(t.path));
			m.putInteger(MementoConstants.Keys.NodeSortIndex, t.sortIndex);
			m.putBoolean(MementoConstants.Keys.NodeExpanded, false);
			m.putBoolean(MementoConstants.Keys.NodePinned, t.pinned);
			m.putBoolean(MementoConstants.Keys.NodeClosedPinned, t.closedPinned);
			m.putString(MementoConstants.Keys.NodeLastAccess, Long.toString(t.lastAccess));
			m.putString(MementoConstants.Keys.NodeKeyInstance, nz(t.keyInstance));
			if (t.description != null) {
				m.putString(MementoConstants.Keys.NodeDescription, t.description);
			}
			if (t.hasRestoreData()) {
				m.putString(MementoConstants.Keys.NodeFactoryId, t.factoryId);
				m.createChild(MementoConstants.Types.FactoryState).putMemento(t.factoryState);
			}
		}
		IMemento groups = treeNodes.createChild(MementoConstants.Types.GroupNodes, MementoConstants.Ids.GroupNodes);
		for (GroupModel g : state.groups) {
			IMemento m = groups.createChild(MementoConstants.Types.GroupNode, g.getId());
			m.putString(MementoConstants.Keys.NodeName, g.getName());
			m.putInteger(MementoConstants.Keys.NodeSortIndex, g.getOrder());
			m.putBoolean(MementoConstants.Keys.NodeExpanded, g.isExpanded());
			m.putString(MementoConstants.Keys.NodeProjectScope, g.getProjectScope());
			m.putString(MementoConstants.Keys.NodeSortMode, g.getSortMode().name());
			m.putBoolean(MementoConstants.Keys.NodeUserCreated, g.isUserCreated());
			m.putBoolean(MementoConstants.Keys.NodeAcceptsAnyProject, g.isAcceptsAnyProject());
			for (String tabId : g.getMembers()) {
				m.createChild(MementoConstants.Types.GroupNodeChild, tabId);
			}
		}
	}

	/** Never throws for missing/garbled keys; a null memento yields an empty legacy state. */
	public static GroupsState read(IMemento treeNodes) {
		GroupsState state = new GroupsState();
		state.formatVersion = 0;
		if (treeNodes == null) {
			return state;
		}
		Integer version = treeNodes.getInteger(MementoConstants.Keys.FormatVersion);
		state.formatVersion = version == null ? 0 : version.intValue();

		IMemento tabs = treeNodes.getChild(MementoConstants.Types.TabNodes);
		if (tabs != null) {
			for (IMemento m : tabs.getChildren(MementoConstants.Types.TabNode)) {
				PersistedTab t = new PersistedTab();
				t.id = nz(m.getID());
				t.name = nz(m.getString(MementoConstants.Keys.NodeName));
				t.manualTitle = nz(m.getString(MementoConstants.Keys.NodeManualName));
				t.editorId = nz(m.getString(MementoConstants.Keys.NodeEditorId));
				if (!RestoreValidator.isAcceptableEditorId(t.editorId)) {
					t.editorId = ""; // cannot be reopened, see ClosedPinned handling
				}
				t.project = nz(m.getString(MementoConstants.Keys.NodeProject));
				t.path = nz(m.getString(MementoConstants.Keys.NodePath));
				if (!RestoreValidator.isSafePath(t.path)) {
					continue; // UNC, "..", control chars or URI scheme: never restored
				}
				t.keyInstance = nz(m.getString(MementoConstants.Keys.NodeKeyInstance));
				t.description = nz(m.getString(MementoConstants.Keys.NodeDescription));
				t.pinned = RestoreValidator.parseBoolean(m.getString(MementoConstants.Keys.NodePinned));
				t.closedPinned = RestoreValidator.parseBoolean(m.getString(MementoConstants.Keys.NodeClosedPinned));
				t.lastAccess = parseLong(m.getString(MementoConstants.Keys.NodeLastAccess));
				Integer idx = m.getInteger(MementoConstants.Keys.NodeSortIndex);
				t.sortIndex = idx == null ? -1 : idx.intValue();
				// optional, absent in older files: no restore data
				String factoryId = nz(m.getString(MementoConstants.Keys.NodeFactoryId));
				IMemento factoryState = m.getChild(MementoConstants.Types.FactoryState);
				if (RestoreValidator.isWellFormedId(factoryId) && RestoreValidator.isStateBounded(factoryState)) {
					t.factoryId = factoryId;
					t.factoryState = factoryState;
				}
				state.tabs.add(t);
			}
		}
		IMemento groups = treeNodes.getChild(MementoConstants.Types.GroupNodes);
		if (groups != null) {
			int fallbackOrder = 0;
			for (IMemento m : groups.getChildren(MementoConstants.Types.GroupNode)) {
				boolean userCreated = bool(m.getBoolean(MementoConstants.Keys.NodeUserCreated));
				String mode = m.getString(MementoConstants.Keys.NodeSortMode);
				GroupSortMode sortMode;
				if (mode == null || mode.isEmpty()) {
					// Legacy groups keep their manual look, new ones default to NAME.
					sortMode = (state.formatVersion < 1 || !userCreated) ? GroupSortMode.MANUAL : GroupSortMode.DEFAULT;
				} else {
					sortMode = GroupSortMode.fromString(mode);
				}
				Integer order = m.getInteger(MementoConstants.Keys.NodeSortIndex);
				GroupModel g = new GroupModel(m.getID(), nz(m.getString(MementoConstants.Keys.NodeName)),
						nz(m.getString(MementoConstants.Keys.NodeProjectScope)), sortMode, userCreated,
						bool(m.getBoolean(MementoConstants.Keys.NodeExpanded)),
						order == null ? fallbackOrder : order.intValue());
				Boolean acceptsAny = m.getBoolean(MementoConstants.Keys.NodeAcceptsAnyProject);
				// no flag: only groups of an old-format file (no FormatVersion) accept any project
				g.setAcceptsAnyProject(acceptsAny != null ? acceptsAny.booleanValue()
						: (state.formatVersion < 1 && !userCreated));
				fallbackOrder++;
				for (IMemento c : m.getChildren(MementoConstants.Types.GroupNodeChild)) {
					g.addMember(c.getID());
				}
				if (g.getId() != null && !g.getId().isEmpty()) {
					state.groups.add(g);
				}
			}
		}
		return state;
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static boolean bool(Boolean b) {
		return b != null && b.booleanValue();
	}

	private static long parseLong(String s) {
		if (s == null || s.isEmpty()) {
			return 0L;
		}
		try {
			return Long.parseLong(s.trim());
		} catch (NumberFormatException e) {
			return 0L;
		}
	}
}
