package com.abapblog.verticaltabs.tests;

import static com.abapblog.verticaltabs.tests.Fixtures.roundTrip;
import static com.abapblog.verticaltabs.tests.Fixtures.tab;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

import org.eclipse.ui.XMLMemento;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.abapblog.verticaltabs.model.GroupsState;
import com.abapblog.verticaltabs.model.LocalContentPolicy;
import com.abapblog.verticaltabs.model.PersistedTab;
import com.abapblog.verticaltabs.model.RestoreValidator;
import com.abapblog.verticaltabs.model.StateFileStore;

/** Validation of persisted state, bundle-local content policy and private file creation. */
class RestoreValidatorTest {

	@Test
	void safePaths() {
		assertTrue(RestoreValidator.isSafePath(""));
		assertTrue(RestoreValidator.isSafePath("/Proj/src/A.java"));
		assertTrue(RestoreValidator.isSafePath("/home/me/a b/file.txt"));
		assertTrue(RestoreValidator.isSafePath("C:\\Users\\me\\a.txt"));
		assertTrue(RestoreValidator.isSafePath("C:/Users/me/a..b.txt"));
	}

	@Test
	void unsafePaths() {
		assertFalse(RestoreValidator.isSafePath(null));
		assertFalse(RestoreValidator.isSafePath("\\\\host\\share\\x.txt"));
		assertFalse(RestoreValidator.isSafePath("//host/share/x.txt"));
		assertFalse(RestoreValidator.isSafePath("/a/../etc/passwd"));
		assertFalse(RestoreValidator.isSafePath("..\\x"));
		assertFalse(RestoreValidator.isSafePath("/a/b\u0000c"));
		assertFalse(RestoreValidator.isSafePath("/a/b\nc"));
		assertFalse(RestoreValidator.isSafePath("file:///etc/passwd"));
		assertFalse(RestoreValidator.isSafePath("http://evil/x"));
		assertFalse(RestoreValidator.isSafePath("smb://host/x"));
		assertFalse(RestoreValidator.isSafePath("/" + "a".repeat(RestoreValidator.MAX_PATH_LENGTH)));
	}

