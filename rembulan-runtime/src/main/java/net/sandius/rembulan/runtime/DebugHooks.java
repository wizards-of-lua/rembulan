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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Switches the debug hooks of code compiled with them ({@code CompilerSettings.debugHooks()}).
 * Such code calls {@link ExecutionContext#lineHook(String, int)} at the start of a line only when
 * {@link #stepping} is set or the line has a breakpoint, so that it runs almost as fast as code
 * without hooks while no debugger needs it.
 *
 * <p>Breakpoints are per chunk name and line, for all code of that chunk, also code compiled
 * later. They only select the lines that call the hook: a debugger decides in its
 * {@link SchedulingContext#lineHook(String, int, int)} whether to stop there (two debuggers may
 * share a chunk).</p>
 */
public final class DebugHooks {

	/** The name of the static {@code boolean[]} field of a compiled function: a breakpoint per line. */
	public static final String LINES_FIELD_NAME = "$lines";

	/**
	 * When set, all code compiled with debug hooks calls the line hook at every line (a debugger
	 * that steps). Read by compiled code without synchronization: set it on the thread that runs
	 * the Lua code.
	 */
	public static boolean stepping;

	/** The breakpoint arrays of the code compiled so far, by chunk name. */
	private static final Map<String, List<boolean[]>> ARRAYS = new HashMap<>();
	/** The breakpoints, by chunk name. */
	private static final Map<String, Set<Integer>> BREAKPOINTS = new HashMap<>();

	private DebugHooks() {
	}

	/**
	 * Returns the breakpoint array of a function compiled with debug hooks: called when its class
	 * is initialised. The functions of a chunk share an array if it is long enough.
	 *
	 * @param chunkName  the name of the chunk
	 * @param length  the length the array needs: the highest line of the function + 1
	 * @return  the array, with the breakpoints of the chunk set
	 */
	public static synchronized boolean[] lines(String chunkName, int length) {
		List<boolean[]> arrays = ARRAYS.get(chunkName);
		if (arrays == null) {
			arrays = new ArrayList<>();
			ARRAYS.put(Objects.requireNonNull(chunkName), arrays);
		}
		for (boolean[] a : arrays) {
			if (a.length >= length) {
				return a;
			}
		}
		boolean[] a = new boolean[length];
		Set<Integer> bps = BREAKPOINTS.get(chunkName);
		if (bps != null) {
			for (int line : bps) {
				if (line >= 0 && line < length) {
					a[line] = true;
				}
			}
		}
		arrays.add(a);
		return a;
	}

	/**
	 * Sets or clears a breakpoint: code of the chunk {@code chunkName} compiled with debug hooks
	 * calls the line hook at {@code line}.
	 *
	 * @param chunkName  the name of the chunk
	 * @param line  the line
	 * @param on  whether the line hook is called at that line
	 */
	public static synchronized void setBreakpoint(String chunkName, int line, boolean on) {
		Set<Integer> bps = BREAKPOINTS.get(chunkName);
		if (bps == null) {
			bps = new HashSet<>();
			BREAKPOINTS.put(Objects.requireNonNull(chunkName), bps);
		}
		if (on) {
			bps.add(line);
		}
		else {
			bps.remove(line);
		}
		List<boolean[]> arrays = ARRAYS.get(chunkName);
		if (arrays != null) {
			for (boolean[] a : arrays) {
				if (line >= 0 && line < a.length) {
					a[line] = on;
				}
			}
		}
	}

	/**
	 * Clears all breakpoints of a chunk.
	 *
	 * @param chunkName  the name of the chunk
	 */
	public static synchronized void clearBreakpoints(String chunkName) {
		Set<Integer> bps = BREAKPOINTS.remove(chunkName);
		if (bps != null) {
			for (int line : bps) {
				setBreakpoint(chunkName, line, false);
			}
			BREAKPOINTS.remove(chunkName);
		}
	}

}
