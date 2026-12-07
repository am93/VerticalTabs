package com.abapblog.verticaltabs.handlers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupRegistry;
import com.abapblog.verticaltabs.model.ProjectGroupPlan;
import com.abapblog.verticaltabs.tree.TreeContentProvider;
import com.abapblog.verticaltabs.tree.nodes.GroupNode;
import com.abapblog.verticaltabs.tree.nodes.ITreeNode;
import com.abapblog.verticaltabs.tree.nodes.NodesFactory;
import com.abapblog.verticaltabs.tree.nodes.ProjectNode;
import com.abapblog.verticaltabs.tree.nodes.TabNode;
import com.abapblog.verticaltabs.views.VTView;

/**
 * Shared UI logic of the group commands (New Group, Move to Group, Delete
 * Group). All methods must be called on the UI thread.
 */
public final class GroupActions {
	private GroupActions() {
	}

	/** Currently selected nodes of the Vertical Tabs tree; empty if the view is not available. */
	public static List<ITreeNode> selectedNodes() {
		List<ITreeNode> nodes = new ArrayList<ITreeNode>();
		try {
			TreeViewer viewer = VTView.getTreeViewer();
			if (viewer == null || viewer.getControl().isDisposed())
				return nodes;
			IStructuredSelection selection = (IStructuredSelection) viewer.getSelection();
			for (Object o : selection) {
				if (o instanceof ITreeNode)
					nodes.add((ITreeNode) o);
			}
		} catch (Exception e) {
			// view not created yet
		}
		return nodes;
	}

	public static List<TabNode> tabsOf(List<ITreeNode> nodes) {
		List<TabNode> tabs = new ArrayList<TabNode>();
		for (ITreeNode n : nodes) {
			if (n instanceof TabNode)
				tabs.add((TabNode) n);
		}
		return tabs;
	}

	public static List<GroupNode> groupsOf(List<ITreeNode> nodes) {
		List<GroupNode> groups = new ArrayList<GroupNode>();
		for (ITreeNode n : nodes) {
			if (n instanceof GroupNode)
				groups.add((GroupNode) n);
		}
		return groups;
	}

	/**
	 * Project scope for a new group: the project of the first selected tab, or
	 * the scope of the first selected group, or the first selected project. "" if
	 * nothing is selected or the tab has no project (external file).
	 */
	public static String projectScopeOf(List<ITreeNode> selection) {
		for (ITreeNode n : selection) {
			String scope = null;
			if (n instanceof GroupNode)
				scope = ((GroupNode) n).getProjectScope();
			else if (n instanceof TabNode || n instanceof ProjectNode)
				scope = n.getProjectName();
			if (scope != null)
				return scope;
		}
		return "";
	}

	static Shell shell() {
		try {
			TreeViewer viewer = VTView.getTreeViewer();
			if (viewer != null && !viewer.getControl().isDisposed())
				return viewer.getControl().getShell();
		} catch (Exception e) {
			// fall through
		}
		Display d = Display.getDefault();
		return d == null ? null : d.getActiveShell();
	}

	private static String idOf(ITreeNode node) {
		return node.getID().toString();
	}

	private static String scopeLabel(String scope) {
		return scope.isEmpty() ? "tabs without project" : "project " + scope;
	}

	/**
	 * Asks for a name and creates a user group for the project of the
	 * selection. Offers to move the selected tabs of that project into it and
	 * tells the user about tabs of other projects that are skipped.
	 *
	 * @return the created group or null if cancelled / failed
	 */
	public static GroupNode newGroup(List<ITreeNode> selection) {
		final NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return null;
		final Shell shell = shell();
		final String scope = projectScopeOf(selection);
		final GroupRegistry registry = nodesFactory.getGroupRegistry();
		IInputValidator validator = new IInputValidator() {
			@Override
			public String isValid(String text) {
				if (text == null || text.trim().isEmpty())
					return "Enter a group name";
				for (GroupModel g : registry.getGroups(scope)) {
					if (g.getName().equalsIgnoreCase(text.trim()))
						return "A group named '" + text.trim() + "' already exists for " + scopeLabel(scope);
				}
				return null;
			}
		};
		InputDialog dialog = new InputDialog(shell, "New Group",
				"Name of the new group (" + scopeLabel(scope) + "):", "", validator);
		if (dialog.open() != Window.OK)
			return null;
		GroupNode group;
		try {
			group = nodesFactory.createUserGroup(scope, dialog.getValue());
		} catch (IllegalArgumentException e) {
			MessageDialog.openError(shell, "New Group", e.getMessage());
			return null;
		}

		List<TabNode> tabs = tabsOf(selection);
		if (!tabs.isEmpty()) {
			List<TabNode> eligible = new ArrayList<TabNode>();
			for (TabNode t : tabs) {
				if (registry.canAssign(idOf(group), t.getProjectName()))
					eligible.add(t);
			}
			int skipped = tabs.size() - eligible.size();
			String skippedNote = skipped == 0 ? ""
					: "\n\n" + skipped + " selected tab(s) belong to another project and will not be moved.";
			if (eligible.isEmpty()) {
				MessageDialog.openInformation(shell, "New Group",
						"Group '" + group.getTitle() + "' was created.\n\nNone of the selected tabs belong to "
								+ scopeLabel(scope) + ", so they were not moved.");
			} else if (MessageDialog.openQuestion(shell, "New Group", "Move the " + eligible.size()
					+ " selected tab(s) into the new group '" + group.getTitle() + "'?" + skippedNote)) {
				for (TabNode t : eligible)
					nodesFactory.moveTabNodeToGroup(t, group);
			}
		}
		TreeContentProvider.refreshTree();
		selectLater(group);
		return group;
	}

