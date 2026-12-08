package com.abapblog.verticaltabs.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure lifecycle state machine for tabs, keyed by {@link TabKey}. Rules: an
 * unpinned close removes the entry; a pinned close keeps it as
 * {@link TabStatus#CLOSED_PINNED}; reopening a key reuses the existing entry, so
 * repeated close/reopen never creates duplicates.
 */
public final class TabStateTracker {
	private static final class State {
		boolean open;
		boolean dirty;
		boolean pinned;
		long lastAccess;
	}

	private final Map<TabKey, State> states = new LinkedHashMap<TabKey, State>();

	/** @return true if a new entry was created, false if an existing (closed pinned) entry was reused */
	public boolean onOpened(TabKey key) {
		State s = states.get(key);
		boolean created = s == null;
		if (created) {
			s = new State();
			states.put(key, s);
		}
		s.open = true;
		return created;
	}

	public void onDirtyChanged(TabKey key, boolean dirty) {
		State s = states.get(key);
		if (s != null && s.open) {
			s.dirty = dirty;
		}
	}

	public void setPinned(TabKey key, boolean pinned) {
		State s = states.get(key);
		if (s != null) {
			if (!pinned && !s.open) {
				// A closed tab that is not pinned has no status (TabStatus.compute would throw): drop it.
				states.remove(key);
				return;
			}
			s.pinned = pinned;
		}
	}

	/**
	 * Closes the tab. {@code pinned} is the pinned flag at close time and is
	 * stored.
	 *
	 * @return true if the entry was removed (unpinned), false if it is kept as
	 *         CLOSED_PINNED
	 */
	public boolean onClosed(TabKey key, boolean pinned) {
		return onClosed(key, pinned, false);
	}

	/**
	 * Closes the tab. An unpinned tab is kept as {@link TabStatus#CLOSED_PINNED} (closed icon) if
	 * {@code keepClosed} (closed from the editor area, preference on), see
	 * {@link ClosedTabPolicy#keepWhenClosed(boolean, boolean, boolean)}.
	 *
	 * @return true if the entry was removed, false if it is kept as a closed row
	 */
	public boolean onClosed(TabKey key, boolean pinned, boolean keepClosed) {
		State s = states.get(key);
		if (!pinned && !keepClosed) {
			states.remove(key);
			return true;
		}
		if (s == null) {
			s = new State();
			states.put(key, s);
		}
		s.open = false;
		s.dirty = false;
		s.pinned = pinned;
		return false;
	}

	/** "Remove from list": drops a closed, unpinned entry; open and pinned entries are untouched. */
	public boolean removeClosed(TabKey key) {
		State s = states.get(key);
		if (s != null && ClosedTabPolicy.isRemovableClosed(s.open, s.pinned)) {
			states.remove(key);
			return true;
		}
		return false;
	}

	/** "Remove all closed tabs": drops every closed, unpinned entry; returns how many. */
	public int removeAllClosedUnpinned() {
		int n = 0;
		java.util.Iterator<State> it = states.values().iterator();
		while (it.hasNext()) {
			State s = it.next();
			if (ClosedTabPolicy.isRemovableClosed(s.open, s.pinned)) {
				it.remove();
				n++;
			}
		}
		return n;
	}

	/** Entries written to the state file (open and pinned ones); closed unpinned entries are session only. */
	public int persistedCount() {
		int n = 0;
		for (State s : states.values()) {
			if (ClosedTabPolicy.isPersisted(s.open, s.pinned))
				n++;
		}
		return n;
	}

	public void onActivated(TabKey key, long now) {
		State s = states.get(key);
		if (s != null) {
			s.lastAccess = now;
		}
	}

	/** Status of the entry or null if not tracked. */
	public TabStatus computeStatus(TabKey key) {
		State s = states.get(key);
		return s == null ? null : TabStatus.computeKeepingClosed(s.open, s.dirty, s.pinned);
	}

	public long getLastAccess(TabKey key) {
		State s = states.get(key);
		return s == null ? 0L : s.lastAccess;
	}

	public boolean contains(TabKey key) {
		return states.containsKey(key);
	}

	public int size() {
		return states.size();
	}

	public Map<TabKey, TabStatus> snapshot() {
		Map<TabKey, TabStatus> out = new LinkedHashMap<TabKey, TabStatus>();
		for (Map.Entry<TabKey, State> e : states.entrySet()) {
			out.put(e.getKey(), TabStatus.computeKeepingClosed(e.getValue().open, e.getValue().dirty, e.getValue().pinned));
		}
		return Collections.unmodifiableMap(out);
	}
}
