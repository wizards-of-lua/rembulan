package net.sandius.rembulan.runtime;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.exec.Continuation;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.util.Cons;

/**
 * A frame of a paused Lua call, for a debugger: the function, and, if it was compiled with debug
 * hooks, its chunk, the line it stopped at and the values of its local variables there. While the
 * call is paused, a debugger can set its locals and upvalues ({@link #setLocal},
 * {@link #setUpvalue}); the call goes on with the new values.
 */
public final class DebugFrame {

	/** The function of this frame. */
	public final Object function;
	/** The chunk the function is in, or {@code null} if it has no debug info. */
	public final String chunkName;
	/** The line the frame stopped at, or 0 if unknown. */
	public final int line;
	/** The local variables in scope there, by name, in the order of their declaration. */
	public final Map<String, Object> locals;
	/**
	 * The upvalues of the function (the locals of enclosing functions it uses; {@code _ENV} for
	 * the globals), by name.
	 */
	public final Map<String, Object> upvalues;

	private final Map<String, Object> localValues;
	private final Map<String, Object> upvalueValues;
	/** The coroutine whose paused call stack holds this frame; null for a frame without one. */
	private final Coroutine coroutine;
	/** This frame on that stack (replaced when a local changes). */
	private ResumeInfo resumeInfo;
	private final Info info;

