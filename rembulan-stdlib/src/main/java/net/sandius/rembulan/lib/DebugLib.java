/*
 * Copyright 2016 Miroslav Janíček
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
 *
 * --
 * Portions of this file are licensed under the Lua license. For Lua
 * licensing details, please visit
 *
 *     http://www.lua.org/license.html
 *
 * Copyright (C) 1994-2016 Lua.org, PUC-Rio.
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the
 * "Software"), to deal in the Software without restriction, including
 * without limitation the rights to use, copy, modify, merge, publish,
 * distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to
 * the following conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.sandius.rembulan.lib;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.ByteStringBuilder;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Userdata;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.impl.UnimplementedFunction;
import net.sandius.rembulan.runtime.CallFrame;
import net.sandius.rembulan.runtime.Coroutine;
import net.sandius.rembulan.runtime.Dispatch;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.FunctionDefinition;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.SuspendedCallers;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * This library provides the functionality of the debug interface (see §4.9 of the Lua
 * Reference Manual) to Lua programs. You should exert care when using this library.
 * Several of its functions violate basic assumptions about Lua code (e.g., that variables
 * local to a function cannot be accessed from outside; that userdata metatables cannot
 * be changed by Lua code; that Lua programs do not crash) and therefore can compromise
 * otherwise secure code. Moreover, some functions in this library may be slow.
 *
 * <p>All functions in this library are provided inside the {@code debug} table. All functions
 * that operate over a thread have an optional first argument which is the thread to operate
 * over. The default is always the current thread.</p>
 */
public final class DebugLib {

	static final LuaFunction DEBUG = new Debug();
	static final LuaFunction GETHOOK = new GetHook();
	static final LuaFunction GETINFO = new GetInfo();
	static final LuaFunction GETLOCAL = new GetLocal();
	static final LuaFunction GETMETATABLE = new GetMetatable();
	static final LuaFunction GETREGISTRY = new GetRegistry();
	static final LuaFunction GETUPVALUE = new GetUpvalue();
	static final LuaFunction GETUSERVALUE = new GetUserValue();
	static final LuaFunction SETHOOK = new SetHook();
	static final LuaFunction SETLOCAL = new SetLocal();
	static final LuaFunction SETMETATABLE = new SetMetatable();
	static final LuaFunction SETUPVALUE = new SetUpvalue();
	static final LuaFunction SETUSERVALUE = new SetUserValue();
	static final LuaFunction UPVALUEID = new UpvalueId();
	static final LuaFunction UPVALUEJOIN = new UpvalueJoin();
	
	/**
	 * Returns the function {@code debug.debug}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.debug ()}
	 *
	 * <p>Enters an interactive mode with the user, running each string that the user enters.
	 * Using simple commands and other debug facilities, the user can inspect global and local
	 * variables, change their values, evaluate expressions, and so on. A line containing only
	 * the word {@code cont} finishes this function, so that the caller continues
	 * its execution.</p>
	 *
	 * <p>Note that commands for {@code debug.debug} are not lexically nested within any
	 * function and so have no direct access to local variables.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.debug} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.debug">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.debug</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction debug() {
		return DEBUG;
	}

	/**
	 * Returns the function {@code debug.gethook}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.gethook ([thread])}
	 *
	 * <p>Returns the current hook settings of the thread, as three values: the current hook
	 * function, the current hook mask, and the current hook count (as set by
	 * the {@link #sethook() <code>debug.sethook</code>} function).</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.gethook} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.gethook">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.gethook</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction gethook() {
		return GETHOOK;
	}

	/**
	 * Returns the function {@code debug.getinfo}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getinfo ([thread,] f [, what])}
	 *
	 * <p>Returns a table with information about a function. You can give the function directly
	 * or you can give a number as the value of {@code f}, which means the function running
	 * at level {@code f} of the call stack of the given thread: level 0 is the current
	 * function ({@code getinfo} itself); level 1 is the function that called {@code getinfo}
	 * (except for tail calls, which do not count on the stack); and so on. If {@code f}
	 * is a number larger than the number of active functions, then {@code getinfo}
	 * returns <b>nil</b>.</p>
	 *
	 * <p>The returned table can contain all the fields returned by {@code lua_getinfo},
	 * with the string {@code what} describing which fields to fill in. The default for
	 * {@code what} is to get all information available, except the table of valid lines.
	 * If present, the option {@code 'f'} adds a field named {@code func} with the function
	 * itself. If present, the option {@code 'L'} adds a field named {@code activelines}
	 * with the table of valid lines.</p>
	 *
	 * <p>For instance, the expression {@code debug.getinfo(1,"n").name} returns a name for
	 * the current function, if a reasonable name can be found, and the expression
	 * {@code debug.getinfo(print)} returns a table with all available information about
	 * the {@code print} function.</p>
	 * </blockquote>
	 *
	 * <p>In Rembulan, the source of a function compiled from Lua is {@code "="} followed by its
	 * chunk name. The names of functions ({@code 'n'}) and their lines ({@code 'L'}) are not
	 * known, and no call is marked as a tail call ({@code 't'}). In a message handler of {@code xpcall}, the
	 * levels of the calls that raised the error have no {@code func}, nor have those of a
	 * coroutine that died of an error.</p>
	 *
	 * @return  the {@code debug.getinfo} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getinfo">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getinfo</code></a>
	 */
	public static LuaFunction getinfo() {
		return GETINFO;
	}

