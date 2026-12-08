package com.abapblog.verticaltabs.model;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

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
				} catch (IOException e) {
					log.log("Vertical Tabs: cannot write backup " + getBackupFile(), e);
				}
			}
		}
		writeAtomically(memento, file);
	}

	/** Writes to a temp file next to the target and renames it over the target. */
	public static void writeAtomically(XMLMemento memento, File target) throws IOException {
		File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
		// XMLMemento.save(Writer) CLOSES the writer it is given, so a flush/fsync after it fails with
		// "Stream closed": serialize to memory first and write the bytes ourselves
		StringWriter xml = new StringWriter();
		memento.save(xml);
		try (FileOutputStream out = new FileOutputStream(tmp)) {
			out.write(xml.toString().getBytes(StandardCharsets.UTF_8));
			out.flush();
			out.getFD().sync(); // data is on disk before the rename makes it the state file
		}
		try {
			Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
					StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}
}
