
package com.abapblog.verticaltabs.tree.memento;

import java.io.File;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.model.StateFileStore;

public abstract class MementoOperations {
	private static final String FILE_NAME = "contentProviderMemento.xml";
	private static StateFileStore store;

	/**
	 * The state file store. The location is resolved once per session, so reading
	 * and writing always use the same file: the plug-in state location of the
	 * workspace (-data); if that is not available or not writable, a directory in
	 * the user home (logged).
	 */
	protected static synchronized StateFileStore getStore() {
		if (store == null) {
			store = new StateFileStore(new File(resolveStateDirectory(), FILE_NAME), Activator::log);
			Activator.log("Vertical Tabs: state file is " + store.getFile(), null);
		}
		return store;
	}

	private static File resolveStateDirectory() {
		try {
			File dir = Activator.getDefault().getStateLocation().toFile();
			if ((dir.isDirectory() || dir.mkdirs()) && dir.canWrite())
				return dir;
			Activator.log("Vertical Tabs: state location " + dir + " is not writable", null);
		} catch (Exception e) {
			Activator.log("Vertical Tabs: no plug-in state location (workspace without -data?)", e);
		}
		File fallback = new File(new File(System.getProperty("user.home", "."), ".verticaltabs"), "state");
		try {
			StateFileStore.createPrivateDirectories(fallback);
			StateFileStore.restrictToOwner(fallback.toPath());
			StateFileStore.restrictToOwner(fallback.getParentFile().toPath());
		} catch (Exception e) {
			Activator.log("Vertical Tabs: cannot create private state directory " + fallback, e);
			fallback.mkdirs();
		}
		return fallback;
	}

	protected File getMementoFile() {
		return getStore().getFile();
	}

}