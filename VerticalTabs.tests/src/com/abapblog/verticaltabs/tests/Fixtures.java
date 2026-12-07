package com.abapblog.verticaltabs.tests;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.WorkbenchException;
import org.eclipse.ui.XMLMemento;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabKey;

/** Shared helpers; SWT / workbench free. */
final class Fixtures {
	private Fixtures() {
	}

	static TabKey key(String project, String file) {
		return TabKey.of("org.eclipse.ui.DefaultTextEditor", project, "/" + project + "/" + file);
	}

	static TabEntry entry(String name, String id, long access, Long modified, int manual) {
		return new TabEntry(name, TabKey.of("ed", "P", "/P/" + id), id, access, modified, manual);
	}

	static PersistedTab tab(String id, String name, String project, String path, boolean pinned, boolean closed) {
		PersistedTab t = new PersistedTab();
		t.id = id;
		t.name = name;
		t.editorId = "org.eclipse.ui.DefaultTextEditor";
		t.project = project;
		t.path = path;
		t.pinned = pinned;
		t.closedPinned = closed;
		return t;
	}

	static GroupsState stateOf(GroupRegistry reg, List<PersistedTab> tabs) {
		GroupsState s = new GroupsState();
		s.groups.addAll(reg.getAllGroups());
		s.tabs.addAll(tabs);
		return s;
	}

	/** Writes the state to an XML string, exactly like a save to disk. */
	static String toXml(GroupsState state) throws IOException {
		XMLMemento root = XMLMemento.createWriteRoot("TreeNodes");
		GroupsStateCodec.write(root, state);
		StringWriter w = new StringWriter();
		root.save(w);
		return w.toString();
	}

	static IMemento parse(String xml) throws WorkbenchException {
		return XMLMemento.createReadRoot(new StringReader(xml));
	}

	static GroupsState roundTrip(GroupsState state) throws IOException, WorkbenchException {
		return GroupsStateCodec.read(parse(toXml(state)));
	}

	static GroupRegistry rebuild(GroupsState state) {
		GroupRegistry r = new GroupRegistry();
		for (GroupModel g : state.groups) {
			r.restoreGroup(g);
		}
		return r;
	}

	static List<String> ids(List<TabEntry> l) {
		List<String> out = new ArrayList<String>();
		for (TabEntry e : l) {
			out.add(e.getId());
		}
		return out;
	}
}
