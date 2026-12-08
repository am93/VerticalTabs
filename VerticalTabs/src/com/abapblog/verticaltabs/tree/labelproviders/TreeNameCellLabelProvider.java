package com.abapblog.verticaltabs.tree.labelproviders;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.viewers.StyledCellLabelProvider;
import org.eclipse.jface.viewers.StyledString;
import org.eclipse.jface.viewers.StyledString.Styler;
import org.eclipse.jface.viewers.ViewerCell;
import org.eclipse.swt.widgets.Event;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.model.ReopenSupport;
import com.abapblog.verticaltabs.model.TabQualifiers;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.tree.Columns;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.INodeWithDescription;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.ProjectNode;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

public class TreeNameCellLabelProvider extends StyledCellLabelProvider {

	public TreeNameCellLabelProvider() {
	}

	@Override
	public void dispose() {
		super.dispose();
	}

	@Override
	protected void erase(Event event, Object element) {
		super.erase(event, element);
	}

	@Override
	public void update(ViewerCell cell) {
		Object element = cell.getElement();
		if (element instanceof ITreeNode) {
			ITreeNode node = (ITreeNode) element;
			StyledString styledString = new StyledString(node.getTitle());
			addCounters(node, styledString);
			addSplitInfo(node, styledString);
			addQualifier(node, styledString);
			addDescription(node, styledString);
			cell.setText(styledString.toString());
			cell.setStyleRanges(styledString.getStyleRanges());
			try {
				cell.setImage(node.getImage());
			} catch (Exception e) {
				System.out.println(e.getLocalizedMessage());
			}
		}

		super.update(cell);

	}

	private void addSplitInfo(ITreeNode node, StyledString styledString) {
		if (node instanceof TabNode) {
			TabNode tn = (TabNode) node;
			if (!tn.getSplitTag().equals(""))
				styledString.append(" (" + tn.getSplitTagDisplayName() + ")", StyledString.QUALIFIER_STYLER);
		}

	}

	// cache of the qualifiers; valid as long as the signature of all tab names/locations is unchanged
	private Map<String, String> qualifiers = Collections.emptyMap();
	private int qualifiersSignature = 0;
	private boolean qualifiersValid = false;

	/** Muted " - location" after tabs whose displayed name is not unique (name only, sorting is not affected). */
	private void addQualifier(ITreeNode node, StyledString styledString) {
		if (!(node instanceof TabNode))
			return;
		try {
			if (!Activator.getDefault().getPreferenceStore().getBoolean(PreferenceConstants.SHOW_TAB_QUALIFIERS))
				return;
			String q = currentQualifiers().get(node.getID().toString());
			if (q != null && !q.isEmpty())
				styledString.append(" \u2013 " + q, StyledString.QUALIFIER_STYLER);
		} catch (Exception e) {
			// the qualifier is optional, never break the label
		}
	}

	private Map<String, String> currentQualifiers() {
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		if (nf == null)
			return Collections.emptyMap();
		List<TabNode> tabs = nf.getAllTabNodes();
		int sig = tabs.size();
		for (TabNode t : tabs)
			sig = 31 * sig + (t.getID().hashCode() ^ t.getTitle().hashCode() * 17 ^ t.getPath().hashCode() * 7
					^ t.getProjectName().hashCode());
		if (!qualifiersValid || sig != qualifiersSignature) {
			List<TabQualifiers.Item> items = new ArrayList<TabQualifiers.Item>(tabs.size());
			for (TabNode t : tabs)
				items.add(new TabQualifiers.Item(t.getID().toString(), t.getTitle(), t.getProjectName(), t.getPath()));
			qualifiers = TabQualifiers.compute(items);
			qualifiersSignature = sig;
			qualifiersValid = true;
		}
		return qualifiers;
	}

	private void addCounters(ITreeNode node, StyledString styledString) {
		if (node instanceof GroupNode || node instanceof ProjectNode)
			styledString.append(" (" + node.getChildren().length + ")", StyledString.DECORATIONS_STYLER);
	}

	private void addDescription(ITreeNode node, StyledString styledString) {
		if (node instanceof INodeWithDescription && Columns.isNameDescriptionVisible()) {
			INodeWithDescription tn = (INodeWithDescription) node;
			if (!tn.getObjectDescription().equals("")) {
				Styler styler = new ItalicStyler();
				styledString.append(" " + tn.getObjectDescription(), styler);
			}
		}
	}

	@Override
	protected void measure(Event event, Object element) {
		super.measure(event, element);
	}

	@Override
	public String getToolTipText(Object element) {
		if (element instanceof TabNode) {
			TabNode node = (TabNode) element;
			if (node.getEditorReference() == null)
				return ReopenSupport.tooltip(node.getStatus(), node.isPinned(), node.canReopen())
						+ (node.getPath().isEmpty() ? "" : "\n" + node.getPath());
			return node.getDisplayTooltip(); // never read from a disposed reference
		}
		if (element instanceof ITreeNode) {
			ITreeNode node = (ITreeNode) element;
			return node.getTooltip();
		}
		return "";
	}

}
