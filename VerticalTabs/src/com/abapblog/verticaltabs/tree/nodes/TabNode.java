package com.abapblog.verticaltabs.tree.nodes;

import java.io.File;
import java.util.UUID;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Status;
import org.eclipse.e4.ui.model.application.ui.MElementContainer;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.model.application.ui.basic.impl.CompositePartImpl;
import org.eclipse.e4.ui.model.application.ui.basic.impl.PartImpl;
import org.eclipse.e4.ui.model.application.ui.basic.impl.PartSashContainerImpl;
import org.eclipse.e4.ui.workbench.IPresentationEngine;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.IPropertyListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartConstants;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.FileStoreEditorInput;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.internal.WorkbenchPartReference;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.model.TabStatus;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.tree.TreeContentProvider;

public class TabNode extends TreeNode implements IPropertyListener, Comparable<TabNode> {
	public static final int SPLIT_INDEX_NONE = -1;
	public static final int SPLIT_INDEX_PARENT = 0;
	public static final int SPLIT_INDEX_CLONED = 1;
	private static final String KEY_CLONED_FROM = "Cloned From";
	private static final String KEY_EDITOR_REFERENCE = "org.eclipse.ui.IWorkbenchPartReference";
	private IEditorReference editorReference;
	private IProject project;
	private boolean pinned = false;
	private static Integer biggestIndex = Integer.valueOf(9999);
	private String manualTitle = "";
	private String originalTitle = "";
	private String splitTag = "";
	private boolean archived = false;
	private int splitIndex = SPLIT_INDEX_NONE;
	private IEditorReference clonedFrom = null;
	private IMemento[] closedMementos;
	private final static IPreferenceStore store = Activator.getDefault().getPreferenceStore();
	private MElementContainer parentContainer;
	private MPart editorPart;
	/** Editor id, kept so it is available while the node is unbound. */
	private String editorId = "";
	private TabKey key;
	private long lastAccessTime = 0L;
	/** Input of the editor at the time it was closed (pinned, unbound nodes). */
	private IEditorInput closedInput;
	/** Object description kept for nodes that have no description of their own (unbound / plain nodes). */
	private String persistedDescription = "";

	public TabNode(IEditorReference editorReference) {
		super(editorReference.getTitle(), editorReference.getTitleImage(), editorReference.getTitleToolTip());
		this.setEditorReference(editorReference);
		this.editorId = editorReference.getId();
		editorReference.addPropertyListener(this);
		try {
			setProjectAndPath(editorReference);
			setSortIndex(getNextSortIndex());
			setOriginalTitle(editorReference.getTitle());
			setSplitOfEdior(editorReference);
			addUIParts();
			this.key = computeKey();
		} catch (RuntimeException e) {
			// e.g. SplittedEditorTabNotAllowedException: do not leave a listener behind (mirrors bind())
			try {
				editorReference.removePropertyListener(this);
			} catch (Exception ignore) {
				// part reference already disposed
			}
			throw e;
		}
	}

	/**
	 * Creates an UNBOUND (closed, pinned) node from persisted data. It has no
	 * editor reference until {@link #bind(IEditorReference)} is called.
	 */
	public TabNode(PersistedTab persisted) {
		super(persisted.cleanName(), placeholderImage(), persisted.path);
		this.editorId = persisted.editorId == null ? "" : persisted.editorId;
		setProjectName(persisted.project);
		setPath(persisted.path);
		resolveWorkspaceProject(persisted.project);
		this.originalTitle = persisted.cleanName();
		String mt = persisted.manualTitle == null ? "" : persisted.manualTitle;
		this.manualTitle = mt.startsWith("*") ? mt.substring(1) : mt;
		this.pinned = true;
		this.lastAccessTime = persisted.lastAccess;
		this.persistedDescription = persisted.description == null ? "" : persisted.description;
		if (persisted.keyInstance != null && persisted.keyInstance.startsWith("split:")) {
			this.splitTag = persisted.keyInstance.substring("split:".length());
			this.splitIndex = SPLIT_INDEX_CLONED;
		}
		try {
			if (persisted.id != null && !persisted.id.isEmpty())
				setID(UUID.fromString(persisted.id));
		} catch (IllegalArgumentException e) {
			// keep generated id
		}
		setSortIndex(persisted.sortIndex >= 0 ? Integer.valueOf(persisted.sortIndex) : getNextSortIndex());
		this.key = computeKey();
	}

