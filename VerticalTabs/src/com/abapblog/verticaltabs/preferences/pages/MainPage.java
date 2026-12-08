package com.abapblog.verticaltabs.preferences.pages;

import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.RadioGroupFieldEditor;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.preferences.TabNavigation;
import com.abapblog.verticaltabs.tree.TreeContentProvider;

public class MainPage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {
	private final IPreferenceStore store;
	public static final String ID = "com.abapblog.verticalTabs.preferences.MainPage";

	public MainPage() {
		super(GRID);
		this.store = Activator.getDefault().getPreferenceStore();
		setPreferenceStore(this.store);
		setDescription("Settings for Vertical Tabs plugin");
	}

	@Override
	public void init(IWorkbench workbench) {
		// TODO Auto-generated method stub

	}

	@Override
	protected void createFieldEditors() {
		addField(new BooleanFieldEditor(PreferenceConstants.SEPARATE_TABS_FOR_SPLITTED_EDITORS,
				"&Show separate tabs for splitted editors", getFieldEditorParent()));
		addField(new RadioGroupFieldEditor(PreferenceConstants.TAB_NAVIGATION, "Navigation to linked TAB by", 1,
				TabNavigation.toNamesAndKeys(), getFieldEditorParent(), true));

		addField(new BooleanFieldEditor(PreferenceConstants.SELECT_ACTIVE_TAB_IN_TREE,
				"&Select active tab in tree and expand its parent", getFieldEditorParent()));
		addField(new BooleanFieldEditor(PreferenceConstants.SHOW_TAB_QUALIFIERS,
				"Show &qualifier for tabs with identical names", getFieldEditorParent()));
		addField(new BooleanFieldEditor(PreferenceConstants.KEEP_EDITOR_CLOSED_TABS,
				"&Keep tabs closed from the editor area in the list", getFieldEditorParent()));

	}

	@Override
	protected void performApply() {
		super.performApply();
		TreeContentProvider.getNodesFactory().removeSplittedEditorNodes();
		TreeContentProvider.getNodesFactory().AddSplittedEditorNodes();
		dropClosedRowsIfNotKept();
		refreshLabels();
	}

	/** Switching "keep closed tabs" off drops the closed, unpinned rows kept so far. */
	private void dropClosedRowsIfNotKept() {
		if (!store.getBoolean(PreferenceConstants.KEEP_EDITOR_CLOSED_TABS))
			TreeContentProvider.getNodesFactory().removeUnpinnedClosedNodes();
	}

//Apply&Close
	@Override
	public boolean performOk() {
		final Boolean ApplyClose = super.performOk();
		TreeContentProvider.getNodesFactory().removeSplittedEditorNodes();
		TreeContentProvider.getNodesFactory().AddSplittedEditorNodes();
		dropClosedRowsIfNotKept();
		refreshLabels();
		return ApplyClose;
	}

	/** The tab qualifier preference changes the name column. */
	private void refreshLabels() {
		try {
			TreeContentProvider.refreshTree();
		} catch (Exception e) {
			// view not open
		}
	}
}