	/**
	 * Returns the function {@code debug.getlocal}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getlocal ([thread,] f, local)}
	 *
	 * <p>This function returns the name and the value of the local variable with index local
	 * of the function at level {@code f} of the stack. This function accesses not only explicit
	 * local variables, but also parameters, temporaries, etc.</p>
	 *
	 * <p>The first parameter or local variable has index 1, and so on, following the order
	 * that they are declared in the code, counting only the variables that are active in
	 * the current scope of the function. Negative indices refer to vararg parameters;
	 * -1 is the first vararg parameter. The function returns <b>nil</b> if there is no variable
	 * with the given index, and raises an error when called with a level out of range.
	 * (You can call {@link #getinfo() <code>debug.getinfo</code>} to check whether the level
	 * is valid.)</p>
	 *
	 * <p>Variable names starting with {@code '('} (open parenthesis) represent variables with
	 * no known names (internal variables such as loop control variables, and variables from
	 * chunks saved without debug information).</p>
	 *
	 * <p>The parameter {@code f} may also be a function. In that case, {@code getlocal}
	 * returns only the name of function parameters.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.getlocal} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getlocal">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getlocal</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction getlocal() {
		return GETLOCAL;
	}

	/**
	 * Returns the function {@code debug.getmetatable}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getmetatable (value)}
	 *
	 * <p>Returns the metatable of the given {@code value} or <b>nil</b> if it does not have
	 * a metatable.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.getmetatable} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getmetatable">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getmetatable</code></a>
	 */
	public static LuaFunction getmetatable() {
		return GETMETATABLE;
	}

	/**
	 * Returns the function {@code debug.getregistry}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getregistry ()}
	 *
	 * <p>Returns the registry table (see §4.5 of the Lua Reference Manual).</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.getregistry} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getregistry">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getregistry</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction getregistry() {
		return GETREGISTRY;
	}

	/**
	 * Returns the function {@code debug.getupvalue}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getupvalue (f, up)}
	 *
	 * <p>This function returns the name and the value of the upvalue with index {@code up}
	 * of the function {@code f}. The function returns <b>nil</b> if there is no upvalue with
	 * the given index.</p>
	 *
	 * <p>Variable names starting with {@code '('} (open parenthesis) represent variables with
	 * no known names (variables from chunks saved without debug information).</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.getupvalue} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getupvalue">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getupvalue</code></a>
	 */
	public static LuaFunction getupvalue() {
		return GETUPVALUE;
	}

	/**
	 * Returns the function {@code debug.getuservalue}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.getuservalue (u)}
	 *
	 * <p>Returns the Lua value associated to {@code u}. If {@code u} is not a userdata,
	 * returns <b>nil</b>.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.getuservalue} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.getuservalue">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.getuservalue</code></a>
	 */
	public static LuaFunction getuservalue() {
		return GETUSERVALUE;
	}

	/**
	 * Returns the function {@code debug.sethook}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.sethook ([thread,] hook, mask [, count])}
	 *
	 * <p>Sets the given function as a hook. The string {@code mask} and the number {@code count}
	 * describe when the hook will be called. The string {@code mask} may have any combination
	 * of the following characters, with the given meaning:</p>
	 *
	 * <ul>
	 * <li><b>{@code 'c'}</b>: the hook is called every time Lua calls a function;</li>
	 * <li><b>{@code 'r'}</b>: the hook is called every time Lua returns from a function;</li>
	 * <li><b>{@code 'l'}</b>: the hook is called every time Lua enters a new line of code.</li>
	 * </ul>
	 *
	 * <p>Moreover, with a {@code count} different from zero, the hook is called also after
	 * every {@code count} instructions.</p>
	 *
	 * <p>When called without arguments, {@code debug.sethook} turns off the hook.</p>
	 *
	 * <p>When the hook is called, its first parameter is a string describing the event that
	 * has triggered its call: {@code "call"} (or {@code "tail call"}), {@code "return"},
	 * {@code "line"}, and {@code "count"}. For line events, the hook also gets the new line
	 * number as its second parameter. Inside a hook, you can call {@code getinfo} with level 2
	 * to get more information about the running function (level 0 is the {@code getinfo}
	 * function, and level 1 is the hook function).</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.sethook} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.sethook">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.sethook</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction sethook() {
		return SETHOOK;
	}

	/**
	 * Returns the function {@code debug.setlocal}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.setlocal ([thread,] level, local, value)}
	 *
	 * <p>This function assigns the value {@code value} to the local variable with index
	 * {@code local} of the function at {@code level} level of the stack. The function returns
	 * <b>nil</b> if there is no local variable with the given index, and raises an error when
	 * called with a level out of range. (You can call {@link #getinfo() <code>getinfo</code>}
	 * to check whether the level is valid.) Otherwise, it returns the name of the local
	 * variable.</p>
	 *
	 * <p>See {@link #getlocal() <code>debug.getlocal</code>} for more information about variable
	 * indices and names.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.setlocal} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.setlocal">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.setlocal</code></a>
	 */
	// TODO: make public once implemented
	static LuaFunction setlocal() {
		return SETLOCAL;
	}

