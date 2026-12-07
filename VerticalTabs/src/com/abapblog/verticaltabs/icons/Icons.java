package com.abapblog.verticaltabs.icons;

import java.net.URL;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.swt.graphics.Image;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.abapblog.verticaltabs.model.TabStatus;

public class Icons {
	public static final String ICON_PROJECT = "project_open.gif";
	public static final String ICON_FOLDER_OPEN = "folder_open.gif";
	public static final String ICON_FOLDER_CLOSED = "folder_closed.gif";
	public static final String ICON_CLOSE_TAB = "notification-close.png";
	public static final String ICON_PIN_TAB = "pin_view.png";
	public static final String ICON_STATUS_DIRTY = "status_dirty.png";
	public static final String ICON_STATUS_OPEN = "status_open.png";
	public static final String ICON_STATUS_CLOSED_PINNED = "status_closed_pinned.png";
	private static final ImageRegistry registry = new ImageRegistry();

	public static Image getIcon(String iconName) {
		return registry.get(iconName);
	}

	/** Icon of a tab status: amber square (dirty), green circle (open), grey pin (closed, pinned). */
	public static Image forStatus(TabStatus status) {
		if (status == null)
			return null;
		switch (status) {
		case OPEN_DIRTY:
			return getIcon(ICON_STATUS_DIRTY);
		case OPEN_CLEAN:
			return getIcon(ICON_STATUS_OPEN);
		case CLOSED_PINNED:
			return getIcon(ICON_STATUS_CLOSED_PINNED);
		default:
			return null;
		}
	}

	public Icons() {
		if (isRegistryEmpty()) {
			registerIcons();
		}
	}

	private boolean isRegistryEmpty() {
		return registry.get(ICON_PROJECT) == null;
	}

	private void registerIcons() {
		registry.put(ICON_PROJECT, getImageDescriptor(ICON_PROJECT));
		registry.put(ICON_FOLDER_OPEN, getImageDescriptor(ICON_FOLDER_OPEN));
		registry.put(ICON_FOLDER_CLOSED, getImageDescriptor(ICON_FOLDER_CLOSED));
		registry.put(ICON_CLOSE_TAB, getImageDescriptor(ICON_CLOSE_TAB));
		registry.put(ICON_PIN_TAB, getImageDescriptor(ICON_PIN_TAB));
		registry.put(ICON_STATUS_DIRTY, getImageDescriptor(ICON_STATUS_DIRTY));
		registry.put(ICON_STATUS_OPEN, getImageDescriptor(ICON_STATUS_OPEN));
		registry.put(ICON_STATUS_CLOSED_PINNED, getImageDescriptor(ICON_STATUS_CLOSED_PINNED));
	}

	private ImageDescriptor getImageDescriptor(String iconName) {
		Bundle bundle = FrameworkUtil.getBundle(getClass());
		URL url = FileLocator.find(bundle, new Path("icons/" + iconName), null);
		return ImageDescriptor.createFromURL(url);
	}

}
