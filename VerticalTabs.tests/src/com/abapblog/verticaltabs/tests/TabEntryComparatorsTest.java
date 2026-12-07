package com.abapblog.verticaltabs.tests;

import static com.abapblog.verticaltabs.tests.Fixtures.entry;
import static com.abapblog.verticaltabs.tests.Fixtures.ids;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.abapblog.verticaltabs.model.GroupModel;
import com.abapblog.verticaltabs.model.GroupSortMode;
import com.abapblog.verticaltabs.model.TabEntry;
import com.abapblog.verticaltabs.model.TabEntryComparators;
import com.abapblog.verticaltabs.model.TabKey;

class TabEntryComparatorsTest {

	private static List<TabEntry> sorted(GroupSortMode mode, List<TabEntry> in) {
		List<TabEntry> l = new ArrayList<TabEntry>(in);
		Collections.sort(l, TabEntryComparators.forMode(mode));
		return l;
	}

	private static List<String> names(List<TabEntry> l) {
		List<String> out = new ArrayList<String>();
		for (TabEntry e : l) {
			out.add(e.getDisplayName());
		}
		return out;
	}

	@Test
	void nameSortIsCaseInsensitiveAscending() {
		List<TabEntry> in = Arrays.asList(entry("b.txt", "1", 0, null, 0), entry("A.txt", "2", 0, null, 0),
				entry("C.txt", "3", 0, null, 0));
		assertEquals(Arrays.asList("A.txt", "b.txt", "C.txt"), names(sorted(GroupSortMode.NAME, in)));
	}

	@Test
	void nameSortMixedCaseGroupsEqualLettersTogether() {
		List<TabEntry> in = Arrays.asList(entry("beta", "1", 0, null, 0), entry("Alpha", "2", 0, null, 0),
				entry("alpha", "3", 0, null, 0), entry("Beta", "4", 0, null, 0));
		List<String> n = names(sorted(GroupSortMode.NAME, in));
		assertTrue(n.get(0).equalsIgnoreCase("alpha") && n.get(1).equalsIgnoreCase("alpha"));
		assertTrue(n.get(2).equalsIgnoreCase("beta") && n.get(3).equalsIgnoreCase("beta"));
	}

	@Test
	void accessTimeMostRecentFirst() {
		List<TabEntry> in = Arrays.asList(entry("a", "1", 100, null, 0), entry("b", "2", 300, null, 0),
				entry("c", "3", 200, null, 0), entry("never", "4", 0, null, 0));
		assertEquals(Arrays.asList("2", "3", "1", "4"), ids(sorted(GroupSortMode.ACCESS_TIME, in)));
	}

	@Test
	void updatingAccessTimeReorders() {
		List<TabEntry> before = Arrays.asList(entry("a", "1", 100, null, 0), entry("b", "2", 300, null, 0));
		assertEquals(Arrays.asList("2", "1"), ids(sorted(GroupSortMode.ACCESS_TIME, before)));
		List<TabEntry> after = Arrays.asList(entry("a", "1", 500, null, 0), entry("b", "2", 300, null, 0));
		assertEquals(Arrays.asList("1", "2"), ids(sorted(GroupSortMode.ACCESS_TIME, after)));
	}

	@Test
	void modificationTimeMostRecentFirstNullLast() {
		List<TabEntry> in = Arrays.asList(entry("a", "1", 0, 10L, 0), entry("b", "2", 0, null, 0),
				entry("c", "3", 0, 30L, 0), entry("d", "4", 0, 20L, 0));
		assertEquals(Arrays.asList("3", "4", "1", "2"), ids(sorted(GroupSortMode.MODIFICATION_TIME, in)));
	}

	@Test
	void severalUnknownModificationTimesAreDeterministicAndLast() {
		List<TabEntry> in = new ArrayList<TabEntry>(Arrays.asList(entry("z", "1", 0, null, 0),
				entry("m", "2", 0, null, 0), entry("a", "3", 0, null, 0), entry("known", "4", 0, 5L, 0)));
		List<String> expected = Arrays.asList("4", "3", "2", "1");
		for (long seed = 1; seed <= 10; seed++) {
			Collections.shuffle(in, new Random(seed));
			assertEquals(expected, ids(sorted(GroupSortMode.MODIFICATION_TIME, in)), "seed " + seed);
		}
	}

