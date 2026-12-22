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


package net.sandius.rembulan.compiler;

import net.sandius.rembulan.compiler.ir.AbstractVal;
import net.sandius.rembulan.compiler.ir.AbstractVar;
import net.sandius.rembulan.compiler.ir.UpVar;
import net.sandius.rembulan.compiler.ir.Val;
import net.sandius.rembulan.compiler.ir.Var;
import net.sandius.rembulan.parser.analysis.ResolvedVariable;
import net.sandius.rembulan.parser.analysis.Variable;
import net.sandius.rembulan.parser.ast.*;
import net.sandius.rembulan.runtime.Declaration;
import net.sandius.rembulan.runtime.LocalInfo;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import net.sandius.rembulan.runtime.Shape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Collects the {@link FunctionSource} of a function while it is translated. In code compiled with
 * debug hooks, that is also what its variables and values stand for; otherwise the methods for
 * them do nothing.
 */
final class FunctionSourceBuilder {

	/** A statement being translated. */
	static final class StatementContext {
		final SyntaxElement node;
		// the position of its first token
		final SourceInfo start;
		// how many calls of each callee it has made so far, by the first one
		private final Map<Origin, Integer> calls = new HashMap<>();

		private StatementContext(SyntaxElement node, SourceInfo start) {
			this.node = Objects.requireNonNull(node);
			this.start = Objects.requireNonNull(start);
		}
	}

	// null without debug hooks
	private final @Nullable SourcePositions positions;
	// where the locals of the chunk are declared (shared by its functions)
	private final Map<Variable, SourceInfo> declaredAt;

	private final @Nullable SourceInfo function;
	private final String name;
	private final int line;
	private final int endLine;
	private final boolean varargParameter;

	private final List<Declaration> declarations = new ArrayList<>();
	private final Map<AbstractVar, Position> locals = new HashMap<>();
	private final Map<Object, Origin> origins = new HashMap<>();

	// the names the function literals of an assignment are assigned to
	private final Map<FunctionDefExpr, String> functionNames = new IdentityHashMap<>();
	private final Map<SyntaxElement, Shape> shapes = new IdentityHashMap<>();
	// how many values each expression or statement has made so far
	private final Map<SyntaxElement, int[]> valCounts = new IdentityHashMap<>();

	// the expressions being translated, the innermost first; the statement; where its block ends
	private final Deque<SyntaxElement> exprs = new ArrayDeque<>();
	private @Nullable StatementContext statement;
	private Position blockEnd = Position.END;

	// the local of a local function statement and the statement, until its function is assigned
	private @Nullable Variable localFunction;
	private @Nullable SourceInfo localFunctionStatement;

	private FunctionSourceBuilder(@Nullable SourcePositions positions, Map<Variable, SourceInfo> declaredAt,
			@Nullable SourceInfo function, String name, int line, int endLine, boolean varargParameter) {
		this.positions = positions;
		this.declaredAt = Objects.requireNonNull(declaredAt);
		this.function = function;
		this.name = Objects.requireNonNull(name);
		this.line = line;
		this.endLine = endLine;
		this.varargParameter = varargParameter;
	}

	/**
	 * Returns the builder for a main chunk.
	 *
	 * @param positions  the positions the parser found, or {@code null} without debug hooks
	 */
	static FunctionSourceBuilder ofChunk(@Nullable SourcePositions positions) {
		return new FunctionSourceBuilder(positions, new HashMap<Variable, SourceInfo>(), null, "", 0, 0, true);
	}

	/** Returns the builder for a function defined in this one. */
	FunctionSourceBuilder ofNested(FunctionDefExpr e) {
		String n = functionNames.get(e);
		return new FunctionSourceBuilder(positions, declaredAt, e.sourceInfo(), n != null ? n : "",
				e.lineDefined(), e.endLine(), e.params().isVararg());
	}

	FunctionSource build() {
		return new FunctionSource(pos(function), name, line, endLine, varargParameter, declarations,
				locals, origins);
	}

	private static Position pos(@Nullable SourceInfo si) {
		return si != null ? new Position(si.line(), si.column()) : Position.UNKNOWN;
	}

	private Shape shape(SyntaxElement node) {
		Shape result = shapes.get(node);
		if (result == null) {
			result = ShapePrinter.shape(node, declaredAt);
			shapes.put(node, result);
		}
		return result;
	}

	// ---------------------------------------------------------------- what is being translated

	void enterExpr(SyntaxElement e) {
		if (positions != null) {
			exprs.push(e);
		}
	}

	void leaveExpr() {
		if (positions != null) {
			exprs.pop();
		}
	}

	@Nullable StatementContext statement() {
		return statement;
	}

	/** Goes back to the statement around the one that has ended. */
	void setStatement(@Nullable StatementContext statement) {
		this.statement = statement;
	}

