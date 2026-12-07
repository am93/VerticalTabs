package com.abapblog.verticaltabs.model;

import java.util.List;
import java.util.Map;

/** Plain text layout of the "Copy Tab Diagnostics" report. SWT and workbench free. */
public final class DiagnosticsReport {
	private DiagnosticsReport() {
	}

	/**
	 * @param header environment lines (key -&gt; value), in the given order
	 * @param tabs   one ordered key -&gt; value map per tab
	 */
	public static String format(Map<String, String> header, List<Map<String, String>> tabs) {
		StringBuilder sb = new StringBuilder();
		sb.append("Vertical Tabs diagnostics\n");
		if (header != null) {
			for (Map.Entry<String, String> e : header.entrySet()) {
				line(sb, e.getKey(), e.getValue());
			}
		}
		int n = tabs == null ? 0 : tabs.size();
		sb.append("Tabs: ").append(n).append('\n');
		for (int i = 0; i < n; i++) {
			sb.append("\n[Tab ").append(i + 1).append("]\n");
			for (Map.Entry<String, String> e : tabs.get(i).entrySet()) {
				line(sb, e.getKey(), e.getValue());
			}
		}
		return sb.toString();
	}

	private static void line(StringBuilder sb, String key, String value) {
		String v = value == null ? "" : value.replace("\r", "").replace("\n", "\\n");
		sb.append(key).append(": ").append(v).append('\n');
	}
}
