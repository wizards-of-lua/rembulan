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

package net.sandius.rembulan.lib;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.LuaMathOperators;
import net.sandius.rembulan.LuaRuntimeException;
import net.sandius.rembulan.Metatables;
import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.runtime.Dispatch;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LuaFunction;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.ReturnBuffer;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * What Lua 5.3 keeps for compatibility with Lua 5.2, the functions and the behavior that
 * PUC-Lua 5.3 has when it is built with {@code LUA_COMPAT_5_2}:
 *
 * <ul>
 *   <li>the functions {@code math.atan2} (the same function as {@code math.atan}),
 *     {@code math.cosh}, {@code math.sinh}, {@code math.tanh}, {@code math.pow},
 *     {@code math.frexp}, {@code math.ldexp} and {@code math.log10};</li>
 *   <li>the library {@code bit32};</li>
 *   <li>the metamethod {@code __ipairs}: {@code ipairs(t)} calls it with {@code t} and returns
 *     its first three results.</li>
 * </ul>
 *
 * <p>The Lua 5.3 manual lists them as deprecated (§8). The {@link StandardLibrary} installs
 * them only if it is configured with {@link StandardLibrary#withCompat52(boolean)}.</p>
 */
public final class Compat52Lib {

	/**
	 * The metatable key {@code "__ipairs"}. When this library is installed, the function
	 * {@code ipairs} calls the metamethod under this key, if there is one.
	 */
	public static final ByteString MT_IPAIRS = ByteString.constOf("__ipairs");

	static final LuaFunction COSH = new CosH();
	static final LuaFunction SINH = new SinH();
	static final LuaFunction TANH = new TanH();
	static final LuaFunction POW = new Pow();
	static final LuaFunction FREXP = new FrExp();
	static final LuaFunction LDEXP = new LdExp();
	static final LuaFunction LOG10 = new Log10();

	static final LuaFunction ARSHIFT = new ARShift();
	static final LuaFunction BAND = new BAnd();
	static final LuaFunction BNOT = new BNot();
	static final LuaFunction BOR = new BOr();
	static final LuaFunction BXOR = new BXor();
	static final LuaFunction BTEST = new BTest();
	static final LuaFunction EXTRACT = new Extract();
	static final LuaFunction LROTATE = new Rotate("lrotate", false);
	static final LuaFunction LSHIFT = new Shift("lshift", false);
	static final LuaFunction REPLACE = new Replace();
	static final LuaFunction RROTATE = new Rotate("rrotate", true);
	static final LuaFunction RSHIFT = new Shift("rshift", true);

	static final LuaFunction IPAIRS = new IPairs();

	private Compat52Lib() {
		// not to be instantiated
	}

	/**
	 * Installs the Lua 5.2 compatibility into the global environment {@code env} in the state
	 * context {@code context}: adds the functions to the table {@code env.math} if there is one,
	 * installs the library {@code bit32} (also into {@code env.package.loaded} if that is a
	 * table), and sets {@code env.ipairs} to a function {@code ipairs} that honors
	 * {@code __ipairs}. Install the other libraries first.
	 *
	 * @param context  the state context, must not be {@code null}
	 * @param env  the global environment, must not be {@code null}
	 *
	 * @throws NullPointerException  if {@code context} or {@code env} is {@code null}
	 */
	public static void installInto(StateContext context, Table env) {
		Objects.requireNonNull(context);
		Objects.requireNonNull(env);

		Object math = env.rawget("math");
		if (math instanceof Table) {
			Table m = (Table) math;
			m.rawset("atan2", MathLib.atan());
			m.rawset("cosh", COSH);
			m.rawset("sinh", SINH);
			m.rawset("tanh", TANH);
			m.rawset("pow", POW);
			m.rawset("frexp", FREXP);
			m.rawset("ldexp", LDEXP);
			m.rawset("log10", LOG10);
		}

		Table bit32 = context.newTable();
		bit32.rawset("arshift", ARSHIFT);
		bit32.rawset("band", BAND);
		bit32.rawset("bnot", BNOT);
		bit32.rawset("bor", BOR);
		bit32.rawset("bxor", BXOR);
		bit32.rawset("btest", BTEST);
		bit32.rawset("extract", EXTRACT);
		bit32.rawset("lrotate", LROTATE);
		bit32.rawset("lshift", LSHIFT);
		bit32.rawset("replace", REPLACE);
		bit32.rawset("rrotate", RROTATE);
		bit32.rawset("rshift", RSHIFT);
		ModuleLib.install(env, "bit32", bit32);

		env.rawset("ipairs", IPAIRS);
	}

	// math: cosh, sinh and tanh use StrictMath, which gives the same results on every JVM and is
	// closer to C's than Math (for tanh, 2 of 3010 values differed from glibc's in the last digit,
	// against 634 with Math). log10 is Math.log10, as for math.log(x, 10).

	static class CosH extends MathLib.AbstractMathFunction1 {

		@Override
		protected String name() {
			return "cosh";
		}

		@Override
		protected Number op(double x) {
			return StrictMath.cosh(x);
		}

	}

	static class SinH extends MathLib.AbstractMathFunction1 {

		@Override
		protected String name() {
			return "sinh";
		}

		@Override
		protected Number op(double x) {
			return StrictMath.sinh(x);
		}

	}

	static class TanH extends MathLib.AbstractMathFunction1 {

		@Override
		protected String name() {
			return "tanh";
		}

		@Override
		protected Number op(double x) {
			return StrictMath.tanh(x);
		}

	}

	static class Log10 extends MathLib.AbstractMathFunction1 {

		@Override
		protected String name() {
			return "log10";
		}

		@Override
		protected Number op(double x) {
			return MathLib.domainResult(x, Math.log10(x));
		}

	}

	static class Pow extends AbstractLibFunction {

		@Override
		protected String name() {
			return "pow";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			double x = args.nextNumber().doubleValue();
			double y = args.nextNumber().doubleValue();
			context.getReturnBuffer().setTo(LuaMathOperators.pow(x, y));
		}

	}

	static class FrExp extends AbstractLibFunction {

		@Override
		protected String name() {
			return "frexp";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			double x = args.nextNumber().doubleValue();

			// as C's frexp: x = m * 2^e with 0.5 <= |m| < 1; zero, infinity and NaN as they are, e = 0
			final double m;
			final long e;
			if (x == 0.0 || Double.isInfinite(x) || Double.isNaN(x)) {
				m = x;
				e = 0L;
			}
			else if (Math.getExponent(x) < Double.MIN_EXPONENT) {
				// subnormal: scale it to a normal number first
				double y = x * 0x1p54;
				int ey = Math.getExponent(y) + 1;
				m = Math.scalb(y, -ey);
				e = ey - 54;
			}
			else {
				int ex = Math.getExponent(x) + 1;
				m = Math.scalb(x, -ex);
				e = ex;
			}
			context.getReturnBuffer().setTo(m, e);
		}

	}

	static class LdExp extends AbstractLibFunction {

		@Override
		protected String name() {
			return "ldexp";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			double x = args.nextNumber().doubleValue();
			// as Lua: the exponent is cast to a C int
			int ep = (int) args.nextInteger();
			context.getReturnBuffer().setTo(Math.scalb(x, ep));
		}

	}

	// bit32: as in PUC-Lua, the arguments are 64-bit integers taken as unsigned, and the results
	// are trimmed to 32 bits. Where C leaves a shift by a negative count or by 64 bits or more
	// undefined, Java shifts by the count modulo 64, as x86 does.

	private static final int NBITS = 32;

	private static final long ALLONES = 0xFFFFFFFFL;

	private static long trim(long x) {
		return x & ALLONES;
	}

	// a number with n ones (1 <= n <= NBITS)
	private static long mask(int n) {
		return ~((ALLONES << 1) << (n - 1));
	}

	private static long shift(long r, long i) {
		if (i < 0) {
			// shift right; the count -i is unsigned: for i = mininteger, it is 2^63 (and gives 0,
			// as in PUC-Lua)
			i = -i;
			r = trim(r);
			if (Long.compareUnsigned(i, NBITS) >= 0) r = 0;
			else r >>>= i;
		}
		else {
			// shift left
			if (i >= NBITS) r = 0;
			else r <<= i;
			r = trim(r);
		}
		return r;
	}

	static class BAnd extends AbstractLibFunction {

		@Override
		protected String name() {
			return "band";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = ~0L;
			while (args.hasNext()) {
				r &= args.nextInteger();
			}
			context.getReturnBuffer().setTo(trim(r));
		}

	}

	static class BTest extends AbstractLibFunction {

		@Override
		protected String name() {
			return "btest";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = ~0L;
			while (args.hasNext()) {
				r &= args.nextInteger();
			}
			context.getReturnBuffer().setTo(trim(r) != 0);
		}

	}

	static class BOr extends AbstractLibFunction {

		@Override
		protected String name() {
			return "bor";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = 0L;
			while (args.hasNext()) {
				r |= args.nextInteger();
			}
			context.getReturnBuffer().setTo(trim(r));
		}

	}

	static class BXor extends AbstractLibFunction {

		@Override
		protected String name() {
			return "bxor";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = 0L;
			while (args.hasNext()) {
				r ^= args.nextInteger();
			}
			context.getReturnBuffer().setTo(trim(r));
		}

	}

	static class BNot extends AbstractLibFunction {

		@Override
		protected String name() {
			return "bnot";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			context.getReturnBuffer().setTo(trim(~args.nextInteger()));
		}

	}

	static class Shift extends AbstractLibFunction {

		private final String name;
		private final boolean right;

		Shift(String name, boolean right) {
			this.name = Objects.requireNonNull(name);
			this.right = right;
		}

		@Override
		protected String name() {
			return name;
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			// as PUC-Lua: the displacement (argument 2) is checked first
			args.goTo(1);
			long i = args.nextInteger();
			args.rewind();
			long r = args.nextInteger();
			context.getReturnBuffer().setTo(shift(r, right ? -i : i));
		}

	}

	static class ARShift extends AbstractLibFunction {

		@Override
		protected String name() {
			return "arshift";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = args.nextInteger();
			long i = args.nextInteger();
			final long result;
			if (i < 0 || (r & (1L << (NBITS - 1))) == 0) {
				result = shift(r, -i);
			}
			else if (i >= NBITS) {
				// arithmetic shift of a 'negative' number
				result = ALLONES;
			}
			else {
				// add the sign bits (as in PUC-Lua, r is not trimmed before the shift)
				result = trim((r >>> i) | ~(trim(~0L) >>> i));
			}
			context.getReturnBuffer().setTo(result);
		}

	}

	static class Rotate extends AbstractLibFunction {

		private final String name;
		private final boolean right;

		Rotate(String name, boolean right) {
			this.name = Objects.requireNonNull(name);
			this.right = right;
		}

		@Override
		protected String name() {
			return name;
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			// as PUC-Lua: the displacement (argument 2) is checked first
			args.goTo(1);
			long d = args.nextInteger();
			args.rewind();
			long r = trim(args.nextInteger());
			if (right) d = -d;
			int i = (int) (d & (NBITS - 1));
			if (i != 0) {
				r = (r << i) | (r >>> (NBITS - i));
			}
			context.getReturnBuffer().setTo(trim(r));
		}

	}

	/**
	 * Returns the field argument at the current position and puts the width (the next
	 * argument, by default 1) into {@code width[0]}, as {@code fieldargs} in PUC-Lua.
	 */
	private static int fieldArgs(ArgumentIterator args, String name, int[] width) {
		int fieldArg = args.position() + 1;
		long f = args.nextInteger();
		long w = args.nextOptionalInteger(1L);
		if (f < 0) {
			throw new BadArgumentException(fieldArg, name, "field cannot be negative");
		}
		if (w <= 0) {
			throw new BadArgumentException(fieldArg + 1, name, "width must be positive");
		}
		if (f + w > NBITS) {
			throw new LuaRuntimeException("trying to access non-existent bits");
		}
		width[0] = (int) w;
		return (int) f;
	}

	static class Extract extends AbstractLibFunction {

		@Override
		protected String name() {
			return "extract";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = trim(args.nextInteger());
			int[] w = new int[1];
			int f = fieldArgs(args, name(), w);
			context.getReturnBuffer().setTo((r >>> f) & mask(w[0]));
		}

	}

	static class Replace extends AbstractLibFunction {

		@Override
		protected String name() {
			return "replace";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			long r = trim(args.nextInteger());
			long v = trim(args.nextInteger());
			int[] w = new int[1];
			int f = fieldArgs(args, name(), w);
			long m = mask(w[0]);
			context.getReturnBuffer().setTo((r & ~(m << f)) | ((v & m) << f));
		}

	}

	// ipairs

	static class IPairs extends AbstractLibFunction {

		@Override
		protected String name() {
			return "ipairs";
		}

		@Override
		protected void invoke(ExecutionContext context, ArgumentIterator args) throws ResolvedControlThrowable {
			Object t = args.nextAny();
			Object metamethod = Metatables.getMetamethod(context, MT_IPAIRS, t);

			if (metamethod != null) {
				try {
					Dispatch.call(context, metamethod, t);
				}
				catch (UnresolvedControlThrowable ct) {
					throw ct.resolve(this, null);
				}

				resume(context, null);
			}
			else {
				context.getReturnBuffer().setTo(BasicLib.INext.INSTANCE, t, 0L);
			}
		}

		@Override
		public void resume(ExecutionContext context, @Nullable Object suspendedState) throws ResolvedControlThrowable {
			// the first three results of the metamethod
			ReturnBuffer rbuf = context.getReturnBuffer();
			rbuf.setTo(rbuf.get0(), rbuf.get1(), rbuf.get2());
		}

	}

}