	/**
	 * Returns the function {@code debug.setmetatable}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.setmetatable (value, table)}
	 *
	 * <p>Sets the metatable for the given {@code value} to the given {@code table} (which can
	 * be <b>nil</b>). Returns {@code value}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.setmetatable} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.setmetatable">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.setmetatable</code></a>
	 */
	public static LuaFunction setmetatable() {
		return SETMETATABLE;
	}

	/**
	 * Returns the function {@code debug.setupvalue}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.setupvalue (f, up, value)}
	 *
	 * <p>This function assigns the value {@code value} to the upvalue with index {@code up}
	 * of the function f. The function returns <b>nil</b> if there is no upvalue with the given
	 * index. Otherwise, it returns the name of the upvalue.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.setupvalue} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.setupvalue">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.setupvalue</code></a>
	 */
	public static LuaFunction setupvalue() {
		return SETUPVALUE;
	}

	/**
	 * Returns the function {@code debug.setuservalue}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.setuservalue (udata, value)}
	 *
	 * <p>Sets the given {@code value} as the Lua value associated to the given {@code udata}.
	 * udata must be a full userdata.</p>
	 *
	 * <p>Returns {@code udata}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.setuservalue} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.setuservalue">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.setuservalue</code></a>
	 */
	public static LuaFunction setuservalue() {
		return SETUSERVALUE;
	}

	/**
	 * Returns the function {@code debug.traceback}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.traceback ([thread,] [message [, level]])}
	 *
	 * <p>If {@code message} is present but is neither a string nor <b>nil</b>, this function
	 * returns message without further processing. Otherwise, it returns a string with
	 * a traceback of the call stack. The optional {@code message} string is appended at
	 * the beginning of the traceback. An optional {@code level} number tells at which level
	 * to start the traceback (default is 1, the function calling {@code traceback}).</p>
	 * </blockquote>
	 *
	 * <p>Rembulan names a function by its name in the loaded modules, else as the main chunk or
	 * by where it is defined; the names that calls use ({@code local 'f'} in PUC-Lua) are not
	 * known.</p>
	 *
	 * @param loaded  the table of loaded modules ({@code package.loaded}), where the names of
	 *                functions are found; may be {@code null}
	 * @return  the {@code debug.traceback} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.traceback">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.traceback</code></a>
	 */
	public static LuaFunction traceback(@Nullable Table loaded) {
		return new Traceback(loaded);
	}

	/**
	 * Returns the function {@code debug.upvalueid}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.upvalueid (f, n)}
	 *
	 * <p>Returns a unique identifier (as a light userdata) for the upvalue numbered {@code n}
	 * from the given function.</p>
	 *
	 * <p>These unique identifiers allow a program to check whether different closures share
	 * upvalues. Lua closures that share an upvalue (that is, that access a same external
	 * local variable) will return identical ids for those upvalue indices.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.upvalueid} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.upvalueid">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.upvalueid</code></a>
	 */
	public static LuaFunction upvalueid() {
		return UPVALUEID;
	}

	/**
	 * Returns the function {@code debug.upvaluejoin}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code debug.upvaluejoin (f1, n1, f2, n2)}
	 *
	 * <p>Make the {@code n1}-th upvalue of the Lua closure {@code f1} refer to
	 * the {@code n2}-th upvalue of the Lua closure {@code f2}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code debug.upvaluejoin} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-debug.upvaluejoin">
	 *     the Lua 5.3 Reference Manual entry for <code>debug.upvaluejoin</code></a>
	 */
	public static LuaFunction upvaluejoin() {
		return UPVALUEJOIN;
	}

	
	private DebugLib() {
		// not to be instantiated
	}

	/**
	 * Installs the debug library to the global environment {@code env} in the state
	 * context {@code context}.
	 *
	 * <p>If {@code env.package.loaded} is a table, adds the library table
	 * to it with the key {@code "debug"}, using raw access.</p>
	 *
	 * @param context  the state context, must not be {@code null}
	 * @param env  the global environment, must not be {@code null}
	 *
	 * @throws NullPointerException  if {@code context} or {@code env} is {@code null}
	 */
	public static void installInto(StateContext context, Table env) {
		Objects.requireNonNull(context);
		Objects.requireNonNull(env);

		Table t = context.newTable();

		t.rawset("debug", debug());
		t.rawset("gethook", gethook());
		t.rawset("getinfo", getinfo());
		t.rawset("getlocal", getlocal());
		t.rawset("getmetatable", getmetatable());
		t.rawset("getregistry", getregistry());
		t.rawset("getupvalue", getupvalue());
		t.rawset("getuservalue", getuservalue());
		t.rawset("sethook", sethook());
		t.rawset("setlocal", setlocal());
		t.rawset("setmetatable", setmetatable());
		t.rawset("setupvalue", setupvalue());
		t.rawset("setuservalue", setuservalue());
		t.rawset("traceback", traceback(loadedModules(env)));
		t.rawset("upvalueid", upvalueid());
		t.rawset("upvaluejoin", upvaluejoin());

		ModuleLib.install(env, "debug", t);
	}

