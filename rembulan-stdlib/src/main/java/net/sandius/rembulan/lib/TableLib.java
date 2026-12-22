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
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.Ordering;
import net.sandius.rembulan.PlainValueTypeNamer;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.runtime.Dispatch;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.ReturnBuffer;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import net.sandius.rembulan.runtime.WorkMeter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Objects;

/**
 * <p>This library provides generic functions for table manipulation. It provides all its functions
 * inside the table {@code table}.</p>
 *
 * <p>Remember that, whenever an operation needs the length of a table, the table must be a proper
 * sequence or have a {@code __len} metamethod (see §3.4.7 of the Lua Reference Manual).
 * All functions ignore non-numeric keys in the tables given as arguments.</p>
 */
public final class TableLib {

	// Functions defined in this class are among the ugliest pieces of code ever written.
	// This is because we must assume that any operation that may suspend will -- and
	// given that most of these functions involve a loop, this means we must be able to
	// suspend and resume *in the middle* of such loops. Whenever a more complex logic
	// is involved, this becomes extremely hairy -- table.sort is a particularly juicy
	// example.

	static final LuaFunction CONCAT = new Concat();
	static final LuaFunction INSERT = new Insert();
	static final LuaFunction MOVE = new Move();
	static final LuaFunction PACK = new Pack();
	static final LuaFunction REMOVE = new Remove();
	static final LuaFunction SORT = new Sort();
	static final LuaFunction UNPACK = new Unpack();

	/**
	 * Returns the function {@code table.concat}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.concat (list [, sep [, i [, j]]])}
	 *
	 * <p>Given a list where all elements are strings or numbers, returns the string
	 * {@code list[i]..sep..list[i+1] ··· sep..list[j]}. The default value for {@code sep}
	 * is the empty string, the default for {@code i} is 1, and the default for {@code j}
	 * is {@code #list}. If {@code i} is greater than {@code j}, returns the empty string.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.concat} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.concat">
	 *     the Lua 5.3 Reference Manual entry for <code>table.concat</code></a>
	 */
	public static LuaFunction concat() {
		return CONCAT;
	}

	/**
	 * Returns the function {@code table.insert}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.insert (list, [pos,] value)}
	 *
	 * <p>Inserts element value at position {@code pos} in {@code list}, shifting up the elements
	 * {@code list[pos], list[pos+1], ···, list[#list]}. The default value for {@code pos}
	 * is {@code #list+1}, so that a call {@code table.insert(t,x)} inserts {@code x}
	 * at the end of list {@code t}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.insert} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.insert">
	 *     the Lua 5.3 Reference Manual entry for <code>table.insert</code></a>
	 */
	public static LuaFunction insert() {
		return INSERT;
	}

	/**
	 * Returns the function {@code table.move}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.move (a1, f, e, t [,a2])}
	 *
	 * <p>Moves elements from table {@code a1} to table {@code a2}. This function performs
	 * the equivalent to the following multiple assignment:
	 * {@code a2[t],··· = a1[f],···,a1[e]}. The default for {@code a2} is {@code a1}.
	 * The destination range can overlap with the source range. The number of elements
	 * to be moved must fit in a Lua integer.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.move} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.move">
	 *     the Lua 5.3 Reference Manual entry for <code>table.move</code></a>
	 */
	public static LuaFunction move() {
		return MOVE;
	}

	/**
	 * Returns the function {@code table.pack}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.pack (···)}
	 *
	 * <p>Returns a new table with all parameters stored into keys 1, 2, etc. and with
	 * a field {@code "n"} with the total number of parameters. Note that the resulting table
	 * may not be a sequence.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.pack} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.pack">
	 *     the Lua 5.3 Reference Manual entry for <code>table.pack</code></a>
	 */
	public static LuaFunction pack() {
		return PACK;
	}

	/**
	 * Returns the function {@code table.remove}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.remove (list [, pos])}
	 *
	 * <p>Removes from {@code list} the element at position {@code pos}, returning the value
	 * of the removed element. When {@code pos} is an integer between 1 and {@code #list},
	 * it shifts down the elements{@code  list[pos+1], list[pos+2], ···, list[#list]}
	 * and erases element {@code list[#list]}; The index pos can also be 0 when {@code #list}
	 * is 0, or {@code #list + 1}; in those cases, the function erases the element
	 * {@code list[pos]}.</p>
	 *
	 * <p>The default value for {@code pos} is {@code #list}, so that a call
	 * {@code table.remove(l)} removes the last element of list {@code l}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.remove} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.remove">
	 *     the Lua 5.3 Reference Manual entry for <code>table.remove</code></a>
	 */
	public static LuaFunction remove() {
		return REMOVE;
	}

	/**
	 * Returns the function {@code table.sort}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.sort (list [, comp])}
	 *
	 * <p>Sorts list elements in a given order, in-place, from {@code list[1]}
	 * to {@code list[#list]}. If {@code comp} is given, then it must be a function that receives
	 * two list elements and returns <b>true</b> when the first element must come before
	 * the second in the final order (so that, after the sort, {@code i < j} implies
	 * {@code not comp(list[j],list[i])}). If {@code comp} is not given, then the standard
	 * Lua operator {@code <} is used instead.</p>
	 *
	 * <p>Note that the {@code comp} function must define a strict partial order over the elements
	 * in the list; that is, it must be asymmetric and transitive. Otherwise, no valid sort may
	 * be possible.</p>
	 *
	 * <p>The sort algorithm is not stable; that is, elements not comparable by the given order
	 * (e.g., equal elements) may have their relative positions changed by the sort.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.sort} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.sort">
	 *     the Lua 5.3 Reference Manual entry for <code>table.sort</code></a>
	 */
	public static LuaFunction sort() {
		return SORT;
	}

	/**
	 * Returns the function {@code table.unpack}.
	 *
	 * <p>The following is the corresponding entry from the Lua Reference Manual:</p>
	 *
	 * <blockquote>
	 * {@code table.unpack (list [, i [, j]])}
	 *
	 * <p>Returns the elements from the given list. This function is equivalent to</p>
	 *
	 * <blockquote>
	 *  {@code return list[i], list[i+1], ···, list[j] }
	 * </blockquote>
	 *
	 * <p>By default, {@code i} is 1 and {@code j} is {@code #list}.</p>
	 * </blockquote>
	 *
	 * @return  the {@code table.unpack} function
	 *
	 * @see <a href="http://www.lua.org/manual/5.3/manual.html#pdf-table.unpack">
	 *     the Lua 5.3 Reference Manual entry for <code>table.unpack</code></a>
	 */
	public static LuaFunction unpack() {
		return UNPACK;
	}


	private TableLib() {
		// not to be instantiated
	}