	private static Image placeholderImage() {
		try {
			return PlatformUI.getWorkbench().getSharedImages().getImage(ISharedImages.IMG_OBJ_FILE);
		} catch (Throwable t) {
			return null;
		}
	}

	private void resolveWorkspaceProject(String name) {
		try {
			if (name != null && !name.isEmpty()) {
				IProject p = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
				if (p.exists())
					setProject(p);
			}
		} catch (Exception e) {
			// not in workspace
		}
	}

	private static void log(String message, Throwable t) {
		try {
			Activator.getDefault().getLog().log(new Status(IStatus.WARNING, Activator.PLUGIN_ID, message, t));
		} catch (Throwable ignore) {
			// logging must never break the UI
		}
	}

	// ------------------------------------------------------------------ key /
	// status / binding

	private static String stripStar(String t) {
		return t != null && t.startsWith("*") ? t.substring(1) : (t == null ? "" : t);
	}

	private TabKey computeKey() {
		// getPath() resolves the path lazily from the editor input, exactly like keyFor()
		String p = getPath();
		String loc = p == null || p.isEmpty() ? "title:" + stripStar(originalTitle) : p;
		String instance = splitIndex == SPLIT_INDEX_CLONED ? "split:" + splitTag : "";
		return TabKey.of(editorId, getProjectName(), loc, instance);
	}

	/**
	 * Key of an editor reference as a not-split tab (used to find an unbound node
	 * to rebind). Best effort; never throws.
	 */
	public static TabKey keyFor(IEditorReference er) {
		String project = "";
		String path = "";
		try {
			IEditorInput in = er.getEditorInput();
			if (in instanceof IFileEditorInput) {
				IFile f = ((IFileEditorInput) in).getFile();
				project = f.getProject().getName();
				if (f.getFullPath() != null)
					path = f.getFullPath().toString();
			} else {
				IProject p = in.getAdapter(IProject.class);
				if (p != null)
					project = p.getName();
				if (in instanceof FileStoreEditorInput)
					path = new File(((FileStoreEditorInput) in).getURI()).getAbsolutePath();
			}
		} catch (Exception e) {
			// fall through with what we have
		}
		String loc = path.isEmpty() ? "title:" + stripStar(er.getTitle()) : path;
		return TabKey.of(er.getId(), project, loc);
	}

	/** Stable identity of this tab across close/reopen. */
	public TabKey getKey() {
		if (key == null)
			key = computeKey();
		return key;
	}

	/**
	 * Recomputes the key (e.g. after a path/split change).
	 *
	 * @return true if the key changed; the owner must then re-index the node
	 */
	public boolean refreshKey() {
		TabKey nk = computeKey();
		boolean changed = !nk.equals(key);
		key = nk;
		return changed;
	}

	public boolean isBound() {
		return editorReference != null;
	}

	/** Live dirty state of the editor (false while unbound). Not derived from the title. */
	public boolean isDirty() {
		IEditorReference er = editorReference;
		return er != null && er.isDirty();
	}

	/** OPEN_DIRTY / OPEN_CLEAN while bound, CLOSED_PINNED while unbound. */
	public TabStatus getStatus() {
		if (editorReference == null)
			return TabStatus.CLOSED_PINNED;
		return TabStatus.compute(true, isDirty(), pinned);
	}

	/** Description saved with the tab (used when the node has no description of its own). */
	public String getPersistedDescription() {
		return persistedDescription == null ? "" : persistedDescription;
	}

	public void setPersistedDescription(String description) {
		this.persistedDescription = description == null ? "" : description;
	}

	public String getEditorId() {
		return editorId;
	}

