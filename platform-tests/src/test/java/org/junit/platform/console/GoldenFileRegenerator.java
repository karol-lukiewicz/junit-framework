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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.PatternSyntaxException;

/**
 * Match-preserving merge of a golden "expected lines" file with freshly captured
 * "actual lines" output.
 *
 * <p>A naive regeneration that simply overwrites the golden file with the actual
 * output would destroy the tolerance the golden files rely on: regular-expression
 * lines (for example {@code Test run finished after [\d]+ ms}) would be replaced by
 * a literal timestamp that fails the next run, and fast-forward markers (for example
 * {@code >> STACKTRACE >>}) would be replaced by literal, environment-dependent
 * stack traces. This merge instead keeps every expected line that still matches its
 * actual counterpart — literally or as a regex or as a fast-forward marker — and only
 * rewrites lines that genuinely changed.
 *
 * <p>The matching semantics mirror
 * {@link org.junit.jupiter.api.Assertions#assertLinesMatch(List, List)}: a pair matches
 * when the lines are equal, when the actual line matches the expected line interpreted
 * as a regular expression, or via a fast-forward marker ({@code >> ... >>}) with an
 * optional numeric limit.
 *
 * <p>Guarantees (verified in {@code GoldenFileRegeneratorTests}):
 * <ul>
 *   <li><b>correctness</b> — {@code assertLinesMatch(merge(expected, actual), actual)}
 *       always passes, so a regenerated file passes the very next run;</li>
 *   <li><b>determinism</b> — the merge is a pure function of its two inputs;</li>
 *   <li><b>idempotence</b> — {@code merge(merge(e, a), a) == merge(e, a)}.</li>
 * </ul>
 *
 * <p>The API is intentionally free of console-specific types so the mechanism can be
 * reused for other line-based golden-file populations.
 *
 * @since 6.2
 */
final class GoldenFileRegenerator {

	private GoldenFileRegenerator() {
	}

	/**
	 * Merge {@code expectedLines} (the current golden file) with {@code actualLines}
	 * (freshly captured output), preserving expected lines that still match.
	 *
	 * @return the regenerated lines; {@code assertLinesMatch(result, actualLines)} passes
	 */
	static List<String> merge(List<String> expectedLines, List<String> actualLines) {
		List<String> merged = new ArrayList<>();
		Deque<String> expected = new ArrayDeque<>(expectedLines);
		Deque<String> actual = new ArrayDeque<>(actualLines);

		while (!expected.isEmpty()) {
			// Actual output ran out before the expected lines did: the trailing expected
			// lines have no counterpart to match against, so drop them.
			if (actual.isEmpty()) {
				break;
			}

			String expectedLine = expected.pop();
			String actualLine = actual.peek();

			// Equal or regex match: keep the expected line (this is what preserves regexes).
			if (matches(expectedLine, actualLine)) {
				merged.add(expectedLine);
				actual.pop();
				continue;
			}

			// Fast-forward marker in the expected line: keep the marker, skip the actual
			// lines it covers, mirroring assertLinesMatch's fast-forward handling.
			if (isFastForwardLine(expectedLine)) {
				int limit = parseFastForwardLimit(expectedLine);
				int remaining = actual.size();

				if (expected.isEmpty()) {
					// Terminal marker: unlimited consumes everything left; a numeric limit
					// must match the remaining count exactly to stay valid.
					if (limit == Integer.MAX_VALUE || limit == remaining) {
						merged.add(expectedLine);
						actual.clear();
						continue;
					}
					// Limit no longer matches: fall through to literal replacement below.
				}
				else if (limit != Integer.MAX_VALUE) {
					if (remaining >= limit) {
						merged.add(expectedLine);
						for (int i = 0; i < limit; i++) {
							actual.pop();
						}
						continue;
					}
					// Not enough actual lines left for the limit: fall through to literal.
				}
				else {
					// Unlimited, non-terminal: the marker stands in for the actual lines up to
					// the next expected line. If that next expected line already matches the
					// current actual line, the marker would cover zero lines — keeping it would
					// make the merged file longer than the actual output, which the next
					// assertLinesMatch rejects outright (it fails when expected has more lines
					// than actual, before any fast-forward walk). So keep the marker only when
					// it actually skips at least one line; otherwise drop it.
					String next = expected.peek();
					if (matches(next, actual.peek())) {
						continue;
					}
					merged.add(expectedLine);
					do {
						actual.pop();
					}
					while (!actual.isEmpty() && !matches(next, actual.peek()));
					continue;
				}
			}

			// No match and no usable marker: the expected line changed, was inserted, or was
			// removed. Take the actual line verbatim and try to resynchronise from there.
			merged.add(actualLine);
			actual.pop();
		}

		// Any actual lines beyond the expected ones are new output: append them verbatim.
		while (!actual.isEmpty()) {
			merged.add(actual.pop());
		}

		return merged;
	}

	/**
	 * Mirror of {@code AssertLinesMatch.matches}: equal, or the actual line matches the
	 * expected line as a regular expression.
	 */
	static boolean matches(String expectedLine, String actualLine) {
		if (expectedLine.equals(actualLine)) {
			return true;
		}
		try {
			return actualLine.matches(expectedLine);
		}
		catch (PatternSyntaxException ignore) {
			return false;
		}
	}

	/**
	 * Mirror of {@code AssertLinesMatch.isFastForwardLine}.
	 */
	static boolean isFastForwardLine(String line) {
		line = line.strip();
		return line.length() >= 4 && line.startsWith(">>") && line.endsWith(">>");
	}

	/**
	 * Mirror of {@code AssertLinesMatch.parseFastForwardLimit}: a positive integer between
	 * the markers is the limit; anything else means "unlimited".
	 */
	static int parseFastForwardLimit(String fastForwardLine) {
		fastForwardLine = fastForwardLine.strip();
		String text = fastForwardLine.substring(2, fastForwardLine.length() - 2).strip();
		try {
			int limit = Integer.parseInt(text);
			return limit > 0 ? limit : Integer.MAX_VALUE;
		}
		catch (NumberFormatException e) {
			return Integer.MAX_VALUE;
		}
	}

}
