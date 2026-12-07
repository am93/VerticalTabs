package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.TabQualifiers;
import com.abapblog.verticaltabs.model.TabQualifiers.Item;

class TabQualifiersTest {

	private static Item item(String id, String name, String project, String path) {
		return new Item(id, name, project, path);
	}

	@Test
	void uniqueNamesGetNoQualifier() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "A.xml", "P", "/P/a/A.xml"),
				item("2", "B.xml", "P", "/P/b/B.xml")));
		assertTrue(q.isEmpty());
	}

	@Test
	void duplicatesAreDetectedCaseInsensitivelyIgnoringDirtyMarker() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "Flow.xml", "P", "/P/a/Flow.xml"),
				item("2", "*flow.XML", "P", "/P/b/flow.XML")));
		assertEquals("a", q.get("1"));
		assertEquals("b", q.get("2"));
	}

	@Test
	void shortestDistinguishingTrailingSegmentsAreUsed() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "Svc", "P", "/P/pkgA/sub/Svc"),
				item("2", "Svc", "P", "/P/pkgB/sub/Svc")));
		assertEquals("pkgA/sub", q.get("1"));
		assertEquals("pkgB/sub", q.get("2"));
	}

	@Test
	void differentProjectsAreDistinguishedByProjectSegment() {
		Map<String, String> q = TabQualifiersTestHelper.two("/P1/x/Svc", "/P2/x/Svc");
		assertEquals("P1/x", q.get("1"));
		assertEquals("P2/x", q.get("2"));
	}

	@Test
	void emptyPathFallsBackToProjectThenNothing() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "Doc", "P1", ""),
				item("2", "Doc", "P2", ""), item("3", "Doc", "", "")));
		assertEquals("P1", q.get("1"));
		assertEquals("P2", q.get("2"));
		assertFalse(q.containsKey("3"));
	}

	@Test
	void identicalLocationsOfSameNameGetSameQualifierWithoutFailing() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "A", "P", "/P/x/A"),
				item("2", "A", "P", "/P/x/A")));
		assertEquals("x", q.get("1")); // cannot be told apart, but must be deterministic
		assertEquals("x", q.get("2"));
	}

	@Test
	void resultDoesNotDependOnInputOrder() {
		List<Item> items = new ArrayList<Item>(Arrays.asList(item("1", "S", "P", "/P/a/b/S"),
				item("2", "S", "P", "/P/c/b/S"), item("3", "S", "P", "/P/c/d/S"), item("4", "T", "P", "/P/T")));
		Map<String, String> expected = TabQualifiers.compute(items);
		Collections.reverse(items);
		assertEquals(expected, TabQualifiers.compute(items));
		assertEquals("a/b", expected.get("1"));
		assertEquals("c/b", expected.get("2"));
		assertEquals("c/d", expected.get("3"));
	}

	@Test
	void windowsSeparatorsAndNullsAreHandled() {
		Map<String, String> q = TabQualifiers.compute(Arrays.asList(item("1", "A", "", "C:\\w\\one\\A"),
				item("2", "A", null, "C:\\w\\two\\A"), item(null, null, null, null)));
		assertEquals("one", q.get("1"));
		assertEquals("two", q.get("2"));
		assertTrue(TabQualifiers.compute(null).isEmpty());
	}

	/** Tiny helper to keep the two-item cases short. */
	private static final class TabQualifiersTestHelper {
		static Map<String, String> two(String p1, String p2) {
			String proj1 = p1.split("/")[1];
			String proj2 = p2.split("/")[1];
			return TabQualifiers.compute(Arrays.asList(item("1", "Svc", proj1, p1), item("2", "Svc", proj2, p2)));
		}
	}
}