	public long getLastAccessTime() {
		return lastAccessTime;
	}

	public void setLastAccessTime(long lastAccessTime) {
		this.lastAccessTime = lastAccessTime;
	}

	/** Marks the tab as accessed now (call on part activation). */
	public void touch() {
		lastAccessTime = System.currentTimeMillis();
	}

	/**
	 * Last modification time of the underlying file, or null if unknown (not a
	 * file, missing, or timestamp 0 / IResource.NULL_STAMP).
	 */
	public Long getModificationTime() {
		try {
			IEditorInput in = null;
			if (editorReference != null)
				in = editorReference.getEditorInput();
			else
				in = closedInput;
			if (in instanceof IFileEditorInput) {
				return stamp(((IFileEditorInput) in).getFile().getLocalTimeStamp());
			}
			if (in instanceof IURIEditorInput) {
				return stamp(new File(((IURIEditorInput) in).getURI()).lastModified());
			}
			String p = super.getPath();
			if (p != null && !p.isEmpty()) {
				IFile wf = findWorkspaceFile();
				if (wf != null)
					return stamp(wf.getLocalTimeStamp());
				File f = resolveLocalFile();
				if (f != null)
					return stamp(f.lastModified());
			}
		} catch (Exception e) {
			// unknown
		}
		return null;
	}

	private static Long stamp(long t) {
		return t <= 0L || t == IResource.NULL_STAMP ? null : Long.valueOf(t);
	}

	/** SWT free view of this tab for sorting. */
	public TabEntry toEntry() {
		return new TabEntry(stripStar(getTitle()), getKey(), getID().toString(), lastAccessTime,
				getModificationTime(), getSortIndex() == null ? 0 : getSortIndex().intValue());
	}

	/**
	 * Attaches this (unbound) node to a newly opened editor.
	 *
	 * @throws SplittedEditorTabNotAllowedException (node is left unbound)
	 */
	public void bind(IEditorReference er) {
		if (er == null)
			throw new IllegalArgumentException("editor reference must not be null");
		if (editorReference == er)
			return;
		if (editorReference != null)
			unbind();
		editorReference = er;
		try {
			er.addPropertyListener(this);
			editorId = er.getId();
			setImage(er.getTitleImage());
			setProjectAndPath(er);
			setOriginalTitle(er.getTitle());
			setSplitOfEdior(er);
			addUIParts();
			closedInput = null;
		} catch (RuntimeException e) {
			unbind();
			throw e;
		}
	}

	/**
	 * Detaches the node from its editor (the editor was closed but the tab is
	 * pinned). Removes the property listener and drops the stale reference; keeps
	 * the closed memento so the tab can be restored.
	 */
	public void unbind() {
		IEditorReference er = editorReference;
		if (er == null)
			return;
		try {
			closedInput = er.getEditorInput();
		} catch (Exception e) {
			// input not available any more
		}
		try {
			er.removePropertyListener(this);
		} catch (Exception e) {
			// part reference already disposed
		}
		editorReference = null;
	}

	/**
	 * Adds the UI parts to the TabNode, making it possible to restore the tab in
	 * the same position after pinning and opening it again. Works only for fully
	 * loaded editors. First try at creation of the tab, second try is done at close
	 * in method {@link #atClose(IWorkbenchPartReference)}, but may not catch all
	 * cases as the editor may be closed before or with use of Close All/Close
	 * Others actions.
	 */
	private void addUIParts() {
		if (editorReference == null)
			return;
		try {
			editorPart = editorReference.getEditor(false).getSite().getService(MPart.class);
			parentContainer = editorPart.getParent();
		} catch (Exception e) {
			// Editor is not loaded yet. Stay calm there are other ways to get the editor
			// part
			try {
				if (editorReference instanceof WorkbenchPartReference) {
					editorPart = ((WorkbenchPartReference) editorReference).getModel();
					parentContainer = editorPart.getParent();
				}
			} catch (Exception e2) {
			}
		}
	}

