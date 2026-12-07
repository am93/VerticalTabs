package com.abapblog.verticaltabs.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Everything shipped must load on a Java 17 runtime: class file major version <= 61. */
class JavaCompatibilityTest {
	private static final int MAX_MAJOR = 61;

	static int majorVersion(Class<?> c) throws IOException {
		String res = c.getName().replace('.', '/') + ".class";
		try (InputStream in = c.getClassLoader().getResourceAsStream(res)) {
			assertNotNull(in, "class resource not found: " + res);
			DataInputStream d = new DataInputStream(in);
			assertEquals(0xCAFEBABE, d.readInt(), "not a class file: " + res);
			d.readUnsignedShort(); // minor
			return d.readUnsignedShort(); // major
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "com.abapblog.verticaltabs.model.GroupRegistry", "com.abapblog.verticaltabs.model.GroupModel",
			"com.abapblog.verticaltabs.model.GroupsStateCodec", "com.abapblog.verticaltabs.model.TabEntryComparators",
			"com.abapblog.verticaltabs.model.TabStateTracker", "com.abapblog.verticaltabs.model.TabStatus",
			"com.abapblog.verticaltabs.model.TabKey", "com.abapblog.verticaltabs.model.GroupSortMode" })
	void modelClassesTargetJava17OrOlder(String className) throws Exception {
		int major = majorVersion(Class.forName(className));
		assertTrue(major <= MAX_MAJOR, className + " has class file major version " + major + " (> 61 = Java 17)");
		assertTrue(major >= 52, className + " unexpectedly old: " + major);
	}

	@Test
	void testClassesThemselvesTargetJava17OrOlder() throws Exception {
		assertTrue(majorVersion(JavaCompatibilityTest.class) <= MAX_MAJOR);
	}
}
