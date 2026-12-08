package com.abapblog.verticaltabs.model;

import java.util.function.BooleanSupplier;

/**
 * Pure logic of the delayed ("coalesced") state save: many change requests lead
 * to one save after a short delay, but the pending save can be flushed
 * synchronously (shutdown, view dispose), so a delayed timer that dies with the
 * process never loses the last changes. Nothing is saved before
 * {@link #enable()} (restore of the persisted state still running).
 * <p>
 * The delay itself is provided by a {@link Scheduler}; when it fires it must call
 * {@link #flush()} on the thread that may touch the model (UI thread).
 */
public final class CoalescedSaver {

	/** Delivers a delayed call of {@link CoalescedSaver#flush()}. */
	public interface Scheduler {
		/** (Re)starts the timer; a previously started one is replaced. */
		void schedule(long delayMillis);

		void cancel();
	}

	private final BooleanSupplier save;
	private final Scheduler scheduler;
	private final long delayMillis;
	private volatile boolean enabled;
	private volatile boolean dirty;

	/**
	 * @param save runs the actual save; returns false if it failed (the request then stays pending)
	 */
	public CoalescedSaver(BooleanSupplier save, Scheduler scheduler, long delayMillis) {
		this.save = save;
		this.scheduler = scheduler;
		this.delayMillis = delayMillis;
	}

	/** The persisted state is fully restored: saving is allowed from now on. */
	public void enable() {
		enabled = true;
	}

	public boolean isEnabled() {
		return enabled;
	}

	/** True if a change was requested that is not saved yet. */
	public boolean isDirty() {
		return dirty;
	}

	/** Remembers that the state changed and (re)starts the timer. Ignored until enabled. */
	public void request() {
		if (!enabled)
			return;
		dirty = true;
		scheduler.cancel();
		scheduler.schedule(delayMillis);
	}

	/** Saves now if a change is pending. Used by the timer and on shutdown. */
	public void flush() {
		if (!enabled || !dirty)
			return;
		scheduler.cancel();
		runSave();
	}

	/** Saves now, whether or not a change is pending (view dispose, shutdown). Ignored until enabled. */
	public void saveNow() {
		if (!enabled)
			return;
		scheduler.cancel();
		runSave();
	}

	private void runSave() {
		dirty = false;
		boolean ok;
		try {
			ok = save.getAsBoolean();
		} catch (RuntimeException e) {
			ok = false;
		}
		if (!ok)
			dirty = true;
	}
}