	private void setSplitOfEdior(IEditorReference editorReference) {
		if (editorReference.getPart(false) instanceof IEditorPart) {
			IEditorPart ep = (IEditorPart) editorReference.getPart(false);
			MPart editorPart = ep.getSite().getService(MPart.class);
			checkSplitOfAnEditor(editorPart);
		}
		if (editorReference instanceof WorkbenchPartReference) {
			MPart editorPart = ((WorkbenchPartReference) editorReference).getModel();
			checkSplitOfAnEditor(editorPart);
		}
	}

	private void checkSplitOfAnEditor(MPart editorPart) {
		Object editorParent = editorPart.getParent();
		checkSplitOfEditorAtEclipseStart(editorPart, editorParent);
		checkSplitOfEditorAtManualAction(editorPart, editorParent);
	}

	private void checkSplitOfEditorAtManualAction(MPart editorPart, Object editorParent) {
		if (editorParent instanceof CompositePartImpl) {
			PartImpl clonedFromPart = (PartImpl) editorPart.getTransientData().get(KEY_CLONED_FROM);
			if (clonedFromPart != null) {
				if (!store.getBoolean(PreferenceConstants.SEPARATE_TABS_FOR_SPLITTED_EDITORS))
					throw new SplittedEditorTabNotAllowedException("Splitted Tab Not Allowed. Change configuration.");
				setNodeSplitTag(editorPart);
				setSplitIndex(SPLIT_INDEX_CLONED);
				IEditorReference clonedFromER = (IEditorReference) clonedFromPart.getTransientData()
						.get(KEY_EDITOR_REFERENCE);
				if (clonedFromER != null) {
					setClonedFrom(clonedFromER);
					updateClonedTab(clonedFromER);

				}
			}

		}
	}

	private void updateClonedTab(IEditorReference clonedFromER) {
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		try {
			TabNode tn = nf.getTabNode(clonedFromER);
			tn.setSplitTag(getSplitTag());
			tn.setSplitIndex(SPLIT_INDEX_PARENT);
			nf.getSplitTabNodes().put(this, tn);
		} catch (PartInitException e) {
			e.printStackTrace();
		}
	}

	private void setNodeSplitTag(MPart editorPart) {
		if (editorPart.getTags().contains(IPresentationEngine.SPLIT_VERTICAL)) {
			setSplitTag(IPresentationEngine.SPLIT_VERTICAL);
		}
		if (editorPart.getTags().contains(IPresentationEngine.SPLIT_HORIZONTAL)) {
			setSplitTag(IPresentationEngine.SPLIT_HORIZONTAL);
		}
	}

	private void checkSplitOfEditorAtEclipseStart(MPart editorPart, Object editorParent) {
		int index = SPLIT_INDEX_NONE;
		if (editorParent instanceof PartSashContainerImpl) {
			PartSashContainerImpl partSashContainer = (PartSashContainerImpl) editorParent;
			index = partSashContainer.getChildren().indexOf(editorPart);
			setSplitIndex(index);
			setNodeSplitTag(editorPart);
			if (index == SPLIT_INDEX_CLONED) {
				if (!store.getBoolean(PreferenceConstants.SEPARATE_TABS_FOR_SPLITTED_EDITORS))
					throw new SplittedEditorTabNotAllowedException("Splitted Tab Not Allowed. Change configuration.");
				IEditorReference clonedFromER = (IEditorReference) partSashContainer.getChildren().get(0)
						.getTransientData().get(KEY_EDITOR_REFERENCE);
				if (clonedFromER != null) {
					setClonedFrom(clonedFromER);
					updateClonedTab(clonedFromER);
				}
			}

		}
	}

	private void setProjectAndPath(IEditorReference editorReference) {

		IEditorInput editorInput;
		try {
			editorInput = editorReference.getEditorInput();
			if (editorInput instanceof IFileEditorInput) {
				setProjectAndPathForIFileEditorInput(editorInput);

			} else {
				setProject(editorInput.getAdapter(IProject.class));
				if (getProject() != null) {
					setProjectName(getProject().getName());
				}
			}
		} catch (PartInitException e) {
			e.printStackTrace();
		}

	}

