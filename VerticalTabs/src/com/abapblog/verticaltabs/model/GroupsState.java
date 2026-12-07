package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.List;

/** Everything {@link GroupsStateCodec} persists. */
public final class GroupsState {
	/** Current persistence format. 0 = legacy files without a FormatVersion attribute. */
	public static final int CURRENT_VERSION = 1;

	public int formatVersion = CURRENT_VERSION;
	public final List<GroupModel> groups = new ArrayList<GroupModel>();
	public final List<PersistedTab> tabs = new ArrayList<PersistedTab>();
}
