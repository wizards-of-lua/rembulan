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
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Moves the frames of a paused call stack to the newest versions of their functions.
 */
final class FrameMover {

	// where a frame goes in a version: the place, its registers, an exact match?; the registers
	// of the locals new there, by the positions of their declarations
	static final class Target {
		final DebugInfo.Point point;
		final @Nullable Object[] registers;
		final boolean exact;
		final Map<Position, Integer> newLocals;

		Target(DebugInfo.Point point, @Nullable Object[] registers, boolean exact,
				Map<Position, Integer> newLocals) {
			this.point = Objects.requireNonNull(point);
			this.registers = Objects.requireNonNull(registers);
			this.exact = exact;
			this.newLocals = Objects.requireNonNull(newLocals);
		}
	}

	// a frame in a new version; without one, its function is gone
	private static final class Moved {
		final @Nullable ResumeInfo frame;
		final boolean keepAbove;

		Moved(@Nullable ResumeInfo frame, boolean keepAbove) {
			this.frame = frame;
			this.keepAbove = keepAbove;
		}
	}

	private static final Moved GONE = new Moved(null, false);

	// the frame that a paused call of a deleted function becomes
	private static final Resumable RETURN_NOTHING = new Resumable() {
		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) {
			context.getReturnBuffer().setTo();
		}
	};

	private final Declarations.@Nullable Report report;

	/**
	 * @param report  gets what the declarations did, or {@code null}
	 */
	FrameMover(Declarations.@Nullable Report report) {
		this.report = report;
	}

	// whether a frame is what a paused call of a deleted function became: it returns nothing when
	// the call goes on; a debugger doesn't show it
	static boolean returnsNothing(ResumeInfo frame) {
		return frame.resumable == RETURN_NOTHING;
	}

	// the new stack (the innermost frame first), or the same if nothing changed
	@Nullable Cons<ResumeInfo> move(Coroutine coroutine, Cons<ResumeInfo> stack) {
		List<ResumeInfo> frames = new ArrayList<>();
		boolean any = false;
		for (Cons<ResumeInfo> c = stack; c != null; c = c.cdr) {
			frames.add(c.car);
			any |= HotReload.isSwapped(c.car.resumable.getClass());
		}
		if (!any) {
			return stack;
		}
		Collections.reverse(frames); // the outermost first
		List<Moved> moves = new ArrayList<>();
		for (ResumeInfo f : frames) {
			moves.add(moveToNewest(f));
		}
		List<ResumeInfo> result = new ArrayList<>();
		int dropped = 0;
		for (int i = 0; i < frames.size(); i++) {
			ResumeInfo f = frames.get(i);
			Moved m = moves.get(i);
			if (m == GONE) {
				// the function is gone, as if its body had been deleted: the call returns
				// nothing; the frames above are gone too
				result.add(new ResumeInfo(RETURN_NOTHING, null));
				dropped += debugFrames(frames, i);
				break;
			}
			if (i + 1 < frames.size() && moves.get(i + 1) == GONE) {
				// the function it waits for is gone: the frame goes on right after the call,
				// as after a step out of it, with no results (the call itself may have changed,
				// as an upvalue that became a global, if the function was a local)
				ResumeInfo after = moveAfterCall(f);
				if (after != null) {
					result.add(after);
					result.add(new ResumeInfo(RETURN_NOTHING, null));
					dropped += debugFrames(frames, i + 1);
					break;
				}
			}
			if (m == null) {
				result.add(f);
				continue;
			}
			result.add(m.frame);
			if (!m.keepAbove) {
				dropped += debugFrames(frames, i + 1);
				break;
			}
		}
		coroutine.debugDepth -= dropped;
		Cons<ResumeInfo> rebuilt = null;
		for (ResumeInfo f : result) {
			rebuilt = new Cons<>(f, rebuilt);
		}
		return rebuilt;
	}

	// how many of the frames from an index on are of functions compiled with debug hooks
	private static int debugFrames(List<ResumeInfo> frames, int from) {
		int n = 0;
		for (int i = from; i < frames.size(); i++) {
			if (DebugInfo.of(frames.get(i).resumable.getClass()) != null) {
				n++;
			}
		}
		return n;
	}

	// null: no newer version
	private @Nullable Moved moveToNewest(ResumeInfo f) {
		Class<?> type = f.resumable.getClass();
		if (Swap.isDeleted(type)) {
			return GONE;
		}
		return Swap.of(type) != null ? moveToNewest(f, false) : null;
	}

	// a frame that waits in a call goes right after it, where the results of the call wait in the
	// return buffer; null: it doesn't wait in a call, or its function is gone
	private @Nullable ResumeInfo moveAfterCall(ResumeInfo f) {
		DebugInfo info = DebugInfo.of(f.resumable.getClass());
		if (info == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = info.point(state.resumptionPoint());
		if (p == null || p.kind != DebugInfo.Kind.CALL || p.origin == null) {
			return null;
		}
		DebugInfo.Point after = null;
		for (DebugInfo.Point q : info.points()) {
			if (q.kind == DebugInfo.Kind.AFTER_CALL && p.origin.equals(q.origin)) {
				after = q;
			}
		}
		if (after == null) {
			return null;
		}
		// the same registers: both places are those of the call
		return moveToNewest(new ResumeInfo(f.resumable,
				new DefaultSavedState(after.state, state.registers())), true).frame;
	}

	private Moved moveToNewest(ResumeInfo f, boolean byPosition) {
		ResumeInfo current = f;
		boolean keepAbove = true;
		Swap s = Swap.of(f.resumable.getClass());
		while (s != null) {
			Target t = target(current, s, byPosition);
			if (t == null) {
				return GONE;
			}
			Object next = s.next(current.resumable);
			Declarations.declare(t, current.resumable.getClass(), next, s, report);
			current = new ResumeInfo((Resumable) next, new DefaultSavedState(t.point.state, t.registers));
			keepAbove &= t.exact;
			if (Swap.isDeleted(next.getClass())) {
				return GONE;
			}
			s = Swap.of(next.getClass());
		}
		return new Moved(current, keepAbove);
	}

	// null: nowhere; byPosition: a place whose origin isn't there may be found by its mapped
	// position (the place right after a call whose callee changed its shape)
	private static @Nullable Target target(ResumeInfo f, Swap s, boolean byPosition) {
		Class<?> from = f.resumable.getClass();
		DebugInfo oldInfo = DebugInfo.of(from);
		DebugInfo newInfo = DebugInfo.of(s.next);
		if (oldInfo == null || newInfo == null || !(f.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) f.savedState;
		DebugInfo.Point p = oldInfo.point(state.resumptionPoint());
		if (p == null) {
			return null;
		}
		PlaceFinder finder = new PlaceFinder(p, s.positions, newInfo);
		DebugInfo.Point np = finder.samePlace();
		if (np == null && byPosition) {
			np = finder.atPosition();
		}
		boolean exact = np != null;
		if (np == null) {
			np = finder.statementStart();
		}
		if (np == null) {
			return null;
		}
		RegisterMapper mapper = new RegisterMapper(p, state.registers(), FunctionInfo.of(from), np,
				FunctionInfo.of(s.next), s.positions);
		return new Target(np, mapper.map(s.generation), exact, mapper.newLocals());
	}

}