	/**
	 * A function active in a coroutine, at a level of {@code debug.getinfo} and
	 * {@code debug.traceback}: a call that waits on the heap ({@link CallFrame}), or a call of an
	 * error that a message handler handles, known only from the error's stack trace.
	 */
	static final class Level {

		/** The function; {@code null} for a call known only from a stack trace. */
		final @Nullable LuaFunction function;
		/** The name of the function's class. */
		final String className;
		/** The class of the function; {@code null} if not known. */
		final @Nullable Class<?> type;
		/** The chunk of a function compiled from Lua; {@code null} for one written in Java. */
		final @Nullable String chunkName;
		/** The line it is at; -1 if not known. */
		final int line;
		/** Where a function compiled from Lua is defined; {@code null} if not known. */
		final @Nullable FunctionDefinition definition;

		private Level(@Nullable LuaFunction function, String className, @Nullable Class<?> type, @Nullable String chunkName, int line) {
			this.function = function;
			this.className = className;
			this.type = type;
			this.chunkName = chunkName;
			this.line = line;
			this.definition = type != null ? FunctionDefinition.of(type) : null;
		}

		static Level of(LuaFunction function, int line) {
			FunctionDefinition definition = FunctionDefinition.of(function);
			return new Level(function, function.getClass().getName(), function.getClass(),
					definition != null ? definition.chunkName : null, line);
		}

		static Level of(CallFrame frame) {
			return of(frame.function, frame.line);
		}

		/** A call of a function compiled from Lua, from a stack trace. */
		static Level ofLua(StackTraceElement elem, List<ClassLoader> loaders) {
			Class<?> type = null;
			for (ClassLoader loader : loaders) {
				try {
					type = Class.forName(elem.getClassName(), false, loader);
					break;
				}
				catch (ClassNotFoundException ex) {
					// in another chunk loader
				}
			}
			return new Level(null, elem.getClassName(), type, elem.getFileName(), elem.getLineNumber());
		}

		/** A call of a function written in Java, from a stack trace. */
		static Level ofJava(String className) {
			return new Level(null, className, null, null, -1);
		}

		/** The function that made a tail call: it has returned. */
		static final Level TAIL_CALLS = new Level(null, "", null, null, -1);

		/** Whether {@code value} is the function of this level. */
		boolean is(@Nullable Object value) {
			return function != null
					? value == function
					: value instanceof LuaFunction && value.getClass().getName().equals(className);
		}

	}

	/**
	 * Returns the next argument if it is a coroutine other than the running one, else
	 * {@code null} (the running coroutine), as the optional first argument of the functions
	 * that work on a coroutine's calls.
	 */
	private static @Nullable Coroutine nextCoroutine(ExecutionContext context, ArgumentIterator args) {
		if (args.hasNext() && args.peek() instanceof Coroutine) {
			Coroutine coroutine = args.nextCoroutine();
			return coroutine != context.getCurrentCoroutine() ? coroutine : null;
		}
		return null;
	}

	/**
	 * The functions active in a coroutine, the innermost first: the levels of
	 * {@code debug.getinfo} and {@code debug.traceback}. In the running coroutine, level 0 is
	 * {@code self}, followed by the function that called it by a tail call if {@code tailCall},
	 * and the other calls must have been unwound ({@link ExecutionContext#unwind()}).
	 */
	static List<Level> levels(ExecutionContext context, @Nullable Coroutine coroutine, LuaFunction self,
			boolean tailCall) {
		List<Level> result = new ArrayList<>();
		List<CallFrame> frames;
		if (coroutine == null) {
			result.add(Level.of(self, -1));
			if (tailCall) {
				result.add(Level.TAIL_CALLS);
			}
			frames = CallFrame.callers(context);
		}
		else {
			frames = CallFrame.of(coroutine);
			Throwable error = CallFrame.errorOf(coroutine);
			if (error != null) {
				// it died of an error: it keeps the calls of the error, as in Lua
				result.addAll(errorLevels(error, Collections.singletonList(CallFrame.bodyOf(coroutine))));
			}
		}
		for (CallFrame frame : frames) {
			if (frame.state instanceof BasicLib.XPCall.SavedState) {
				Throwable exception = ((BasicLib.XPCall.SavedState) frame.state).exception;
				if (exception != null) {
					// its message handler runs: on top of the calls of the error, as in Lua
					List<LuaFunction> functions = new ArrayList<>();
					for (CallFrame f : frames) {
						functions.add(f.function);
					}
					result.addAll(errorLevels(exception, functions));
				}
			}
			result.add(Level.of(frame));
		}
		return result;
	}

	private static final String DISPATCH = Dispatch.class.getName();
	private static final String XPCALL = BasicLib.XPCall.class.getName();
	/** What the runtime resumes a waiting call with: below it, the stack trace is the runtime's. */
	private static final String RESUMER = "net.sandius.rembulan.runtime.ResumeInfo";

