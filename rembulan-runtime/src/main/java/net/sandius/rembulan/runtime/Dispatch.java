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

import net.sandius.rembulan.Arithmetic;
import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.LuaMathOperators;
import net.sandius.rembulan.MetatableProvider;
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.Ordering;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Userdata;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * A static class for dispatching operations according to the semantics of Lua 5.3.
 */
public final class Dispatch {

	private Dispatch() {
		// not to be instantiated
	}

	static LuaFunction callTarget(MetatableProvider metatableProvider, @Nullable Object target) {
		if (target instanceof LuaFunction) {
			return (LuaFunction) target;
		}
		else {
			Object handler = Metatables.getMetamethod(metatableProvider, Metatables.MT_CALL, target);

			if (handler instanceof LuaFunction) {
				return (LuaFunction) handler;
			}
			else {
				throw Errors.illegalCallAttempt(target);
			}
		}
	}

	/**
	 * Returns {@code true} if {@code return target(...)} leaves the calling function before the
	 * call, as in Lua 5.3, where only the call of a Lua function is a tail call: if
	 * {@code target} is a function compiled from Lua, or a value whose {@code __call}
	 * metamethod is one. Any other value is called while the calling function waits, so that
	 * the function shows in the positions of errors and in tracebacks, as in Lua.
	 *
	 * @param metatableProvider  the metatable provider, must not be {@code null}
	 * @param target  the value to call, may be any value
	 * @return  {@code true} if the call is a tail call
	 *
	 * @throws NullPointerException  if {@code metatableProvider} is {@code null}
	 */
	public static boolean isTailCall(MetatableProvider metatableProvider, @Nullable Object target) {
		Object fn = target instanceof LuaFunction
				? target
				: Metatables.getMetamethod(metatableProvider, Metatables.MT_CALL, target);
		return FunctionDefinition.of(fn) != null;
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context);
		else fn.invoke(context, target);
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object arg1) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context, arg1);
		else fn.invoke(context, target, arg1);
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context, arg1, arg2);
		else fn.invoke(context, target, arg1, arg2);
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context, arg1, arg2, arg3);
		else fn.invoke(context, target, arg1, arg2, arg3);
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context, arg1, arg2, arg3, arg4);
		else fn.invoke(context, target, arg1, arg2, arg3, arg4);
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4, @Nullable Object arg5) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) fn.invoke(context, arg1, arg2, arg3, arg4, arg5);
		else fn.invoke(context, new Object[] { target, arg1, arg2, arg3, arg4, arg5 });
	}

	static void mt_invoke(ExecutionContext context, @Nullable Object target, @Nullable Object[] args) throws ResolvedControlThrowable {
		LuaFunction fn = callTarget(context, target);
		if (fn == target) {
			fn.invoke(context, args);
		}
		else {
			@Nullable Object[] mtArgs = new Object[args.length + 1];
			mtArgs[0] = target;
			System.arraycopy(args, 0, mtArgs, 1, args.length);
			fn.invoke(context, mtArgs);
		}
	}

	/**
	 * Evaluates tail calls stored in the return buffer associated with the execution
	 * context {@code context}.
	 * <b>This method throws a {@link ResolvedControlThrowable}</b>:
	 * this method is expected to have resolved non-local control changes up to the point
	 * of its invocation.
	 *
	 * @param context  execution context, must not be {@code null}
	 *
	 * @throws ResolvedControlThrowable  if a tail call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if a tail call of a non-callable value
	 *                                           is attempted
	 */
	@SuppressWarnings("unused")
	static void evaluateTailCalls(ExecutionContext context) throws ResolvedControlThrowable {
		ReturnBuffer r = context.getReturnBuffer();
		while (r.isCall()) {
			Object target = r.getCallTarget();
			switch (r.size()) {
				case 0: mt_invoke(context, target); break;
				case 1: mt_invoke(context, target, r.get0()); break;
				case 2: mt_invoke(context, target, r.get0(), r.get1()); break;
				case 3: mt_invoke(context, target, r.get0(), r.get1(), r.get2()); break;
				case 4: mt_invoke(context, target, r.get0(), r.get1(), r.get2(), r.get3()); break;
				case 5: mt_invoke(context, target, r.get0(), r.get1(), r.get2(), r.get3(), r.get4()); break;
				default: mt_invoke(context, target, r.getAsArray()); break;
			}
		}
	}

	/**
	 * Calls the object {@code target} with no arguments.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target()
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with a single argument {@code arg1}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(arg1)
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param arg1  the first argument to the call, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object arg1)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, arg1);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with the arguments {@code arg1} and {@code arg2}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(arg1, arg2)
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param arg1  the first argument to the call, may be {@code null}
	 * @param arg2  the second argument to the call, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, arg1, arg2);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with the arguments {@code arg1}, {@code arg2} and
	 * {@code arg3}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(arg1, arg2, arg3)
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param arg1  the first argument to the call, may be {@code null}
	 * @param arg2  the second argument to the call, may be {@code null}
	 * @param arg3  the third argument to the call, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, arg1, arg2, arg3);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with the arguments {@code arg1}, {@code arg2},
	 * {@code arg3} and {@code arg4}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(arg1, arg2, arg3, arg4)
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param arg1  the first argument to the call, may be {@code null}
	 * @param arg2  the second argument to the call, may be {@code null}
	 * @param arg3  the third argument to the call, may be {@code null}
	 * @param arg4  the fourth argument to the call, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, arg1, arg2, arg3, arg4);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with the arguments {@code arg1}, {@code arg2},
	 * {@code arg3}, {@code arg4} and {@code arg5}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(arg1, arg2, arg3, arg4, arg5)
	 * </pre>
	 * <p>including metamethod handling and tail call evaluation. Consequently, {@code target}
	 * may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param arg1  the first argument to the call, may be {@code null}
	 * @param arg2  the second argument to the call, may be {@code null}
	 * @param arg3  the third argument to the call, may be {@code null}
	 * @param arg4  the fourth argument to the call, may be {@code null}
	 * @param arg5  the fifth argument to the call, may be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4, @Nullable Object arg5)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, arg1, arg2, arg3, arg4, arg5);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	/**
	 * Calls the object {@code target} with the arguments passed in the array {@code args}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This is the equivalent of the Lua expression</p>
	 * <pre>
	 *     target(a_0, ..., a_n)
	 * </pre>
	 * <p>where {@code a_i} denotes the value of {@code args[i]} and {@code n} is equal
	 * to {@code (args.length - 1)}, including metamethod handling and tail call evaluation.
	 * Consequently, {@code target} may be any value (i.e., is not required to be a function).</p>
	 *
	 * <p>Following the contract of {@link LuaFunction#invoke(ExecutionContext, Object[])},
	 * the array {@code args} passed to the called function may not be modified by
	 * the function and the reference to {@code args} must not be retained by the function beyond
	 * the scope of this method's invocation. It is therefore safe to assume that the contents of
	 * {@code args} will be the same after this method has returned. (No need for a defensive
	 * copy.)</p>
	 *
	 * <p>The results of the call will be stored in the return buffer associated with
	 * {@code context}.</p>
	 *
	 * <p>If {@code args} is {@code null}, then the behaviour of this method is undefined.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param target  call target, may be {@code null}
	 * @param args  call arguments, must not be {@code null}
	 *
	 * @throws UnresolvedControlThrowable  if the call initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code target} is not a function
	 *                                           and does not have the {@code __call} metamethod
	 */
	@SuppressWarnings("unused")
	public static void call(ExecutionContext context, @Nullable Object target, @Nullable Object[] args)
			throws UnresolvedControlThrowable {
		try {
			mt_invoke(context, target, args);
			evaluateTailCalls(context);
		}
		catch (ResolvedControlThrowable ct) {
			throw ct.unresolve();
		}
	}

	// a string is turned into a number in Java (decoded, trimmed, parsed): charged by its length
	private static void chargeCoercion(ExecutionContext context, @Nullable Object o) {
		if (o instanceof ByteString) {
			WorkMeter.charge(context, (long) ((ByteString) o).lengthEstimate() * WorkMeter.NUMBER_BYTE);
		}
	}

	private static @Nullable Number arithmeticValueOf(ExecutionContext context, @Nullable Object o) {
		chargeCoercion(context, o);
		return Conversions.arithmeticValueOf(o);
	}

	private static @Nullable Long integerValueOf(ExecutionContext context, @Nullable Object o) {
		chargeCoercion(context, o);
		return Conversions.integerValueOf(o);
	}

	private static void try_mt_arithmetic(ExecutionContext context, ByteString event, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Object handler = Metatables.binaryHandlerFor(context, event, a, b);

		if (handler != null) {
			call(context, handler, a, b);
		}
		else {
			throw Errors.illegalArithmeticAttempt(a, b);
		}
	}

	private static void try_mt_arithmetic(ExecutionContext context, ByteString event, @Nullable Object o) throws UnresolvedControlThrowable {
		Object handler = Metatables.getMetamethod(context, event, o);

		if (handler != null) {
			call(context, handler, o, o);
		}
		else {
			throw Errors.illegalArithmeticAttempt(o);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a + b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __add} metamethod
	 */
	@SuppressWarnings("unused")
	public static void add(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic math = Arithmetic.of(na, nb);

		if (math != null) {
			context.getReturnBuffer().setTo(math.add(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_ADD, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a + b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a + b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number add(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).add(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a - b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __sub} metamethod
	 */
	@SuppressWarnings("unused")
	public static void sub(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.sub(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_SUB, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a - b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a - b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number sub(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).sub(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a * b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __mul} metamethod
	 */
	@SuppressWarnings("unused")
	public static void mul(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.mul(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_MUL, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a * b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a * b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number mul(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).mul(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a / b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __div} metamethod
	 */
	@SuppressWarnings("unused")
	public static void div(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.div(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_DIV, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a / b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a / b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number div(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).div(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a % b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __mod} metamethod
	 */
	@SuppressWarnings("unused")
	public static void mod(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.mod(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_MOD, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a % b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a % b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number mod(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).mod(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a // b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __idiv} metamethod
	 */
	@SuppressWarnings("unused")
	public static void idiv(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.idiv(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_IDIV, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a // b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a // b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number idiv(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).idiv(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a ^ b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an arithmetic value and neither {@code a} nor
	 *                                           {@code b} has the {@code __pow} metamethod
	 */
	@SuppressWarnings("unused")
	public static void pow(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Number na = arithmeticValueOf(context, a);
		Number nb = arithmeticValueOf(context, b);
		Arithmetic m = Arithmetic.of(na, nb);
		if (m != null) {
			context.getReturnBuffer().setTo(m.pow(Objects.requireNonNull(na), Objects.requireNonNull(nb)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_POW, a, b);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a ^ b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a ^ b}
	 *
	 * @throws NullPointerException  if {@code a} or {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number pow(Number a, Number b) {
		return Objects.requireNonNull(Arithmetic.of(a, b)).pow(a, b);
	}

	private static void try_mt_bitwise(ExecutionContext context, ByteString event, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Object handler = Metatables.binaryHandlerFor(context, event, a, b);

		if (handler != null) {
			call(context, handler, a, b);
		}
		else {
			throw Errors.illegalBitwiseOperationAttempt(a, b);
		}
	}

	private static void try_mt_bitwise(ExecutionContext context, ByteString event, @Nullable Object o) throws UnresolvedControlThrowable {
		Object handler = Metatables.getMetamethod(context, event, o);

		if (handler != null) {
			call(context, handler, o, o);
		}
		else {
			throw Errors.illegalBitwiseOperationAttempt(o);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a & b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an integer value and neither {@code a} nor
	 *                                           {@code b} has the {@code __band} metamethod
	 */
	@SuppressWarnings("unused")
	public static void band(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Long la = integerValueOf(context, a);
		Long lb = integerValueOf(context, b);

		if (la != null && lb != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.band(la, lb));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_BAND, a, b);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a | b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an integer value and neither {@code a} nor
	 *                                           {@code b} has the {@code __bor} metamethod
	 */
	@SuppressWarnings("unused")
	public static void bor(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Long la = integerValueOf(context, a);
		Long lb = integerValueOf(context, b);

		if (la != null && lb != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.bor(la, lb));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_BOR, a, b);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a ~ b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an integer value and neither {@code a} nor
	 *                                           {@code b} has the {@code __bxor} metamethod
	 */
	@SuppressWarnings("unused")
	public static void bxor(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Long la = integerValueOf(context, a);
		Long lb = integerValueOf(context, b);

		if (la != null && lb != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.bxor(la, lb));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_BXOR, a, b);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a << b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an integer value and neither {@code a} nor
	 *                                           {@code b} has the {@code __shl} metamethod
	 */
	@SuppressWarnings("unused")
	public static void shl(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Long la = integerValueOf(context, a);
		Long lb = integerValueOf(context, b);

		if (la != null && lb != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.shl(la, lb));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_SHL, a, b);
		}
	}

	/**
	 * Evaluates the Lua expression {@code a >> b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           an integer value and neither {@code a} nor
	 *                                           {@code b} has the {@code __shr} metamethod
	 */
	@SuppressWarnings("unused")
	public static void shr(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		Long la = integerValueOf(context, a);
		Long lb = integerValueOf(context, b);

		if (la != null && lb != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.shr(la, lb));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_SHR, a, b);
		}
	}

	/**
	 * Evaluates the Lua expression {@code -a}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param o  the argument, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code o} does not have an arithmetic value
	 *                                           and does not have the {@code __unm} metamethod
	 */
	@SuppressWarnings("unused")
	public static void unm(ExecutionContext context, @Nullable Object o) throws UnresolvedControlThrowable {
		Number no = arithmeticValueOf(context, o);
		Arithmetic m = Arithmetic.of(no);
		if (m != null) {
			context.getReturnBuffer().setTo(m.unm(Objects.requireNonNull(no)));
		}
		else {
			try_mt_arithmetic(context, Metatables.MT_UNM, o);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code -n}, where {@code n} is a number.
	 *
	 * <p>Note that when {@code n} is a number, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param n  the argument, must not be {@code null}
	 * @return  the value of the Lua expression {@code -a}
	 *
	 * @throws NullPointerException  if {@code n} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number unm(Number n) {
		return Objects.requireNonNull(Arithmetic.of(n)).unm(n);
	}

	/**
	 * Evaluates the Lua expression {@code ~o}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param o  the argument, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code o} does not have an integer value
	 *                                           and does not have the {@code __bnot} metamethod
	 */
	@SuppressWarnings("unused")
	public static void bnot(ExecutionContext context, @Nullable Object o) throws UnresolvedControlThrowable {
		Long lo = integerValueOf(context, o);

		if (lo != null) {
			context.getReturnBuffer().setTo(LuaMathOperators.bnot(lo));
		}
		else {
			try_mt_bitwise(context, Metatables.MT_BNOT, o);
		}
	}

	/**
	 * Returns the value of the Lua expression {@code #s}, where {@code s} is a string.
	 *
	 * <p>Note that when {@code s} is a string, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param s  the string argument, must not be {@code null}
	 * @return  the value of the Lua expression {@code #s}
	 *
	 * @throws NullPointerException  if {@code s} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static long len(String s) {
		return ByteString.of(s).length();
	}

	/**
	 * Evaluates the Lua expression {@code #o}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param o  the argument, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code o} is not a string, does not have
	 *                                           the {@code __len} metamethod, or is not a table
	 */
	@SuppressWarnings("unused")
	public static void len(ExecutionContext context, @Nullable Object o) throws UnresolvedControlThrowable {
		if (o instanceof ByteString) {
			context.getReturnBuffer().setTo((long) ((ByteString) o).length());
		}
		else if (o instanceof String) {
			context.getReturnBuffer().setTo(len((String) o));
		}
		else {
			Object handler = Metatables.getMetamethod(context, Metatables.MT_LEN, o);
			if (handler != null) {
				call(context, handler, o, o);
			}
			else if (o instanceof Table) {
				context.getReturnBuffer().setTo(((Table) o).rawlen());
			}
			else {
				throw Errors.illegalGetLengthAttempt(o);
			}
		}
	}

	/**
	 * Evaluates the Lua expression {@code a .. b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} or {@code b} does not have
	 *                                           a string value and neither {@code a} nor
	 *                                           {@code b} has the {@code __concat} metamethod
	 */
	@SuppressWarnings("unused")
	public static void concat(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		ByteString sa = Conversions.stringValueOf(a);
		ByteString sb = Conversions.stringValueOf(b);

		if (sa != null && sb != null) {
			// charge the copy before it is made, so that the scheduler can stop a huge one
			long length = (long) sa.lengthEstimate() + sb.lengthEstimate();
			if (length > ByteString.MAX_LENGTH) {
				throw Errors.stringTooLarge();
			}
			WorkMeter.chargeBytes(context, length);
			context.getReturnBuffer().setTo(sa.concat(sb));
		}
		else {
			Object handler = Metatables.binaryHandlerFor(context, Metatables.MT_CONCAT, a, b);
			if (handler != null) {
				call(context, handler, a, b);
			}
			else {
				throw Errors.illegalConcatenationAttempt(a, b);
			}
		}
	}

	private static final CmpResultResumable CMP_RESULT_RESUMABLE_TRUE = new CmpResultResumable(true);
	private static final CmpResultResumable CMP_RESULT_RESUMABLE_FALSE = new CmpResultResumable(false);

	private static Resumable cmpResultResumable(boolean cmpTo) {
		return cmpTo
				? CMP_RESULT_RESUMABLE_TRUE
				: CMP_RESULT_RESUMABLE_FALSE;
	}

	private static class CmpResultResumable implements Resumable {

		private final boolean cmpTo;

		public CmpResultResumable(boolean cmpTo) {
			this.cmpTo = cmpTo;
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			ReturnBuffer result = context.getReturnBuffer();
			boolean resultValue = Conversions.booleanValueOf(result.get0());
			result.setTo(cmpTo == resultValue);
		}

	}

	private static void _call_comparison_mt(ExecutionContext context, boolean cmpTo, Object handler, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		try {
			call(context, handler, a, b);
		}
		catch (UnresolvedControlThrowable ct) {
			// suspended in the metamethod call
			throw ct.resolve(cmpResultResumable(cmpTo), null).unresolve();
		}
		// not suspended: set the result, possibly flipping it
		ReturnBuffer result = context.getReturnBuffer();
		result.setTo(cmpTo == Conversions.booleanValueOf(result.get0()));
	}

	private static void eq(ExecutionContext context, boolean polarity, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		// two strings are charged the bytes compared
		boolean rawEqual = a instanceof ByteString && b instanceof ByteString
				? WorkMeter.equal(context, (ByteString) a, (ByteString) b)
				: Ordering.isRawEqual(a, b);

		if (!rawEqual
				&& ((a instanceof Table && b instanceof Table)
				|| (a instanceof Userdata && b instanceof Userdata))) {

			Object handler = Metatables.binaryHandlerFor(context, Metatables.MT_EQ, a, b);

			if (handler != null) {
				_call_comparison_mt(context, polarity, handler, a, b);
				return;
			}

			// else keep the result as false
		}

		context.getReturnBuffer().setTo(rawEqual == polarity);
	}

	/**
	 * Evaluates the Lua expression {@code a == b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void eq(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		eq(context, true, a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a != b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void neq(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		eq(context, false, a, b);
	}

	/**
	 * Returns the value of the Lua expression {@code a == b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a == b}
	 *
	 * @throws NullPointerException  if {@code a} of {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean eq(Number a, Number b) {
		return Ordering.NUMERIC.eq(a, b);
	}

	/**
	 * Evaluates the Lua expression {@code a < b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} and {@code b} are not comparable
	 *                                           and neither {@code a} nor {@code b} has the
	 *                                           {@code __lt} metamethod
	 */
	@SuppressWarnings("unused")
	public static void lt(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		if (a instanceof ByteString && b instanceof ByteString) {
			// charged the bytes compared
			int cmp = WorkMeter.compare(context, (ByteString) a, (ByteString) b);
			context.getReturnBuffer().setTo(cmp < 0);
			return;
		}

		Ordering<Object> c = Ordering.of(a, b);
		if (c != null) {
			boolean result = c.lt(Objects.requireNonNull(a), Objects.requireNonNull(b));
			context.getReturnBuffer().setTo(result);
		}
		else {
			Object handler = Metatables.binaryHandlerFor(context, Metatables.MT_LT, a, b);

			if (handler != null) {
				_call_comparison_mt(context, true, handler, a, b);
			}
			else {
				throw Errors.illegalComparisonAttempt(a, b);
			}
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a < b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a < b}
	 *
	 * @throws NullPointerException  if {@code a} of {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean lt(Number a, Number b) {
		return Ordering.NUMERIC.lt(a, b);
	}

	/**
	 * Returns the value of the Lua expression {@code a < b}, where {@code a} and {@code b}
	 * are strings.
	 *
	 * <p>Note that when {@code a} and {@code b} are strings, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a < b}
	 *
	 * @throws NullPointerException  if {@code a} of {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean lt(String a, String b) {
		return Ordering.STRING.lt(ByteString.of(a), ByteString.of(b));
	}

	/**
	 * Evaluates the Lua expression {@code a <= b}, including the handling of metamethods,
	 * and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param a  the first operand, may be any value
	 * @param b  the second operand, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code a} and {@code b} are not comparable
	 *                                           and neither {@code a} nor {@code b} has the
	 *                                           {@code __le} metamethod and neither {@code a}
	 *                                           nor {@code b} has the {@code __lt} metamethod
	 */
	@SuppressWarnings("unused")
	public static void le(ExecutionContext context, @Nullable Object a, @Nullable Object b) throws UnresolvedControlThrowable {
		if (a instanceof ByteString && b instanceof ByteString) {
			// charged the bytes compared
			int cmp = WorkMeter.compare(context, (ByteString) a, (ByteString) b);
			context.getReturnBuffer().setTo(cmp <= 0);
			return;
		}

		Ordering<Object> c = Ordering.of(a, b);
		if (c != null) {
			boolean result = c.le(Objects.requireNonNull(a), Objects.requireNonNull(b));
			context.getReturnBuffer().setTo(result);
		}
		else {
			Object le_handler = Metatables.binaryHandlerFor(context, Metatables.MT_LE, a, b);

			if (le_handler != null) {
				_call_comparison_mt(context, true, le_handler, a, b);
			}
			else {
				// "not (b < a)": the handler is looked up in b first
				Object lt_handler = Metatables.binaryHandlerFor(context, Metatables.MT_LT, b, a);

				if (lt_handler != null) {
					// will be evaluating "not (b < a)"
					_call_comparison_mt(context, false, lt_handler, b, a);
				}
				else {
					throw Errors.illegalComparisonAttempt(a, b);
				}
			}
		}
	}

	/**
	 * Returns the value of the Lua expression {@code a <= b}, where {@code a} and {@code b}
	 * are numbers.
	 *
	 * <p>Note that when {@code a} and {@code b} are numbers, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a <= b}
	 *
	 * @throws NullPointerException  if {@code a} of {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean le(Number a, Number b) {
		return Ordering.NUMERIC.le(a, b);
	}

	/**
	 * Returns the value of the Lua expression {@code a <= b}, where {@code a} and {@code b}
	 * are strings.
	 *
	 * <p>Note that when {@code a} and {@code b} are strings, no metamethods will be consulted,
	 * and that consequently, this method does not throw {@code UnresolvedControlThrowable}.</p>
	 *
	 * @param a  the first operand, must not be {@code null}
	 * @param b  the second operand, must not be {@code null}
	 * @return  the value of the Lua expression {@code a <= b}
	 *
	 * @throws NullPointerException  if {@code a} of {@code b} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean le(String a, String b) {
		return Ordering.STRING.le(ByteString.of(a), ByteString.of(b));
	}

	/**
	 * Evaluates the Lua expression {@code table[key]} (in non-assignment context) including
	 * the handling of metamethods, and stores the result to the return buffer associated with
	 * {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the target, may be any value
	 * @param key  the key, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code table} is not a table and does
	 *                                           not have the {@code __index} metamethod
	 */
	@SuppressWarnings("unused")
	public static void index(ExecutionContext context, @Nullable Object table, @Nullable Object key) throws UnresolvedControlThrowable {
		if (table instanceof Table) {
			Object value = ((Table) table).rawget(key);
			if (value != null) {
				context.getReturnBuffer().setTo(value);
				return;
			}
		}

		for (int loop = 0; loop < MAX_TAG_LOOP; loop++) {
			Object handler = Metatables.getMetamethod(context, Metatables.MT_INDEX, table);

			if (handler == null) {
				if (table instanceof Table) {
					// key not found and no index metamethod, returning nil
					context.getReturnBuffer().setTo(null);
					return;
				}
				else {
					throw Errors.illegalIndexAttempt(table, key);
				}
			}
			if (handler instanceof LuaFunction) {
				// call the handler
				LuaFunction fn = (LuaFunction) handler;

				try {
					fn.invoke(context, table, key);
					evaluateTailCalls(context);
				}
				catch (ResolvedControlThrowable ct) {
					throw ct.unresolve();
				}
				return;
			}

			// repeat with the handler (of any type), at most MAX_TAG_LOOP times
			table = handler;
			if (table instanceof Table) {
				Object value = ((Table) table).rawget(key);
				if (value != null) {
					context.getReturnBuffer().setTo(value);
					return;
				}
			}
		}
		throw Errors.chainTooLong("__index");
	}


	/**
	 * Evaluates the Lua expression {@code table[key]} (in non-assignment context) including
	 * the handling of metamethods, and stores the result to the return buffer associated with
	 * {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This method differs from {@link #index(ExecutionContext, Object, Object)}
	 * in that the {@code table} argument is required to be a non-{@code null} reference
	 * to a {@link Table}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the table, must not be {@code null}
	 * @param key  the key, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 *
	 * @throws NullPointerException  if {@code context} or {@code table} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void index(ExecutionContext context, Table table, @Nullable Object key) throws UnresolvedControlThrowable {
		// TODO: don't just delegate to the generic case
		index(context, (Object) Objects.requireNonNull(table), key);
	}

	/**
	 * Evaluates the Lua expression {@code table[key]} (in non-assignment context) including
	 * the handling of metamethods, and stores the result to the return buffer associated with
	 * {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This method differs from {@link #index(ExecutionContext, Object, Object)}
	 * in that the {@code table} argument is required to be a non-{@code null} reference
	 * to a {@link Table}, and {@code key} is an unboxed {@code long}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the table, must not be {@code null}
	 * @param key  the integer key
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 *
	 * @throws NullPointerException  if {@code context} or {@code table} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void index(ExecutionContext context, Table table, long key) throws UnresolvedControlThrowable {
		// TODO: don't just delegate to the generic case
		index(context, (Object) Objects.requireNonNull(table), Long.valueOf(key));
	}

	/**
	 * Executes the Lua statement {@code table[key] = value}, including the handling of
	 * metamethods, and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the target, may be any value
	 * @param key  the key, may be any value
	 * @param value  the value, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} is {@code null}
	 * @throws IllegalOperationAttemptException  if {@code table} is not a table and does
	 *                                           not have the {@code __newindex} metamethod
	 */
	@SuppressWarnings("unused")
	public static void setindex(ExecutionContext context, @Nullable Object table, @Nullable Object key, @Nullable Object value) throws UnresolvedControlThrowable {
		if (table instanceof Table && ((Table) table).rawget(key) != null) {
			((Table) table).rawset(key, value);
			return;
		}

		for (int loop = 0; loop < MAX_TAG_LOOP; loop++) {
			Object handler = Metatables.getMetamethod(context, Metatables.MT_NEWINDEX, table);

			if (handler == null) {
				if (table instanceof Table) {
					((Table) table).rawset(key, value);
					return;
				}
				else {
					throw Errors.illegalIndexAttempt(table, key);
				}
			}
			if (handler instanceof LuaFunction) {
				// call the handler
				LuaFunction fn = (LuaFunction) handler;

				try {
					fn.invoke(context, table, key, value);
					evaluateTailCalls(context);
				}
				catch (ResolvedControlThrowable ct) {
					throw ct.unresolve();
				}
				return;
			}

			// repeat with the handler (of any type), at most MAX_TAG_LOOP times
			table = handler;
			if (table instanceof Table && ((Table) table).rawget(key) != null) {
				((Table) table).rawset(key, value);
				return;
			}
		}
		throw Errors.chainTooLong("__newindex");
	}


	/**
	 * Executes the Lua statement {@code table[key] = value}, including the handling of
	 * metamethods, and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This method differs from {@link #setindex(ExecutionContext, Object, Object, Object)}
	 * in that the {@code table} argument is required to be a non-{@code null} reference
	 * to a {@link Table}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the target, must not be {@code null}
	 * @param key  the key, may be any value
	 * @param value  the value, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} or {@code table} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void setindex(ExecutionContext context, Table table, @Nullable Object key, @Nullable Object value) throws UnresolvedControlThrowable {
		// TODO: don't just delegate to the generic case
		setindex(context, (Object) Objects.requireNonNull(table), key, value);
	}

	/**
	 * Executes the Lua statement {@code table[key] = value}, including the handling of
	 * metamethods, and stores the result to the return buffer associated with {@code context}.
	 * <b>This method throws an {@link UnresolvedControlThrowable}</b>: non-local control
	 * changes are expected to be resolved by the caller of this method.
	 *
	 * <p>This method differs from {@link #setindex(ExecutionContext, Object, Object, Object)}
	 * in that the {@code table} argument is required to be a non-{@code null} reference
	 * to a {@link Table}, and {@code key} is an unboxed {@code long}.</p>
	 *
	 * @param context  execution context, must not be {@code null}
	 * @param table  the target, must not be {@code null}
	 * @param key  the integer key
	 * @param value  the value, may be any value
	 *
	 * @throws UnresolvedControlThrowable  if the evaluation called a metamethod and the metamethod
	 *                           initiates a non-local control change
	 * @throws NullPointerException  if {@code context} or {@code table} is {@code null}
	 */
	@SuppressWarnings("unused")
	public static void setindex(ExecutionContext context, Table table, long key, @Nullable Object value) throws UnresolvedControlThrowable {
		// TODO: don't just delegate to the generic case
		setindex(context, (Object) Objects.requireNonNull(table), Long.valueOf(key), value);
	}

	/**
	 * How many {@code __index} or {@code __newindex} metamethods a lookup or an assignment follows
	 * before it fails with "chain too long; possible loop": 2000, PUC-Lua's {@code MAXTAGLOOP}.
	 */
	static final int MAX_TAG_LOOP = 2000;

	/**
	 * Returns the initial value of a numeric {@code for} loop, as in PUC-Lua 5.3
	 * ({@code OP_FORPREP}): {@code init}, or zero if the loop counts with integers and
	 * its float {@code limit} lies beyond the range of integers on the side the loop counts
	 * away from (<i>NaN</i> counts as below it, and a step of zero as counting up).
	 *
	 * <p>With the limit clipped by {@link #continue_loop(Number, Number, Number)}, such a loop
	 * does not run; with a step of zero, it runs with zero, as in PUC-Lua.</p>
	 *
	 * @param init  the initial value, must not be {@code null}
	 * @param limit  the limit, must not be {@code null}
	 * @param step  the step, must not be {@code null}
	 *
	 * @return  the initial value of the loop
	 *
	 * @throws NullPointerException  if {@code init}, {@code limit} or {@code step}
	 *                               is {@code null}
	 */
	@SuppressWarnings("unused")
	public static Number loop_start(Number init, Number limit, Number step) {
		if (init instanceof Long && step instanceof Long && !(limit instanceof Long)) {
			double n = limit.doubleValue();
			long s = step.longValue();
			if (!LuaMathOperators.hasExactIntegerRepresentation(roundLimit(n, s))
					&& (0 < n ? s < 0 : s >= 0)) {
				return Long.valueOf(0L);
			}
		}
		return init;
	}

	/**
	 * Returns {@code true} iff a numeric {@code for} loop runs its body with the control
	 * variable {@code index}, as in PUC-Lua 5.3 ({@code OP_FORLOOP}).
	 *
	 * <p>The loop counts up iff {@code step > 0}: then it runs while {@code index <= limit},
	 * otherwise (a step of zero or <i>NaN</i> included) while {@code index >= limit}.</p>
	 *
	 * <p>The loop counts with integers iff {@code index} and {@code step} are integers. Then
	 * a float {@code limit} is rounded down (if {@code step >= 0}) or up (if {@code step < 0})
	 * to an integer, and a {@code limit} beyond the range of integers (<i>NaN</i> counts as
	 * below it) becomes {@link Long#MAX_VALUE} or {@link Long#MIN_VALUE}; see also
	 * {@link #loop_start(Number, Number, Number)}. Otherwise, all three values are compared
	 * as floats.</p>
	 *
	 * @param index  the control variable, must not be {@code null}
	 * @param limit  the limit, must not be {@code null}
	 * @param step  the step, must not be {@code null}
	 *
	 * @return  {@code true} iff the loop runs its body with {@code index}
	 *
	 * @throws NullPointerException  if {@code index}, {@code limit} or {@code step}
	 *                               is {@code null}
	 */
	@SuppressWarnings("unused")
	public static boolean continue_loop(Number index, Number limit, Number step) {
		if (index instanceof Long && step instanceof Long) {
			long i = index.longValue();
			long s = step.longValue();
			long l;
			if (limit instanceof Long) {
				l = limit.longValue();
			}
			else {
				double n = limit.doubleValue();
				double f = roundLimit(n, s);
				if (LuaMathOperators.hasExactIntegerRepresentation(f)) {
					l = (long) f;
				}
				else {
					l = 0 < n ? Long.MAX_VALUE : Long.MIN_VALUE;
				}
			}
			return 0 < s ? i <= l : l <= i;
		}
		else {
			double i = index.doubleValue();
			double s = step.doubleValue();
			double l = limit.doubleValue();
			return 0 < s ? i <= l : l <= i;
		}
	}

	// the float limit of an integer loop, rounded as by PUC-Lua 5.3's forlimit
	private static double roundLimit(double limit, long step) {
		return step < 0 ? Math.ceil(limit) : Math.floor(limit);
	}

}
