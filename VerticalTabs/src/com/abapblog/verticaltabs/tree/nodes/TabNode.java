package com.abapblog.verticaltabs.tree.nodes;

import java.io.File;
import java.util.UUID;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.IAdaptable;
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
import org.eclipse.ui.IElementFactory;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPersistableElement;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.IPropertyListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartConstants;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.XMLMemento;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.internal.WorkbenchPartReference;

import com.abapblog.verticaltabs.Activator;
import com.abapblog.verticaltabs.model.ClosedTabPolicy;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.RestoreValidator;
import com.abapblog.verticaltabs.model.ReopenSupport;
import com.abapblog.verticaltabs.model.ScopeResolver;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabKey;
import com.abapblog.verticaltabs.model.TabStatus;
import com.abapblog.verticaltabs.preferences.PreferenceConstants;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.views.VTView;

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
	/** Element factory id of the editor input's persistable element (best effort restore), "" = none. */
	private String factoryId = "";
	/** State saved by the persistable element, null = none. */
	private IMemento factoryState;

	public TabNode(IEditorReference editorReference) {
		super(editorReference.getTitle(), editorReference.getTitleImage(), editorReference.getTitleToolTip());
		this.setEditorReference(editorReference);
		this.editorId = editorReference.getId();
		rememberImage(image);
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
		if (persisted.hasRestoreData()) {
			this.factoryId = persisted.factoryId;
			this.factoryState = persisted.factoryState;
		}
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
			ResolvedInput r = resolve(er.getEditorInput());
			project = r.projectName;
			path = r.path;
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

	/** OPEN_DIRTY / OPEN_CLEAN while bound, CLOSED_PINNED (closed icon, pinned or not) while unbound. */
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
			captureTooltip(er);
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
		captureTooltip(er);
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
		// the row must not depend on the image of the closed (disposed) editor
		Image own = ClosedTabImages.get(editorId);
		setImage(own != null ? own : placeholderImage());
		// e4 model references of the closed editor are only needed while it is open
		editorPart = null;
		parentContainer = null;
	}

	/**
	 * Called for a closed row that stays in the list: drops what is not needed to
	 * reopen it. The editor input (it may hold heavy resources) and the closed
	 * editor state are only kept if they are the last way to reopen the tab, see
	 * {@link ClosedTabPolicy#retainClosedInput(boolean, boolean, boolean)}; the
	 * reference of the split origin is dropped.
	 */
	public void releaseClosedState() {
		if (editorReference != null)
			return;
		clonedFrom = null;
		boolean location = ReopenSupport.hasFileLocation(getProjectName(), getPath());
		if (!ClosedTabPolicy.retainClosedInput(pinned, location, hasRestoreData())) {
			closedInput = null;
			closedMementos = null;
		}
	}

	private void rememberImage(Image img) {
		if (editorReference != null && img != null)
			ClosedTabImages.remember(editorId, img);
	}

	private void captureTooltip(IEditorReference er) {
		try {
			String t = er.getTitleToolTip();
			if (ClosedTabPolicy.hasText(t))
				setTooltip(t);
		} catch (Throwable e) {
			// reference disposed: keep the cached tooltip
		}
	}

	@Override
	public void setImage(Image image) {
		super.setImage(image);
		rememberImage(image);
	}

	/** The row image; never a disposed image (a closed editor disposes its own). */
	@Override
	public Image getImage() {
		Image i = super.getImage();
		if (i == null || i.isDisposed()) {
			Image own = ClosedTabImages.get(editorId);
			return own != null ? own : placeholderImage();
		}
		return i;
	}

	/**
	 * Tooltip text of the row, never empty and never read from a disposed
	 * reference: the live title tooltip while open, else the cached one, else the
	 * location or the title.
	 */
	public String getDisplayTooltip() {
		IEditorReference er = editorReference;
		if (er != null) {
			try {
				String t = er.getTitleToolTip();
				if (ClosedTabPolicy.hasText(t))
					return t;
			} catch (Throwable e) {
				// disposed reference
			}
		}
		String cached = getTooltip();
		if (ClosedTabPolicy.hasText(cached))
			return cached;
		String p = super.getPath();
		return p != null && !p.isEmpty() ? p : getTitle();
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

	/** Project and location found for an editor input (never null fields). */
	private static final class ResolvedInput {
		IProject project;
		String projectName = "";
		String path = "";
	}

	private static <T> T adapt(Object o, Class<T> type) {
		try {
			return Adapters.adapt(o, type);
		} catch (Throwable t) {
			return null; // third party adapters must never break the tab list
		}
	}

	/**
	 * Resolution chain, never throws: IFileEditorInput -&gt; its file's project;
	 * else the IProject adapter; else the project of an IFile / IResource adapter.
	 * The location is the workspace path of the file / resource, else the path of
	 * a file: URI input, else "" (no location, tab identified by editor id and
	 * title). Best effort for editors that are no workspace file editors.
	 */
	private static ResolvedInput resolve(IEditorInput in) {
		ResolvedInput r = new ResolvedInput();
		if (in == null)
			return r;
		try {
			if (in instanceof IFileEditorInput) {
				IFile file = ((IFileEditorInput) in).getFile();
				r.project = file.getProject();
				r.projectName = r.project.getName();
				if (file.getFullPath() != null)
					r.path = file.getFullPath().toString();
				return r;
			}
		} catch (Exception e) {
			// fall through to the other strategies
		}
		try {
			IProject adapterProject = adapt(in, IProject.class);
			IResource resource = adapt(in, IFile.class);
			if (resource == null)
				resource = adapt(in, IResource.class);
			IProject resourceProject = resource == null ? null : resource.getProject();
			String name = ScopeResolver.firstNonBlank(adapterProject == null ? null : adapterProject.getName(),
					resourceProject == null ? null : resourceProject.getName());
			if (!name.isEmpty()) {
				r.projectName = name;
				r.project = adapterProject != null && name.equals(adapterProject.getName()) ? adapterProject
						: resourceProject;
			}
			if (resource != null && resource.getFullPath() != null && !resource.getFullPath().isEmpty())
				r.path = resource.getFullPath().toString();
		} catch (Exception e) {
			// keep what we have
		}
		if (r.path.isEmpty()) {
			try {
				if (in instanceof IURIEditorInput) {
					java.net.URI uri = ((IURIEditorInput) in).getURI();
					if (uri != null && "file".equalsIgnoreCase(uri.getScheme()))
						r.path = new File(uri).getAbsolutePath();
				}
			} catch (Exception e) {
				// not a local file
			}
		}
		return r;
	}

	private void setProjectAndPath(IEditorReference editorReference) {
		try {
			IEditorInput editorInput = editorReference.getEditorInput();
			ResolvedInput r = resolve(editorInput);
			setProject(r.project);
			if (r.project != null)
				setProjectName(r.projectName);
			if (!r.path.isEmpty())
				setPath(r.path);
			captureRestoreData(editorInput);
		} catch (PartInitException e) {
			e.printStackTrace();
		}
	}

	/**
	 * Remembers factory id and saved state of the input's persistable element so a
	 * closed pinned tab of a non-file editor can be restored after a restart (best
	 * effort). Keeps the previous data if the input cannot provide it.
	 */
	private void captureRestoreData(IEditorInput input) {
		try {
			IPersistableElement pe = input == null ? null : input.getPersistable();
			if (pe == null)
				return;
			String id = pe.getFactoryId();
			if (id == null || id.isEmpty())
				return;
			XMLMemento m = XMLMemento.createWriteRoot("input");
			pe.saveState(m);
			factoryId = id;
			factoryState = m;
		} catch (Throwable t) {
			log("Cannot save restore data of tab '" + getTitle() + "'", t);
		}
	}

	public String getFactoryId() {
		return factoryId == null ? "" : factoryId;
	}

	public IMemento getFactoryState() {
		return factoryState;
	}

	public boolean hasRestoreData() {
		return !getFactoryId().isEmpty() && factoryState != null;
	}

	/** Input of the live editor, else the one kept from the time it was closed; null if unavailable. */
	public IEditorInput getCurrentInput() {
		try {
			if (editorReference != null)
				return editorReference.getEditorInput();
		} catch (Exception e) {
			// fall through
		}
		return closedInput;
	}

	/** True if the tab can be reopened from its location or persisted restore data, without the editor input. */
	public boolean canReopenWithoutClosedInput() {
		return ReopenSupport.hasFileLocation(getProjectName(), getPath()) || hasRestoreData();
	}

	/**
	 * Best effort expectation that this tab can be reopened after its editor was
	 * closed: it has a file location, restore data, or (this session) the closed
	 * input. Only used for tooltips.
	 */
	public boolean canReopen() {
		boolean location = ReopenSupport.hasFileLocation(getProjectName(), getPath());
		return ReopenSupport.canReopen(location, hasRestoreData(), editorReference == null && closedInput != null);
	}

	@Override
	public String getPath() {
		if ("".equals(super.getPath()) && editorReference != null) {
			try {
				// lazy: only the location, the project is fixed when the node is created
				String p = resolve(editorReference.getEditorInput()).path;
				if (!p.isEmpty())
					setPath(p);
			} catch (Exception e) {
				// no input available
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
		// persisted value: never touch UNC, relative, scheme or ".." paths (no file system access at all)
		if (!RestoreValidator.isSafeAbsoluteLocalPath(p))
			return null;
		return new File(p);
	}

	/**
	 * Reopens the editor of an unbound (closed pinned) node. Workspace files are
	 * opened with IDE.openEditor(page, file, editorId), file system files with
	 * IDE.openEditor(page, uri, editorId, true). If that is impossible the
	 * editor input saved at close time is reopened together with the closed
	 * memento (this session only). After a restart, or if that fails, the editor
	 * input is recreated from the persisted element factory data
	 * ({@link IElementFactory}), when the editor input was persistable. Editors of
	 * other kinds (e.g. non-file editors) are best effort: if nothing works a
	 * warning is logged, a message is shown in the status line and the node stays
	 * closed (pinned). Not verified for any particular product.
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
		boolean editorOk = isRestorableEditorId();
		try {
			IFile file = findWorkspaceFile();
			if (editorOk && file != null && file.exists()) {
				IDE.openEditor(page, file, editorId);
				return;
			}
			File f = resolveLocalFile();
			if (editorOk && f != null && f.isFile()) {
				IDE.openEditor(page, f.toURI(), editorId, true);
				return;
			}
		} catch (Exception e) {
			log("Reopening tab '" + getTitle() + "' by file failed, trying closed editor state", e);
		}
		if (closedInput != null) {
			try {
				page.openEditors(new IEditorInput[] { closedInput }, new String[] { editorId }, closedMementos,
						IWorkbenchPage.MATCH_INPUT, 0);
				return;
			} catch (Exception e) {
				log("Reopening tab '" + getTitle() + "' from closed state failed", e);
			}
		}
		if (editorOk && hasRestoreData()) {
			try {
				if (openFromFactory(page))
					return;
			} catch (Throwable e) {
				log("Reopening tab '" + getTitle() + "' from persisted editor input data failed", e);
			}
		}
		log("Cannot reopen tab '" + getTitle() + "' (editor " + editorId + "): no usable input", null);
		showReopenFailed();
	}

	/**
	 * The editor id of a tab restored from persisted state must be a registered
	 * editor that is not an external/system editor.
	 */
	private boolean isRestorableEditorId() {
		if (!RestoreValidator.isAcceptableEditorId(editorId))
			return false;
		try {
			org.eclipse.ui.IEditorDescriptor d = PlatformUI.getWorkbench().getEditorRegistry().findEditor(editorId);
			return d != null && !d.isOpenExternal() && !d.isOpenInPlace();
		} catch (Exception e) {
			return false;
		}
	}

	/** Recreates the editor input from the persisted element factory data and opens it. */
	private boolean openFromFactory(IWorkbenchPage page) throws PartInitException {
		if (!RestoreValidator.isWellFormedId(factoryId) || !RestoreValidator.isStateBounded(factoryState)) {
			log("Cannot reopen tab '" + getTitle() + "': persisted factory data rejected", null);
			return false;
		}
		IElementFactory factory = PlatformUI.getWorkbench().getElementFactory(factoryId);
		if (factory == null) {
			log("Cannot reopen tab '" + getTitle() + "': element factory '" + factoryId + "' not found", null);
			return false;
		}
		IAdaptable element = factory.createElement(factoryState);
		if (!(element instanceof IEditorInput)) {
			log("Cannot reopen tab '" + getTitle() + "': factory '" + factoryId + "' returned no editor input", null);
			return false;
		}
		page.openEditor((IEditorInput) element, editorId);
		return true;
	}

	/** Non-modal hint in the status line of the view; cleared after a few seconds. */
	private void showReopenFailed() {
		try {
			final Display display = Display.getDefault();
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (display == null || display.isDisposed() || page == null || page.findView(VTView.ID) == null)
				return;
			final org.eclipse.jface.action.IStatusLineManager slm = page.findView(VTView.ID).getViewSite()
					.getActionBars().getStatusLineManager();
			slm.setErrorMessage("Vertical Tabs: '" + getTitle() + "' could not be reopened automatically.");
			display.timerExec(8000, () -> {
				try {
					slm.setErrorMessage(null);
				} catch (Exception e) {
					// view closed meanwhile
				}
			});
		} catch (Exception e) {
			// message is only a hint
		}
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
		if (!ClosedTabPolicy.hasText(partTitle))
			return; // closing / disposed part: keep the cached title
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
				if (er != null) {
					Image img = er.getTitleImage();
					if (img != null && !img.isDisposed())
						setImage(img);
				}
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
		// never empty: falls back to the file name / project / editor id
		return ClosedTabPolicy.displayName(getManualTitle(), getOriginalTitle(), super.getPath(), getProjectName(),
				editorId);
	}

	public String getOriginalTitle() {
		return originalTitle;
	}

	public void setOriginalTitle(String originalTitle) {
		// a closing / disposed editor reference may report an empty title: keep the last good one
		originalTitle = ClosedTabPolicy.acceptTitle(originalTitle, this.originalTitle);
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
