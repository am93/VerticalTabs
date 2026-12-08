package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Everything {@link GroupsStateCodec} persists. */
public final class GroupsState {
	/** Current persistence format. 0 = legacy files without a FormatVersion attribute. */
	public static final int CURRENT_VERSION = 1;

	public int formatVersion = CURRENT_VERSION;
	public final List<GroupModel> groups = new ArrayList<GroupModel>();
	public final List<PersistedTab> tabs = new ArrayList<PersistedTab>();

	/**
	 * The groups to recreate at startup: every persisted group, whatever its kind
	 * (user created, drag created, legacy), whether it is empty, whether its
	 * editors are closed and whether its project is currently open. Only entries
	 * without id and duplicates of an id are skipped.
	 */
	public List<GroupModel> groupsToRestore() {
		List<GroupModel> out = new ArrayList<GroupModel>();
		Set<String> seen = new HashSet<String>();
		for (GroupModel g : groups) {
			if (g.getId() != null && !g.getId().isEmpty() && seen.add(g.getId()))
				out.add(g);
		}
		return out;
	}
}