	/**
	 * The calls of an error, the innermost first: from the stack trace of its exception down
	 * to the {@code xpcall} that caught it or to the start of its coroutine, then those that
	 * waited for them after a resume ({@link SuspendedCallers}), but not those of its causes,
	 * which are of another coroutine. The classes of the functions compiled from Lua are found
	 * in the class loaders of {@code functions}.
	 * A call of a function compiled from Lua is found in the method that runs its code
	 * ({@code run}, {@code run_N}); a call of a function written in Java, from its
	 * {@code invoke} method, or from the method the runtime resumed it with; and the runtime's
	 * {@link Dispatch} between them.
	 */
	private static List<Level> errorLevels(Throwable exception, List<?> functions) {
		// the class loaders of the known functions: the error's functions are in one of them
		List<ClassLoader> loaders = new ArrayList<>();
		for (Object function : functions) {
			ClassLoader loader = function.getClass().getClassLoader();
			if (FunctionDefinition.of(function) != null && loader != null
					&& !loaders.contains(loader)) {
				loaders.add(loader);
			}
		}

		List<Level> result = new ArrayList<>();
		boolean lua = false;
		String javaFunction = null;
		String outermost = null;
		for (StackTraceElement elem : exception.getStackTrace()) {
			String className = elem.getClassName();
			if (className.equals(XPCALL)) {
				break;
			}
			else if (className.equals(RESUMER)) {
				if (!lua && outermost != null) {
					// a function written in Java that failed when it was resumed
					result.add(Level.ofJava(outermost));
				}
				break;
			}
			else if (className.equals(DISPATCH)) {
				// a call: the function it called is above, its caller below
				if (!lua && javaFunction != null) {
					result.add(Level.ofJava(javaFunction));
				}
				lua = false;
				javaFunction = null;
				outermost = null;
			}
			else if (!lua) {
				if (isLuaFrame(elem)) {
					result.add(Level.ofLua(elem, loaders));
					lua = true;
				}
				else if (!className.startsWith("net.sandius.rembulan.runtime.")) {
					if (javaFunction == null && elem.getMethodName().equals("invoke")) {
						javaFunction = className;
					}
					outermost = className;
				}
			}
		}
		for (Throwable suppressed : exception.getSuppressed()) {
			if (suppressed instanceof SuspendedCallers) {
				for (StackTraceElement elem : suppressed.getStackTrace()) {
					result.add(elem.getFileName() != null
							? Level.ofLua(elem, loaders)
							: Level.ofJava(elem.getClassName()));
				}
			}
		}
		return result;
	}

	/**
	 * Whether the running function written in Java was called by a tail call: then the function
	 * that made the call has returned. Only a function written in Java can call it so (code
	 * compiled from Lua calls it while it waits, as PUC-Lua calls a C function: see
	 * {@link Dispatch#isTailCall}). The {@link Dispatch} that called it is the first in its stack
	 * trace.
	 */
	static boolean calledByTailCall() {
		StackTraceElement[] trace = new Throwable().getStackTrace();
		int i = 0;
		while (i < trace.length && !trace[i].getClassName().equals(DISPATCH)) {
			i++;
		}
		for (; i < trace.length && trace[i].getClassName().equals(DISPATCH); i++) {
			if (trace[i].getMethodName().equals("evaluateTailCalls")) {
				return true;
			}
		}
		return false;
	}

	/** Whether an element of a stack trace runs the code of a function compiled from Lua. */
	private static boolean isLuaFrame(StackTraceElement elem) {
		String method = elem.getMethodName();
		String file = elem.getFileName();
		return (method.equals("run") || method.startsWith("run_"))
				&& elem.getLineNumber() >= 0
				&& file != null
				&& !file.endsWith(".java");
	}

	/** The number of upvalues of a compiled Lua function, as {@code debug.getupvalue} sees them. */
	private static int upvalueCount(Class<?> type) {
		int count = 0;
		for (Field fld : type.getDeclaredFields()) {
			if (Variable.class.isAssignableFrom(fld.getType()) && !fld.getName().startsWith("$")) {
				count += 1;
			}
		}
		return count;
	}

	/** The table of loaded modules of {@code env} ({@code package.loaded}), or {@code null}. */
	private static @Nullable Table loadedModules(Table env) {
		Object pkg = env.rawget("package");
		Object loaded = pkg instanceof Table ? ((Table) pkg).rawget("loaded") : null;
		return loaded instanceof Table ? (Table) loaded : null;
	}

	static class UpvalueRef {

		private final int index;
		private final LuaFunction function;
		private final Field field;

		public UpvalueRef(int index, LuaFunction function, Field field) {
			this.index = index;
			this.function = Objects.requireNonNull(function);
			this.field = Objects.requireNonNull(field);
		}

