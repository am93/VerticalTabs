package com.abapblog.verticaltabs.model;

/**
 * Pure helpers of the project / location resolution chain of a tab (the SWT and
 * workbench free part). The chain itself (file input, adapters) lives in TabNode;
 * it only collects the candidates and lets this class choose.
 */
public final class ScopeResolver {
	private ScopeResolver() {
	}

	/**
	 * First non-blank candidate, in the order given (file input project, IProject
	 * adapter, IResource/IFile adapter project). Never null; "" means no project.
	 */
	public static String firstNonBlank(String... candidates) {
		if (candidates != null) {
			for (String c : candidates) {
				if (c != null && !c.trim().isEmpty()) {
					return c;
				}
			}
		}
		return "";
	}
}