	@Test
	void modificationTimestampChangeReorders() {
		List<TabEntry> before = Arrays.asList(entry("a", "1", 0, 10L, 0), entry("b", "2", 0, 20L, 0));
		assertEquals(Arrays.asList("2", "1"), ids(sorted(GroupSortMode.MODIFICATION_TIME, before)));
		// "a" saved -> newer modification time
		List<TabEntry> after = Arrays.asList(entry("a", "1", 0, 99L, 0), entry("b", "2", 0, 20L, 0));
		assertEquals(Arrays.asList("1", "2"), ids(sorted(GroupSortMode.MODIFICATION_TIME, after)));
	}

	@Test
	void unknownModificationBecomesKnownAfterSave() {
		List<TabEntry> before = Arrays.asList(entry("a", "1", 0, null, 0), entry("b", "2", 0, 20L, 0));
		assertEquals(Arrays.asList("2", "1"), ids(sorted(GroupSortMode.MODIFICATION_TIME, before)));
		List<TabEntry> after = Arrays.asList(entry("a", "1", 0, 30L, 0), entry("b", "2", 0, 20L, 0));
		assertEquals(Arrays.asList("1", "2"), ids(sorted(GroupSortMode.MODIFICATION_TIME, after)));
	}

	@Test
	void manualHonoursManualIndex() {
		List<TabEntry> in = Arrays.asList(entry("a", "1", 0, null, 2), entry("b", "2", 0, null, 0),
				entry("c", "3", 0, null, 1), entry("d", "4", 0, null, -1));
		assertEquals(Arrays.asList("4", "2", "3", "1"), ids(sorted(GroupSortMode.MANUAL, in)));
	}

	@Test
	void manualEqualIndexFallsBackToNameThenId() {
		List<TabEntry> in = Arrays.asList(entry("b", "1", 0, null, 0), entry("a", "2", 0, null, 0));
		assertEquals(Arrays.asList("2", "1"), ids(sorted(GroupSortMode.MANUAL, in)));
	}

	@Test
	void fromStringDefaultsToName() {
		assertEquals(GroupSortMode.NAME, GroupSortMode.fromString(null));
		assertEquals(GroupSortMode.NAME, GroupSortMode.fromString(""));
		assertEquals(GroupSortMode.NAME, GroupSortMode.fromString("  "));
		assertEquals(GroupSortMode.NAME, GroupSortMode.fromString("bogus"));
		assertEquals(GroupSortMode.NAME, GroupSortMode.DEFAULT);
	}

	@Test
	void fromStringParsesAllModesCaseInsensitively() {
		for (GroupSortMode m : GroupSortMode.values()) {
			assertEquals(m, GroupSortMode.fromString(m.name()));
			assertEquals(m, GroupSortMode.fromString(m.name().toLowerCase()));
			assertEquals(m, GroupSortMode.fromString(" " + m.name() + " "));
		}
		assertEquals(4, GroupSortMode.values().length);
	}

	@Test
	void nullModeUsesDefaultNameComparator() {
		List<TabEntry> in = Arrays.asList(entry("b", "1", 0, null, 0), entry("a", "2", 0, null, 0));
		List<TabEntry> l = new ArrayList<TabEntry>(in);
		Collections.sort(l, TabEntryComparators.forMode(null));
		assertEquals(Arrays.asList("2", "1"), ids(l));
	}

	@Test
	void independentSortingInTwoGroupsKeepsMembership() {
		List<TabEntry> groupA = Arrays.asList(entry("b.txt", "a1", 5, 1L, 0), entry("a.txt", "a2", 9, 2L, 1),
				entry("c.txt", "a3", 1, 3L, 2));
		List<TabEntry> groupB = Arrays.asList(entry("y.txt", "b1", 5, 1L, 0), entry("x.txt", "b2", 9, 2L, 1),
				entry("z.txt", "b3", 1, 3L, 2));
		GroupModel ga = new GroupModel("ga", "A", "P", GroupSortMode.NAME, true, true, 0);
		GroupModel gb = new GroupModel("gb", "B", "P", GroupSortMode.ACCESS_TIME, true, true, 1);
		List<TabEntry> sa = sorted(ga.getSortMode(), groupA);
		List<TabEntry> sb = sorted(gb.getSortMode(), groupB);
		assertEquals(Arrays.asList("a2", "a1", "a3"), ids(sa));
		assertEquals(Arrays.asList("b2", "b1", "b3"), ids(sb));
		// changing only group B's mode leaves group A's order untouched
		gb.setSortMode(GroupSortMode.MODIFICATION_TIME);
		assertEquals(Arrays.asList("b3", "b2", "b1"), ids(sorted(gb.getSortMode(), groupB)));
		assertEquals(Arrays.asList("a2", "a1", "a3"), ids(sorted(ga.getSortMode(), groupA)));
	}

