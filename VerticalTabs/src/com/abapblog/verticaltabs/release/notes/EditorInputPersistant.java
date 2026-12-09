package com.abapblog.verticaltabs.release.notes;

import java.io.File;
import java.net.URL;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.Platform;
import org.eclipse.ui.IElementFactory;
import org.eclipse.ui.IMemento;
import org.osgi.framework.Bundle;

import com.abapblog.verticaltabs.model.LocalContentPolicy;

public class EditorInputPersistant implements IElementFactory {
	public static final String RELEASE_NOTES_PLUGIN = "com.abapblog.verticaltabs.release.notes.content";

	/**
	 * Restores only URLs that point into the Release Notes bundle (html pages);
	 * anything else in the persisted memento (http, ftp, other files, UNC...) yields null.
	 */
	@Override
	public IAdaptable createElement(IMemento memento) {
		if (memento == null) {
			return null;
		}
		String path = memento.getString("path");
		if (path == null || path.isEmpty()) {
			return null;
		}
		try {
			Bundle bundle = Platform.getBundle(RELEASE_NOTES_PLUGIN);
			if (bundle == null) {
				return null;
			}
			File root = null;
			try {
				root = FileLocator.getBundleFile(bundle);
			} catch (Exception e) {
				// leave null: file URLs are then rejected
			}
			if (!path.toLowerCase(java.util.Locale.ROOT).endsWith(".html")
					|| !LocalContentPolicy.isAllowed(path, root, bundle.getBundleId())) {
				return null;
			}
			return new EditorInput(new URL(path));
		} catch (Exception e) {
			return null;
		}
	}

	public static String getFactoryId() {
		return "com.abapblog.verticaltabs.release.notes.EditorInputPersistant";
	}

}
