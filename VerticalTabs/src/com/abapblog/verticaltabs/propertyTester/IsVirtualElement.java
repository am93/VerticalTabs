package com.abapblog.verticaltabs.propertyTester;

import java.io.File;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.jface.viewers.IStructuredSelection;

import com.abapblog.verticaltabs.tree.nodes.TabNode;
import com.abapblog.verticaltabs.views.VTView;

/**
 * True if a selected tab has a real file on disk (not a virtual resource), also
 * for closed pinned tabs without an editor.
 */
public class IsVirtualElement extends PropertyTester {

	@Override
	public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
		try {
			IStructuredSelection selection = (IStructuredSelection) VTView.getTreeViewer().getSelection();
			for (Object selectedNode : selection) {
				if (selectedNode instanceof TabNode) {
					File file = ((TabNode) selectedNode).getLocalFile();
					if (file != null)
						return true;
				}
			}
		} catch (Exception e) {
			// view not available: not testable
		}
		return false;
	}
}
