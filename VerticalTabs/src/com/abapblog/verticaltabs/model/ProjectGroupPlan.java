package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plan of "Create groups from projects": for every project that has ungrouped
 * tabs one group (named like the project) receives these tabs. Tabs without a
 * project and tabs that already are in a group are left alone. SWT free.
 */
public final class ProjectGroupPlan {
	private ProjectGroupPlan() {
	}

	/** A tab as seen by the planner. */
	public static final class Candidate {
		final String tabId;
		final String project;
		final boolean grouped;

		public Candidate(String tabId, String project, boolean grouped) {
			this.tabId = tabId;
			this.project = project == null ? "" : project;
			this.grouped = grouped;
		}
	}

	/** One project: create its group (unless it exists) and move these tabs. */
	public static final class Step {
		private final String project;
		private final boolean createGroup;
		private final List<String> tabIds = new ArrayList<String>();

		Step(String project, boolean createGroup) {
			this.project = project;
			this.createGroup = createGroup;
		}

		public String getProject() {
			return project;
		}

		public boolean isCreateGroup() {
			return createGroup;
		}

		public List<String> getTabIds() {
			return tabIds;
		}
	}

	/**
	 * @param projectsWithGroup names of projects that already have a group named
	 *                          like the project in their scope (case-insensitive compare)
	 * @return steps ordered by project name (case-insensitive), deterministic
	 */
	public static List<Step> plan(List<Candidate> candidates, Set<String> projectsWithGroup) {
		Map<String, Step> steps = new LinkedHashMap<String, Step>();
		if (candidates != null) {
			for (Candidate c : candidates) {
				if (c.grouped || c.project.trim().isEmpty()) {
					continue;
				}
				Step s = steps.get(c.project);
				if (s == null) {
					boolean exists = false;
					if (projectsWithGroup != null) {
						for (String p : projectsWithGroup) {
							if (p != null && p.equalsIgnoreCase(c.project)) {
								exists = true;
								break;
							}
						}
					}
					s = new Step(c.project, !exists);
					steps.put(c.project, s);
				}
				s.tabIds.add(c.tabId);
			}
		}
		List<Step> out = new ArrayList<Step>(steps.values());
		Collections.sort(out, new Comparator<Step>() {
			@Override
			public int compare(Step a, Step b) {
				int r = a.project.compareToIgnoreCase(b.project);
				return r != 0 ? r : a.project.compareTo(b.project);
			}
		});
		return out;
	}
}
