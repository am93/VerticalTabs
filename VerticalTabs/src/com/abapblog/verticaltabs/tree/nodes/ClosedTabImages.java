package com.abapblog.verticaltabs.tree.nodes;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.swt.graphics.Image;

/**
 * Own copies of the title images of editors, keyed by editor id (bounded by the
 * number of editor types). A closed row must not depend on the image of the
 * closed editor, which is disposed together with the editor and would make the
 * row paint empty. Owned by the registry, which is disposed with the display.
 */
final class ClosedTabImages {
	private static ImageRegistry registry;

	private ClosedTabImages() {
	}

	private static String registryKey(String editorId) {
		return "closed:" + editorId;
	}

	/** Remembers a copy of the image of this editor type (first one wins). Never throws. */
	static synchronized void remember(String editorId, Image image) {
		try {
			if (editorId == null || editorId.isEmpty() || image == null || image.isDisposed())
				return;
			if (registry == null)
				registry = new ImageRegistry();
			String key = registryKey(editorId);
			if (registry.getDescriptor(key) == null)
				registry.put(key, ImageDescriptor.createFromImageData(image.getImageData()));
		} catch (Throwable t) {
			// the copy is optional, the row then shows the placeholder icon
		}
	}

	/** The remembered copy or null. */
	static synchronized Image get(String editorId) {
		try {
			if (registry == null || editorId == null)
				return null;
			return registry.get(registryKey(editorId));
		} catch (Throwable t) {
			return null;
		}
	}
}
