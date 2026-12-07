package com.abapblog.verticaltabs.tests;

import static com.abapblog.verticaltabs.tests.Fixtures.parse;
import static com.abapblog.verticaltabs.tests.Fixtures.roundTrip;
import static com.abapblog.verticaltabs.tests.Fixtures.tab;
import static com.abapblog.verticaltabs.tests.Fixtures.toXml;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.GroupsStateCodec;
import com.abapblog.verticaltabs.model.PersistedTab;

/** Optional element factory data of a tab (best effort restore of non-file editors). */
class FactoryDataPersistenceTest {

	private static PersistedTab withFactory() {
		PersistedTab t = tab("t-1", "Flow", "P", "", true, true);
		t.factoryId = "com.example.factory";
		XMLMemento m = XMLMemento.createWriteRoot("input");
		m.putString("service", "pkg.sub:doIt");
		m.putInteger("rev", 7);
		m.createChild("nested", "n1").putString("k", "line1\nline2 <&> \"q\"");
		t.factoryState = m;
		return t;
	}

	@Test
	void factoryIdAndStateSurviveARoundTrip() throws Exception {
		GroupsState s = new GroupsState();
		s.tabs.add(withFactory());
		PersistedTab r = roundTrip(s).tabs.get(0);
		assertEquals("com.example.factory", r.factoryId);
		assertTrue(r.hasRestoreData());
		IMemento st = r.factoryState;
		assertEquals("pkg.sub:doIt", st.getString("service"));
		assertEquals(Integer.valueOf(7), st.getInteger("rev"));
		IMemento nested = st.getChild("nested");
		assertNotNull(nested);
		assertEquals("n1", nested.getID());
		assertEquals("line1\nline2 <&> \"q\"", nested.getString("k"));
	}

	@Test
	void stateIsReadableAsRootOfAFactoryAfterXmlReparse() throws Exception {
		GroupsState s = new GroupsState();
		s.tabs.add(withFactory());
		// second generation: write what was read
		GroupsState again = roundTrip(roundTrip(s));
		assertEquals("pkg.sub:doIt", again.tabs.get(0).factoryState.getString("service"));
	}

	@Test
	void tabsWithoutFactoryDataWriteNoKeysAndReadAsNotAvailable() throws Exception {
		GroupsState s = new GroupsState();
		s.tabs.add(tab("t-2", "a.txt", "P", "/P/a.txt", true, false));
		String xml = toXml(s);
		assertFalse(xml.contains("FactoryId"));
		assertFalse(xml.contains("FactoryState"));
		PersistedTab r = GroupsStateCodec.read(parse(xml)).tabs.get(0);
		assertFalse(r.hasRestoreData());
		assertEquals("", r.factoryId);
		assertNull(r.factoryState);
	}

	@Test
	void factoryIdWithoutStateOrStateWithoutIdIsNotUsable() throws Exception {
		String xml = "<TreeNodes><TabNodes>"
				+ "<TabNode IMemento.internal.id=\"a\" Name=\"x\" EditorID=\"e\" FactoryId=\"f\"/>"
				+ "<TabNode IMemento.internal.id=\"b\" Name=\"y\" EditorID=\"e\"><FactoryState k=\"v\"/></TabNode>"
				+ "</TabNodes></TreeNodes>";
		GroupsState s = GroupsStateCodec.read(parse(xml));
		assertFalse(s.tabs.get(0).hasRestoreData());
		assertFalse(s.tabs.get(1).hasRestoreData());
	}

	@Test
	void legacyFileWithoutNewKeysStillLoads() throws Exception {
		String xml = "<TreeNodes><TabNodes>"
				+ "<TabNode IMemento.internal.id=\"1\" Name=\"Foo\" EditorID=\"e\" Project=\"P\" Path=\"/P/Foo\" Pinned=\"true\"/>"
				+ "</TabNodes></TreeNodes>";
		PersistedTab t = GroupsStateCodec.read(parse(xml)).tabs.get(0);
		assertEquals("Foo", t.name);
		assertTrue(t.pinned);
		assertFalse(t.hasRestoreData());
	}
}
