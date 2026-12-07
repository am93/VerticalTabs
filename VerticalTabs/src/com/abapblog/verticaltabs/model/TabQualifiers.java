package com.abapblog.verticaltabs.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Computes the muted qualifier shown after the name of tabs whose displayed
 * names are identical (case-insensitive). The qualifier is the shortest
 * trailing part of the parent folder path that tells the tabs of one name apart
 * (all tabs of one name use the same number of segments, so the result is
 * deterministic and independent of the order). Tabs without a path use their
 * project name. SWT free.
 */
public final class TabQualifiers {
	private TabQualifiers() {
	}

	/** Input of one tab. */
	public static final class Item {
		private final String id;
		private final String name;
		private final String project;
		private final String path;

		public Item(String id, String name, String project, String path) {
			this.id = id == null ? "" : id;
			this.name = name == null ? "" : name;
			this.project = project == null ? "" : project;
			this.path = path == null ? "" : path;
		}

		public String getId() {
			return id;
		}
	}

	/** Display name used for duplicate detection: no leading "*", trimmed, lower case. */
	public static String normalizeName(String name) {
		String n = name == null ? "" : name;
		if (n.startsWith("*")) {
			n = n.substring(1);
		}
		return n.trim().toLowerCase(Locale.ROOT);
	}

	/** Folder segments of the location (without the file name); the project name if there is no path. */
	static List<String> segmentsOf(Item item) {
		List<String> segs = new ArrayList<String>();
		String p = item.path.replace('\\', '/');
		if (!p.trim().isEmpty()) {
			for (String s : p.split("/")) {
				if (!s.trim().isEmpty()) {
					segs.add(s.trim());
				}
			}
			if (!segs.isEmpty()) {
				segs.remove(segs.size() - 1); // the file name itself
			}
		}
		if (segs.isEmpty() && !item.project.trim().isEmpty()) {
			segs.add(item.project.trim());
		}
		return segs;
	}

	private static String suffix(List<String> segs, int k) {
		int from = Math.max(0, segs.size() - k);
		StringBuilder sb = new StringBuilder();
		for (int i = from; i < segs.size(); i++) {
			if (sb.length() > 0) {
				sb.append('/');
			}
			sb.append(segs.get(i));
		}
		return sb.toString();
	}

	/**
	 * @return tab id -&gt; qualifier (without separator) for every tab that shares
	 *         its name with another tab and has a non-empty qualifier. Other tabs
	 *         are not contained.
	 */
	public static Map<String, String> compute(List<Item> items) {
		Map<String, String> result = new HashMap<String, String>();
		if (items == null) {
			return result;
		}
		Map<String, List<Item>> byName = new LinkedHashMap<String, List<Item>>();
		for (Item it : items) {
			String n = normalizeName(it.name);
			if (n.isEmpty()) {
				continue;
			}
			List<Item> l = byName.get(n);
			if (l == null) {
				l = new ArrayList<Item>();
				byName.put(n, l);
			}
			l.add(it);
		}
		for (List<Item> group : byName.values()) {
			if (group.size() < 2) {
				continue;
			}
			List<List<String>> segs = new ArrayList<List<String>>();
			int max = 0;
			Set<String> distinctFull = new HashSet<String>();
			for (Item it : group) {
				List<String> s = segmentsOf(it);
				segs.add(s);
				max = Math.max(max, s.size());
				distinctFull.add(suffix(s, s.size()));
			}
			int k = max;
			for (int i = 1; i <= max; i++) {
				Set<String> d = new HashSet<String>();
				for (List<String> s : segs) {
					d.add(suffix(s, i));
				}
				if (d.size() == distinctFull.size()) {
					k = i;
					break;
				}
			}
			for (int i = 0; i < group.size(); i++) {
				String q = suffix(segs.get(i), k);
				if (!q.isEmpty()) {
					result.put(group.get(i).id, q);
				}
			}
		}
		return result;
	}
}