	@Test
	void sortDoesNotMutateMembershipOrInput() {
		GroupModel g = new GroupModel("g", "G", "P", GroupSortMode.NAME, true, true, 0);
		g.addMember("3");
		g.addMember("1");
		g.addMember("2");
		List<TabEntry> in = Arrays.asList(entry("c", "3", 0, null, 0), entry("a", "1", 0, null, 0),
				entry("b", "2", 0, null, 0));
		List<String> membersBefore = g.getMembers();
		List<String> inBefore = ids(in);
		List<TabEntry> out = sorted(GroupSortMode.NAME, in);
		assertEquals(Arrays.asList("1", "2", "3"), ids(out));
		assertEquals(membersBefore, g.getMembers());
		assertEquals(inBefore, ids(in));
		assertEquals(3, out.size());
	}

	@Test
	void sortingAfterOpenAndCloseOfTabs() {
		List<TabEntry> open = new ArrayList<TabEntry>(Arrays.asList(entry("b", "2", 0, null, 0), entry("d", "4", 0, null, 0)));
		assertEquals(Arrays.asList("2", "4"), ids(sorted(GroupSortMode.NAME, open)));
		open.add(entry("a", "1", 0, null, 0)); // open
		open.add(entry("c", "3", 0, null, 0)); // open
		assertEquals(Arrays.asList("1", "2", "3", "4"), ids(sorted(GroupSortMode.NAME, open)));
		open.removeIf(e -> e.getId().equals("2")); // close "b"
		assertEquals(Arrays.asList("1", "3", "4"), ids(sorted(GroupSortMode.NAME, open)));
		open.clear();
		assertTrue(sorted(GroupSortMode.NAME, open).isEmpty());
	}

	@Test
	void identicalNamesAndTimestampsAreOrderedDeterministicallyByKeyThenId() {
		List<TabEntry> base = new ArrayList<TabEntry>();
		for (GroupSortMode mode : GroupSortMode.values()) {
			base.clear();
			// same name, same timestamps, same manual index; differ by key and/or id
			base.add(new TabEntry("same", TabKey.of("ed", "P", "/P/x"), "id-2", 7, 7L, 3));
			base.add(new TabEntry("same", TabKey.of("ed", "P", "/P/a"), "id-9", 7, 7L, 3));
			base.add(new TabEntry("same", TabKey.of("ed", "P", "/P/x"), "id-1", 7, 7L, 3));
			base.add(new TabEntry("Same", TabKey.of("ed", "P", "/P/x"), "id-1", 7, 7L, 3));
			base.add(new TabEntry("same", TabKey.of("ed", "P", "/P/m"), "id-5", 7, 7L, 3));
			List<String> expected = null;
			for (long seed = 1; seed <= 25; seed++) {
				List<TabEntry> shuffled = new ArrayList<TabEntry>(base);
				Collections.shuffle(shuffled, new Random(seed));
				List<String> got = describe(sorted(mode, shuffled));
				if (expected == null) {
					expected = got;
				}
				assertEquals(expected, got, mode + " seed " + seed);
			}
			List<String> sameLower = new ArrayList<String>();
			for (String s : expected) {
				if (s.startsWith("same|")) {
					sameLower.add(s);
				}
			}
			assertEquals(Arrays.asList("same|ed|P|/P/a|id-9", "same|ed|P|/P/m|id-5", "same|ed|P|/P/x|id-1",
					"same|ed|P|/P/x|id-2"), sameLower, "key then id tie-break in " + mode);
		}
	}

	private static List<String> describe(List<TabEntry> l) {
		List<String> out = new ArrayList<String>();
		for (TabEntry e : l) {
			out.add(e.getDisplayName() + "|" + e.getKey() + "|" + e.getId());
		}
		return out;
	}