	private void setProjectAndPathForIFileEditorInput(IEditorInput editorInput) {
		try {

			IFileEditorInput input = (IFileEditorInput) editorInput;
			IFile file = input.getFile();
			setProject(file.getProject());
			setProjectName(getProject().getName());
			file.getFullPath();
			if (file.getFullPath() != null)
				setPath(file.getFullPath().toString());
		} catch (Exception e) {

			try {
				FileStoreEditorInput uriEditor = (FileStoreEditorInput) editorInput;

				setPath((new java.io.File(uriEditor.getURI()).getAbsolutePath()));
			} catch (Exception e1) {
				// e1.printStackTrace();
			}

		}
	}

	@Override
	public String getPath() {
		if ("".equals(super.getPath()) && editorReference != null) {
			try {
				setProjectAndPathForIFileEditorInput(editorReference.getEditorInput());
			} catch (PartInitException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}

		}
		return super.getPath();
	}

	@Override
	public NodeType getNodeType() {
		return NodeType.TAB;
	}

	@Override
	public boolean isOpenable() {
		return true;
	}

	public boolean isClosed() {
		if (editorReference == null)
			return true;
		if (PlatformUI.getWorkbench().getActiveWorkbenchWindow() == null
				|| PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage() == null)
			return false;
		IEditorReference[] editorReferences = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage()
				.getEditorReferences();
		for (int i = 0; i < editorReferences.length; i++) {
			try {
				if (editorReference == editorReferences[i])
					return false;
			} catch (Exception e) {

			}
		}
		return true;

	}

	@Override
	public boolean isExpandable() {
		return false;
	}

	@Override
	public <T> T getAdapter(Class<T> adapter) {
		return null;
	}

	public IEditorReference getEditorReference() {
		return editorReference;
	}

	private void setEditorReference(IEditorReference editorReference) {
		this.editorReference = editorReference;
	}

	@Override
	public void open() {
		if (editorReference == null) {
			openUnbound();
			return;
		}
		IWorkbenchPart part = editorReference.getPart(true);

		if (part != null) {
			try {
				IEditorInput[] ei = { editorReference.getEditorInput() };
				String[] editorIDs = { editorReference.getId() };
				if (splitTag.isEmpty()) {
					addToOldUIPart();
					part.getSite().getPage().openEditors(ei, editorIDs, closedMementos, IWorkbenchPage.MATCH_INPUT, 0);
				} else {
					IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
					activePage.activate(part);
				}
			} catch (Exception e) {
				IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
				if (activePage != null) {
					activePage.activate(part);
				}

			}
		}
	}

	private IFile findWorkspaceFile() {
		String p = super.getPath();
		if (p == null || p.isEmpty() || getProjectName().isEmpty() || !p.startsWith("/"))
			return null;
		IResource r = ResourcesPlugin.getWorkspace().getRoot().findMember(new Path(p));
		return r instanceof IFile ? (IFile) r : null;
	}

	/**
	 * Local file of this tab for "copy path" / "open containing folder", also
	 * for an unbound (closed pinned) tab, or null if it has none (virtual
	 * resource, not a file, unknown).
	 */
	public File getLocalFile() {
		try {
			IEditorInput in = editorReference != null ? editorReference.getEditorInput() : closedInput;
			if (in instanceof IFileEditorInput) {
				IFile f = ((IFileEditorInput) in).getFile();
				return f.isVirtual() || f.getLocation() == null ? null : f.getLocation().toFile();
			}
			if (in instanceof IURIEditorInput) {
				return new File(((IURIEditorInput) in).getURI());
			}
			IFile wf = findWorkspaceFile();
			if (wf != null)
				return wf.isVirtual() || wf.getLocation() == null ? null : wf.getLocation().toFile();
			return resolveLocalFile();
		} catch (Exception e) {
			return null;
		}
	}

	private File resolveLocalFile() {
		String p = super.getPath();
		if (p == null || p.isEmpty() || !getProjectName().isEmpty())
			return null;
		return new File(p);
	}

