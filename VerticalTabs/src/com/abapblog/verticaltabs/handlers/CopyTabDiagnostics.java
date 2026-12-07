package com.abapblog.verticaltabs.handlers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.IProduct;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IPersistableElement;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.model.DiagnosticsReport;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.TabNode;

/**
 * "Copy Tab Diagnostics": copies a plain text report about the selected tabs (or
 * all tabs) to the clipboard, to help to troubleshoot editors that do not behave
 * like workspace file editors. Contains no file contents and no editor state.
 */
public class CopyTabDiagnostics extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Display display = Display.getCurrent();
		if (display == null)
			display = Display.getDefault();
		List<TabNode> tabs = GroupActions.tabsOf(GroupActions.selectedNodes());
		if (tabs.isEmpty()) {
			NodesFactory nf = TreeContentProvider.getNodesFactory();
			if (nf != null)
				tabs = nf.getAllTabNodes();
		}
		String report = build(tabs);
		Clipboard clipboard = new Clipboard(display);
		try {
			clipboard.setContents(new Object[] { report }, new Transfer[] { TextTransfer.getInstance() });
		} finally {
			clipboard.dispose();
		}
		MessageDialog.openInformation(GroupActions.shell(), "Copy Tab Diagnostics",
				"Diagnostics of " + tabs.size() + " tab(s) were copied to the clipboard.");
		return null;
	}

	static String build(List<TabNode> tabs) {
		Map<String, String> header = new LinkedHashMap<String, String>();
		try {
			header.put("Plugin version", Activator.getDefault().getBundle().getVersion().toString());
		} catch (Exception e) {
			header.put("Plugin version", "unknown");
		}
		header.put("Eclipse build id", String.valueOf(System.getProperty("eclipse.buildId")));
		try {
			IProduct product = Platform.getProduct();
			header.put("Product", product == null ? "unknown" : product.getName() + " (" + product.getId() + ")");
		} catch (Exception e) {
			header.put("Product", "unknown");
		}
		header.put("Java", System.getProperty("java.version"));
		header.put("OS", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
		List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
		for (TabNode t : tabs) {
			try {
				rows.add(describe(t));
			} catch (Throwable e) {
				Map<String, String> m = new LinkedHashMap<String, String>();
				m.put("Title", String.valueOf(t.getTitle()));
				m.put("Error", e.toString());
				rows.add(m);
			}
		}
		return DiagnosticsReport.format(header, rows);
	}

	private static <T> T adapt(Object o, Class<T> type) {
		try {
			return Adapters.adapt(o, type);
		} catch (Throwable t) {
			return null;
		}
	}

	private static String resourcePath(IResource r) {
		return r == null ? "no" : "yes (" + r.getClass().getName() + ", path=" + r.getFullPath() + ", project="
				+ (r.getProject() == null ? "" : r.getProject().getName()) + ")";
	}

	private static Map<String, String> describe(TabNode t) {
		Map<String, String> m = new LinkedHashMap<String, String>();
		IEditorReference er = t.getEditorReference();
		IEditorInput in = t.getCurrentInput();
		m.put("Title", t.getTitle());
		m.put("Original title", t.getOriginalTitle());
		String tip = "";
		try {
			tip = er != null ? er.getTitleToolTip() : t.getTooltip();
		} catch (Exception e) {
			// not available
		}
		m.put("Tooltip", tip);
		m.put("Editor id", t.getEditorId());
		m.put("Editor input class", in == null ? "(none)" : in.getClass().getName());
		IProject p = adapt(in, IProject.class);
		m.put("Adapter IProject", p == null ? "no" : "yes (" + p.getName() + ")");
		m.put("Adapter IResource", resourcePath(adapt(in, IResource.class)));
		IFile f = adapt(in, IFile.class);
		m.put("Adapter IFile", resourcePath(f));
		m.put("Resolved scope (project)", t.getProjectName().isEmpty() ? "(none)" : t.getProjectName());
		m.put("Path", t.getPath());
		m.put("Tab key", t.getKey().toString());
		m.put("Dirty", String.valueOf(t.isDirty()));
		m.put("Status", t.getStatus().name());
		m.put("Pinned", String.valueOf(t.isPinned()));
		m.put("Bound to open editor", String.valueOf(t.isBound()));
		String persistable = "no";
		try {
			IPersistableElement pe = in == null ? null : in.getPersistable();
			if (pe != null)
				persistable = "yes (factory id=" + pe.getFactoryId() + ")";
		} catch (Throwable e) {
			persistable = "error (" + e + ")";
		}
		m.put("Persistable", persistable);
		m.put("Saved restore data", t.hasRestoreData() ? "yes (factory id=" + t.getFactoryId() + ")" : "no");
		m.put("Expected to reopen", String.valueOf(t.canReopen()));
		return m;
	}
}
