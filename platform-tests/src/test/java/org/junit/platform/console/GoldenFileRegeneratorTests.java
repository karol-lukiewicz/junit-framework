/*
 * Copyright 2015-2026 the original author or authors.
 *
 * All rights reserved. This program and the accompanying materials are
 * made available under the terms of the Eclipse Public License v2.0 which
 * accompanies this distribution and is available at
 *
 * https://www.eclipse.org/legal/epl-v20.html
 */

package org.junit.platform.console;

import static java.util.Collections.emptyList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertLinesMatch;
import static org.junit.platform.console.GoldenFileRegenerator.merge;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Unit tests for the match-preserving merge in {@link GoldenFileRegenerator}.
 *
 * @since 6.2
 */
class GoldenFileRegeneratorTests {

	@Test
	@DisplayName("(a) fully matching input is returned unchanged (equal to expected)")
	void fullMatchReturnsExpected() {
		var expected = List.of("alpha", "beta", "gamma");
		var actual = List.of("alpha", "beta", "gamma");
		assertEquals(expected, merge(expected, actual));
	}

	@Test
	@DisplayName("(b) a regex line that still matches is preserved in regex form")
	void matchingRegexLineIsPreserved() {
		var expected = List.of("Test run finished after [\\d]+ ms");
		var actual = List.of("Test run finished after 13 ms");
		// The regex must survive so the next run still matches a different timestamp.
		assertEquals(expected, merge(expected, actual));
	}

	@Test
	@DisplayName("(c) a changed literal line is replaced by the actual line")
	void changedLiteralLineIsReplaced() {
		var expected = List.of("alpha", "old value", "gamma");
		var actual = List.of("alpha", "new value", "gamma");
		assertEquals(actual, merge(expected, actual));
	}

	@Test
	@DisplayName("(d) an unlimited fast-forward marker with a matching tail is preserved")
	void fastForwardMarkerIsPreserved() {
		var expected = List.of("caught: java.lang.RuntimeException", ">> STACKTRACE >>",
			"\\| \\| \\|  duration: [\\d]+ ms");
		var actual = List.of("caught: java.lang.RuntimeException", "\tat com.example.Foo.bar(Foo.java:1)",
			"\tat com.example.Baz.qux(Baz.java:2)", "| | |  duration: 7 ms");
		// The marker and the trailing regex both survive; the stack-trace lines are skipped.
		assertEquals(expected, merge(expected, actual));
	}

	@Test
	@DisplayName("(d') a terminal unlimited fast-forward marker consumes the remaining output")
	void terminalFastForwardMarkerConsumesRest() {
		var expected = List.of("header", ">> tail >>");
		var actual = List.of("header", "line 1", "line 2", "line 3");
		assertEquals(expected, merge(expected, actual));
	}

	@Test
	@DisplayName("(d'') a fast-forward marker over an empty region is dropped (must not outlive the output)")
	void fastForwardMarkerOverEmptyRegionIsDropped() {
		var expected = List.of("caught: X", ">> STACKTRACE >>", "end");
		var actual = List.of("caught: X", "end");
		var merged = merge(expected, actual);
		// Keeping the marker here would make merged longer than actual and fail the next run.
		assertLinesMatch(merged, actual);
		assertEquals(actual, merged);
	}

	@Test
	@DisplayName("(e1) lines appended at the end are taken from the actual output")
	void appendedTailLinesAreAdded() {
		var expected = List.of("alpha", "beta");
		var actual = List.of("alpha", "beta", "gamma", "delta");
		assertEquals(actual, merge(expected, actual));
	}

	@Test
	@DisplayName("(e2) lines removed from the end are dropped")
	void removedTailLinesAreDropped() {
		var expected = List.of("alpha", "beta", "gamma", "delta");
		var actual = List.of("alpha", "beta");
		assertEquals(actual, merge(expected, actual));
	}

	@Test
	@DisplayName("(e3) a line inserted in the middle appears in the merged output")
	void insertedMiddleLineIsAdded() {
		var expected = List.of("alpha", "gamma");
		var actual = List.of("alpha", "beta", "gamma");
		var merged = merge(expected, actual);
		assertLinesMatch(merged, actual);
		// The stable framing lines survive; the merge stays valid for the next run.
		assertEquals(actual, merged);
	}

	@Test
	@DisplayName("(g1) an empty golden file adopts the full actual output")
	void emptyExpectedAdoptsActual() {
		assertEquals(List.of("alpha", "beta"), merge(emptyList(), List.of("alpha", "beta")));
	}

	@Test
	@DisplayName("(g2) empty actual output yields an empty merge")
	void emptyActualYieldsEmpty() {
		assertEquals(emptyList(), merge(List.of("alpha", "beta"), emptyList()));
	}

	@Test
	@DisplayName("(g3) two empty inputs merge to empty")
	void bothEmpty() {
		assertEquals(emptyList(), merge(emptyList(), emptyList()));
	}

	/**
	 * The matrix that drives the two universal invariants: correctness (h) and idempotence (f).
	 */
	static Stream<Arguments> cases() {
		return Stream.of( //
			named("full match", List.of("a", "b", "c"), List.of("a", "b", "c")), //
			named("matching regex", List.of("after [\\d]+ ms"), List.of("after 42 ms")), //
			named("changed literal", List.of("a", "old", "c"), List.of("a", "new", "c")), //
			named("unlimited marker", List.of("head", ">> S T A C K >>", "dur [\\d]+ ms"),
				List.of("head", "at x", "at y", "dur 3 ms")), //
			named("terminal marker", List.of("head", ">> tail >>"), List.of("head", "l1", "l2")), //
			named("empty ff region", List.of("head", ">> gap >>", "foot"), List.of("head", "foot")), //
			named("empty ff region at end", List.of("head", ">> gap >>"), List.of("head")), //
			named("adjacent markers", List.of("head", ">> a >>", ">> b >>", "foot"),
				List.of("head", "x", "y", "foot")), //
			named("appended tail", List.of("a", "b"), List.of("a", "b", "c", "d")), //
			named("removed tail", List.of("a", "b", "c", "d"), List.of("a", "b")), //
			named("inserted middle", List.of("a", "c"), List.of("a", "b", "c")), //
			named("removed middle", List.of("a", "b", "c"), List.of("a", "c")), //
			named("numbered marker", List.of("head", ">> 2 >>", "foot"), List.of("head", "l1", "l2", "foot")), //
			named("empty expected", emptyList(), List.of("a", "b")), //
			named("empty actual", List.of("a", "b"), emptyList()), //
			named("both empty", emptyList(), emptyList()) //
		);
	}

	private static Arguments named(String name, List<String> expected, List<String> actual) {
		return Arguments.of(name, expected, actual);
	}

	@Nested
	class UniversalInvariants {

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("org.junit.platform.console.GoldenFileRegeneratorTests#cases")
		@DisplayName("(h) merge result always matches the actual output")
		void mergeResultMatchesActual(String name, List<String> expected, List<String> actual) {
			var merged = merge(expected, actual);
			// The regenerated golden file must pass the very next run against this output.
			assertLinesMatch(merged, actual);
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("org.junit.platform.console.GoldenFileRegeneratorTests#cases")
		@DisplayName("(f) merge is idempotent: merging the result again is a no-op")
		void mergeIsIdempotent(String name, List<String> expected, List<String> actual) {
			var once = merge(expected, actual);
			var twice = merge(once, actual);
			assertEquals(once, twice);
		}
	}

}