		// index is 0-based
		public static @Nullable UpvalueRef find(LuaFunction f, int index) {
			Objects.requireNonNull(f);

			// find the index-th upvalue field
			int idx = 0;
			for (Field fld : f.getClass().getDeclaredFields()) {
				Class<?> fldType = fld.getType();
				// a name with '$': the compiler's own (with debug hooks, an _ENV kept for a
				// hot reload), not an upvalue of the Lua function
				if (Variable.class.isAssignableFrom(fldType) && !fld.getName().startsWith("$")) {
					if (idx == index) {
						// found it
						fld.setAccessible(true);
						return new UpvalueRef(index, f, fld);
					}
					else {
						idx += 1;
					}
				}
			}

			return null;
		}

		public String name() {
			return field.getName();
		}

		public int index() {
			return index;
		}

		public Variable get() throws IllegalAccessException {
			return (Variable) field.get(function);
		}

		public void set(Variable ref) throws IllegalAccessException {
			Objects.requireNonNull(ref);
			field.set(function, ref);
		}

	}

	static class Debug extends UnimplementedFunction {
		// TODO
		public Debug() {
			super("debug.debug");
		}
	}

	static class GetInfo extends AbstractLibFunction {

		private static final ByteString ALL_OPTIONS = ByteString.of("flnStu");

		@Override
		protected String name() {
			return "getinfo";
		}

		/** A call of {@code getinfo} for a level. */
		private static class Request {
			final @Nullable Coroutine coroutine;
			final boolean tailCall;
			final long level;
			final ByteString options;
			final int optionsArg;

			Request(@Nullable Coroutine coroutine, boolean tailCall, long level, ByteString options, int optionsArg) {
				this.coroutine = coroutine;
				this.tailCall = tailCall;
				this.level = level;
				this.options = options;
				this.optionsArg = optionsArg;
			}
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Coroutine coroutine = nextCoroutine(context, args);
			int optionsArg = coroutine != null ? 3 : 2;
			if (args.hasNext() && args.peek() instanceof LuaFunction) {
				LuaFunction f = args.nextFunction();
				ByteString options = Objects.requireNonNull(args.nextOptionalString(ALL_OPTIONS));
				context.getReturnBuffer().setTo(info(context, Level.of(f, -1), options, optionsArg));
			}
			else {
				Request request = new Request(coroutine, coroutine == null && calledByTailCall(),
						args.nextInteger(), Objects.requireNonNull(args.nextOptionalString(ALL_OPTIONS)), optionsArg);
				if (coroutine == null) {
					try {
						context.unwind();
					}
					catch (UnresolvedControlThrowable ct) {
						throw ct.resolve(this, request);
					}
				}
				answer(context, request);
			}
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			answer(context, (Request) Objects.requireNonNull(suspendedState));
		}

		private void answer(ExecutionContext context, Request request) {
			List<Level> levels = levels(context, request.coroutine, this, request.tailCall);
			if (request.level < 0 || request.level >= levels.size()) {
				context.getReturnBuffer().setTo((Object) null);
			}
			else {
				Level level = levels.get((int) request.level);
				context.getReturnBuffer().setTo(info(context, level, request.options, request.optionsArg));
			}
		}

		private Table info(ExecutionContext context, Level level, ByteString options, int optionsArg) {
			String what = options.toString();
			for (int i = 0; i < what.length(); i++) {
				if ("SlutnLf".indexOf(what.charAt(i)) < 0) {
					throw new BadArgumentException(optionsArg, name(), "invalid option");
				}
			}
			Table t = context.newTable();
			if (level == Level.TAIL_CALLS) {
				tailCallInfo(t, what);
				return t;
			}
			FunctionDefinition definition = level.definition;
			boolean java = level.chunkName == null;
			if (what.indexOf('S') >= 0) {
				t.rawset("source", java ? "=[C]" : "=" + level.chunkName);
				t.rawset("short_src", java ? "[C]" : level.chunkName);
				t.rawset("linedefined", (long) (definition != null ? definition.line : -1));
				t.rawset("lastlinedefined", (long) (definition != null ? definition.lastLine : -1));
				t.rawset("what", java ? "C" : definition != null && definition.isMainChunk() ? "main" : "Lua");
			}
			if (what.indexOf('l') >= 0) {
				t.rawset("currentline", (long) level.line);
			}
			if (what.indexOf('u') >= 0) {
				t.rawset("nups", (long) (level.type != null && !java ? upvalueCount(level.type) : 0));
				t.rawset("nparams", (long) (definition != null ? definition.params : 0));
				t.rawset("isvararg", definition == null || definition.vararg);
			}
			if (what.indexOf('n') >= 0) {
				// the name a function is called by is not known
				t.rawset("namewhat", "");
			}
			if (what.indexOf('t') >= 0) {
				// a tail call leaves no trace
				t.rawset("istailcall", Boolean.FALSE);
			}
			if (what.indexOf('f') >= 0) {
				t.rawset("func", level.function);
			}
			return t;
		}