	@Test
	void nullKeyIsSupported() {
		TabEntry a = new TabEntry("n", null, "1", 0, null, 0);
		TabEntry b = new TabEntry("n", TabKey.of("e", "P", "/x"), "2", 0, null, 0);
		List<TabEntry> l = sorted(GroupSortMode.NAME, Arrays.asList(b, a));
		assertEquals(Arrays.asList("1", "2"), ids(l)); // "" < "e|P|/x"
	}

	private static List<TabEntry> randomEntries(int n, long seed) {
		Random r = new Random(seed);
		List<TabEntry> l = new ArrayList<TabEntry>();
		for (int i = 0; i < n; i++) {
			String name = "n" + r.nextInt(Math.max(3, n / 4));
			if (r.nextBoolean()) {
				name = name.toUpperCase();
			}
			Long mod = r.nextInt(4) == 0 ? null : Long.valueOf(r.nextInt(Math.max(3, n / 4)));
			l.add(new TabEntry(name, TabKey.of("e", "P", "/P/" + r.nextInt(Math.max(3, n / 3))), "id" + i,
					r.nextInt(Math.max(3, n / 4)), mod, r.nextInt(Math.max(3, n / 4))));
		}
		return l;
	}

	private static int sgn(int x) {
		return Integer.compare(x, 0);
	}

	@Test
	void comparatorContractAntisymmetryTransitivityAndNoFalseEquality() {
		List<TabEntry> set = randomEntries(60, 42L);
		for (GroupSortMode mode : GroupSortMode.values()) {
			Comparator<TabEntry> c = TabEntryComparators.forMode(mode);
			for (TabEntry a : set) {
				assertEquals(0, c.compare(a, a));
				for (TabEntry b : set) {
					assertEquals(sgn(c.compare(a, b)), -sgn(c.compare(b, a)), mode + " antisymmetry");
					if (a != b) {
						// ids are unique so distinct entries never compare equal
						assertNotEquals(0, c.compare(a, b), mode + " distinct entries must not tie");
					}
				}
			}
			for (TabEntry a : set) {
				for (TabEntry b : set) {
					if (c.compare(a, b) <= 0) {
						for (TabEntry d : set) {
							if (c.compare(b, d) <= 0) {
								assertTrue(c.compare(a, d) <= 0, mode + " transitivity");
							}
						}
					}
				}
			}
		}
	}

	@Test
	void shuffledInputAlwaysYieldsIdenticalOrderForRandomData() {
		List<TabEntry> set = randomEntries(300, 7L);
		for (GroupSortMode mode : GroupSortMode.values()) {
			List<String> expected = ids(sorted(mode, set));
			for (long seed = 100; seed < 105; seed++) {
				List<TabEntry> shuffled = new ArrayList<TabEntry>(set);
				Collections.shuffle(shuffled, new Random(seed));
				assertEquals(expected, ids(sorted(mode, shuffled)), mode + " seed " + seed);
			}
		}
	}

	@Test
	void largeSetSortsCorrectlyAndFast() {
		List<TabEntry> big = randomEntries(5000, 99L);
		for (GroupSortMode mode : GroupSortMode.values()) {
			List<TabEntry> out = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> sorted(mode, big));
			assertEquals(5000, out.size());
			Comparator<TabEntry> c = TabEntryComparators.forMode(mode);
			for (int i = 1; i < out.size(); i++) {
				assertTrue(c.compare(out.get(i - 1), out.get(i)) < 0, mode + " not sorted at " + i);
			}
		}
		// spot-check semantics on the big set
		List<TabEntry> byAccess = sorted(GroupSortMode.ACCESS_TIME, big);
		for (int i = 1; i < byAccess.size(); i++) {
			assertTrue(byAccess.get(i - 1).getLastAccessTime() >= byAccess.get(i).getLastAccessTime());
		}
		List<TabEntry> byMod = sorted(GroupSortMode.MODIFICATION_TIME, big);
		boolean seenNull = false;
		for (TabEntry e : byMod) {
			if (e.getModificationTime() == null) {
				seenNull = true;
			} else {
				assertTrue(!seenNull, "known modification time after unknown");
			}
		}
	}
}
