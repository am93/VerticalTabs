package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.ProjectGroupPlan;
import com.abapblog.verticaltabs.model.ProjectGroupPlan.Candidate;
import com.abapblog.verticaltabs.model.ProjectGroupPlan.Step;

class ProjectGroupPlanTest {

	@Test
	void ungroupedTabsAreCollectedPerProjectSortedByProject() {
		List<Step> steps = ProjectGroupPlan.plan(Arrays.asList(new Candidate("t1", "beta", false),
				new Candidate("t2", "Alpha", false), new Candidate("t3", "beta", false)),
				Collections.<String>emptySet());
		assertEquals(2, steps.size());
		assertEquals("Alpha", steps.get(0).getProject());
		assertEquals(Arrays.asList("t2"), steps.get(0).getTabIds());
		assertEquals("beta", steps.get(1).getProject());
		assertEquals(Arrays.asList("t1", "t3"), steps.get(1).getTabIds());
		assertTrue(steps.get(0).isCreateGroup());
	}

	@Test
	void groupedTabsAndTabsWithoutProjectAreSkipped() {
		List<Step> steps = ProjectGroupPlan.plan(Arrays.asList(new Candidate("t1", "P", true),
				new Candidate("t2", "", false), new Candidate("t3", null, false), new Candidate("t4", "  ", false)),
				null);
		assertTrue(steps.isEmpty());
	}

	@Test
	void existingGroupOfTheProjectIsReusedCaseInsensitively() {
		List<Step> steps = ProjectGroupPlan.plan(
				Arrays.asList(new Candidate("t1", "P", false), new Candidate("t2", "Q", false)),
				new HashSet<String>(Arrays.asList("p")));
		assertFalse(steps.get(0).isCreateGroup());
		assertEquals("P", steps.get(0).getProject());
		assertTrue(steps.get(1).isCreateGroup());
	}

	@Test
	void nullInputGivesEmptyPlan() {
		assertTrue(ProjectGroupPlan.plan(null, null).isEmpty());
	}
}
