package com.abapblog.verticaltabs.model;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.WorkbenchException;
import org.eclipse.ui.XMLMemento;

import com.abapblog.verticaltabs.tree.memento.MementoConstants;

/**
 * Reads and writes the state file with a safety net: every write goes to a temp
 * file first and is renamed over the state file; the previous (readable, non
 * empty) state is kept as <code>.bak</code> and used when the state file is
 * missing or cannot be read. Failures are reported to the {@link Log}, never
 * swallowed. No OSGi/SWT dependency besides the memento classes.
 */
public final class StateFileStore {

	/** Receives problems (the plug-in log in production). */
	public interface Log {
		void log(String message, Throwable cause);
	}

	private final File file;
	private final Log log;

	public StateFileStore(File file, Log log) {
		this.file = file;
		this.log = log;
	}

	public File getFile() {
		return file;
	}

	public File getBackupFile() {
		return new File(file.getParentFile(), file.getName() + ".bak");
	}

	/**
	 * The persisted state, or null if there is none. Falls back to the backup if
	 * the state file is missing or corrupt (and says so in the log).
	 */
	public XMLMemento load() {
		if (file.isFile()) {
			XMLMemento m = tryRead(file);
			if (m != null)
				return m;
		}
		File bak = getBackupFile();
		if (bak.isFile()) {
			XMLMemento m = tryRead(bak);
			if (m != null) {
				log.log("Vertical Tabs: state file " + file + (file.isFile() ? " is unreadable" : " is missing")
						+ ", restored the previous state from " + bak, null);
				return m;
			}
		}
		return null;
	}

	private XMLMemento tryRead(File f) {
		try (FileInputStream in = new FileInputStream(f);
				Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
			return XMLMemento.createReadRoot(reader);
		} catch (IOException | WorkbenchException | RuntimeException e) {
			log.log("Vertical Tabs: cannot read state file " + f, e);
			return null;
		}
	}

	/** True if the memento holds at least one group or tab. */
	public static boolean hasContent(IMemento root) {
		if (root == null)
			return false;
		IMemento provider = root.getChild(MementoConstants.Types.TreeContentProvider);
		IMemento nodes = provider == null ? null : provider.getChild(MementoConstants.Types.TreeNodes);
		if (nodes == null)
			return false;
		IMemento groups = nodes.getChild(MementoConstants.Types.GroupNodes);
		if (groups != null && groups.getChildren(MementoConstants.Types.GroupNode).length > 0)
			return true;
		IMemento tabs = nodes.getChild(MementoConstants.Types.TabNodes);
		return tabs != null && tabs.getChildren(MementoConstants.Types.TabNode).length > 0;
	}

	/**
	 * Writes the state: keeps the current file as backup (only if it is readable
	 * and has content, so an empty state never replaces a good backup), then
	 * writes atomically.
	 */
	public void save(XMLMemento memento) throws IOException {
		File dir = file.getParentFile();
		if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory())
			throw new IOException("Cannot create state directory " + dir);
		if (file.isFile()) {
			XMLMemento current = tryRead(file);
			if (current != null && hasContent(current)) {
				try {
					Files.copy(file.toPath(), getBackupFile().toPath(), StandardCopyOption.REPLACE_EXISTING);
					restrictToOwner(getBackupFile().toPath());
				} catch (IOException e) {
					log.log("Vertical Tabs: cannot write backup " + getBackupFile(), e);
				}
			}
		}
		writeAtomically(memento, file);
	}

	/**
	 * Writes to a uniquely named temp file next to the target (created with
	 * CREATE_NEW, owner-only permissions where POSIX is supported; never follows
	 * a pre-planted symlink) and renames it over the target.
	 */
	public static void writeAtomically(XMLMemento memento, File target) throws IOException {
		File parent = target.getAbsoluteFile().getParentFile();
		// XMLMemento.save(Writer) CLOSES the writer it is given, so a flush/fsync after it fails with
		// "Stream closed": serialize to memory first and write the bytes ourselves
		StringWriter xml = new StringWriter();
		memento.save(xml);
		byte[] bytes = xml.toString().getBytes(StandardCharsets.UTF_8);
		Path tmp = createPrivateTempFile(parent.toPath(), target.getName());
		boolean moved = false;
		try {
			try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING,
					LinkOption.NOFOLLOW_LINKS)) {
				ByteBuffer buf = ByteBuffer.wrap(bytes);
				while (buf.hasRemaining())
					ch.write(buf);
				ch.force(true); // data is on disk before the rename makes it the state file
			}
			try {
				Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
			moved = true;
		} finally {
			if (!moved)
				Files.deleteIfExists(tmp);
		}
	}

	/** Files.createTempFile: unique random name, CREATE_NEW, mode 0600 on POSIX file systems. */
	static Path createPrivateTempFile(Path dir, String baseName) throws IOException {
		return Files.createTempFile(dir, baseName + ".", ".tmp");
	}

	private static final Set<PosixFilePermission> OWNER_DIR = PosixFilePermissions.fromString("rwx------");
	private static final Set<PosixFilePermission> OWNER_FILE = PosixFilePermissions.fromString("rw-------");

	/** Creates the directory (and missing parents); new ones are owner-only where POSIX is supported. */
	public static void createPrivateDirectories(File dir) throws IOException {
		Path p = dir.toPath();
		try {
			FileAttribute<Set<PosixFilePermission>> attr = PosixFilePermissions.asFileAttribute(OWNER_DIR);
			Files.createDirectories(p, attr);
		} catch (UnsupportedOperationException e) {
			Files.createDirectories(p);
		}
	}

	/** Best effort: chmod 700 (directory) / 600 (file) where POSIX permissions are supported, otherwise a no-op. */
	public static void restrictToOwner(Path p) {
		try {
			Files.setPosixFilePermissions(p, Files.isDirectory(p) ? OWNER_DIR : OWNER_FILE);
		} catch (UnsupportedOperationException | IOException | SecurityException e) {
			// not POSIX or not ours: best effort only
		}
	}
}