		/** The function that made a tail call: it has returned, nothing is known about it. */
		private static void tailCallInfo(Table t, String what) {
			if (what.indexOf('S') >= 0) {
				t.rawset("source", "=(tail call)");
				t.rawset("short_src", "(tail call)");
				t.rawset("linedefined", -1L);
				t.rawset("lastlinedefined", -1L);
				t.rawset("what", "tail");
			}
			if (what.indexOf('l') >= 0) {
				t.rawset("currentline", -1L);
			}
			if (what.indexOf('u') >= 0) {
				t.rawset("nups", 0L);
				t.rawset("nparams", 0L);
				t.rawset("isvararg", Boolean.TRUE);
			}
			if (what.indexOf('n') >= 0) {
				t.rawset("namewhat", "");
			}
			if (what.indexOf('t') >= 0) {
				t.rawset("istailcall", Boolean.FALSE);
			}
		}

	}

	static class GetHook extends UnimplementedFunction {
		// TODO
		public GetHook() {
			super("debug.gethook");
		}
	}

	static class SetHook extends UnimplementedFunction {
		// TODO
		public SetHook() {
			super("debug.sethook");
		}
	}

	static class GetLocal extends UnimplementedFunction {
		// TODO
		public GetLocal() {
			super("debug.getlocal");
		}
	}

	static class SetLocal extends UnimplementedFunction {
		// TODO
		public SetLocal() {
			super("debug.setlocal");
		}
	}

	static class GetRegistry extends UnimplementedFunction {
		// TODO
		public GetRegistry() {
			super("debug.getregistry");
		}
	}

	static class GetMetatable extends AbstractLibFunction {

		@Override
		protected String name() {
			return "getmetatable";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object value = args.nextAny();
			Table mt = context.getMetatable(value);
			context.getReturnBuffer().setTo(mt);
		}

	}

	static class SetMetatable extends AbstractLibFunction {

		@Override
		protected String name() {
			return "setmetatable";
		}

		// FIXME: duplicating code from BasicLib.SetMetatable
		private @Nullable Table nilOrTable(ArgumentIterator args) {
			if (args.hasNext()) {
				Object o = args.peek();
				if (o instanceof Table) return (Table) o;
				else if (o == null) return null;
			}
			throw new BadArgumentException(2, name(), "nil or table expected");
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object value = args.hasNext() ? args.peek() : null;
			args.skip();
			Table mt = nilOrTable(args);

			// set the new metatable
			context.setMetatable(value, mt);

			// return value
			context.getReturnBuffer().setTo(value);
		}

	}

	static class GetUpvalue extends AbstractLibFunction {

		@Override
		protected String name() {
			return "getupvalue";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			args.skip();
			int index = args.nextInt();
			args.rewind();
			LuaFunction f = args.nextFunction();

			UpvalueRef uvRef = UpvalueRef.find(f, index - 1);

			if (uvRef != null) {
				final String name;
				final Object value;

				try {
					name = uvRef.name();
					Variable uv = uvRef.get();
					value = uv.get();
				}
				catch (IllegalAccessException ex) {
					throw new LuaRuntimeException(ex);
				}

				context.getReturnBuffer().setTo(name, value);
			}
			else {
				// contrary to what its documentation says, PUC-Lua 5.3.2 doesn't seem to return
				// nil but rather an empty list
				context.getReturnBuffer().setTo();
			}

		}

	}

	static class SetUpvalue extends AbstractLibFunction {

		@Override
		protected String name() {
			return "setupvalue";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			args.skip();
			args.skip();
			Object newValue = args.nextAny();
			args.rewind();
			args.skip();
			int index = args.nextInt();
			args.rewind();
			LuaFunction f = args.nextFunction();

			UpvalueRef uvRef = UpvalueRef.find(f, index - 1);

			final String name;

			if (uvRef != null) {
				try {
					name = uvRef.name();
					Variable uv = uvRef.get();
					uv.set(newValue);
				}
				catch (IllegalAccessException ex) {
					throw new LuaRuntimeException(ex);
				}
			}
			else {
				name = null;
			}

			context.getReturnBuffer().setTo(name);
		}

	}

	static class UpvalueId extends AbstractLibFunction {

		@Override
		protected String name() {
			return "upvalueid";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			args.goTo(1);
			int n = args.nextInt();
			args.goTo(0);
			LuaFunction f = args.nextFunction();

			UpvalueRef uvRef = UpvalueRef.find(f, n - 1);
			if (uvRef == null) {
				throw new BadArgumentException(2, name(), "invalid upvalue index");
			}
			else {
				final Variable uv;
				try {
					uv = uvRef.get();
				}
				catch (IllegalAccessException ex) {
					throw new LuaRuntimeException(ex);
				}

				context.getReturnBuffer().setTo(uv);
			}
		}

	}

	static class UpvalueJoin extends AbstractLibFunction {

		@Override
		protected String name() {
			return "upvaluejoin";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			// read f1, n1
			args.goTo(1);
			int n1 = args.nextInt();
			args.goTo(0);
			LuaFunction f1 = args.nextFunction();

			UpvalueRef uvRef1 = UpvalueRef.find(f1, n1 - 1);
			if (uvRef1 == null) {
				throw new BadArgumentException(2, name(), "invalid upvalue index");
			}

			// read f2, n2
			args.goTo(3);
			int n2 = args.nextInt();
			args.goTo(2);
			LuaFunction f2 = args.nextFunction();

			UpvalueRef uvRef2 = UpvalueRef.find(f2, n2 - 1);
			if (uvRef2 == null) {
				throw new BadArgumentException(4, name(), "invalid upvalue index");
			}

			try {
				uvRef1.set(uvRef2.get());
			}
			catch (IllegalAccessException ex) {
				throw new LuaRuntimeException(ex);
			}

			context.getReturnBuffer().setTo();
		}

	}