	/**
	 * Reopens the editor of an unbound (closed pinned) node. Workspace files are
	 * opened with IDE.openEditor(page, file, editorId), file system files with
	 * IDE.openEditor(page, uri, editorId, true). If that is impossible the
	 * editor input saved at close time is reopened together with the closed
	 * memento. Editors of other kinds (e.g. ABAP object editors) are best effort:
	 * if nothing works a warning is logged and the node stays closed.
	 * <p>
	 * When the editor opens, the part listener rebinds this node (by TabKey).
	 */
	private void openUnbound() {
		IWorkbenchPage page = null;
		try {
			page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
		} catch (Exception e) {
			// no window
		}
		if (page == null) {
			log("Cannot reopen tab '" + getTitle() + "': no active page", null);
			return;
		}
		try {
			IFile file = findWorkspaceFile();
			if (file != null && file.exists()) {
				IDE.openEditor(page, file, editorId);
				return;
			}
			File f = resolveLocalFile();
			if (f != null && f.isFile()) {
				IDE.openEditor(page, f.toURI(), editorId, true);
				return;
			}
		} catch (Exception e) {
			log("Reopening tab '" + getTitle() + "' by file failed, trying closed editor state", e);
		}
		try {
			if (closedInput != null) {
				page.openEditors(new IEditorInput[] { closedInput }, new String[] { editorId }, closedMementos,
						IWorkbenchPage.MATCH_INPUT, 0);
				return;
			}
		} catch (Exception e) {
			log("Reopening tab '" + getTitle() + "' from closed state failed", e);
			return;
		}
		log("Cannot reopen tab '" + getTitle() + "' (editor " + editorId + "): input not available", null);
	}

	private void addToOldUIPart() {

		if (parentContainer != null && editorPart != null && !parentContainer.getChildren().contains(editorPart)
				&& !parentContainer.getChildren().isEmpty()) {
			if (splitTag.isEmpty()) {
				editorPart.getParent().getChildren().remove(editorPart);
				parentContainer.getChildren().add(editorPart);
			}
		}
	}

	@Override
	public boolean isPinable() {
		return true;
	}

	@Override
	public void propertyChanged(Object source, int propId) {
		if (editorReference == null)
			return; // unbound: stale event of a closed editor
		if (source instanceof IWorkbenchPart && !(source instanceof IEditorPart))
			return;
		if (propId == IWorkbenchPartConstants.PROP_TITLE) {
			updateTitleAtChange(source);
		} else if (propId == IWorkbenchPartConstants.PROP_DIRTY) {
			updateTilteWhenDirty(source);
		}
	}

	private String currentTitle(Object source) {
		if (source instanceof IWorkbenchPart)
			return ((IWorkbenchPart) source).getTitle();
		IEditorReference er = editorReference;
		return er == null ? "" : er.getTitle();
	}

	/** Re-applies the "*" dirty marker to the titles according to the live dirty state. */
	private void applyDirtyMarker(String partTitle) {
		if (isDirty()) {
			setOriginalTitle("*" + partTitle);
			if (!getManualTitle().equals("") && !getManualTitle().substring(0, 1).equals("*"))
				setManualTitle("*" + getManualTitle());
		} else {
			setOriginalTitle(partTitle);
			if (getManualTitle().length() > 0 && getManualTitle().substring(0, 1).equals("*"))
				setManualTitle(getManualTitle().substring(1));
		}
	}

	private void updateTilteWhenDirty(Object source) {
		applyDirtyMarker(currentTitle(source));
		// localized update (status icon + title), no full rebuild
		TreeContentProvider.nodeDirtyStateChanged(this);
	}

	private void updateTitleAtChange(Object source) {
		applyDirtyMarker(currentTitle(source));
		final Display display = Display.getDefault();
		if (display == null || display.isDisposed())
			return;
		// the title image is updated a moment later by the editor; wait without blocking the UI
		display.asyncExec(() -> display.timerExec(200, () -> {
			try {
				IEditorReference er = editorReference;
				if (er != null)
					setImage(er.getTitleImage());
				TreeContentProvider.nodeTitleChanged(this);
			} catch (Exception e) {
				e.printStackTrace();
			}
		}));
	}

