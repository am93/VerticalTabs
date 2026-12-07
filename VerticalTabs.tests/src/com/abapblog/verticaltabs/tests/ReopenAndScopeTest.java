package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.DiagnosticsReport;
import com.abapblog.verticaltabs.model.ReopenSupport;
import com.abapblog.verticaltabs.model.ScopeResolver;
import com.abapblog.verticaltabs.model.TabStatus;

class ReopenAndScopeTest {

	@Test
	void scopeResolverTakesFirstNonBlankCandidateInOrder() {
		assertEquals("A", ScopeResolver.firstNonBlank("A", "B", "C"));
		assertEquals("B", ScopeResolver.firstNonBlank(null, "  ", "B", "C"));
		assertEquals("", ScopeResolver.firstNonBlank(null, ""));
		assertEquals("", ScopeResolver.firstNonBlank());
		assertEquals("", ScopeResolver.firstNonBlank((String[]) null));
	}

	@Test
	void fileLocationRules() {
		assertTrue(ReopenSupport.hasFileLocation("P", "/P/src/a.txt"));
		assertFalse(ReopenSupport.hasFileLocation("P", "src/a.txt")); // not a workspace path
		assertTrue(ReopenSupport.hasFileLocation("", "/home/u/a.txt"));
		assertTrue(ReopenSupport.hasFileLocation(null, "C:\\a.txt"));
		assertFalse(ReopenSupport.hasFileLocation("P", ""));
		assertFalse(ReopenSupport.hasFileLocation("P", null));
	}

	@Test
	void canReopenIfAnyReopenInformationExists() {
		assertFalse(ReopenSupport.canReopen(false, false, false));
		assertTrue(ReopenSupport.canReopen(true, false, false));
		assertTrue(ReopenSupport.canReopen(false, true, false));
		assertTrue(ReopenSupport.canReopen(false, false, true));
	}

	@Test
	void tooltipMentionsLimitOnlyForPinnedTabsThatMayNotReopen() {
		String closed = ReopenSupport.tooltip(TabStatus.CLOSED_PINNED, true, false);
		assertTrue(closed.startsWith(TabStatus.CLOSED_PINNED.tooltip()));
		assertTrue(closed.contains("may not reopen automatically") || closed.contains("May not reopen automatically"));
		assertEquals(TabStatus.CLOSED_PINNED.tooltip(), ReopenSupport.tooltip(TabStatus.CLOSED_PINNED, true, true));
		assertEquals(TabStatus.OPEN_CLEAN.tooltip() + " - pinned",
				ReopenSupport.tooltip(TabStatus.OPEN_CLEAN, true, true));
		assertTrue(ReopenSupport.tooltip(TabStatus.OPEN_DIRTY, true, false).contains("ay not reopen"));
		assertEquals(TabStatus.OPEN_CLEAN.tooltip(), ReopenSupport.tooltip(TabStatus.OPEN_CLEAN, false, false));
	}

	@Test
	void diagnosticsReportLayout() {
		Map<String, String> header = new LinkedHashMap<String, String>();
		header.put("Plugin version", "0.1.0");
		Map<String, String> tab = new LinkedHashMap<String, String>();
		tab.put("Title", "Flow");
		tab.put("Tooltip", "line1\nline2");
		tab.put("Null", null);
		List<Map<String, String>> tabs = new ArrayList<Map<String, String>>(Arrays.asList(tab));
		String r = DiagnosticsReport.format(header, tabs);
		assertTrue(r.contains("Plugin version: 0.1.0\n"));
		assertTrue(r.contains("Tabs: 1\n"));
		assertTrue(r.contains("[Tab 1]\nTitle: Flow\n"));
		assertTrue(r.contains("Tooltip: line1\\nline2\n"));
		assertTrue(r.contains("Null: \n"));
		assertTrue(DiagnosticsReport.format(null, null).contains("Tabs: 0"));
	}
}