	/**
	 * A statement starts.
	 *
	 * @return  the statement, or {@code null} without debug hooks
	 */
	@Nullable StatementContext startStatement(SyntaxElement node, @Nullable SourceInfo si) {
		if (positions == null || si == null) {
			return null;
		}
		statement = new StatementContext(node, positions.start(si));
		return statement;
	}

	/** Returns the start of the statement being translated, or {@code null}. */
	@Nullable SourceInfo statementStart() {
		return statement != null ? statement.start : null;
	}

	Position blockEnd() {
		return blockEnd;
	}

	void setBlockEnd(Position end) {
		this.blockEnd = Objects.requireNonNull(end);
	}

	/** Returns the end of a block, that of the function if the block has none. */
	static Position endOf(Block b) {
		return b.end() != null ? pos(b.end()) : Position.END;
	}

	// ---------------------------------------------------------------- places

	/** Returns the first block in a statement. */
	Origin block(StatementContext s) {
		return Origin.block(pos(s.start), shape(s.node));
	}

	/** Returns which call of its statement a call is, or {@code null} without debug hooks. */
	@Nullable Origin call(CallExpr.FunctionCallExpr e) {
		return positions != null ? site(Origin.call(pos(statementStart()), shape(e.fn()), null)) : null;
	}

	@Nullable Origin call(CallExpr.MethodCallExpr e) {
		return positions != null
				? site(Origin.call(pos(statementStart()), shape(e.target()), e.methodName().value()))
				: null;
	}

	/** Returns the call of the iterator of the {@code for} loop being translated. */
	@Nullable Origin iteratorCall() {
		return positions != null ? site(Origin.iteratorCall(pos(statementStart()))) : null;
	}

	// first: the first call of the same callee in the statement
	private Origin site(Origin first) {
		if (statement == null) {
			return first;
		}
		Integer n = statement.calls.get(first);
		int ordinal = n != null ? n : 0;
		statement.calls.put(first, ordinal + 1);
		return first.at(ordinal);
	}

	// ---------------------------------------------------------------- values and variables

	/**
	 * A new value holds a value of the expression being translated, or of the statement if it is a
	 * simple one.
	 */
	void newVal(AbstractVal v) {
		if (positions == null) {
			return;
		}
		SyntaxElement owner = exprs.peek();
		SourceInfo at;
		if (owner != null) {
			at = owner.sourceInfo();
		}
		else if (statement != null && isSimpleStatement(statement.node)) {
			owner = statement.node;
			at = statement.start;
		}
		else {
			return;
		}
		int[] count = valCounts.get(owner);
		if (count == null) {
			count = new int[1];
			valCounts.put(owner, count);
		}
		origins.put(v, Origin.value(pos(at), shape(owner), count[0]++));
	}

	private static boolean isSimpleStatement(SyntaxElement s) {
		return s instanceof AssignStatement || s instanceof LocalDeclStatement
				|| s instanceof CallStatement || s instanceof ReturnStatement;
	}

	void closure(Val v, FunctionDefExpr e) {
		if (positions != null) {
			origins.put(v, Origin.function(pos(e.sourceInfo())));
		}
	}

	void table(Val v, TableConstructorExpr e) {
		if (positions != null) {
			origins.put(v, Origin.table(pos(e.sourceInfo())));
		}
	}

	/** A value is hidden state of the loop being translated. */
	void loopState(Val v, String name) {
		putLoopState(v, name);
	}

	void loopState(Var v, String name) {
		putLoopState(v, name);
	}

	private void putLoopState(Object v, String name) {
		if (positions != null) {
			origins.put(v, Origin.loopState(pos(statementStart()), name));
		}
	}

	/** Returns where the names that a statement declares are; empty without debug hooks. */
	List<SourceInfo> names(@Nullable SourceInfo si) {
		return positions != null ? positions.names(si) : Collections.<SourceInfo>emptyList();
	}

	/** Returns where the parameters are; empty without debug hooks. */
	List<SourceInfo> parameters() {
		return names(function);
	}

	/** A local is declared: where a debugger finds it in another version. */
	void local(Variable v, Var var, @Nullable SourceInfo at) {
		if (positions != null && at != null) {
			declaredAt.put(v, at);
			locals.put(var, pos(at));
		}
	}

	void upvalue(Variable v, UpVar upvalue) {
		SourceInfo at = declaredAt.get(v);
		if (positions != null && at != null) {
			locals.put(upvalue, pos(at));
		}
	}

	// ---------------------------------------------------------------- functions and declarations

	/** Remembers the names the function literals among {@code exprs} are assigned to. */
	void nameFunctions(List<? extends Expr> targets, List<Expr> exprs) {
		for (int i = 0; i < targets.size() && i < exprs.size(); i++) {
			if (exprs.get(i) instanceof FunctionDefExpr) {
				functionNames.put((FunctionDefExpr) exprs.get(i), targetName(targets.get(i)));
			}
		}
	}

