package com.abapblog.verticaltabs.release.notes;

import java.io.File;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.osgi.framework.Bundle;

import com.abapblog.verticaltabs.model.LocalContentPolicy;

/**
 * Keeps the Release Notes browser on local, bundled content: navigation to
 * anything else (http, https, ftp, javascript, files outside the bundle, ...)
 * is cancelled. Nothing is ever handed to an external browser.
 */
public class ReleaseNotesLocationListener extends LocationAdapter {
	private Browser browser;

	public ReleaseNotesLocationListener(Browser browser) {
		this.browser = browser;
	}

	@Override
	public void changing(LocationEvent event) {
		String location = event.location;
		try {
			if (location == null || "about:blank".equals(location)) {
				return;
			}
			Bundle bundle = Platform.getBundle(EditorInputPersistant.RELEASE_NOTES_PLUGIN);
			if (bundle == null) {
				event.doit = false;
				return;
			}
			File root = null;
			try {
				root = FileLocator.getBundleFile(bundle);
			} catch (Exception e) {
				// leave null
			}
			if (location.startsWith("file:")) {
				URL url = new URL(location);
				Pattern pattern = Pattern.compile(".*/RELEASENOTESHTML.*(/html/.*.html).*");
				Matcher matcher = pattern.matcher(url.getPath());
				if (matcher.find()) {
					event.doit = false;
					URL local = FileLocator.find(bundle, new Path(matcher.group(1)), null);
					if (local != null) {
						local = FileLocator.toFileURL(local);
						if (LocalContentPolicy.isAllowed(local.toString(), root, bundle.getBundleId())) {
							browser.setUrl(local.toString());
						}
					}
					return;
				}
			}
			if (!LocalContentPolicy.isAllowed(location, root, bundle.getBundleId())) {
				event.doit = false;
			}
		} catch (Exception exception) {
			event.doit = false;
		}
	}
}
