package com.abapblog.verticaltabs.handlers;

import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.abapblog.verticaltabs.tree.TreeContentProvider;

public final class CloseEditor {

	/** @return false if the user cancelled (e.g. the save prompt); the tab is then left untouched */
	public static boolean closeEditor(IEditorReference editorReference) {
		IWorkbenchWindow workbenchWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		IWorkbenchPage page = workbenchWindow.getActivePage();
		boolean closed = page.closeEditors(new IEditorReference[] { editorReference }, true);
		if (closed)
			TreeContentProvider.removeClosedTab(editorReference);
		return closed;
	}

	/** @return false if the user cancelled; nothing is removed from the tree then */
	public static boolean closeEditors(IEditorReference[] editorReferences) {
		IWorkbenchWindow workbenchWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		IWorkbenchPage page = workbenchWindow.getActivePage();
		boolean closed = page.closeEditors(editorReferences, true);
		if (closed)
			TreeContentProvider.removeClosedTabs();
		return closed;
	}

}
