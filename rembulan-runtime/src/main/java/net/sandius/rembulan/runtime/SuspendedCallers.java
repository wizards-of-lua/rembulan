/*
 * Copyright 2026 Michael Karneim
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.impl.DefaultSavedState;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The calls that waited for a call that failed. After a call was paused (or its coroutine
 * yielded) and resumed, its callers are no longer in the Java stack: only the resumed call and
 * what it called since are. An error it raises passes the waiting callers on its way out, and
 * they are added to it as this suppressed exception, as the elements of its stack trace, the
 * innermost first: a compiled Lua function as {@code <class>.run(<chunk name>:<line>)}, at the
 * line of the call it waited for; a Java function as {@code <class>.resume}. Below the Lua frames
 * of the error's own stack trace (of its innermost cause, see {@link #of(Throwable)}), they are
 * the Lua call stack at the error.
 *
 * <p>A host reads them with {@link #of(Throwable)}; a Java stack trace of the error shows them
 * as its suppressed exception. An error that suppressed exceptions are disabled for gets none.</p>
 */
public final class SuspendedCallers extends Throwable {

	private static final long serialVersionUID = 1L;

	/**
	 * The name of the static string field of a compiled function with the line of each of its
	 * resumption points ({@link #encodeLines(Map)}).
	 */
	public static final String LINES_FIELD_NAME = "$resumeLines";

	// the callers added since the stack trace was last set: setting it copies the whole array,
	// so it is set once where the error stops passing callers (settle), not for each of them
	private final List<StackTraceElement> added = new ArrayList<>();

	private SuspendedCallers() {
		super("the calls that waited for the one that failed", null, false, true);
	}

	@Override
	public synchronized Throwable fillInStackTrace() {
		return this;  // its stack trace is the callers, not where it was made
	}

	@Override
	public StackTraceElement[] getStackTrace() {
		settle();
		return super.getStackTrace();
	}

	private synchronized void settle() {
		if (!added.isEmpty()) {
			StackTraceElement[] before = super.getStackTrace();
			StackTraceElement[] now = Arrays.copyOf(before, before.length + added.size());
			for (int i = 0; i < added.size(); i++) {
				now[before.length + i] = added.get(i);
			}
			added.clear();
			setStackTrace(now);
		}
	}

	/**
	 * Makes the callers added to an error part of its stack trace: called where the error stops
	 * passing waiting callers, before anyone else sees it (a protected call that takes it, the
	 * host that gets it).
	 */
	static void settle(Throwable error) {
		SuspendedCallers callers = in(error);
		if (callers != null) {
			callers.settle();
		}
	}

	/**
	 * Returns the waiting callers that an error and its causes passed, the innermost first. An
	 * error raised again as a new one with the first as its cause (as by a function that
	 * {@code coroutine.wrap} made) passes the rest of the calls: the callers of its innermost
	 * cause come first.
	 *
	 * @param error  the error, or an exception it caused
	 * @return  the callers that the error and its causes passed; empty if none
	 */
	public static List<StackTraceElement> of(Throwable error) {
		Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
		List<StackTraceElement> result = new ArrayList<>();
		for (Throwable t = error; t != null && seen.add(t); t = t.getCause()) {
			SuspendedCallers callers = in(t);
			if (callers != null) {
				result.addAll(0, Arrays.asList(callers.getStackTrace()));
			}
		}
		return Collections.unmodifiableList(result);
	}

	/** Adds a waiting caller that an error passes, outside of those it passed before. */
	static void add(Throwable error, ResumeInfo caller) {
		if (FrameMover.returnsNothing(caller) || Coroutine.isBootstrap(caller)) {
			return;  // what a paused call of a deleted function became; what calls a coroutine's body
		}
		SuspendedCallers callers = in(error);
		if (callers == null) {
			callers = new SuspendedCallers();
			error.addSuppressed(callers);
		}
		callers.added.add(elementOf(caller));
	}

	private static @Nullable SuspendedCallers in(Throwable t) {
		for (Throwable s : t.getSuppressed()) {
			if (s instanceof SuspendedCallers) {
				return (SuspendedCallers) s;
			}
		}
		return null;
	}

	/**
	 * A waiting caller as an element of a stack trace: {@code <class>.run(<chunk name>:<line>)}
	 * for a compiled Lua function, {@code <class>.resume} for another one.
	 */
	static StackTraceElement elementOf(ResumeInfo caller) {
		Class<?> type = caller.resumable.getClass();
		Lines lines = LINES.get(type);
		if (lines == null) {
			return new StackTraceElement(type.getName(), "resume", null, -1);
		}
		Integer line = caller.savedState instanceof DefaultSavedState
				? lines.byState.get(((DefaultSavedState) caller.savedState).resumptionPoint())
				: null;
		return new StackTraceElement(type.getName(), "run", lines.chunkName,
				line != null ? line : -1);
	}

	/**
	 * Returns the lines of the resumption points of a compiled function as a string:
	 * {@code <state>:<line>}, separated by {@code ';'}.
	 *
	 * @param lines  the line of each resumption point, by its state
	 * @return  the string
	 */
	public static String encodeLines(Map<Integer, Integer> lines) {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Integer, Integer> e : lines.entrySet()) {
			sb.append(sb.length() > 0 ? ";" : "").append(e.getKey()).append(':').append(e.getValue());
		}
		return sb.toString();
	}

	/** The chunk and the lines of the resumption points of a compiled function. */
	private static final class Lines {
		final String chunkName;
		final Map<Integer, Integer> byState = new TreeMap<>();

		Lines(String chunkName, @Nullable String encoded) {
			this.chunkName = chunkName;
			if (encoded == null || encoded.isEmpty()) {
				return;
			}
			for (String entry : encoded.split(";")) {
				int colon = entry.indexOf(':');
				byState.put(Integer.parseInt(entry.substring(0, colon)),
						Integer.parseInt(entry.substring(colon + 1)));
			}
		}
	}

	/** The lines of a compiled function, or {@code null} for a class that is none. */
	private static final ClassValue<Lines> LINES = new ClassValue<Lines>() {
		@Override
		protected @Nullable Lines computeValue(Class<?> type) {
			String chunkName;
			try {
				Field chunk = type.getField(DebugFrame.CHUNK_FIELD_NAME);
				chunkName = (String) chunk.get(null);
			}
			catch (NoSuchFieldException | IllegalAccessException | ClassCastException ex) {
				return null;
			}
			String encoded;
			try {
				encoded = (String) type.getField(LINES_FIELD_NAME).get(null);
			}
			catch (NoSuchFieldException | IllegalAccessException | ClassCastException ex) {
				encoded = null;  // compiled before the compiler wrote them
			}
			return new Lines(chunkName, encoded);
		}
	};

}
