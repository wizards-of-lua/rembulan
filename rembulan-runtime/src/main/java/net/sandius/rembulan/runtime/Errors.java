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
 */

package net.sandius.rembulan.runtime;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.LuaObject;
import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.NoIntegerRepresentationException;
import net.sandius.rembulan.PlainValueTypeNamer;
import net.sandius.rembulan.Table;
import org.jspecify.annotations.Nullable;

final class Errors {

	private Errors() {
		// not to be instantiated
	}

	/**
	 * The Lua error of a {@link StackOverflowError}: endless recursion, as PUC-Lua's
	 * "stack overflow".
	 */
	static LuaRuntimeException stackOverflow() {
		return new LuaRuntimeException("stack overflow");
	}

	static LuaRuntimeException chainTooLong(String event) {
		return new LuaRuntimeException("'" + event + "' chain too long; possible loop");
	}

	static LuaRuntimeException stringTooLarge() {
		return new LuaRuntimeException("resulting string too large");
	}

	static NoIntegerRepresentationException noIntegerRepresentation() {
		return new NoIntegerRepresentationException();
	}

	private static final ByteString MT_NAME = ByteString.constOf("__name");

	/**
	 * The type of a value in a message, as in Lua: for a table or userdata whose metatable has a
	 * string {@code "__name"}, that name.
	 */
	private static String typeNameOf(@Nullable Object o) {
		if (o instanceof LuaObject) {
			Object name = Metatables.getMetamethod(MT_NAME, (LuaObject) o);
			if (name instanceof ByteString || name instanceof String) {
				return name.toString();
			}
		}
		return PlainValueTypeNamer.INSTANCE.typeNameOf(o).toString();
	}

	private static String attemptTemplateMessage(String opName, String target) {
		return "attempt to " + opName + " a " + target + " value";
	}

	static IllegalOperationAttemptException illegalArithmeticAttempt(@Nullable Object a, @Nullable Object b) {
		String typeName = typeNameOf(Conversions.numericalValueOf(a) == null ? a : b);
		return new IllegalOperationAttemptException(attemptTemplateMessage("perform arithmetic on", typeName));
	}

	static IllegalOperationAttemptException illegalArithmeticAttempt(@Nullable Object o) {
		String typeName = typeNameOf(o);
		return new IllegalOperationAttemptException(attemptTemplateMessage("perform arithmetic on", typeName));
	}

	static IllegalOperationAttemptException illegalComparisonAttempt(@Nullable Object a, @Nullable Object b) {
		String ta = typeNameOf(a);
		String tb = typeNameOf(b);
		String message = ta.equals(tb)
				? "attempt to compare two " + ta + " values"
				: "attempt to compare " + ta + " with " + tb;
		return new IllegalOperationAttemptException(message);
	}

	static IllegalOperationAttemptException illegalCallAttempt(@Nullable Object o) {
		String typeName = typeNameOf(o);
		return new IllegalOperationAttemptException(attemptTemplateMessage("call", typeName));
	}

	static IllegalOperationAttemptException illegalIndexAttempt(@Nullable Object table, @Nullable Object key) {
		Object o = table instanceof Table ? key : table;
		String typeName = typeNameOf(o);
		return new IllegalOperationAttemptException(attemptTemplateMessage("index", typeName));
	}

	static IllegalOperationAttemptException illegalBitwiseOperationAttempt(@Nullable Object a, @Nullable Object b) {
		Object nonNumeric = Conversions.numericalValueOf(a) == null ? a : b;

		if (Conversions.numericalValueOf(nonNumeric) == null) {
			// indeed it's not a number
			String typeName = typeNameOf(nonNumeric);
			return new IllegalOperationAttemptException(
					attemptTemplateMessage("perform bitwise operation on", typeName));
		}
		else {
			return new IllegalOperationAttemptException(Errors.noIntegerRepresentation());
		}
	}

	static IllegalOperationAttemptException illegalBitwiseOperationAttempt(@Nullable Object o) {
		if (Conversions.numericalValueOf(o) == null) {
			// indeed it's not a number
			String typeName = typeNameOf(o);
			return new IllegalOperationAttemptException(
					attemptTemplateMessage("perform bitwise operation on", typeName));
		}
		else {
			return new IllegalOperationAttemptException(Errors.noIntegerRepresentation());
		}
	}

	static IllegalOperationAttemptException illegalGetLengthAttempt(@Nullable Object o) {
		String typeName = typeNameOf(o);
		return new IllegalOperationAttemptException("attempt to get length of a " + typeName + " value");
	}

	static IllegalOperationAttemptException illegalConcatenationAttempt(@Nullable Object a, @Nullable Object b) {
		String typeName = typeNameOf(Conversions.stringValueOf(a) == null ? a : b);
		return new IllegalOperationAttemptException(attemptTemplateMessage("concatenate", typeName));
	}

	static IllegalCoroutineStateException illegalYieldAttempt() {
		return new IllegalCoroutineStateException("attempt to yield from outside a coroutine");
	}

	static IllegalCoroutineStateException resumeDeadCoroutine() {
		return new IllegalCoroutineStateException("cannot resume dead coroutine");
	}

	static IllegalCoroutineStateException resumeNonSuspendedCoroutine() {
		return new IllegalCoroutineStateException("cannot resume non-suspended coroutine");
	}

	/**
	 * The Lua error of a resume beyond the most nested coroutines, as PUC-Lua's
	 * "C stack overflow".
	 */
	static IllegalCoroutineStateException cStackOverflow() {
		return new IllegalCoroutineStateException("C stack overflow");
	}

}