	/**
	 * "Create groups from projects": for every project with ungrouped tabs one
	 * user group named like the project (an existing group of that name in the
	 * project scope is reused) receives these tabs. Tabs without a project and
	 * tabs that are in a group already are left alone. Asks for confirmation.
	 */
	public static void createGroupsFromProjects() {
		final NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return;
		final GroupRegistry registry = nodesFactory.getGroupRegistry();
		List<TabNode> all = nodesFactory.getAllTabNodes();
		List<ProjectGroupPlan.Candidate> candidates = new ArrayList<ProjectGroupPlan.Candidate>();
		Map<String, TabNode> tabsById = new HashMap<String, TabNode>();
		Set<String> projectsWithGroup = new HashSet<String>();
		for (TabNode t : all) {
			String id = idOf(t);
			tabsById.put(id, t);
			String project = t.getProjectName();
			candidates.add(new ProjectGroupPlan.Candidate(id, project, nodesFactory.getGroupNodes().get(t) != null));
			if (project != null && !project.isEmpty() && findGroupByName(registry, project) != null)
				projectsWithGroup.add(project);
		}
		List<ProjectGroupPlan.Step> steps = ProjectGroupPlan.plan(candidates, projectsWithGroup);
		Shell shell = shell();
		if (steps.isEmpty()) {
			MessageDialog.openInformation(shell, "Create Groups from Projects",
					"There are no ungrouped tabs that belong to a project.");
			return;
		}
		int newGroups = 0;
		int tabCount = 0;
		for (ProjectGroupPlan.Step s : steps) {
			if (s.isCreateGroup())
				newGroups++;
			tabCount += s.getTabIds().size();
		}
		int existing = steps.size() - newGroups;
		if (!MessageDialog.openConfirm(shell, "Create Groups from Projects",
				"Move " + tabCount + " ungrouped tab(s) of " + steps.size() + " project(s) into groups named after"
						+ " their project?\n\n" + newGroups + " group(s) will be created"
						+ (existing > 0 ? ", " + existing + " existing group(s) will be reused" : "")
						+ ".\nTabs without a project and tabs that are in a group already are not touched."))
			return;
		int moved = 0;
		for (ProjectGroupPlan.Step s : steps) {
			try {
				GroupModel gm = findGroupByName(registry, s.getProject());
				GroupNode group = gm == null ? null : nodesFactory.findGroupNode(gm.getId());
				if (group == null)
					group = nodesFactory.createUserGroup(s.getProject(), s.getProject());
				for (String tabId : s.getTabIds()) {
					TabNode t = tabsById.get(tabId);
					if (t != null && nodesFactory.moveTabNodeToGroup(t, group))
						moved++;
				}
			} catch (IllegalArgumentException e) {
				// name clash that the planner could not see: skip this project
			}
		}
		nodesFactory.requestSave();
		TreeContentProvider.refreshTree();
		MessageDialog.openInformation(shell, "Create Groups from Projects",
				moved + " tab(s) moved into project groups.");
	}

	/** User created group of the project scope that is named like the project, or null. */
	private static GroupModel findGroupByName(GroupRegistry registry, String project) {
		for (GroupModel g : registry.getGroups(project)) {
			if (g.getName().equalsIgnoreCase(project))
				return g;
		}
		return null;
	}

	/** Selects the node after the already queued tree refresh ran. */
	private static void selectLater(final ITreeNode node) {
		Display d = Display.getDefault();
		if (d == null || d.isDisposed())
			return;
		d.asyncExec(() -> {
			try {
				TreeViewer viewer = VTView.getTreeViewer();
				if (viewer != null && !viewer.getControl().isDisposed())
					viewer.setSelection(new StructuredSelection(node), true);
			} catch (Exception e) {
				// view closed meanwhile
			}
		});
	}

	/** Groups (with a node in the tree) the tabs may all be moved into, other than the group they all are in already. */
	public static List<GroupNode> targetGroupsFor(List<TabNode> tabs) {
		List<GroupNode> targets = new ArrayList<GroupNode>();
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null || tabs.isEmpty())
			return targets;
		GroupRegistry registry = nodesFactory.getGroupRegistry();
		for (GroupModel g : registry.getAllGroups()) {
			GroupNode node = nodesFactory.findGroupNode(g.getId());
			if (node == null)
				continue;
			boolean all = true;
			boolean allAlreadyIn = true;
			for (TabNode t : tabs) {
				if (!registry.canAssign(g.getId(), t.getProjectName()))
					all = false;
				if (nodesFactory.getGroupNodes().get(t) != node)
					allAlreadyIn = false;
			}
			if (all && !allAlreadyIn)
				targets.add(node);
		}
		return targets;
	}

	/** Moves the tabs into the group (project scope rules apply) and refreshes the tree. */
	public static void moveTabs(List<TabNode> tabs, GroupNode group) {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return;
		int rejected = 0;
		for (TabNode t : tabs) {
			if (!nodesFactory.moveTabNodeToGroup(t, group))
				rejected++;
		}
		if (rejected > 0) {
			MessageDialog.openWarning(shell(), "Move to Group", rejected
					+ " tab(s) were not moved: the group belongs to " + scopeLabel(group.getProjectScope()) + ".");
		}
		TreeContentProvider.refreshTree();
	}

	/** Removes the tabs from their groups. */
	public static void ungroupTabs(List<TabNode> tabs) {
		NodesFactory nodesFactory = TreeContentProvider.getNodesFactory();
		if (nodesFactory == null)
			return;
		for (TabNode t : tabs)
			nodesFactory.moveTabNodeFromGroupToRoot(t);
		TreeContentProvider.refreshTree();
	}
}
