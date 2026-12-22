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

import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Moves the innermost frame of a paused call to another statement of its function.
 */
final class FrameJumper {

	private FrameJumper() {
		// not to be instantiated
	}

	// the columns of the statements that start in a line of the frame's function
	static List<Integer> targets(Continuation continuation, int line) {
		List<Integer> result = new ArrayList<>();
		Cons<Coroutine> cs = Call.coroutinesOf(continuation);
		ResumeInfo top = cs != null ? innermost(cs.car) : null;
		DebugInfo info = top != null ? DebugInfo.of(top.resumable.getClass()) : null;
		if (info == null) {
			return result;
		}
		for (DebugInfo.Point p : info.points()) {
			if (p.kind == DebugInfo.Kind.STATEMENT && p.line == line && !result.contains(p.column)) {
				result.add(p.column);
			}
		}
		Collections.sort(result);
		return result;
	}

	// column 0: the first statement in the line; false if no statement starts there
	static boolean jump(Continuation continuation, int line, int column) {
		Cons<Coroutine> cs = Call.coroutinesOf(continuation);
		ResumeInfo f = cs != null ? innermost(cs.car) : null;
		if (cs == null || f == null) {
			return false;
		}
		Coroutine co = cs.car;
		DebugInfo info = DebugInfo.of(f.resumable.getClass());
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return false;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = info.point(state.resumptionPoint());
		if (p == null) {
			return false;
		}
		DebugInfo.Point to = null;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.STATEMENT && q.line == line
					&& (column <= 0 || q.column == column) && (to == null || q.column < to.column)) {
				to = q;
			}
		}
		if (to == null) {
			return false;
		}
		FunctionInfo fn = FunctionInfo.of(f.resumable.getClass());
		@Nullable Object[] regs = new RegisterMapper(p, state.registers(), fn, to, fn,
				HotReload.IDENTITY).map(null);
		// (a frame above, of a deleted function, is dropped: the call is over)
		if (!co.replacePausedFrame(f, new ResumeInfo(f.resumable,
				new DefaultSavedState(to.state, regs)), true)) {
			return false;
		}
		co.stoppedError = null;
		return true;
	}

	// not that of a deleted function
	private static @Nullable ResumeInfo innermost(Coroutine co) {
		Cons<ResumeInfo> fs = co.pausedCallStack();
		if (fs != null && FrameMover.returnsNothing(fs.car)) {
			fs = fs.cdr;
		}
		return fs != null ? fs.car : null;
	}

}