	@Test
	void absoluteLocalPathsOnly() {
		assertTrue(RestoreValidator.isSafeAbsoluteLocalPath("/home/me/a.txt"));
		assertTrue(RestoreValidator.isSafeAbsoluteLocalPath("C:\\a\\b.txt"));
		assertTrue(RestoreValidator.isSafeAbsoluteLocalPath("D:/a/b.txt"));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath(""));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath("relative/a.txt"));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath("\\\\host\\s\\a"));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath("//host/s/a"));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath("/a/../b"));
		assertFalse(RestoreValidator.isSafeAbsoluteLocalPath("\\a\\b"));
	}

	@Test
	void editorIds() {
		assertTrue(RestoreValidator.isAcceptableEditorId("org.eclipse.ui.DefaultTextEditor"));
		assertTrue(RestoreValidator.isAcceptableEditorId("org.eclipse.jdt.ui.CompilationUnitEditor"));
		assertFalse(RestoreValidator.isAcceptableEditorId(""));
		assertFalse(RestoreValidator.isAcceptableEditorId(null));
		assertFalse(RestoreValidator.isAcceptableEditorId("org.eclipse.ui.systemExternalEditor"));
		assertFalse(RestoreValidator.isAcceptableEditorId("ORG.ECLIPSE.UI.SYSTEMINPLACEEDITOR"));
		assertFalse(RestoreValidator.isAcceptableEditorId("a b"));
		assertFalse(RestoreValidator.isAcceptableEditorId("/usr/bin/open"));
		assertFalse(RestoreValidator.isAcceptableEditorId("x".repeat(RestoreValidator.MAX_ID_LENGTH + 1)));
	}

	@Test
	void strictBoolean() {
		assertTrue(RestoreValidator.parseBoolean("true"));
		assertTrue(RestoreValidator.parseBoolean(" TRUE "));
		assertFalse(RestoreValidator.parseBoolean("yes"));
		assertFalse(RestoreValidator.parseBoolean("1"));
		assertFalse(RestoreValidator.parseBoolean(null));
	}

	@Test
	void stateIsBounded() {
		XMLMemento ok = XMLMemento.createWriteRoot("input");
		ok.putString("a", "b");
		ok.createChild("c", "1").putString("k", "v");
		assertTrue(RestoreValidator.isStateBounded(ok));

		XMLMemento big = XMLMemento.createWriteRoot("input");
		big.putString("blob", "x".repeat(RestoreValidator.MAX_STATE_CHARS + 1));
		assertFalse(RestoreValidator.isStateBounded(big));

		XMLMemento wide = XMLMemento.createWriteRoot("input");
		for (int i = 0; i < RestoreValidator.MAX_STATE_NODES + 1; i++)
			wide.createChild("n", "" + i);
		assertFalse(RestoreValidator.isStateBounded(wide));

		XMLMemento deep = XMLMemento.createWriteRoot("input");
		XMLMemento cur = deep;
		for (int i = 0; i < RestoreValidator.MAX_STATE_DEPTH + 2; i++)
			cur = (XMLMemento) cur.createChild("d");
		assertFalse(RestoreValidator.isStateBounded(deep));
		assertFalse(RestoreValidator.isStateBounded(null));
	}

	@Test
	void codecDropsTabsWithUnsafePathsAndBlocksExternalEditors() throws Exception {
		GroupsState s = new GroupsState();
		s.tabs.add(tab("good", "a.txt", "", "/home/me/a.txt", true, true));
		s.tabs.add(tab("unc", "x", "", "\\\\evil\\share\\x.txt", true, true));
		s.tabs.add(tab("unc2", "x", "", "//evil/share/x.txt", true, true));
		s.tabs.add(tab("dots", "x", "", "/a/../../etc/passwd", true, true));
		PersistedTab ext = tab("ext", "e", "", "/home/me/e.txt", true, true);
		ext.editorId = "org.eclipse.ui.systemExternalEditor";
		s.tabs.add(ext);
		GroupsState r = roundTrip(s);
		assertEquals(2, r.tabs.size());
		assertEquals("good", r.tabs.get(0).id);
		assertEquals("org.eclipse.ui.DefaultTextEditor", r.tabs.get(0).editorId);
		assertEquals("ext", r.tabs.get(1).id);
		assertEquals("", r.tabs.get(1).editorId); // cannot be reopened
	}

	@Test
	void codecRejectsOversizedOrMalformedFactoryData() throws Exception {
		GroupsState s = new GroupsState();
		PersistedTab big = tab("big", "b", "", "", true, true);
		big.factoryId = "com.example.factory";
		XMLMemento m = XMLMemento.createWriteRoot("input");
		m.putString("blob", "x".repeat(RestoreValidator.MAX_STATE_CHARS + 10));
		big.factoryState = m;
		PersistedTab bad = tab("bad", "b2", "", "", true, true);
		bad.factoryId = "not a valid id; rm -rf";
		bad.factoryState = XMLMemento.createWriteRoot("input");
		s.tabs.add(big);
		s.tabs.add(bad);
		GroupsState r = roundTrip(s);
		assertFalse(r.tabs.get(0).hasRestoreData());
		assertFalse(r.tabs.get(1).hasRestoreData());
	}

	@Test
	void pinnedFlagIsStrictlyParsed() throws Exception {
		String xml = "<TreeNodes><TabNodes><TabNode id=\"t\" Name=\"n\" EditorID=\"org.eclipse.ui.DefaultTextEditor\""
				+ " Pinned=\"yes\" ClosedPinned=\"TRUE\"/></TabNodes></TreeNodes>";
		GroupsState r = com.abapblog.verticaltabs.model.GroupsStateCodec.read(Fixtures.parse(xml));
		assertFalse(r.tabs.get(0).pinned);
		assertTrue(r.tabs.get(0).closedPinned);
	}

	@Test
	void localContentPolicy(@TempDir Path dir) throws Exception {
		File root = dir.toFile();
		Path html = dir.resolve("html");
		Files.createDirectories(html);
		Files.write(html.resolve("a.html"), "x".getBytes(StandardCharsets.UTF_8));
		assertTrue(LocalContentPolicy.isAllowed(html.resolve("a.html").toUri().toString(), root, 7));
		assertTrue(LocalContentPolicy.isAllowed("bundleentry://7.fwk123/html/a.html", root, 7));
		assertTrue(LocalContentPolicy.isAllowed("bundleresource://7.fwk1/html/a.html", null, 7));
		assertFalse(LocalContentPolicy.isAllowed("bundleentry://8.fwk123/html/a.html", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("bundleentry://7.fwk123/../x", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("http://example.com/a.html", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("https://example.com/a.html", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("ftp://example.com/a.html", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("javascript:alert(1)", root, 7));
		assertFalse(LocalContentPolicy.isAllowed("file://evil/share/a.html", root, 7));
		assertFalse(LocalContentPolicy.isAllowed(dir.getParent().resolve("other.html").toUri().toString(), root, 7));
		assertFalse(LocalContentPolicy.isAllowed(html.resolve("../../x.html").toUri().toString(), root, 7));
		assertFalse(LocalContentPolicy.isAllowed(html.resolve("a.html").toUri().toString(), null, 7));
		assertFalse(LocalContentPolicy.isAllowed("", root, 7));
		assertFalse(LocalContentPolicy.isAllowed(null, root, 7));
	}

	@Test
	void stateFilesAreOwnerOnlyAndTempNamesUnique(@TempDir Path dir) throws Exception {
		File target = dir.resolve("state.xml").toFile();
		XMLMemento m = XMLMemento.createWriteRoot("Root");
		StateFileStore.writeAtomically(m, target);
		StateFileStore.writeAtomically(m, target);
		assertTrue(target.isFile());
		try (var list = Files.list(dir)) {
			assertEquals(1, list.count(), "no temp file left behind");
		}
		if (Files.getFileStore(dir).supportsFileAttributeView("posix")) {
			Set<PosixFilePermission> p = Files.getPosixFilePermissions(target.toPath());
			assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"), p);
			File priv = dir.resolve("a/b").toFile();
			StateFileStore.createPrivateDirectories(priv);
			assertEquals(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"),
					Files.getPosixFilePermissions(priv.toPath()));
		}
	}

	@Test
	void plantedTempSymlinkIsNotFollowed(@TempDir Path dir) throws Exception {
		Path victim = dir.resolve("victim.txt");
		Files.write(victim, "keep".getBytes(StandardCharsets.UTF_8));
		Path link = dir.resolve("state.xml.tmp");
		try {
			Files.createSymbolicLink(link, victim);
		} catch (UnsupportedOperationException | java.io.IOException e) {
			return; // no symlinks here
		}
		StateFileStore.writeAtomically(XMLMemento.createWriteRoot("Root"), dir.resolve("state.xml").toFile());
		assertEquals("keep", new String(Files.readAllBytes(victim), StandardCharsets.UTF_8));
	}
}
