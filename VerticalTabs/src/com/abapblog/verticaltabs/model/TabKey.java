package com.abapblog.verticaltabs.model;

import java.util.Objects;

/**
 * Identity of a logical tab across close / reopen: editor id + project scope +
 * normalized location (workspace path or file path/URI). An optional instance
 * suffix distinguishes split clones of the same input.
 */
public final class TabKey {
	private final String editorId;
	private final String scope;
	private final String location;
	private final String instance;

	private TabKey(String editorId, String scope, String location, String instance) {
		this.editorId = norm(editorId);
		this.scope = norm(scope);
		this.location = normLocation(location);
		this.instance = norm(instance);
	}

	public static TabKey of(String editorId, String projectName, String location) {
		return new TabKey(editorId, projectName, location, "");
	}

	public static TabKey of(String editorId, String projectName, String location, String instance) {
		return new TabKey(editorId, projectName, location, instance);
	}

	private static String norm(String s) {
		return s == null ? "" : s.trim();
	}

	private static String normLocation(String s) {
		return norm(s).replace('\\', '/');
	}

	public String getEditorId() {
		return editorId;
	}

	/** Project name, "" if none. */
	public String getScope() {
		return scope;
	}

	public String getLocation() {
		return location;
	}

	/** Split/clone suffix, "" for ordinary tabs. */
	public String getInstance() {
		return instance;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof TabKey)) {
			return false;
		}
		TabKey k = (TabKey) o;
		return editorId.equals(k.editorId) && scope.equals(k.scope) && location.equals(k.location)
				&& instance.equals(k.instance);
	}

	@Override
	public int hashCode() {
		return Objects.hash(editorId, scope, location, instance);
	}

	@Override
	public String toString() {
		return editorId + "|" + scope + "|" + location + (instance.isEmpty() ? "" : "|" + instance);
	}
}