	/**
	 * Installs the table library to the global environment {@code env} in the state
	 * context {@code context}.
	 *
	 * <p>If {@code env.package.loaded} is a table, adds the library table
	 * to it with the key {@code "table"}, using raw access.</p>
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

		t.rawset("concat", concat());
		t.rawset("insert", insert());
		t.rawset("move", move());
		t.rawset("pack", pack());
		t.rawset("remove", remove());
		t.rawset("sort", sort());
		t.rawset("unpack", unpack());

		ModuleLib.install(env, "table", t);
	}

	static long getLength(ReturnBuffer rbuf) {
		Object o = rbuf.get0();
		Long l = Conversions.integerValueOf(o);
		if (l != null) {
			return l.longValue();
		}
		else {
			throw new LuaRuntimeException("object length is not an integer");
		}
	}

	// what a value that is not a table needs in its metatable to be used like one
	private static final int TAB_R = 1;  // read: __index
	private static final int TAB_W = 2;  // write: __newindex
	private static final int TAB_L = 4;  // length: __len
	private static final int TAB_RW = TAB_R | TAB_W;

	// the next argument if it is a table, or if its metatable has the fields given by what;
	// else a BadArgumentException (table expected)
	private static @Nullable Object nextTableLike(ExecutionContext context, ArgumentIterator args, int what) {
		// no value counts as nil
		Object o = args.hasNext() ? args.peek() : null;
		if (o instanceof Table || (context.getMetatable(o) != null
				&& ((what & TAB_R) == 0 || Metatables.getMetamethod(context, Metatables.MT_INDEX, o) != null)
				&& ((what & TAB_W) == 0 || Metatables.getMetamethod(context, Metatables.MT_NEWINDEX, o) != null)
				&& ((what & TAB_L) == 0 || Metatables.getMetamethod(context, Metatables.MT_LEN, o) != null))) {
			args.skip();
			return o;
		}
		else {
			// fails with the error of a table argument
			return args.nextTable();
		}
	}

	static class Concat extends AbstractLibFunction {

		@Override
		protected String name() {
			return "concat";
		}

		private static class SuspendedState {

			public final int state;

			public final @Nullable Object t;
			public final @Nullable ArgumentIterator args;
			public final @Nullable ByteString sep;
			public final long i;
			public final long j;
			public final long k;
			public final @Nullable ByteStringBuilder bld;

			public SuspendedState(int state, @Nullable Object t, @Nullable ArgumentIterator args, @Nullable ByteString sep, long i, long j, long k, @Nullable ByteStringBuilder bld) {
				this.state = state;
				this.t = t;
				this.args = args;
				this.sep = sep;
				this.i = i;
				this.j = j;
				this.k = k;
				this.bld = bld;
			}

		}

		private static void appendSeparator(ByteStringBuilder bld, ByteString sep, WorkMeter bytes) {
			bytes.addAppend(sep.length());
			checkLength(bld, sep);
			bld.append(sep);
		}

		private static void checkLength(ByteStringBuilder bld, ByteString s) {
			if ((long) bld.length() + s.length() > ByteString.MAX_LENGTH) {
				throw new LuaRuntimeException("resulting string too large");
			}
		}

		private static void appendToBuilder(ByteStringBuilder bld, long index, @Nullable Object o, WorkMeter bytes) {
			ByteString s = Conversions.stringValueOf(o);
			if (s != null) {
				bytes.addAppend(s.length());
				checkLength(bld, s);
				bld.append(s);
			}
			else {
				throw new LuaRuntimeException("invalid value ("
						+ PlainValueTypeNamer.INSTANCE.typeNameOf(o)+ ") at index " + index
						+ " in table for 'concat'");
			}

		}

		private static void concatUsingRawGet(ExecutionContext context, Table t, ByteString sep, long i, long j) {
			// charges its work, so that the scheduler can stop a call that takes too long
			WorkMeter bytes = WorkMeter.forBytes(context);
			ByteStringBuilder bld = new ByteStringBuilder();
			// protect against overflows when j == Long.MAX_VALUE
			for (long k = i; (i <= k) && (k <= j); k++) {
				Object o = t.rawget(k);
				appendToBuilder(bld, k, o, bytes);
				if (k < j) {
					appendSeparator(bld, sep, bytes);
				}
			}
			context.getReturnBuffer().setTo(bld.toByteString());
		}

		private static final int STATE_LEN_PREPARE = 0;
		private static final int STATE_LEN_RESUME = 1;
		private static final int STATE_BEFORE_LOOP = 2;
		private static final int STATE_LOOP = 3;

		private void run(ExecutionContext context, int state, @Nullable Object t, @Nullable ArgumentIterator args, @Nullable ByteString sep, long i, long j, long k, @Nullable ByteStringBuilder bld)
				throws ResolvedControlThrowable {

			try {
				switch (state) {
					// entry point for t with __len
					case STATE_LEN_PREPARE:
						state = STATE_LEN_RESUME;
						Dispatch.len(context, t);  // may suspend, will pass #obj through the stack

					// resume point #1
					case STATE_LEN_RESUME: {
						// pass length in k
						k = getLength(context.getReturnBuffer());
					}

					// entry point for t without __len; k == #t
					case STATE_BEFORE_LOOP: {
						long len = k;
						k = 0;  // clear k

						// process arguments
						Objects.requireNonNull(args);
						sep = Objects.requireNonNull(args.nextOptionalString(ByteString.empty()));
						args.goTo(2);
						i = args.nextOptionalInteger(1);
						args.goTo(3);
						j = args.nextOptionalInteger(len);

						// don't need the args any more
						args = null;

						// i, j are known, k is 0

						// is this a clean table without __index?
						if (t instanceof Table && !TableUtil.hasIndexMetamethod((Table) t)) {
							concatUsingRawGet(context, (Table) t, sep, i, j);
							return;
						}

						// generic case: go through Dispatch and be prepared to be suspended;
						// k is the index running from i to j (inclusive)

						if (i <= j) {
							k = i;
							state = STATE_LOOP;
							bld = new ByteStringBuilder();  // allocate the result accumulator
							Dispatch.index(context, t, k++);  // may suspend

							// fall-through to state == STATE_LOOP
						}
						else {
							// interval empty, we're done
							context.getReturnBuffer().setTo("");  // return the empty string
							return;
						}
					}

					case STATE_LOOP: {
						// set in the states before
						Objects.requireNonNull(sep);
						Objects.requireNonNull(bld);

						// charges its work, so that the scheduler can stop a call that takes too long
						WorkMeter bytes = WorkMeter.forBytes(context);
						while (true) {
							// k now points to the *next* item to retrieve; we've just processed
							// (k - 1), need to add it to the results

							Object v = context.getReturnBuffer().get0();
							appendToBuilder(bld, k - 1, v, bytes);

							// we may now continue
							// protect against overflows when j == Long.MAX_VALUE
							if ((i <= k) && (k <= j)) {
								// append the separator
								appendSeparator(bld, sep, bytes);

								state = STATE_LOOP;
								Dispatch.index(context, t, k++);  // may suspend
							}
							else {
								break;
							}
						}

						assert (k > j || k == Long.MIN_VALUE);

						// we're done!
						context.getReturnBuffer().setTo(bld.toByteString());
						return;
					}

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, args, sep, i, j, k, bld));
			}
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			final Object t = nextTableLike(context, args, TAB_R | TAB_L);
			final int state;
			final long k;

			if (t instanceof Table && !TableUtil.hasLenMetamethod((Table) t)) {
				// safe to use rawlen
				state = STATE_BEFORE_LOOP;
				k = ((Table) t).rawlen();
			}
			else {
				// must use Dispatch
				state = STATE_LEN_PREPARE;
				k = 0;  // dummy value, will be overwritten
			}

			run(context, state, t, args, null, 0, 0, k, null);
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			run(context, ss.state, ss.t, ss.args, ss.sep, ss.i, ss.j, ss.k, ss.bld);
		}

	}

	static class Insert extends AbstractLibFunction {

		@Override
		protected String name() {
			return "insert";
		}

		private static class SuspendedState {

			public final int state;
			public final @Nullable Object t;
			public final @Nullable ArgumentIterator args;
			public final long pos;
			public final long len;
			public final @Nullable Object value;

			private SuspendedState(int state, @Nullable Object t, @Nullable ArgumentIterator args, long pos, long len, @Nullable Object value) {
				this.state = state;
				this.t = t;
				this.args = args;
				this.pos = pos;
				this.len = len;
				this.value = value;
			}

		}

		private static final int PHASE_SHIFT = 3;
		private static final int _LEN  = 0;
		private static final int _LOOP = 1;
		private static final int _END  = 2;

		private static final int _LEN_PREPARE = (_LEN << PHASE_SHIFT) | 0;
		private static final int _LEN_RESUME  = (_LEN << PHASE_SHIFT) | 1;

		private static final int _LOOP_TEST   = (_LOOP << PHASE_SHIFT) | 0;
		private static final int _LOOP_TABGET = (_LOOP << PHASE_SHIFT) | 1;
		private static final int _LOOP_TABSET = (_LOOP << PHASE_SHIFT) | 2;

		private static final int _END_TABSET = (_END << PHASE_SHIFT) | 0;
		private static final int _END_RETURN = (_END << PHASE_SHIFT) | 1;

		private void checkValidPos(long pos, long len) {
			if (pos < 1 || pos > len + 1) {
				throw new BadArgumentException(2, name(), "position out of bounds");
			}
		}

		// the meter charges the work before it starts, so that the scheduler can stop a call that
		// would take too long, with the table unchanged
		private static void rawInsert(Table t, long pos, long len, @Nullable Object value, WorkMeter meter) {
			meter.steps(len + 1 - pos);
			for (long k = len + 1; k > pos; k--) {
				t.rawset(k, t.rawget(k - 1));
			}
			t.rawset(pos, value);
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object t = nextTableLike(context, args, TAB_RW | TAB_L);

			if (t instanceof Table && !TableUtil.hasLenMetamethod((Table) t)) {
				run_args(context, t, args, ((Table) t).rawlen());
			}
			else {
				_len(context, _LEN_PREPARE, t, args);
			}
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			switch (ss.state >> PHASE_SHIFT) {
				case _LEN:  _len(context, ss.state, ss.t, Objects.requireNonNull(ss.args)); break;
				case _LOOP: _loop(context, ss.state, ss.t, ss.pos, ss.len, ss.value); break;
				case _END:  _end(context, ss.state, ss.t, ss.pos, ss.value); break;
				default: throw new IllegalStateException("Illegal state: " + ss.state);
			}
		}

		private void _len(ExecutionContext context, int state, @Nullable Object t, ArgumentIterator args)
				throws ResolvedControlThrowable {

			// __len is defined, must go through Dispatch

			final long len;

			try {
				switch (state) {
					case _LEN_PREPARE:
						state = _LEN_RESUME;
						Dispatch.len(context, t);

					case _LEN_RESUME: {
						len = getLength(context.getReturnBuffer());
						break;
					}

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, args, 0, 0, null));
			}

			// next: process the arguments
			run_args(context, t, args, len);
		}

		private void run_args(ExecutionContext context, @Nullable Object t, ArgumentIterator args, long len)
				throws ResolvedControlThrowable {

			final long pos;
			final Object value;

			if (args.size() == 2) {
				// implicit pos (#t + 1)
				pos = len + 1;
				value = args.nextAny();
			}
			else if (args.size() == 3) {
				// explicit pos
				pos = args.nextInteger();
				checkValidPos(pos, len);
				value = args.nextAny();
			}
			else {
				throw new LuaRuntimeException("wrong number of arguments to 'insert'");
			}

			// next: start the loop
			start_loop(context, t, pos, len, value);
		}

		private void start_loop(ExecutionContext context, @Nullable Object t, long pos, long len, @Nullable Object value)
				throws ResolvedControlThrowable {

			// check whether we can use raw accesses instead of having to go through
			// Dispatch and potential metamethods

			if (t instanceof Table && !TableUtil.hasIndexMetamethod((Table) t) && !TableUtil.hasNewIndexMetamethod((Table) t)) {
				// raw case
				rawInsert((Table) t, pos, len, value, WorkMeter.forTableMoves(context));
				context.getReturnBuffer().setTo();
			}
			else {
				// generic (Dispatch'd) case
				// initialise k = len + 1 (will be decremented in the next TEST, so add +1 here)
				_loop(context, _LOOP_TEST, t, pos, len + 2, value);
			}
		}

		private void _loop(ExecutionContext context, int state, @Nullable Object t, long pos, long k, @Nullable Object value)
				throws ResolvedControlThrowable {

			// came from start_loop in the invoke path

			// charges the work, so that the scheduler can stop a call that takes too long
			WorkMeter meter = WorkMeter.forTableMoves(context);
			try {
				loop: while (true) {
					switch (state) {
						case _LOOP_TEST:
							meter.step();
							k -= 1;
							state = _LOOP_TABGET;
							if (k <= pos) {
								break loop;  // end the loop
							}

						case _LOOP_TABGET:
							state = _LOOP_TABSET;
							Dispatch.index(context, t, k - 1);

						case _LOOP_TABSET:
							state = _LOOP_TEST;
							Object v = context.getReturnBuffer().get0();
							Dispatch.setindex(context, t, k, v);
							break;  // go to next iteration

						default:
							throw new IllegalStateException("Illegal state: " + state);

					}
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, null, pos, k, value));
			}

			// continue into the last stage
			state = _END_TABSET;
			_end(context, state, t, pos, value);
		}

		private void _end(ExecutionContext context, int state, @Nullable Object t, long pos, @Nullable Object value)
				throws ResolvedControlThrowable {
			try {
				switch (state) {

					case _END_TABSET:
						state = _END_RETURN;
						Dispatch.setindex(context, t, pos, value);

					case _END_RETURN:
						break;

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, null, pos, -1, value));
			}

			// finished!
			context.getReturnBuffer().setTo();
		}

	}

	static class Move extends AbstractLibFunction {

		@Override
		protected String name() {
			return "move";
		}

		private static class SuspendedState {

			public final int state;
			public final @Nullable Object a1;
			public final @Nullable Object a2;
			public final long f;
			public final long t;
			public final long idx;
			public final long num;
			public final boolean asc;

			private SuspendedState(int state, @Nullable Object a1, @Nullable Object a2, long f, long t, long idx, long num, boolean asc) {
				this.state = state;
				this.a1 = a1;
				this.a2 = a2;
				this.f = f;
				this.t = t;
				this.idx = idx;
				this.num = num;
				this.asc = asc;
			}

		}

		private void checkValidArgs(long f, long e, long t) {
			if (f <= e) {
				long num = e - f + 1;
				if (num < 1) {
					// overflow
					throw new BadArgumentException(3, name(), "too many elements to move");
				}
				if (t + (num - 1) < t) {
					throw new BadArgumentException(4, name(), "destination wrap around");
				}
			}
		}

		// suspended in the comparison of a1 and a2, before the loop
		private static final int STATE_EQ = 4;

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			if (args.size() < 2) {
				throw new BadArgumentException(2, name(), "number expected, got no value");
			}
			args.goTo(1);
			long f = args.nextInteger();
			long e = args.nextInteger();
			long t = args.nextInteger();

			// the destination: a1 unless given
			final boolean other = args.hasNext() && args.peek() != null;

			args.goTo(0);
			final Object a1 = nextTableLike(context, args, TAB_R);
			args.goTo(other ? 4 : 0);
			final Object a2 = nextTableLike(context, args, TAB_W);

			checkValidArgs(f, e, t);

			if (f <= e) {
				long num = e - f + 1;
				assert (num > 0);

				if (t > e || t <= f) {
					// no range overlap
					start(context, a1, a2, f, t, num, false);
				}
				else if (other) {
					// the ranges overlap if a2 equals a1, by __eq too
					try {
						Dispatch.eq(context, a1, a2);
					}
					catch (UnresolvedControlThrowable ct) {
						throw ct.resolve(this, new SuspendedState(STATE_EQ, a1, a2, f, t, 0, num, true));
					}
					start(context, a1, a2, f, t, num, Conversions.booleanValueOf(context.getReturnBuffer().get0()));
				}
				else {
					start(context, a1, a2, f, t, num, true);
				}
			}
			else {
				// no work: done
				context.getReturnBuffer().setTo(a2);
			}
		}

		private void start(ExecutionContext context, @Nullable Object a1, @Nullable Object a2, long f, long t, long num, boolean overlap)
				throws ResolvedControlThrowable {

			if (a1 instanceof Table && a2 instanceof Table
					&& !TableUtil.hasIndexMetamethod((Table) a1) && !TableUtil.hasNewIndexMetamethod((Table) a2)) {
				// raw case; the meter charges the work before it starts, so that the scheduler can
				// stop a call that would take too long, with the table unchanged
				Table src = (Table) a1;
				Table dst = (Table) a2;
				WorkMeter.forTableMoves(context).steps(num);
				if (overlap) {
					// same destination, range overlap
					for (long idx = num - 1; idx >= 0; idx--) {
						dst.rawset(t + idx, src.rawget(f + idx));
					}
				}
				else {
					// different destination, or no range overlap
					for (long idx = 0; idx < num; idx++) {
						dst.rawset(t + idx, src.rawget(f + idx));
					}
				}

				// done
				context.getReturnBuffer().setTo(a2);
			}
			else {
				long idx = overlap ? num - 1 : 0;
				_run(context, 0, a1, a2, f, t, idx, num, !overlap);
			}
		}

		private void _run(ExecutionContext context, int state, @Nullable Object a1, @Nullable Object a2, long f, long t, long idx, long num, boolean asc)
				throws ResolvedControlThrowable {

			// charges the work, so that the scheduler can stop a call that takes too long
			WorkMeter meter = WorkMeter.forTableMoves(context);
			try {
				while (true) {
					switch (state) {
						case 0: {
							meter.step();
							boolean done = asc ? idx >= num : idx < 0;
							if (done) {
								context.getReturnBuffer().setTo(a2);
								return;
							}
						}
						case 1:
							state = 2;
							Dispatch.index(context, a1, f + idx);
						case 2:
							Object v = context.getReturnBuffer().get0();
							state = 3;
							Dispatch.setindex(context, a2, t + idx, v);
						case 3:
							idx += (asc ? 1 : -1);
							state = 0;
							break;
						default:
							throw new IllegalStateException("Illegal state: " + state);
					}
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, a1, a2, f, t, idx, num, asc));
			}
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			if (ss.state == STATE_EQ) {
				start(context, ss.a1, ss.a2, ss.f, ss.t, ss.num, Conversions.booleanValueOf(context.getReturnBuffer().get0()));
			}
			else {
				_run(context, ss.state, ss.a1, ss.a2, ss.f, ss.t, ss.idx, ss.num, ss.asc);
			}
		}

	}

	static class Pack extends AbstractLibFunction {

		@Override
		protected String name() {
			return "pack";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			// charged before it is done
			WorkMeter.charge(context, (long) args.size() * WorkMeter.TABLE_MOVE);

			Table table = context.newTable(args.size(), 1);

			int n = 0;
			while (args.hasNext()) {
				table.rawset(n + 1, args.nextAny());
				n += 1;
			}
			table.rawset("n", Long.valueOf(n));

			context.getReturnBuffer().setTo(table);
		}

	}

	static class Remove extends AbstractLibFunction {

		@Override
		protected String name() {
			return "remove";
		}

		private static class SuspendedState {

			public final int state;
			public final @Nullable Object t;
			public final @Nullable ArgumentIterator args;
			public final long pos;
			public final long len;
			public final @Nullable Object result;

			private SuspendedState(int state, @Nullable Object t, @Nullable ArgumentIterator args, long pos, long len, @Nullable Object result) {
				this.state = state;
				this.t = t;
				this.args = args;
				this.pos = pos;
				this.len = len;
				this.result = result;
			}

		}

		private static final int PHASE_SHIFT = 4;
		private static final int _LEN  = 0;
		private static final int _GET  = 1;
		private static final int _LOOP = 2;
		private static final int _ERASE  = 4;

		private static final int _LEN_PREPARE = (_LEN << PHASE_SHIFT) | 0;
		private static final int _LEN_RESUME  = (_LEN << PHASE_SHIFT) | 1;

		private static final int _GET_PREPARE = (_GET << PHASE_SHIFT) | 0;
		private static final int _GET_RESUME  = (_GET << PHASE_SHIFT) | 1;

		private static final int _LOOP_TEST   = (_LOOP << PHASE_SHIFT) | 0;
		private static final int _LOOP_TABGET = (_LOOP << PHASE_SHIFT) | 1;
		private static final int _LOOP_TABSET = (_LOOP << PHASE_SHIFT) | 2;

		private static final int _ERASE_PREPARE = (_ERASE << PHASE_SHIFT) | 0;
		private static final int _ERASE_RESUME  = (_ERASE << PHASE_SHIFT) | 1;

		private void checkValidPos(long pos, long len) {
			if (!((len == 0 && pos == 0) || pos == len)  // the no-shift case
					&& (pos < 1 || pos > len + 1)) {
				throw new BadArgumentException(1, name(), "position out of bounds");
			}
		}

		// the meter charges the work before it starts, so that the scheduler can stop a call that
		// would take too long, with the table unchanged
		private static @Nullable Object rawRemove(Table t, long pos, long len, WorkMeter meter) {
			Object result = t.rawget(pos);

			if (pos == 0 || pos == len || pos == len + 1) {
				// erase t[pos]
				t.rawset(pos, null);
			}
			else {
				// shift down t[pos+1],...,t[len]; erase t[len]
				meter.steps(len - pos);
				for (long k = pos + 1; k <= len; k++) {
					t.rawset(k - 1, t.rawget(k));
				}
				t.rawset(len, null);
			}

			return result;
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object t = nextTableLike(context, args, TAB_RW | TAB_L);

			if (t instanceof Table && !TableUtil.hasLenMetamethod((Table) t)) {
				run_args(context, t, args, ((Table) t).rawlen());
			}
			else {
				_len(context, _LEN_PREPARE, t, args);
			}
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			switch (ss.state >> PHASE_SHIFT) {
				case _LEN:   _len(context, ss.state, ss.t, Objects.requireNonNull(ss.args)); break;
				case _GET:   _get_result(context, ss.state, ss.t, ss.pos, ss.len); break;
				case _LOOP:  _loop(context, ss.state, ss.t, ss.pos, ss.len, ss.result); break;
				case _ERASE: _erase(context, ss.state, ss.t, 0, ss.result); break;  // index not needed any more when resuming
				default: throw new IllegalStateException("Illegal state: " + ss.state);
			}
		}

		private void _len(ExecutionContext context, int state, @Nullable Object t, ArgumentIterator args)
				throws ResolvedControlThrowable {

			// __len is defined, must go through Dispatch

			final long len;

			try {
				switch (state) {
					case _LEN_PREPARE:
						state = _LEN_RESUME;
						Dispatch.len(context, t);

					case _LEN_RESUME: {
						len = getLength(context.getReturnBuffer());
						break;
					}

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, args, 0, 0, null));
			}

			// next: process the arguments
			run_args(context, t, args, len);
		}

		private void run_args(ExecutionContext context, @Nullable Object t, ArgumentIterator args, long len)
				throws ResolvedControlThrowable {

			final long pos;

			if (args.hasNext() && args.peek() != null) {
				// explicit pos
				pos = args.nextInteger();
				checkValidPos(pos, len);
			}
			else {
				// implicit pos (#t)
				pos = len;
			}

			// next: start the loop
			start_loop(context, t, pos, len);
		}

		private void start_loop(ExecutionContext context, @Nullable Object t, long pos, long len)
				throws ResolvedControlThrowable {

			// check whether we can use raw accesses instead of having to go through
			// Dispatch and potential metamethods

			if (t instanceof Table && !TableUtil.hasIndexMetamethod((Table) t) && !TableUtil.hasNewIndexMetamethod((Table) t)) {
				// raw case
				Object result = rawRemove((Table) t, pos, len, WorkMeter.forTableMoves(context));
				context.getReturnBuffer().setTo(result);
			}
			else {
				// generic (Dispatch'd) case
				// initialise k = len + 1 (will be decremented in the next TEST, so add +1 here)
				_get_result(context, _GET_PREPARE, t, pos, len);
			}
		}

		private void _get_result(ExecutionContext context, int state, @Nullable Object t, long pos, long len)
				throws ResolvedControlThrowable {

			final Object result;
			try {
				switch (state) {
					case _GET_PREPARE:
						state = _GET_RESUME;
						Dispatch.index(context, t, pos);

					case _GET_RESUME:
						result = context.getReturnBuffer().get0();
					    break;

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, null, pos, len, null));
			}


			if (pos == 0 || pos == len || pos == len + 1) {
				// erase t[pos]
				_erase(context, _ERASE_PREPARE, t, pos, result);
			}
			else {
				// pos now used for iteration; want (pos + 1), but it will be incremented before the test
				_loop(context, _LOOP_TEST, t, pos, len, result);
			}
		}

		private void _loop(ExecutionContext context, int state, @Nullable Object t, long k, long len, @Nullable Object result)
				throws ResolvedControlThrowable {

			// came from start_loop in the invoke path

			// charges the work, so that the scheduler can stop a call that takes too long
			WorkMeter meter = WorkMeter.forTableMoves(context);
			try {
				loop: while (true) {
					switch (state) {
						case _LOOP_TEST:
							meter.step();
							k += 1;
							state = _LOOP_TABGET;
							if (k > len) {
								break loop;  // end the loop
							}

						case _LOOP_TABGET:
							state = _LOOP_TABSET;
							Dispatch.index(context, t, k);

						case _LOOP_TABSET:
							state = _LOOP_TEST;
							Object v = context.getReturnBuffer().get0();
							Dispatch.setindex(context, t, k - 1, v);
							break;  // go to next iteration

						default:
							throw new IllegalStateException("Illegal state: " + state);

					}
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, t, null, k, len, result));
			}

			// erase the last element, return the result
			_erase(context, _ERASE_PREPARE, t, len, result);
		}

		private void _erase(ExecutionContext context, int state, @Nullable Object t, long idx, @Nullable Object result)
				throws ResolvedControlThrowable {

			try {
				switch (state) {
					case _ERASE_PREPARE:
						state = _ERASE_RESUME;
						Dispatch.setindex(context, t, idx, null);

					case _ERASE_RESUME:
						// we're done
						break;

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				// no need to carry any information but the result around
				throw ct.resolve(this, new SuspendedState(state, null, null, 0, 0, result));
			}

			// finished, set the result
			context.getReturnBuffer().setTo(result);
		}

	}

	static class Sort extends AbstractLibFunction {

		// implemented using the quicksort of PUC-Lua 5.3 (ltablib.c): the same comparisons in
		// the same order, so that elements that the order does not tell apart end up where they
		// do there, and the same invalid order functions are detected

		@Override
		protected String name() {
			return "sort";
		}

		// arrays larger than this may use randomized pivots
		private static final long RANLIMIT = 100;

		// States: fetching the length, then the quicksort. A state is where the sort goes on,
		// mostly after an operation that may suspend (an index, a setindex or a comparison).

		private static final int STATE_OFFSET_LEN = 0;

		// the top of auxsort's loop, and its return
		private static final int STATE_LOOP = STATE_OFFSET_LEN + 2;
		private static final int STATE_RETURN = STATE_LOOP + 1;
		// putting a[lo] and a[up] in order
		private static final int STATE_LO_UP = STATE_RETURN + 1;
		// putting a[p] and a[lo] in order
		private static final int STATE_P_LO = STATE_LO_UP + 5;
		// putting a[p] and a[up] in order
		private static final int STATE_P_UP = STATE_P_LO + 4;
		// swapping the pivot with a[up - 1]
		private static final int STATE_PIVOT = STATE_P_UP + 3;
		// the partition: ++i while a[i] < P, then --j while P < a[j]
		private static final int STATE_PARTITION = STATE_PIVOT + 4;
		private static final int STATE_SWAP = STATE_PARTITION + 6;
		private static final int STATE_PLACE = STATE_SWAP + 1;
		private static final int STATE_SPLIT = STATE_PLACE + 1;

		private static class SuspendedState {

			public final int state;

			public final @Nullable ArgumentIterator args;
			public final @Nullable Object t;
			public final @Nullable LuaFunction comp;

			// the interval being sorted, the pivot's index, the partition's indices
			public final long lo;
			public final long up;
			public final int rnd;
			public final long p;
			public final long i;
			public final long j;

			// the pivot and the values being compared or swapped
			public final @Nullable Object pivot;
			public final @Nullable Object x;
			public final @Nullable Object y;

			public final @Nullable Pending pending;

			private SuspendedState(int state, @Nullable ArgumentIterator args, @Nullable Object t, @Nullable LuaFunction comp,
								   long lo, long up, int rnd, long p, long i, long j,
								   @Nullable Object pivot, @Nullable Object x, @Nullable Object y, @Nullable Pending pending) {
				this.state = state;
				this.args = args;
				this.t = t;
				this.comp = comp;
				this.lo = lo;
				this.up = up;
				this.rnd = rnd;
				this.p = p;
				this.i = i;
				this.j = j;
				this.pivot = pivot;
				this.x = x;
				this.y = y;
				this.pending = pending;
			}

		}

		// the interval that auxsort goes on with once its recursive call (for an interval of
		// size n) has returned; next is that of its caller
		private static class Pending {

			public final long lo;
			public final long up;
			public final int rnd;
			public final long n;
			public final @Nullable Pending next;

			private Pending(long lo, long up, int rnd, long n, @Nullable Pending next) {
				this.lo = lo;
				this.up = up;
				this.rnd = rnd;
				this.n = n;
				this.next = next;
			}

		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object t = nextTableLike(context, args, TAB_RW | TAB_L);

			if (t instanceof Table && !TableUtil.hasLenMetamethod((Table) t)) {
				long len = ((Table) t).rawlen();
				prepareLoop(context, args, t, len);
			}
			else {
				fetchLen(context, STATE_OFFSET_LEN, args, t);
			}

		}

		private void fetchLen(ExecutionContext context, int state, ArgumentIterator args, @Nullable Object t)
				throws ResolvedControlThrowable {

			long len = 0;
			try {
				switch (state) {
					case STATE_OFFSET_LEN:
						state = STATE_OFFSET_LEN + 1;
						Dispatch.len(context, t);
					case STATE_OFFSET_LEN + 1:
						len = getLength(context.getReturnBuffer());
						break;
					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, args, t, null, 0, 0, 0, 0, 0, 0, null, null, null, null));
			}

			prepareLoop(context, args, t, len);
		}

		private void prepareLoop(ExecutionContext context, ArgumentIterator args, @Nullable Object t, long len)
			throws ResolvedControlThrowable {

			if (len >= Integer.MAX_VALUE) {
				throw new BadArgumentException(1, name(), "array too big");
			}

			if (len < 2) {
				// nothing to sort
				context.getReturnBuffer().setTo();
				return;
			}
			else {
				LuaFunction comp = args.nextOptionalFunction(null);

				// can we sort it using a raw ordering?
				Ordering<Object> rawOrdering = comp == null
						&& t instanceof Table
						&& !TableUtil.hasIndexMetamethod((Table) t)
						&& !TableUtil.hasNewIndexMetamethod((Table) t)
						? TableUtil.rawSequenceOrderingOf((Table) t, 1, len) : null;

				if (rawOrdering != null) {
					boolean strings = !(((Table) Objects.requireNonNull(t)).rawget(1) instanceof Number);
					rawSort((Table) t, rawOrdering, 1, len, 0, WorkMeter.forSortSteps(context, strings));
					context.getReturnBuffer().setTo();
				}
				else {
					sort(context, STATE_LOOP, t, comp, 1, len, 0, 0, 0, 0, null, null, null, null);
				}
			}

		}

		// PUC-Lua's auxsort, with its recursive calls turned into the pending intervals
		private void sort(ExecutionContext context, int state, @Nullable Object t, @Nullable LuaFunction comp,
						  long lo, long up, int rnd, long p, long i, long j,
						  @Nullable Object pivot, @Nullable Object x, @Nullable Object y, @Nullable Pending pending)
				throws ResolvedControlThrowable {

			try {
				while (true) {
					switch (state) {

						case STATE_LOOP:
							if (lo >= up) {
								state = STATE_RETURN;
								break;
							}
							state = STATE_LO_UP;
							Dispatch.index(context, t, lo);

						case STATE_LO_UP:
							x = context.getReturnBuffer().get0();
							state = STATE_LO_UP + 1;
							Dispatch.index(context, t, up);

						case STATE_LO_UP + 1:
							y = context.getReturnBuffer().get0();
							state = STATE_LO_UP + 2;
							_lt(context, comp, y, x);

						case STATE_LO_UP + 2:
							if (!Conversions.booleanValueOf(context.getReturnBuffer().get0())) {
								state = STATE_LO_UP + 4;
								break;
							}
							// a[up] < a[lo]: swap them
							state = STATE_LO_UP + 3;
							Dispatch.setindex(context, t, lo, y);

						case STATE_LO_UP + 3:
							state = STATE_LO_UP + 4;
							Dispatch.setindex(context, t, up, x);

						case STATE_LO_UP + 4:
							if (up - lo == 1) {
								// only 2 elements: sorted
								state = STATE_RETURN;
								break;
							}
							p = up - lo < RANLIMIT || rnd == 0
									? (lo + up) / 2  // the middle element is a good pivot
									: choosePivot(lo, up, rnd);
							state = STATE_P_LO;
							Dispatch.index(context, t, p);

						case STATE_P_LO:
							x = context.getReturnBuffer().get0();
							state = STATE_P_LO + 1;
							Dispatch.index(context, t, lo);

						case STATE_P_LO + 1:
							y = context.getReturnBuffer().get0();
							state = STATE_P_LO + 2;
							_lt(context, comp, x, y);

						case STATE_P_LO + 2:
							if (!Conversions.booleanValueOf(context.getReturnBuffer().get0())) {
								state = STATE_P_UP;
								Dispatch.index(context, t, up);
								break;
							}
							// a[p] < a[lo]: swap them
							state = STATE_P_LO + 3;
							Dispatch.setindex(context, t, p, y);

						case STATE_P_LO + 3:
							state = STATE_PIVOT;
							Dispatch.setindex(context, t, lo, x);
							break;

						case STATE_P_UP:
							y = context.getReturnBuffer().get0();
							state = STATE_P_UP + 1;
							_lt(context, comp, y, x);

						case STATE_P_UP + 1:
							if (!Conversions.booleanValueOf(context.getReturnBuffer().get0())) {
								state = STATE_PIVOT;
								break;
							}
							// a[up] < a[p]: swap them
							state = STATE_P_UP + 2;
							Dispatch.setindex(context, t, p, y);

						case STATE_P_UP + 2:
							state = STATE_PIVOT;
							Dispatch.setindex(context, t, up, x);

						case STATE_PIVOT:
							if (up - lo == 2) {
								// only 3 elements: sorted
								state = STATE_RETURN;
								break;
							}
							state = STATE_PIVOT + 1;
							Dispatch.index(context, t, p);

						case STATE_PIVOT + 1:
							pivot = context.getReturnBuffer().get0();
							state = STATE_PIVOT + 2;
							Dispatch.index(context, t, up - 1);

						case STATE_PIVOT + 2:
							y = context.getReturnBuffer().get0();
							state = STATE_PIVOT + 3;
							Dispatch.setindex(context, t, p, y);

						case STATE_PIVOT + 3:
							// a[lo] <= P == a[up - 1] <= a[up]: partition a[lo + 1 .. up - 2]
							i = lo;
							j = up - 1;
							state = STATE_PARTITION;
							Dispatch.setindex(context, t, up - 1, pivot);

						case STATE_PARTITION:
							// repeat ++i while a[i] < P
							i += 1;
							state = STATE_PARTITION + 1;
							Dispatch.index(context, t, i);

						case STATE_PARTITION + 1:
							x = context.getReturnBuffer().get0();
							state = STATE_PARTITION + 2;
							_lt(context, comp, x, pivot);

						case STATE_PARTITION + 2:
							if (Conversions.booleanValueOf(context.getReturnBuffer().get0())) {
								if (i == up - 1) {
									// a[i] < P, but a[up - 1] == P
									throw new LuaRuntimeException("invalid order function for sorting");
								}
								state = STATE_PARTITION;
								break;
							}

						case STATE_PARTITION + 3:
							// repeat --j while P < a[j]
							j -= 1;
							state = STATE_PARTITION + 4;
							Dispatch.index(context, t, j);

						case STATE_PARTITION + 4:
							y = context.getReturnBuffer().get0();
							state = STATE_PARTITION + 5;
							_lt(context, comp, pivot, y);

						case STATE_PARTITION + 5:
							if (Conversions.booleanValueOf(context.getReturnBuffer().get0())) {
								if (j < i) {
									// j < i, but a[j] > P
									throw new LuaRuntimeException("invalid order function for sorting");
								}
								state = STATE_PARTITION + 3;
								break;
							}
							if (j >= i) {
								// swap a[i] and a[j], and repeat
								state = STATE_SWAP;
								Dispatch.setindex(context, t, i, y);
								break;
							}
							// no elements out of place: swap the pivot (a[up - 1]) with a[i]
							state = STATE_PLACE;
							Dispatch.setindex(context, t, up - 1, x);

						case STATE_PLACE:
							state = STATE_SPLIT;
							Dispatch.setindex(context, t, i, pivot);

						case STATE_SPLIT:
							// a[lo .. i - 1] <= a[i] == P <= a[i + 1 .. up]: the smaller interval first
							if (i - lo < up - i) {
								pending = new Pending(i + 1, up, rnd, i - lo, pending);
								up = i - 1;
							}
							else {
								pending = new Pending(lo, i - 1, rnd, up - i, pending);
								lo = i + 1;
							}
							state = STATE_LOOP;
							break;

						case STATE_SWAP:
							state = STATE_PARTITION;
							Dispatch.setindex(context, t, j, x);
							break;

						case STATE_RETURN:
							if (pending == null) {
								// we're done
								context.getReturnBuffer().setTo();
								return;
							}
							lo = pending.lo;
							up = pending.up;
							rnd = pending.rnd;
							if ((up - lo) / 128 > pending.n) {
								// partition too imbalanced: try a new randomization
								rnd = randomizePivot();
							}
							pending = pending.next;
							state = STATE_LOOP;
							break;

						default:
							throw new IllegalStateException("Illegal state: " + state);
					}
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, null, t, comp, lo, up, rnd, p, i, j, pivot, x, y, pending));
			}
		}

		private void _lt(ExecutionContext context, @Nullable LuaFunction comp, @Nullable Object a, @Nullable Object b)
				throws UnresolvedControlThrowable {

			if (comp != null) {
				Dispatch.call(context, comp, a, b);
			}
			else {
				Dispatch.lt(context, a, b);
			}

		}

		// an element in the middle (2nd-3rd quarters) of [lo, up], "randomized" by rnd
		private static long choosePivot(long lo, long up, int rnd) {
			long r4 = (up - lo) / 4;
			return Integer.toUnsignedLong(rnd) % (r4 * 2) + (lo + r4);
		}

		// a "random" value for choosePivot, from the clock as in PUC-Lua (clock() and time()): after
		// a badly imbalanced partition, where elements that the order does not tell apart end up
		// varies from run to run
		private static int randomizePivot() {
			long c = System.nanoTime();
			long t = System.currentTimeMillis();
			return (int) c + (int) (c >>> 32) + (int) t + (int) (t >>> 32);
		}

		// sort() on raw values, with the same comparisons; the meter charges the work, so that
		// the scheduler can stop a call that takes too long
		private static void rawSort(Table t, Ordering<Object> ordering, long lo, long up, int rnd, WorkMeter meter) {
			while (lo < up) {
				Object x = t.rawget(lo);
				Object y = t.rawget(up);
				if (rawLt(ordering, y, x, meter)) {
					swap(t, lo, up, x, y);
				}
				if (up - lo == 1) {
					// only 2 elements: sorted
					return;
				}
				long p = up - lo < RANLIMIT || rnd == 0 ? (lo + up) / 2 : choosePivot(lo, up, rnd);
				x = t.rawget(p);
				y = t.rawget(lo);
				if (rawLt(ordering, x, y, meter)) {
					swap(t, p, lo, x, y);
				}
				else {
					y = t.rawget(up);
					if (rawLt(ordering, y, x, meter)) {
						swap(t, p, up, x, y);
					}
				}
				if (up - lo == 2) {
					// only 3 elements: sorted
					return;
				}
				Object pivot = t.rawget(p);
				swap(t, p, up - 1, pivot, t.rawget(up - 1));
				p = rawPartition(t, ordering, lo, up, pivot, meter);

				// a[lo .. p - 1] <= a[p] == P <= a[p + 1 .. up]: the smaller interval first
				long n;
				if (p - lo < up - p) {
					rawSort(t, ordering, lo, p - 1, rnd, meter);
					n = p - lo;
					lo = p + 1;
				}
				else {
					rawSort(t, ordering, p + 1, up, rnd, meter);
					n = up - p;
					up = p - 1;
				}
				if ((up - lo) / 128 > n) {
					// partition too imbalanced: try a new randomization
					rnd = randomizePivot();
				}
			}
		}

		private static long rawPartition(Table t, Ordering<Object> ordering, long lo, long up, @Nullable Object pivot, WorkMeter meter) {
			long i = lo;
			long j = up - 1;
			while (true) {
				// repeat ++i while a[i] < P
				Object x;
				while (rawLt(ordering, x = t.rawget(++i), pivot, meter)) {
					if (i == up - 1) {
						// a[i] < P, but a[up - 1] == P
						throw new LuaRuntimeException("invalid order function for sorting");
					}
				}
				// repeat --j while P < a[j]
				Object y;
				while (rawLt(ordering, pivot, y = t.rawget(--j), meter)) {
					if (j < i) {
						// j < i, but a[j] > P
						throw new LuaRuntimeException("invalid order function for sorting");
					}
				}
				if (j < i) {
					// no elements out of place: swap the pivot (a[up - 1]) with a[i]
					swap(t, up - 1, i, pivot, x);
					return i;
				}
				swap(t, i, j, x, y);
			}
		}

		private static void swap(Table t, long a, long b, @Nullable Object va, @Nullable Object vb) {
			t.rawset(a, vb);
			t.rawset(b, va);
		}

		// a step for each comparison; strings are charged the bytes compared besides
		private static boolean rawLt(Ordering<Object> ordering, @Nullable Object a, @Nullable Object b, WorkMeter meter) {
			meter.step();
			if (a instanceof ByteString && b instanceof ByteString) {
				return meter.compare((ByteString) a, (ByteString) b) < 0;
			}
			// the sequence has no nil (rawSequenceOrderingOf)
			return ordering.lt(Objects.requireNonNull(a), Objects.requireNonNull(b));
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			if (ss.state < STATE_LOOP) {
				fetchLen(context, ss.state, Objects.requireNonNull(ss.args), ss.t);
			}
			else {
				sort(context, ss.state, ss.t, ss.comp, ss.lo, ss.up, ss.rnd, ss.p, ss.i, ss.j, ss.pivot, ss.x, ss.y, ss.pending);
			}
		}

	}

	static class Unpack extends AbstractLibFunction {

		@Override
		protected String name() {
			return "unpack";
		}

		private static class SuspendedState {

			public final int state;

			public final @Nullable Object obj;
			public final long i;
			public final long j;
			public final long k;
			public final @Nullable ArrayList<Object> result;

			public SuspendedState(int state, @Nullable Object obj, long i, long j, long k, @Nullable ArrayList<Object> result) {
				this.state = state;
				this.obj = obj;
				this.i = i;
				this.j = j;
				this.k = k;
				this.result = result;
			}

		}

		/**
		 * The maximum number of values that may be unpacked.
		 */
		public static final long MAX_RESULTS = 1000000;

