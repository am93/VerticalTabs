package com.abapblog.verticaltabs.model;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

/**
 * Decides whether a location may be shown in the embedded Release Notes browser
 * or restored from a persisted editor input: only content inside the Release
 * Notes bundle (file: inside its directory, bundleentry:/bundleresource: of that
 * bundle) is allowed. Never http(s), ftp, javascript, UNC or any other scheme.
 * Pure logic, no SWT, no network, no workbench.
 */
public final class LocalContentPolicy {
	private LocalContentPolicy() {
	}

	/**
	 * @param location   URL string to check
	 * @param bundleRoot directory of the (directory shaped) bundle, null if unknown
	 * @param bundleId   OSGi bundle id of the Release Notes bundle, -1 if unknown
	 */
	public static boolean isAllowed(String location, File bundleRoot, long bundleId) {
		if (location == null || location.isEmpty() || location.length() > 4096)
			return false;
		for (int i = 0; i < location.length(); i++) {
			if (Character.isISOControl(location.charAt(i)))
				return false;
		}
		URI uri;
		try {
			uri = new URI(location);
		} catch (URISyntaxException e) {
			return false;
		}
		String scheme = uri.getScheme();
		if (scheme == null)
			return false;
		scheme = scheme.toLowerCase(java.util.Locale.ROOT);
		if (scheme.equals("file"))
			return isInside(uri, bundleRoot);
		if (scheme.equals("bundleentry") || scheme.equals("bundleresource")) {
			String host = uri.getHost() != null ? uri.getHost() : uri.getAuthority();
			String path = uri.getPath();
			return bundleId >= 0 && host != null && host.startsWith(bundleId + ".") && path != null
					&& !hasDotDot(path);
		}
		return false;
	}

	private static boolean isInside(URI uri, File root) {
		if (root == null)
			return false;
		String auth = uri.getAuthority();
		if (auth != null && !auth.isEmpty())
			return false; // file://host/share (UNC)
		try {
			File f = new File(uri.getPath()).getCanonicalFile();
			File r = root.getCanonicalFile();
			return f.getPath().startsWith(r.getPath() + File.separator);
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	private static boolean hasDotDot(String path) {
		for (String seg : path.split("/", -1)) {
			if (seg.equals(".."))
				return true;
		}
		return false;
	}
}