	@Override
	public boolean isPinned() {
		return pinned;
	}

	@Override
	public void pin() {
		boolean changed = !pinned;
		pinned = true;
		if (changed)
			requestSave();
	}

	@Override
	public void unpin() {
		boolean changed = pinned;
		pinned = false;
		if (changed)
			requestSave();
	}

	private static void requestSave() {
		NodesFactory nf = TreeContentProvider.getNodesFactory();
		if (nf != null)
			nf.requestSave();
	}

	public void updateFromEditorReferenece() {
		if (editorReference == null)
			return;
		setOriginalTitle(editorReference.getTitle());
		setImage(editorReference.getTitleImage());
		setProjectAndPath(editorReference);
		setSplitOfEdior(editorReference);
		addUIParts();
	}

	public IProject getProject() {
		return project;
	}

	private void setProject(IProject project) {
		this.project = project;
	}

	public static Integer getNextSortIndex() {
		biggestIndex += 1;
		return biggestIndex;
	}

	@Override
	public int compareTo(TabNode o) {
		if (o == null)
			return 0;
		return getSortIndex().compareTo(o.getSortIndex());
	}

	public String getManualTitle() {
		if (manualTitle == null)
			manualTitle = "";
		return manualTitle;
	}

	public void setManualTitle(String manualTitle) {
		this.manualTitle = manualTitle;
	}

	@Override
	public String getTitle() {
		if (getManualTitle().equals(""))
			return getOriginalTitle();
		return getManualTitle();
	}

	public String getOriginalTitle() {
		return originalTitle;
	}

	public void setOriginalTitle(String originalTitle) {
		if (originalTitle == null)
			originalTitle = "";
		if (isDirty() && originalTitle.length() > 0 && !originalTitle.startsWith("*")) {
			this.originalTitle = "*" + originalTitle;
		} else {
			this.originalTitle = originalTitle;
		}
	}

	public String getSplitTag() {
		return splitTag;
	}

	public void setSplitTag(String splitTag) {
		this.splitTag = splitTag;
	}

	public int getSplitIndex() {
		return splitIndex;
	}

	public void setSplitIndex(int splitIndex) {
		this.splitIndex = splitIndex;
	}

	public String getSplitTagDisplayName() {
		switch (splitIndex) {
		case SPLIT_INDEX_CLONED:
			switch (splitTag) {
			case IPresentationEngine.SPLIT_HORIZONTAL:
				return "Bottom";
			case IPresentationEngine.SPLIT_VERTICAL:
				return "Right";
			default:
				return "";
			}
		case SPLIT_INDEX_PARENT:
			switch (splitTag) {
			case IPresentationEngine.SPLIT_HORIZONTAL:
				return "Top";
			case IPresentationEngine.SPLIT_VERTICAL:
				return "Left";
			default:
				return "";
			}
		case SPLIT_INDEX_NONE:
			return "";
		}

		return "";
	}

	public IEditorReference getClonedFrom() {
		return clonedFrom;
	}

	private void setClonedFrom(IEditorReference clonedFrom) {
		this.clonedFrom = clonedFrom;
	}

	private void SetClosedMementos(IMemento[] memento) {
		closedMementos = memento;
	}

	public IMemento[] getClosedMementos() {
		return closedMementos;
	}

	public boolean isArchived() {
		return archived;
	}

	public void setArchived(boolean archived) {
		this.archived = archived;
	}

	public void atClose(IWorkbenchPartReference partRef) {
		if (editorReference == null)
			return;
		addUIParts();
		addClosedMemento(partRef);
	}

	private void addClosedMemento(IWorkbenchPartReference partRef) {
		if (editorReference == null)
			return;
		IEditorReference[] editors = { editorReference };
		IMemento[] memento = partRef.getPage().getEditorState(editors, true);
		SetClosedMementos(memento);
	}

}
