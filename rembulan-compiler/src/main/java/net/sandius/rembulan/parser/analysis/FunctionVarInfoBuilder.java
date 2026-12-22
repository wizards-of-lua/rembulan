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

package net.sandius.rembulan.parser.analysis;

import net.sandius.rembulan.parser.ast.Name;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

class FunctionVarInfoBuilder {

	private final @Nullable FunctionVarInfoBuilder parent;

	// Used as a stack: not using Stack so as to iterate from top to bottom (see JDK bug [JDK-4475301])
	private final Deque<BlockScope> blockScopes;
	private final List<Variable> params;
	private final List<Variable> locals;
	private final List<Variable.Ref> upvals;
	// the upvalues kept for a hot reload only
	private final List<Variable.Ref> kept;
	private boolean varargsUsed;
	private int firstVarargsLine;

	public FunctionVarInfoBuilder(@Nullable FunctionVarInfoBuilder parent) {
		this.parent = parent;
		this.blockScopes = new ArrayDeque<>();
		this.params = new ArrayList<>();
		this.locals = new ArrayList<>();
		this.upvals = new ArrayList<>();
		this.kept = new ArrayList<>();
		this.varargsUsed = false;

		if (parent == null) {
			upvals.add(Variable.ENV.ref());
		}
	}

	public @Nullable FunctionVarInfoBuilder parent() {
		return parent;
	}

	public BlockScope enterBlock() {
		BlockScope b = new BlockScope();
		blockScopes.push(b);
		return b;
	}

	public void leaveBlock() {
		blockScopes.pop();
	}

	public Variable addParam(Name n) {
		Variable v = addLocal(n);
		params.add(v);
		return v;
	}

	public Variable addLocal(Name n) {
		Variable v = blockScopes.peek().addLocal(n);
		locals.add(v);
		return v;
	}

	/**
	 * Records that the function uses {@code ...}, here at the line {@code line}.
	 *
	 * @param line  the line of the {@code ...}
	 */
	public void setVararg(int line) {
		if (!varargsUsed) {
			firstVarargsLine = line;
		}
		varargsUsed = true;
	}

	public boolean isVararg() {
		return varargsUsed;
	}

	/**
	 * Returns the line of the first {@code ...} in the function.
	 *
	 * @return  the line of the first {@code ...}, or 0 if the function uses none
	 */
	public int firstVarargsLine() {
		return firstVarargsLine;
	}

	private @Nullable Variable findLocal(Name n) {
		for (BlockScope b : blockScopes) {
			Variable v = b.find(n);
			if (v != null) {
				return v;
			}
		}
		return null;
	}

	// returns null if n is a not bound to a declaration and is not _ENV
	public @Nullable ResolvedVariable resolve(Name n) {
		Variable v = findLocal(n);
		if (v != null) {
			return ResolvedVariable.local(v);
		}
		else {
			// an upvalue -- but from where?

			ResolvedVariable result = null;

			if (parent != null) {
				ResolvedVariable p = parent.resolve(n);
				if (p != null) {
					result = ResolvedVariable.upvalue(p.variable());
				}
			}

			if (result == null && n.equals(Variable.ENV_NAME)) {
				result = ResolvedVariable.upvalue(Variable.ENV);
			}

			if (result != null) {
				registerUpvalue(result);
			}

			return result;
		}
	}

	private void registerUpvalue(ResolvedVariable rv) {
		Variable.Ref ref = rv.variable().ref();
		if (rv.isUpvalue() && !upvals.contains(ref)) {
			upvals.add(ref);
		}
	}

	// like resolve, but an upvalue it takes is kept for a hot reload only, here and in the
	// functions in between
	private @Nullable ResolvedVariable resolveKept(Name n) {
		Variable v = findLocal(n);
		if (v != null) {
			return ResolvedVariable.local(v);
		}
		ResolvedVariable result = null;
		if (parent != null) {
			ResolvedVariable p = parent.resolveKept(n);
			if (p != null) {
				result = ResolvedVariable.upvalue(p.variable());
			}
		}
		if (result == null && n.equals(Variable.ENV_NAME)) {
			result = ResolvedVariable.upvalue(Variable.ENV);
		}
		if (result != null) {
			keep(result.variable().ref());
		}
		return result;
	}

	private void keep(Variable.Ref ref) {
		if (!upvals.contains(ref) && !kept.contains(ref)) {
			kept.add(ref);
		}
	}

	// with debug hooks, at the end of the function: keeps _ENV and the outer locals it can see
	// as upvalues, also those it doesn't use (a new version may use them), after the used ones;
	// only _ENV if it can see more than limit locals
	public void keepVisible(int limit) {
		if (parent == null) {
			return;
		}
		List<Name> names = parent.visibleNames();
		if (names.size() <= limit) {
			for (Name n : names) {
				// as the enclosing function sees it: this function's own locals hide it only
				// in this version
				ResolvedVariable p = parent.resolveKept(n);
				if (p != null) {
					keep(p.variable().ref());
				}
			}
		}
		ResolvedVariable env = parent.resolveKept(Variable.ENV_NAME);
		if (env != null) {
			keep(env.variable().ref());
		}
	}

	// the locals the function can see, then those of the enclosing functions, each name once
	private List<Name> visibleNames() {
		Set<Name> names = new LinkedHashSet<>();
		for (FunctionVarInfoBuilder f = this; f != null; f = f.parent) {
			for (BlockScope b : f.blockScopes) {
				for (Local l : b.locals) {
					names.add(l.name);
				}
			}
		}
		return new ArrayList<>(names);
	}

	public FunctionVarInfo toVarInfo() {
		List<Variable.Ref> all = new ArrayList<>(upvals);
		for (Variable.Ref ref : kept) {
			if (!all.contains(ref)) {
				all.add(ref);
			}
		}
		return new FunctionVarInfo(
				Collections.unmodifiableList(params),
				Collections.unmodifiableList(locals),
				Collections.unmodifiableList(all),
				varargsUsed,
				all.size() - upvals.size());
	}

	private static class BlockScope {
		// NOTE: we're using a Deque rather than Stack in order to get the correct
		// iteration order (top to bottom) (see JDK bug [JDK-4475301])
		public final Deque<Local> locals;

		public BlockScope() {
			this.locals = new ArrayDeque<>();
		}

		public Variable addLocal(Name n) {
			Variable v = new Variable(n);
			locals.push(new Local(n, v));
			return v;
		}

		public @Nullable Variable find(Name n) {
			for (Local l : locals) {
				if (l.name.equals(n)) {
					return l.var;
				}
			}
			return null;
		}

	}

	private static class Local {

		public final Name name;
		public final Variable var;

		public Local(Name name, Variable var) {
			this.name = Objects.requireNonNull(name);
			this.var = Objects.requireNonNull(var);
		}

	}

}
