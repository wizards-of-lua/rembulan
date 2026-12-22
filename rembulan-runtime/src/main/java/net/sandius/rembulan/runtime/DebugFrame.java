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

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.exec.InvalidContinuationException;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.util.Cons;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A frame of a paused Lua call, for a debugger: the function, and, if it was compiled with debug
 * hooks, its chunk, the line it stopped at and the values of its local variables there. While the
 * call is paused, a debugger can set its locals and upvalues ({@link #setLocal},
 * {@link #setUpvalue}); the call goes on with the new values.
 */
public final class DebugFrame {

	/**
	 * The name of the static string field of a function compiled with debug hooks that holds its
	 * debug info ({@link DebugInfo#encode()}): its lines, statements, calls and locals.
	 */
	public static final String DEBUG_FIELD_NAME = "$debug";

	/** The name of the constant string field of a compiled function that holds its chunk name. */
	public static final String CHUNK_FIELD_NAME = "$chunk";

	/** The function of this frame. */
	public final Object function;
	/** The chunk the function is in, or {@code null} if it has no debug info. */
	public final @Nullable String chunkName;
	/** The line the frame stopped at, or 0 if unknown. */
	public final int line;
	/**
	 * The column the frame stopped at, or 0 if unknown: of the statement that starts there, or
	 * of the call (its arguments) that the frame waits for or that has just returned. Columns
	 * count bytes of the source, the first is 1.
	 */
	public final int column;
	/** What kind of place the frame stopped at. */
	public final Place place;
	/**
	 * The name of the frame's function where the code defines it: {@code M.inner} for
	 * {@code function M.inner()} (also {@code function M:inner()}), {@code helper} for
	 * {@code local function helper()} or {@code local helper = function() ... end}; {@code ""}
	 * for a function without one (a function literal passed on, the main chunk, a function
	 * without debug info).
	 */
	public final String functionName;
	/** Whether the frame's function is the main chunk of its chunk (code with debug info). */
	public final boolean mainChunk;

	/** The kind of place a frame stopped at. */
	public enum Place {
		/** a statement starts */
		STATEMENT,
		/** the head of a loop (the next round starts) */
		LOOP_HEAD,
		/** a call: the frame waits for the function it called */
		CALL,
		/** a call has just returned, inside the statement that made it */
		AFTER_CALL,
		/**
		 * an error raised in the statement that starts there (or the head of a loop) stopped
		 * the frame (see {@link SchedulingContext#errorHook(Throwable, boolean)})
		 */
		ERROR,
		/** another place inside a statement */
		OTHER,
		/** a function without debug info */
		UNKNOWN;

		static Place of(DebugInfo.Kind kind) {
			switch (kind) {
				case STATEMENT: return STATEMENT;
				case LOOP_HEAD: return LOOP_HEAD;
				case CALL: return CALL;
				case AFTER_CALL: return AFTER_CALL;
				case ERROR: return ERROR;
				default: return OTHER;
			}
		}
	}
	/** The local variables in scope there, by name, in the order of their declaration. */
	public final Map<String, Object> locals;
	/**
	 * The upvalues of the function (the locals of enclosing functions it uses; {@code _ENV} for
	 * the globals), by name.
	 */
	public final Map<String, Object> upvalues;
	/**
	 * The locals of enclosing functions that the function can see but doesn't use, by name: code
	 * compiled with debug hooks keeps them for a hot reload. A name means one of them in an
	 * expression a debugger evaluates in this frame; {@link #getUpvalue} and {@link #setUpvalue}
	 * reach them too.
	 */
	public final Map<String, Object> keptUpvalues;

	private final Map<String, Object> localValues;
	private final Map<String, Object> upvalueValues;
	private final Map<String, Object> keptValues;
	/** The coroutine whose paused call stack holds this frame; null for a frame without one. */
	private final Coroutine coroutine;
	/** This frame on that stack (replaced when a local changes). */
	private ResumeInfo resumeInfo;
	private final @Nullable DebugInfo info;

	private DebugFrame(Object function, @Nullable String chunkName, int line, int column, Place place,
			Map<String, Object> locals, Coroutine coroutine, ResumeInfo resumeInfo, @Nullable DebugInfo info) {
		this.function = function;
		this.chunkName = chunkName;
		this.line = line;
		this.column = column;
		this.place = place;
		FunctionInfo fn = info != null ? FunctionInfo.of(function.getClass()) : null;
		this.functionName = fn != null ? fn.name : "";
		this.mainChunk = fn != null && fn.isMainChunk();
		this.localValues = locals;
		this.locals = Collections.unmodifiableMap(locals);
		this.upvalueValues = upvaluesOf(function, UPVALUE_FIELDS);
		this.upvalues = Collections.unmodifiableMap(upvalueValues);
		this.keptValues = upvaluesOf(function, KEPT_FIELDS);
		this.keptUpvalues = Collections.unmodifiableMap(keptValues);
		this.coroutine = coroutine;
		this.resumeInfo = resumeInfo;
		this.info = info;
	}

	/**
	 * Returns the value of a local variable of this frame now: unlike {@link #locals}, it sees the
	 * changes that closures sharing the local made since.
	 *
	 * @param name  the name of the local
	 * @return  its value, or {@code null} if the frame has no such local
	 */
	public @Nullable Object getLocal(String name) {
		Variable v = sharedLocal(name);
		return v != null ? v.get() : localValues.get(name);
	}

	/**
	 * Returns the value of an upvalue of this frame's function now, also of a kept one
	 * ({@link #keptUpvalues}): unlike {@link #upvalues}, it sees the changes made since.
	 *
	 * @param name  the name of the upvalue
	 * @return  its value, or {@code null} if the function has no such upvalue
	 */
	public @Nullable Object getUpvalue(String name) {
		Variable v = upvalueVariable(name);
		return v != null ? v.get() : null;
	}

	/** The register of the local that {@link #locals} shows under this name, or {@code null}. */
	private static @Nullable Integer register(DebugInfo info, DefaultSavedState state, String name) {
		DebugInfo.Point p = info.point(state.resumptionPoint());
		Integer register = null;
		if (p != null) {
			for (DebugInfo.Register r : p.registers) {
				if (r.local != null && r.local.name().equals(name)) {
					register = r.index; // the last one: it shadows the others
				}
			}
		}
		return register;
	}

	/** The local of this name if closures share it (its {@link Variable}), else {@code null}. */
	private @Nullable Variable sharedLocal(String name) {
		if (info == null || !(resumeInfo.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) resumeInfo.savedState;
		Integer register = register(info, state, name);
		@Nullable Object[] regs = state.registers();
		if (register == null || regs == null || register >= regs.length) {
			return null;
		}
		return regs[register] instanceof Variable ? (Variable) regs[register] : null;
	}

	private @Nullable Variable upvalueVariable(String name) {
		Variable v = variable(UPVALUE_FIELDS, name);
		return v != null ? v : variable(KEPT_FIELDS, name);
	}

	private @Nullable Variable variable(ClassValue<Map<String, Field>> fields, String name) {
		Field f = fields.get(function.getClass()).get(name);
		if (f == null) {
			return null;
		}
		try {
			Object v = f.get(function);
			return v instanceof Variable ? (Variable) v : null;
		}
		catch (IllegalAccessException ex) {
			return null;
		}
	}

	/**
	 * Sets a local variable of this frame: the one {@link #locals} shows under this name. Only
	 * while the call is paused; code compiled with debug hooks counts on no local's type, so any
	 * value is fine.
	 *
	 * @param name  the name of the local
	 * @param value  its new value
	 * @return  {@code false} if the frame has no such local
	 */
	public boolean setLocal(String name, @Nullable Object value) {
		if (info == null || coroutine == null
				|| !(resumeInfo.savedState instanceof DefaultSavedState)) {
			return false;
		}
		DefaultSavedState state = (DefaultSavedState) resumeInfo.savedState;
		Integer register = register(info, state, name);
		@Nullable Object[] regs = state.registers(); // a copy
		if (register == null || regs == null || register >= regs.length) {
			return false;
		}
		Object current = regs[register];
		if (current instanceof Variable) {
			// a local that closures share
			((Variable) current).set(value);
		}
		else {
			regs[register] = value;
			ResumeInfo replacement = new ResumeInfo(resumeInfo.resumable,
					new DefaultSavedState(state.resumptionPoint(), regs));
			if (!coroutine.replacePausedFrame(resumeInfo, replacement)) {
				return false;
			}
			resumeInfo = replacement;
		}
		localValues.put(Objects.requireNonNull(name), value);
		return true;
	}

	/**
	 * Sets an upvalue of this frame's function, also a kept one ({@link #keptUpvalues}): for every
	 * closure that shares it.
	 *
	 * @param name  the name of the upvalue
	 * @param value  its new value
	 * @return  {@code false} if the function has no such upvalue
	 */
	public boolean setUpvalue(String name, @Nullable Object value) {
		Variable v = upvalueVariable(name);
		if (v == null) {
			return false;
		}
		v.set(value);
		(upvalueValues.containsKey(name) ? upvalueValues : keptValues)
				.put(Objects.requireNonNull(name), value);
		return true;
	}

	private static Map<String, Object> upvaluesOf(Object function,
			ClassValue<Map<String, Field>> fields) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (Map.Entry<String, Field> e : fields.get(function.getClass()).entrySet()) {
			try {
				Object v = e.getValue().get(function);
				result.put(e.getKey(), v instanceof Variable ? ((Variable) v).get() : null);
			}
			catch (IllegalAccessException ex) {
				// not readable: left out
			}
		}
		return result;
	}

	// the fields of a function's upvalues by name, in their order: those the code uses; the kept
	// ones ($name)
	private static final ClassValue<Map<String, Field>> UPVALUE_FIELDS = upvalueFields(false);
	private static final ClassValue<Map<String, Field>> KEPT_FIELDS = upvalueFields(true);

	private static ClassValue<Map<String, Field>> upvalueFields(boolean kept) {
		return new ClassValue<Map<String, Field>>() {
			@Override
			protected Map<String, Field> computeValue(Class<?> type) {
				Map<String, Field> result = new LinkedHashMap<>();
				for (Field f : type.getDeclaredFields()) {
					if (!Modifier.isStatic(f.getModifiers())
							&& Variable.class.isAssignableFrom(f.getType())
							&& f.getName().startsWith("$") == kept) {
						try {
							f.setAccessible(true);
							result.put(kept ? f.getName().substring(1) : f.getName(), f);
						}
						catch (RuntimeException ex) {
							// not accessible (a module boundary): left out
						}
					}
				}
				return Collections.unmodifiableMap(result);
			}
		};
	}

	@Override
	public String toString() {
		return (chunkName != null ? chunkName : function.getClass().getName()) + ":" + line
				+ (column > 0 ? ":" + column : "") + " " + locals
				+ (upvalues.isEmpty() ? "" : " up" + upvalues.keySet());
	}

	/**
	 * Returns the error that the paused call stopped at ({@link ExecutionContext#errorHook}): it
	 * goes on when the call is resumed.
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @return  the error, or {@code null} if the call didn't stop at an error, or a jump
	 *          ({@link HotReload#jump}) or a hot reload ({@link HotReload#rebuild}) has moved its
	 *          frame since: then it goes on from there, without the error
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static @Nullable Throwable stoppedError(Continuation continuation) {
		for (Cons<Coroutine> cs = Call.coroutinesOf(continuation); cs != null; cs = cs.cdr) {
			Throwable error = cs.car.stoppedError;
			if (error != null) {
				return error;
			}
		}
		return null;
	}

	/**
	 * Returns the frames of the paused call that {@code continuation} continues: the running
	 * coroutine's first, the innermost frame first, then those of the coroutines that resumed it.
	 *
	 * @param continuation  the continuation of a paused call, must not be {@code null}
	 * @return  the frames, empty if {@code continuation} isn't one of a call
	 *
	 * @throws NullPointerException  if {@code continuation} is {@code null}
	 * @throws InvalidContinuationException  if the call has gone on since {@code continuation}
	 */
	public static List<DebugFrame> of(Continuation continuation) {
		List<DebugFrame> result = new ArrayList<>();
		for (Cons<Coroutine> cs = Call.coroutinesOf(continuation); cs != null; cs = cs.cdr) {
			for (Cons<ResumeInfo> fs = cs.car.pausedCallStack(); fs != null; fs = fs.cdr) {
				if (!FrameMover.returnsNothing(fs.car)) {
					result.add(frameOf(cs.car, fs.car));
				}
			}
		}
		return result;
	}

	private static DebugFrame frameOf(Coroutine coroutine, ResumeInfo ri) {
		Object fn = ri.resumable;
		DebugInfo info = DebugInfo.of(fn.getClass());
		FunctionDefinition definition = info != null ? FunctionDefinition.of(fn.getClass()) : null;
		String chunkName = definition != null ? definition.chunkName : null;
		if (info == null || !(ri.savedState instanceof DefaultSavedState)) {
			return new DebugFrame(fn, chunkName, 0, 0, Place.UNKNOWN,
					new LinkedHashMap<>(), coroutine, ri, info);
		}
		DefaultSavedState state = (DefaultSavedState) ri.savedState;
		DebugInfo.Point p = info.point(state.resumptionPoint());
		Map<String, Object> locals = new LinkedHashMap<>();
		if (p != null) {
			@Nullable Object[] regs = state.registers();
			for (DebugInfo.Register r : p.registers) {
				if (r.local == null) {
					continue;
				}
				Object value = regs != null && r.index < regs.length ? regs[r.index] : null;
				if (value instanceof Variable) {
					value = ((Variable) value).get();
				}
				// a later local of the same name shadows the earlier one
				locals.remove(r.local.name());
				locals.put(r.local.name(), value);
			}
		}
		return p != null
				? new DebugFrame(fn, chunkName, p.line, p.column, Place.of(p.kind), locals, coroutine, ri, info)
				: new DebugFrame(fn, chunkName, 0, 0, Place.UNKNOWN, locals, coroutine, ri, info);
	}

}
