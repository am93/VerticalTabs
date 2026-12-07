package com.abapblog.verticaltabs.tree.memento;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import org.eclipse.ui.IMemento;
import org.eclipse.ui.WorkbenchException;
import org.eclipse.ui.XMLMemento;
import org.eclipse.ui.internal.IWorkbenchConstants;

public class MementoReader extends MementoOperations {

	private XMLMemento readMementoFromFile() throws IOException, WorkbenchException {
		StringBuilder out = new StringBuilder();
		try (FileInputStream stream = new FileInputStream(getMementoFile());
				InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
			char[] buffer = new char[1024];
			for (int numRead; (numRead = reader.read(buffer, 0, buffer.length)) > 0;) {
				out.append(buffer, 0, numRead);
			}
		}
		StringReader sr = new StringReader(out.toString());
		return XMLMemento.createReadRoot(sr);
	}

	public IMemento loadMemento() {
		try {
			return readMementoFromFile();
		} catch (WorkbenchException | IOException e) {
			e.printStackTrace();
			return XMLMemento.createWriteRoot(IWorkbenchConstants.TAG_VIEW_STATE);

		}

	}

}