	static class GetUserValue extends AbstractLibFunction {

		@Override
		protected String name() {
			return "getuservalue";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object o = args.hasNext() ? args.peek() : null;

			Object result = o instanceof Userdata ? ((Userdata) o).getUserValue() : null;
			context.getReturnBuffer().setTo(result);
		}

	}

	static class SetUserValue extends AbstractLibFunction {

		@Override
		protected String name() {
			return "setuservalue";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Userdata userdata = args.nextUserdata();
			Object value = args.nextAny();

			userdata.setUserValue(value);
			context.getReturnBuffer().setTo(userdata);
		}

	}

	static class Traceback extends AbstractLibFunction {

		/** The levels shown at the start and at the end of a traceback that leaves some out. */
		private static final int LEVELS1 = 10;
		private static final int LEVELS2 = 11;

		/** The table of loaded modules, where the names of functions are found; may be null. */
		private final @Nullable Table loaded;

		Traceback(@Nullable Table loaded) {
			this.loaded = loaded;
		}

		@Override
		protected String name() {
			return "traceback";
		}

		/** A call of {@code traceback}. */
		private static class Request {
			final @Nullable Coroutine coroutine;
			final boolean tailCall;
			final @Nullable ByteString message;
			final long level;

			Request(@Nullable Coroutine coroutine, boolean tailCall, @Nullable ByteString message, long level) {
				this.coroutine = coroutine;
				this.tailCall = tailCall;
				this.message = message;
				this.level = level;
			}
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Coroutine coroutine = nextCoroutine(context, args);
			Object message = args.hasNext() ? args.peek() : null;
			args.skip();
			ByteString string = Conversions.stringValueOf(message);
			if (string == null && message != null) {
				// returned as it is
				context.getReturnBuffer().setTo(message);
				return;
			}
			Request request = new Request(coroutine, coroutine == null && calledByTailCall(), string,
					args.nextOptionalInteger(coroutine == null ? 1 : 0));
			if (coroutine == null) {
				try {
					context.unwind();
				}
				catch (UnresolvedControlThrowable ct) {
					throw ct.resolve(this, request);
				}
			}
			answer(context, request);
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			answer(context, (Request) Objects.requireNonNull(suspendedState));
		}

		private void answer(ExecutionContext context, Request request) {
			List<Level> levels = levels(context, request.coroutine, this, request.tailCall);
			ByteStringBuilder result = new ByteStringBuilder();
			if (request.message != null) {
				result.append(request.message).append("\n");
			}
			result.append("stack traceback:");
			int last = levels.size() - 1;
			int n1 = last - request.level > LEVELS1 + LEVELS2 ? LEVELS1 : -1;
			for (long i = request.level; i >= 0 && i <= last; i++) {
				if (n1-- == 0) {
					result.append("\n\t...");
					i = last - LEVELS2;
				}
				else if (levels.get((int) i) == Level.TAIL_CALLS) {
					result.append("\n\t(...tail calls...)");
				}
				else {
					Level level = levels.get((int) i);
					result.append("\n\t").append(level.chunkName != null ? level.chunkName : "[C]").append(":");
					if (level.line > 0) {
						result.append(Integer.toString(level.line)).append(":");
					}
					result.append(" in ").append(functionName(level));
				}
			}
			context.getReturnBuffer().setTo(result.toByteString());
		}

		/** The function of a level as PUC-Lua names it in a traceback. */
		private String functionName(Level level) {
			String global = globalName(level);
			if (global != null) {
				return "function '" + global + "'";
			}
			else if (level.chunkName == null || level.definition == null) {
				return "?";
			}
			else if (level.definition.isMainChunk()) {
				return "main chunk";
			}
			else {
				return "function <" + level.chunkName + ":" + level.definition.line + ">";
			}
		}

		/**
		 * The name of a function in the loaded modules ({@code string.format}, {@code print} for a
		 * function in {@code _G}), as PUC-Lua finds it; {@code null} if there is none.
		 */
		private @Nullable String globalName(Level level) {
			if (loaded == null) {
				return null;
			}
			for (Object k = loaded.initialKey(); k != null; k = loaded.successorKeyOf(k)) {
				Object v = loaded.rawget(k);
				if (!isString(k)) {
					continue;
				}
				String name = null;
				if (level.is(v)) {
					name = k.toString();
				}
				else if (v instanceof Table) {
					Table module = (Table) v;
					for (Object l = module.initialKey(); l != null && name == null; l = module.successorKeyOf(l)) {
						if (isString(l) && level.is(module.rawget(l))) {
							name = k + "." + l;
						}
					}
				}
				if (name != null) {
					return name.startsWith("_G.") ? name.substring(3) : name;
				}
			}
			return null;
		}

		private static boolean isString(Object o) {
			return o instanceof ByteString || o instanceof String;
		}

	}

}