	private DebugFrame(Object function, String chunkName, int line, Map<String, Object> locals,
			Coroutine coroutine, ResumeInfo resumeInfo, Info info) {
		this.function = function;
		this.chunkName = chunkName;
		this.line = line;
		this.localValues = locals;
		this.locals = Collections.unmodifiableMap(locals);
		this.upvalueValues = upvaluesOf(function);
		this.upvalues = Collections.unmodifiableMap(upvalueValues);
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
	public Object getLocal(String name) {
		Variable v = sharedLocal(name);
		return v != null ? v.get() : localValues.get(name);
	}

	/**
	 * Returns the value of an upvalue of this frame's function now: unlike {@link #upvalues}, it
	 * sees the changes made since.
	 *
	 * @param name  the name of the upvalue
	 * @return  its value, or {@code null} if the function has no such upvalue
	 */
	public Object getUpvalue(String name) {
		Variable v = upvalueVariable(name);
		return v != null ? v.get() : null;
	}

	/** The register of the local that {@link #locals} shows under this name, or {@code null}. */
	private Integer register(DefaultSavedState state, String name) {
		List<Map.Entry<String, Integer>> registers = info.locals.get(state.resumptionPoint());
		Integer register = null;
		if (registers != null) {
			for (Map.Entry<String, Integer> e : registers) {
				if (e.getKey().equals(name)) {
					register = e.getValue(); // the last one: it shadows the others
				}
			}
		}
		return register;
	}

	/** The local of this name if closures share it (its {@link Variable}), else {@code null}. */
	private Variable sharedLocal(String name) {
		if (info == null || !(resumeInfo.savedState instanceof DefaultSavedState)) {
			return null;
		}
		DefaultSavedState state = (DefaultSavedState) resumeInfo.savedState;
		Integer register = register(state, name);
		Object[] regs = state.registers();
		if (register == null || regs == null || register >= regs.length) {
			return null;
		}
		return regs[register] instanceof Variable ? (Variable) regs[register] : null;
	}

	private Variable upvalueVariable(String name) {
		for (Field f : UPVALUE_FIELDS.get(function.getClass())) {
			if (f.getName().equals(name)) {
				try {
					Object v = f.get(function);
					return v instanceof Variable ? (Variable) v : null;
				}
				catch (IllegalAccessException ex) {
					return null;
				}
			}
		}
		return null;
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
	public boolean setLocal(String name, Object value) {
		if (info == null || coroutine == null
				|| !(resumeInfo.savedState instanceof DefaultSavedState)) {
			return false;
		}
		DefaultSavedState state = (DefaultSavedState) resumeInfo.savedState;
		Integer register = register(state, name);
		Object[] regs = state.registers(); // a copy
		if (register == null || regs == null || register >= regs.length) {
			return false;
		}
		if (regs[register] instanceof Variable) {
			// a local that closures share
			((Variable) regs[register]).set(value);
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
		localValues.put(name, value);
		return true;
	}

	/**
	 * Sets an upvalue of this frame's function: for every closure that shares it.
	 *
	 * @param name  the name of the upvalue
	 * @param value  its new value
	 * @return  {@code false} if the function has no such upvalue
	 */
	public boolean setUpvalue(String name, Object value) {
		Variable v = upvalueVariable(name);
		if (v == null) {
			return false;
		}
		v.set(value);
		upvalueValues.put(name, value);
		return true;
	}

	/**
	 * The upvalues of a compiled Lua function: its fields of type {@link Variable}, named after
	 * the upvalue (as {@code debug.getupvalue} reads them).
	 */
	private static Map<String, Object> upvaluesOf(Object function) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (Field f : UPVALUE_FIELDS.get(function.getClass())) {
			try {
				Object v = f.get(function);
				result.put(f.getName(), v instanceof Variable ? ((Variable) v).get() : null);
			}
			catch (IllegalAccessException ex) {
				// not readable: left out
			}
		}
		return result;
	}

	private static final ClassValue<List<Field>> UPVALUE_FIELDS = new ClassValue<List<Field>>() {
		@Override
		protected List<Field> computeValue(Class<?> type) {
			List<Field> result = new ArrayList<>();
			for (Field f : type.getDeclaredFields()) {
				if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
						&& Variable.class.isAssignableFrom(f.getType())) {
					try {
						f.setAccessible(true);
						result.add(f);
					}
					catch (RuntimeException ex) {
						// not accessible (a module boundary): left out
					}
				}
			}
			return result;
		}
	};

	@Override
	public String toString() {
		return (chunkName != null ? chunkName : function.getClass().getName()) + ":" + line + " " + locals
				+ (upvalues.isEmpty() ? "" : " up" + upvalues.keySet());
	}

	/**
	 * Returns the frames of the paused call that {@code continuation} continues: the running
	 * coroutine's first, the innermost frame first, then those of the coroutines that resumed it.
	 *
	 * @param continuation  the continuation of a paused call
	 * @return  the frames, empty if {@code continuation} isn't one of a call
	 */
	public static List<DebugFrame> of(Continuation continuation) {
		List<DebugFrame> result = new ArrayList<>();
		for (Cons<Coroutine> cs = Call.coroutinesOf(continuation); cs != null; cs = cs.cdr) {
			for (Cons<ResumeInfo> fs = cs.car.pausedCallStack(); fs != null; fs = fs.cdr) {
				result.add(frameOf(cs.car, fs.car));
			}
		}
		return result;
	}

	private static DebugFrame frameOf(Coroutine coroutine, ResumeInfo ri) {
		Object fn = ri.resumable;
		Info info = INFO.get(fn.getClass());
		if (info == null || !(ri.savedState instanceof DefaultSavedState)) {
			return new DebugFrame(fn, info != null ? info.chunkName : null, 0, new LinkedHashMap<>(),
					coroutine, ri, info);
		}
		DefaultSavedState state = (DefaultSavedState) ri.savedState;
		Integer line = info.lines.get(state.resumptionPoint());
		Map<String, Object> locals = new LinkedHashMap<>();
		List<Map.Entry<String, Integer>> registers = info.locals.get(state.resumptionPoint());
		if (registers != null) {
			Object[] regs = state.registers();
			for (Map.Entry<String, Integer> e : registers) {
				Object value = e.getValue() < regs.length ? regs[e.getValue()] : null;
				if (value instanceof Variable) {
					value = ((Variable) value).get();
				}
				// a later local of the same name shadows the earlier one
				locals.remove(e.getKey());
				locals.put(e.getKey(), value);
			}
		}
		return new DebugFrame(fn, info.chunkName, line != null ? line : 0, locals, coroutine, ri,
				info);
	}

	/** The decoded debug info of a compiled function class. */
	private static final class Info {
		final String chunkName;
		final Map<Integer, Integer> lines = new HashMap<>();
		final Map<Integer, List<Map.Entry<String, Integer>>> locals = new HashMap<>();

		Info(String chunkName, String encoded) {
			this.chunkName = chunkName;
			if (encoded.isEmpty()) {
				return;
			}
			for (String entry : encoded.split(";")) {
				String[] parts = entry.split(":", 3);
				int state = Integer.parseInt(parts[0]);
				lines.put(state, Integer.parseInt(parts[1]));
				if (parts.length > 2) {
					List<Map.Entry<String, Integer>> m = new ArrayList<>();
					for (String v : parts[2].split(",")) {
						int eq = v.lastIndexOf('=');
						m.add(new java.util.AbstractMap.SimpleImmutableEntry<>(
								v.substring(0, eq), Integer.parseInt(v.substring(eq + 1))));
					}
					locals.put(state, m);
				}
			}
		}
	}

	private static final ClassValue<Info> INFO = new ClassValue<Info>() {
		@Override
		protected Info computeValue(Class<?> type) {
			try {
				Field debug = type.getField("$debug");
				Field chunk = type.getField("$chunk");
				return new Info((String) chunk.get(null), (String) debug.get(null));
			}
			catch (NoSuchFieldException | IllegalAccessException ex) {
				return null;
			}
		}
	};

}
