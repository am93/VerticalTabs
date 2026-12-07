package com.abapblog.verticaltabs.tree.labelproviders;

import org.eclipse.jface.viewers.StyledCellLabelProvider;
import org.eclipse.jface.viewers.ViewerCell;

import com.abapblog.verticaltabs.icons.Icons;
import com.abapblog.verticaltabs.model.TabStatus;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

/**
 * Narrow column showing the {@link TabStatus} of a tab as an icon. Group and
 * project nodes show nothing.
 */
public class TreeStatusCellLabelProvider extends StyledCellLabelProvider {

	@Override
	public void update(ViewerCell cell) {
		Object element = cell.getElement();
		if (element instanceof TabNode) {
			cell.setImage(Icons.forStatus(((TabNode) element).getStatus()));
		} else {
			cell.setImage(null);
		}
		cell.setText("");
		super.update(cell);
	}

	@Override
	public String getToolTipText(Object element) {
		if (element instanceof TabNode) {
			TabNode node = (TabNode) element;
			TabStatus status = node.getStatus();
			String tip = status.tooltip();
			if (node.isPinned() && status != TabStatus.CLOSED_PINNED)
				tip += " - pinned";
			return tip;
		}
		return null;
	}
}
