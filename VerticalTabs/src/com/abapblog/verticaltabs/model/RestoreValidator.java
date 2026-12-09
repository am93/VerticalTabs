package com.abapblog.verticaltabs.model;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import org.eclipse.ui.IMemento;

/**
 * Validation of persisted (untrusted) state before it is used to reopen a tab.
 * Pure logic: no SWT, no workbench, no file system access. Checks that need the
 * running workbench (is the editor id registered, does the element factory
 * exist) are done by the caller; this class supplies the syntax and deny-list
 * part of them.
 */
public final class RestoreValidator {
	private RestoreValidator() {
	}

	/** Editor ids that hand the file to an external program; never restored from persisted state. */
	public static final Set<String> BLOCKED_EDITOR_IDS = unmodifiable(
			"org.eclipse.ui.systemExternalEditor", "org.eclipse.ui.systemInPlaceEditor");

	public static final int MAX_PATH_LENGTH = 4096;
	public static final int MAX_ID_LENGTH = 256;
	public static final int MAX_STATE_NODES = 256;
	public static final int MAX_STATE_DEPTH = 16;
	public static final int MAX_STATE_CHARS = 64 * 1024;

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9_.$\\-]+");
	private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.\\-]+:.*", Pattern.DOTALL);
	private static final Pattern DRIVE = Pattern.compile("^[A-Za-z]:[\\\\/].*", Pattern.DOTALL);

	private static Set<String> unmodifiable(String... v) {
		return java.util.Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(v)));
	}

	/**
	 * A path that may be kept from persisted state: no NUL/control characters,
	 * not UNC ("\\\\host", "//host"), no ".." segment, no URI scheme ("file:",
	 * "http:", ...), bounded length. Empty is valid (no path). Does not require
	 * the path to be absolute (workspace paths and old files exist).
	 */
	public static boolean isSafePath(String path) {
		if (path == null)
			return false;
		if (path.isEmpty())
			return true;
		if (path.length() > MAX_PATH_LENGTH)
			return false;
		for (int i = 0; i < path.length(); i++) {
			if (Character.isISOControl(path.charAt(i)))
				return false;
		}
		if (path.startsWith("\\\\") || path.startsWith("//") || path.startsWith("\\/") || path.startsWith("/\\"))
			return false;
		if (SCHEME.matcher(path).matches())
			return false;
		for (String seg : path.split("[\\\\/]", -1)) {
			if (seg.equals(".."))
				return false;
		}
		return true;
	}

	/** A safe, non-empty, absolute local path ("/x", "C:\x" or "C:/x"); the only kind that is stat-ed or opened. */
	public static boolean isSafeAbsoluteLocalPath(String path) {
		if (path == null || path.isEmpty() || !isSafePath(path))
			return false;
		return path.charAt(0) == '/' || DRIVE.matcher(path).matches();
	}

	/** Syntax of an editor/factory id (reverse DNS like). Empty is not valid. */
	public static boolean isWellFormedId(String id) {
		return id != null && !id.isEmpty() && id.length() <= MAX_ID_LENGTH && ID.matcher(id).matches();
	}

	/** True for ids of external / system editors. */
	public static boolean isBlockedEditorId(String id) {
		if (id == null)
			return false;
		for (String b : BLOCKED_EDITOR_IDS) {
			if (b.equalsIgnoreCase(id))
				return true;
		}
		return false;
	}

	/** Editor id usable for a restore, apart from the registry lookup the caller must still do. Empty is not valid. */
	public static boolean isAcceptableEditorId(String id) {
		return isWellFormedId(id) && !isBlockedEditorId(id);
	}

	/** Strict boolean: only "true"/"false" (any case) are accepted, everything else is false. */
	public static boolean parseBoolean(String s) {
		return s != null && s.trim().equalsIgnoreCase("true");
	}

	/** True if the memento tree stays within the node, depth and text size limits. */
	public static boolean isStateBounded(IMemento state) {
		if (state == null)
			return false;
		int[] budget = { MAX_STATE_NODES, MAX_STATE_CHARS };
		return walk(state, 0, budget);
	}

	private static boolean walk(IMemento m, int depth, int[] budget) {
		if (depth > MAX_STATE_DEPTH || --budget[0] < 0)
			return false;
		String text = m.getTextData();
		if (text != null && (budget[1] -= text.length()) < 0)
			return false;
		for (String key : m.getAttributeKeys()) {
			String v = m.getString(key);
			budget[1] -= key.length() + (v == null ? 0 : v.length());
			if (budget[1] < 0)
				return false;
		}
		for (IMemento c : m.getChildren()) {
			if (!walk(c, depth + 1, budget))
				return false;
		}
		return true;
	}
}