		private static void verifyNumberOfResults(long i, long j) {
			if (i < j) {
				long n = j - i;
				if (n < 0 || n > MAX_RESULTS) {
					throw new IllegalArgumentException("too many results to unpack");
				}
			}
		}

		private static void unpackUsingRawGet(ExecutionContext context, Table t, long i, long j) {
			ArrayList<Object> r = new ArrayList<>();

			// protect against overflows when j == Long.MAX_VALUE
			for (long k = i; (i <= k) && (k <= j); k++) {
				r.add(t.rawget(k));
			}
			context.getReturnBuffer().setToContentsOf(r);
		}

		private static final int STATE_LEN_PREPARE = 0;
		private static final int STATE_LEN_RESUME = 1;
		private static final int STATE_BEFORE_LOOP = 2;
		private static final int STATE_LOOP = 3;

		private void run(ExecutionContext context, int state, @Nullable Object obj, long i, long j, long k, @Nullable ArrayList<Object> result)
				throws ResolvedControlThrowable {

			try {
				switch (state) {

					case STATE_LEN_PREPARE:
						state = STATE_LEN_RESUME;
						Dispatch.len(context, obj);  // may suspend, will pass #obj through the stack

					case STATE_LEN_RESUME: {
						j = getLength(context.getReturnBuffer());
					}

					case STATE_BEFORE_LOOP:
						// j is known;

						verifyNumberOfResults(i, j);
						if (i <= j) {
							// charged before it is done (at most MAX_RESULTS values)
							WorkMeter.charge(context, (j - i + 1) * WorkMeter.TABLE_ACCESS);
						}

						// is this a clean table without __index?
						if (obj instanceof Table && !TableUtil.hasIndexMetamethod((Table) obj)) {
							unpackUsingRawGet(context, (Table) obj, i, j);
							return;
						}

						// generic case: go through Dispatch and be prepared to be suspended;
						// k is the index running from i to j (inclusive)

						if (i <= j) {
							k = i;
							state = STATE_LOOP;
							result = new ArrayList<>();  // allocate the result accumulator
							Dispatch.index(context, obj, k++);  // may suspend

							// fall-through to state == STATE_LOOP
						}
						else {
							// interval empty, we're done
							context.getReturnBuffer().setTo();
							return;
						}

					case STATE_LOOP: {
						// set in the state before
						Objects.requireNonNull(result);

						while (true) {
							// k now points to the *next* item to retrieve; we've just processed
							// (k - 1), need to add it to the results

							Object v = context.getReturnBuffer().get0();
							result.add(v);

							// we may now continue
							// protect against overflows when j == Long.MAX_VALUE
							if ((i <= k) && (k <= j)) {
								state = STATE_LOOP;
								Dispatch.index(context, obj, k++);  // may suspend
							}
							else {
								break;
							}
						}

						assert (k > j || k == Long.MIN_VALUE);

						// we're done!
						context.getReturnBuffer().setToContentsOf(result);
						return;
					}

					default:
						throw new IllegalStateException("Illegal state: " + state);
				}
			}
			catch (UnresolvedControlThrowable ct) {
				throw ct.resolve(this, new SuspendedState(state, obj, i, j, k, result));
			}
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object obj = args.hasNext() ? args.peek() : null;
			args.skip();
			long i = args.nextOptionalInteger(1);

			final int state;
			final long j;

			if (args.hasNext() && args.peek() != null) {
				j = args.nextInteger();
				state = STATE_BEFORE_LOOP;
			}
			else if (obj instanceof Table && !TableUtil.hasLenMetamethod((Table) obj)) {
				j = ((Table) obj).rawlen();  // safe to use rawlen
				state = STATE_BEFORE_LOOP;
			}
			else {
				j = 0;  // placeholder, will be retrieved in the run() method
				state = STATE_LEN_PREPARE;
			}

			run(context, state, obj, i, j, 0, null);
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			SuspendedState ss = (SuspendedState) Objects.requireNonNull(suspendedState);
			run(context, ss.state, ss.obj, ss.i, ss.j, ss.k, ss.result);
		}

	}


}