	// such as M.foo; "" if none
	private static String targetName(Expr target) {
		if (target instanceof VarExpr) {
			return ((VarExpr) target).name().value();
		}
		else if (target instanceof IndexExpr) {
			IndexExpr ie = (IndexExpr) target;
			String key = keyString(ie);
			if (key != null) {
				if (ie.object() instanceof VarExpr
						&& ((VarExpr) ie.object()).name().equals(Variable.ENV_NAME)) {
					return key;  // a global
				}
				String prefix = targetName(ie.object());
				return prefix.isEmpty() ? "" : prefix + "." + key;
			}
		}
		return "";
	}

	// null: the key is not a string literal
	private static @Nullable String keyString(IndexExpr e) {
		if (e.key() instanceof LiteralExpr && ((LiteralExpr) e.key()).value() instanceof StringLiteral) {
			return ((StringLiteral) ((LiteralExpr) e.key()).value()).value().toString();
		}
		return null;
	}

	/** A local statement: its declarations without side effects. */
	void declareLocals(List<Variable> vs, LocalDeclStatement node) {
		if (positions == null) {
			return;
		}
		List<Expr> values = node.initialisers();
		for (int i = 0; i < vs.size() && i < values.size(); i++) {
			Declaration.Value value = pureValue(values.get(i));
			SourceInfo at = declaredAt.get(vs.get(i));
			if (value != null && at != null) {
				declarations.add(Declaration.ofLocal(pos(at), value));
			}
		}
		// a local function statement is a local without a value, then the assignment of its function
		localFunction = values.isEmpty() && vs.size() == 1 ? vs.get(0) : null;
		localFunctionStatement = node.sourceInfo();
	}

	/**
	 * An assignment: a declaration if it assigns a value without side effects to a field, or the
	 * function of a local function statement.
	 */
	void declareAssigned(AssignStatement node) {
		if (positions != null && node.vars().size() == 1 && node.exprs().size() == 1) {
			declareAssigned(node.vars().get(0), node.exprs().get(0), node.sourceInfo());
		}
		localFunction = null;
	}

	private void declareAssigned(LValueExpr target, Expr expr, @Nullable SourceInfo si) {
		Declaration.Value value = pureValue(expr);
		if (value == null) {
			return;
		}
		if (target instanceof VarExpr) {
			ResolvedVariable rv = TranslationUtils.resolved((VarExpr) target);
			SourceInfo at = declaredAt.get(rv.variable());
			if (!rv.isUpvalue() && rv.variable() == localFunction && at != null
					&& Objects.equals(si, localFunctionStatement)) {
				declarations.add(Declaration.ofLocal(pos(at), value));
			}
			return;
		}
		Declaration.FieldPath field = fieldPath(target);
		if (field != null && statement != null) {
			declarations.add(Declaration.ofField(pos(statement.start), blockEnd, field, value));
		}
	}

	// null if a key is not a name
	private Declaration.@Nullable FieldPath fieldPath(Expr target) {
		List<String> keys = new ArrayList<>();
		Expr e = target;
		while (e instanceof IndexExpr) {
			String key = keyString((IndexExpr) e);
			if (key == null || !key.matches("[A-Za-z_][A-Za-z0-9_]*")) {
				return null;
			}
			keys.add(0, key);
			e = ((IndexExpr) e).object();
		}
		if (!(e instanceof VarExpr)) {
			return null;
		}
		ResolvedVariable rv = TranslationUtils.resolved((VarExpr) e);
		LocalInfo variable = new LocalInfo(rv.variable().name().value(), pos(declaredAt.get(rv.variable())));
		return new Declaration.FieldPath(variable, rv.isUpvalue(), keys);
	}

	// a function, a literal other than nil or {}; null for any other expression
	private static Declaration.@Nullable Value pureValue(Expr e) {
		if (e instanceof FunctionDefExpr) {
			return Declaration.Value.function(pos(((FunctionDefExpr) e).sourceInfo()));
		}
		if (e instanceof TableConstructorExpr) {
			return ((TableConstructorExpr) e).fields().isEmpty() ? Declaration.Value.EMPTY_TABLE : null;
		}
		Expr x = e;
		boolean negative = false;
		if (e instanceof UnaryOperationExpr && ((UnaryOperationExpr) e).op() == Operator.Unary.UNM) {
			x = ((UnaryOperationExpr) e).arg();
			negative = true;
		}
		if (!(x instanceof LiteralExpr)) {
			return null;
		}
		Literal l = ((LiteralExpr) x).value();
		if (l instanceof Numeral.IntegerNumeral) {
			long v = ((Numeral.IntegerNumeral) l).value();
			return Declaration.Value.constant(negative ? -v : v);
		}
		if (l instanceof Numeral.FloatNumeral) {
			double v = ((Numeral.FloatNumeral) l).value();
			return Declaration.Value.constant(negative ? -v : v);
		}
		if (negative) {
			return null;
		}
		if (l instanceof BooleanLiteral) {
			return Declaration.Value.constant(((BooleanLiteral) l).value());
		}
		if (l instanceof StringLiteral) {
			return Declaration.Value.constant(((StringLiteral) l).value());
		}
		return null;
	}

}
