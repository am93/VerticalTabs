package com.abapblog.verticaltabs.handlers;

import java.util.Arrays;
import java.util.List;

import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;

public final class CloseEditor {

	/**
	 * Closes an editor on behalf of the Vertical Tabs view. Its row is then not
	 * kept as a closed row (unless pinned), unlike editors closed from the editor
	 * area.
	 *
	 * @return false if the user cancelled (e.g. the save prompt); the tab is then left untouched
	 */
	public static boolean closeEditor(IEditorReference editorReference) {
		IWorkbenchWindow workbenchWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		IWorkbenchPage page = workbenchWindow.getActivePage();
		List<IEditorReference> refs = Arrays.asList(editorReference);
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		if (nf != null)
			nf.markClosingFromView(refs);
		try {
			boolean closed = page.closeEditors(new IEditorReference[] { editorReference }, true);
			if (closed)
				TreeContentProvider.removeClosedTab(editorReference);
			return closed;
		} finally {
			if (nf != null)
				nf.unmarkClosingFromView(refs);
		}
	}

	/** @return false if the user cancelled; nothing is removed from the tree then */
	public static boolean closeEditors(IEditorReference[] editorReferences) {
		IWorkbenchWindow workbenchWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		IWorkbenchPage page = workbenchWindow.getActivePage();
		List<IEditorReference> refs = Arrays.asList(editorReferences);
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		if (nf != null)
			nf.markClosingFromView(refs);
		try {
			boolean closed = page.closeEditors(editorReferences, true);
			if (closed) {
				for (IEditorReference er : editorReferences)
					TreeContentProvider.removeClosedTab(er); // while still marked: not kept as closed rows
				TreeContentProvider.removeClosedTabs();
			}
			return closed;
		} finally {
			if (nf != null)
				nf.unmarkClosingFromView(refs);
		}
	}

}
