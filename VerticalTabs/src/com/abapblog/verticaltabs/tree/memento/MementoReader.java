package com.abapblog.verticaltabs.tree.memento;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.XMLMemento;
import org.eclipse.ui.internal.IWorkbenchConstants;

import com.abapblog.verticaltabs.Activator;

public class MementoReader extends MementoOperations {

	/** The persisted state (falls back to the backup copy); an empty memento if there is none. Failures are logged. */
	public IMemento loadMemento() {
		try {
			XMLMemento loaded = getStore().load();
			if (loaded != null)
				return loaded;
		} catch (Exception e) {
			Activator.log("Vertical Tabs: loading the state failed", e);
		}
		return XMLMemento.createWriteRoot(IWorkbenchConstants.TAG_VIEW_STATE);
	}

}
