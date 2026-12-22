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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.compiler.ir.*;
import net.sandius.rembulan.parser.analysis.FunctionVarInfo;
import net.sandius.rembulan.parser.analysis.NameResolutionException;
import net.sandius.rembulan.parser.analysis.ResolvedLabel;
import net.sandius.rembulan.parser.analysis.ResolvedVariable;
import net.sandius.rembulan.parser.analysis.VarMapping;
import net.sandius.rembulan.parser.analysis.Variable;
import net.sandius.rembulan.parser.ast.*;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

class IRTranslatorTransformer extends Transformer {

	// the number of positional fields of a table constructor stored at a time
	private static final int FIELDS_PER_FLUSH = 50;

	private final ModuleBuilder moduleBuilder;

	private final FunctionId id;

	private final CodeBuilder insns;

	private final RegProvider provider;
	private final Deque<AbstractVal> vals;
	private final Deque<MultiVal> multis;

	private final Deque<Label> breakLabels;
	private final Map<ResolvedLabel, Label> userLabels;

	private boolean assigning;
//	private boolean onStack;

	private final Map<Variable, Var> vars;
	private final Map<Variable.Ref, UpVar> uvs;

	private final List<Var> params;
	private boolean vararg;
	// how many of the last upvalues are kept for a hot reload only
	private int keptUpvalues;
	private final List<UpVar> upvals;

	private int nextNestedFnIdx;

	/**
	 * Code compiled with debug hooks: the local variables in scope, in the order of their
	 * declaration (see {@link net.sandius.rembulan.compiler.ir.Line#inScope()}); otherwise
	 * {@code null}.
	 */
	private final @Nullable List<Var> scope;

	/**
	 * The positions the parser found, or {@code null}. Code compiled without debug hooks uses
	 * only the starts of the calls, for the line of an error in a call.
	 */
	private final @Nullable SourcePositions parserPositions;

	/** Code compiled with debug hooks: the positions the parser found; otherwise {@code null}. */
	private final @Nullable SourcePositions positions;

	private final FunctionSourceBuilder source;

	private IRTranslatorTransformer(ModuleBuilder moduleBuilder, FunctionId id,
			@Nullable SourcePositions parserPositions, boolean debugHooks, FunctionSourceBuilder source) {
		this.moduleBuilder = Objects.requireNonNull(moduleBuilder);
		this.id = Objects.requireNonNull(id);
		this.parserPositions = parserPositions;
		this.positions = debugHooks ? parserPositions : null;
		this.source = Objects.requireNonNull(source);
		boolean debugScopes = positions != null;

		this.provider = new RegProvider();

		this.insns = new CodeBuilder();

		this.vals = new ArrayDeque<>();
		this.multis = new ArrayDeque<>();

		this.assigning = false;
//		this.onStack = false;
		this.breakLabels = new ArrayDeque<>();
		this.userLabels = new HashMap<>();

		this.vars = new HashMap<>();
		this.uvs = new HashMap<>();

		this.params = new ArrayList<>();
		this.vararg = false;
		this.upvals = new ArrayList<>();

		this.nextNestedFnIdx = 0;

		if (debugScopes) {
			final List<Var> sc = new ArrayList<>();
			this.scope = sc;
			insns.trackScope(new Supplier<List<Var>>() {
				@Override
				public List<Var> get() {
					return sc;
				}
			});
		}
		else {
			this.scope = null;
		}
	}

	public IRTranslatorTransformer(ModuleBuilder moduleBuilder) {
		this(moduleBuilder, (SourcePositions) null);
	}

	/**
	 * @param moduleBuilder  the module builder
	 * @param positions  the positions the parser found, for code compiled with debug hooks; or
	 *                   {@code null}
	 */
	public IRTranslatorTransformer(ModuleBuilder moduleBuilder, @Nullable SourcePositions positions) {
		this(moduleBuilder, positions, positions != null);
	}

	/**
	 * @param moduleBuilder  the module builder
	 * @param positions  the positions the parser found, or {@code null}
	 * @param debugHooks  whether the code is compiled with debug hooks; without them, only the
	 *                    starts of the calls in {@code positions} are used
	 */
	public IRTranslatorTransformer(ModuleBuilder moduleBuilder, @Nullable SourcePositions positions,
			boolean debugHooks) {
		this(moduleBuilder, FunctionId.root(), positions, debugHooks && positions != null,
				FunctionSourceBuilder.ofChunk(debugHooks ? positions : null));
	}

	private Val newVal() {
		Val v = provider.newVal();
		source.newVal(v);
		return v;
	}

	private PhiVal newPhiVal() {
		PhiVal v = provider.newPhiVal();
		source.newVal(v);
		return v;
	}

	// the locals vs are declared at these positions
	private void declared(List<Variable> vs, List<SourceInfo> at) {
		for (int i = 0; i < vs.size() && i < at.size(); i++) {
			source.local(vs.get(i), var(vs.get(i)), at.get(i));
		}
	}

	// with debug hooks: a statement starts
	private void startStatement(SyntaxElement node, @Nullable SourceInfo si) {
		FunctionSourceBuilder.StatementContext s = source.startStatement(node, si);
		if (s != null) {
			// the blocks that start inside the statement (a pause may come at their start)
			insns.setBlockAnchor(source.block(s));
			insns.atStatement(s.start.line(), s.start.column());
		}
	}

	// goes back to the statement around the one that has ended
	private void leaveStatement(FunctionSourceBuilder.@Nullable StatementContext outer) {
		source.setStatement(outer);
		insns.setBlockAnchor(outer != null ? source.block(outer) : null);
	}

	/** The column of a source position, or 0. */
	private static int column(@Nullable SourceInfo si) {
		return si != null ? si.column() : 0;
	}

	// the head of the loop being translated: with debug hooks, a place to resume at
	private void loopHead(Label label) {
		SourceInfo start = source.statementStart();
		if (start != null) {
			insns.addLoopHead(label, start.column(), Origin.loop(new Position(start.line(), start.column())));
		}
		else {
			insns.addLoopHead(label);
		}
	}

	/** The size of the scope, to end the scope of the locals declared after it. */
	private int scopeMark() {
		return scope != null ? scope.size() : 0;
	}

	/** Ends the scope of the locals declared since {@code mark}. */
	private void endScope(int mark) {
		if (scope != null && scope.size() > mark) {
			scope.subList(mark, scope.size()).clear();
		}
	}

	/** Starts the scope of the local {@code v}. */
	private void declare(Var v) {
		if (scope != null) {
			scope.add(v);
		}
	}

	private IRFunc result() {
		return new IRFunc(id,
				Collections.unmodifiableList(params),
				vararg,
				Collections.unmodifiableList(upvals),
				insns.build(),
				keptUpvalues,
				source.build());
	}

	private boolean onStack() {
		return !multis.isEmpty();
	}

	private Val popVal() {
		if (!vals.isEmpty()) {
			AbstractVal aval = vals.pop();
			if (aval instanceof PhiVal) {
				Val v = newVal();
				insns.add(new PhiLoad(v, (PhiVal) aval));
				return v;
			}
			else if (aval instanceof Val) {
				return (Val) aval;
			}
			else {
				throw new UnsupportedOperationException("Unknown abstract value: " + aval);
			}
		}
		else if (!multis.isEmpty()) {
			Val v = newVal();
			MultiVal mv = multis.pop();
			insns.add(new MultiGet(v, mv, 0));
			return v;
		}
		else {
			throw new IllegalStateException("no value on stack");
		}
	}
	
	private Var var(Variable v) {
		Var w = vars.get(v);
		if (w != null) {
			return w;
		}
		else {
			w = provider.newVar(v.name().value());
			vars.put(v, w);
			return w;
		}
	}

	private UpVar upVar(Variable.Ref v) {
		UpVar w = uvs.get(v);
		if (w != null) {
			return w;
		}
		else {
			w = provider.newUpVar(v.var().name());
			source.upvalue(v.var(), w);
			uvs.put(v, w);
			return w;
		}
	}

	private Label userLabel(ResolvedLabel rl) {
		Label l = userLabels.get(rl);
		if (l != null) {
			return l;
		}
		else {
			l = insns.newLabel();
			userLabels.put(rl, l);
			return l;
		}
	}

	private void endStatement() {
		multis.clear();
		vals.clear();
	}

	@Override
	public LValueExpr transform(VarExpr e) {
		source.enterExpr(e);
		try {
			return translateVar(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private LValueExpr translateVar(VarExpr e) {
		ResolvedVariable rv = TranslationUtils.resolved(e);

		if (!assigning) {
			// a store is at the line its assignment gives it
			insns.atLine(e.line());
		}

		if (rv.isUpvalue()) {
			Variable.Ref ref = rv.variable().ref();
			// upvalue
			if (assigning) {
				Val src = popVal();
				insns.add(new UpStore(upVar(ref), src));
			}
			else {
				Val dest = newVal();
				vals.push(dest);
				insns.add(new UpLoad(dest, upVar(ref)));
			}
		}
		else {
			Variable var = rv.variable();
			// local variable
			if (assigning) {
				Val src = popVal();
				insns.add(new VarStore(var(var), src));
			}
			else {
				Val dest = newVal();
				vals.push(dest);
				insns.add(new VarLoad(dest, var(var)));
			}
		}

		return e;
	}

	@Override
	public LValueExpr transform(IndexExpr e) {
		source.enterExpr(e);
		try {
			return translateIndex(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private LValueExpr translateIndex(IndexExpr e) {
		e.object().accept(this);
		Val obj = popVal();
		e.key().accept(this);
		Val key = popVal();

		// as in PUC-Lua: the line of the key (of the name after a '.')
		insns.atLine(e.key().line());

		Val dest = newVal();
		vals.push(dest);
		insns.add(new TabGet(dest, obj, key));

		return e;
	}

	@Override
	public Expr transform(LiteralExpr e) {
		source.enterExpr(e);
		try {
			return translateLiteral(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateLiteral(LiteralExpr e) {
		insns.atLine(e.line());
		return super.transform(e);
	}

	@Override
	public Literal transform(NilLiteral l) {
		Val dest = newVal();
		vals.push(dest);
		insns.add(new LoadConst.Nil(dest));
		return l;
	}

	@Override
	public Literal transform(BooleanLiteral l) {
		Val dest = newVal();
		vals.push(dest);
		insns.add(new LoadConst.Bool(dest, l.value()));
		return l;
	}

	@Override
	public Literal transform(Numeral.IntegerNumeral l) {
		Val dest = newVal();
		vals.push(dest);
		insns.add(new LoadConst.Int(dest, l.value()));
		return l;
	}

	@Override
	public Literal transform(Numeral.FloatNumeral l) {
		Val dest = newVal();
		vals.push(dest);
		insns.add(new LoadConst.Flt(dest, l.value()));
		return l;
	}

	@Override
	public Literal transform(StringLiteral l) {
		Val dest = newVal();
		vals.push(dest);
		insns.add(new LoadConst.Str(dest, l.value()));
		return l;
	}

	private void and(Expr left, Expr right) {
		PhiVal dest = newPhiVal();
		Label l_false = insns.newLabel();
		Label l_done = insns.newLabel();

		left.accept(this);
		Val l = popVal();

		// TODO: line

		insns.addBranch(new Branch.Condition.Bool(l, false), l_false);

		right.accept(this);
		Val r = popVal();
		insns.add(new PhiStore(dest, r));
		insns.add(new Jmp(l_done));

		insns.add(l_false);
		insns.add(new PhiStore(dest, l));

		insns.add(l_done);
		vals.push(dest);
	}

	private void or(Expr left, Expr right) {
		PhiVal dest = newPhiVal();
		Label l_true = insns.newLabel();
		Label l_done = insns.newLabel();

		left.accept(this);
		Val l = popVal();

		// TODO: line

		insns.addBranch(new Branch.Condition.Bool(l, true), l_true);

		right.accept(this);
		Val r = popVal();
		insns.add(new PhiStore(dest, r));
		insns.add(new Jmp(l_done));

		insns.add(l_true);
		insns.add(new PhiStore(dest, l));

		insns.add(l_done);
		vals.push(dest);
	}

	private void eagerBinOp(Operator.Binary op, Expr left, Expr right, int line) {
		BinOp.Op bop = TranslationUtils.bop(op);
		boolean swap = false;

		if (bop == null) {
			bop = TranslationUtils.bop(op.swap());
			swap = true;
		}

		if (bop == null) {
			throw new UnsupportedOperationException("Binary operator not supported: " + op);
		}

		left.accept(this);
		Val l = popVal();
		right.accept(this);
		Val r = popVal();

		Val dest = newVal();
		vals.push(dest);

		insns.atLine(line);

		insns.add(new BinOp(bop, dest, swap ? r : l, swap ? l : r));
	}

	@Override
	public Expr transform(BinaryOperationExpr e) {
		source.enterExpr(e);
		try {
			return translateBinaryOperation(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateBinaryOperation(BinaryOperationExpr e) {
		switch (e.op()) {
			case AND: and(e.left(), e.right()); break;
			case OR: or(e.left(), e.right()); break;
			default: eagerBinOp(e.op(), e.left(), e.right(), errorLine(e)); break;
		}
		return e;
	}

	/**
	 * The line of an error of the operation, as in PUC-Lua: an arithmetic, bitwise or
	 * concatenation operator's line, for a chain of {@code ..} (one operation there) the line
	 * of its last operator; 0 for a comparison (the line of what is translated before it).
	 */
	private static int errorLine(BinaryOperationExpr e) {
		switch (e.op()) {
			case EQ: case NEQ: case LT: case LE: case GT: case GE:
				return 0;
			case CONCAT:
				BinaryOperationExpr last = e;
				while (last.right() instanceof BinaryOperationExpr
						&& ((BinaryOperationExpr) last.right()).op() == Operator.Binary.CONCAT) {
					last = (BinaryOperationExpr) last.right();
				}
				return last.line();
			default:
				return e.line();
		}
	}

	@Override
	public Expr transform(UnaryOperationExpr e) {
		source.enterExpr(e);
		try {
			return translateUnaryOperation(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateUnaryOperation(UnaryOperationExpr e) {
		e.arg().accept(this);

		Val arg = popVal();
		Val dest = newVal();
		vals.push(dest);

		insns.atLine(e.line());

		insns.add(new UnOp(Objects.requireNonNull(TranslationUtils.uop(e.op())), dest, arg));
		return e;
	}

	@Override
	public Expr transform(VarargsExpr e) {
		source.enterExpr(e);
		try {
			return translateVarargs(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateVarargs(VarargsExpr e) {
		insns.atLine(e.line());
		MultiVal mv = provider.newMultiVal();
		insns.add(new Vararg(mv));
		multis.push(mv);
		return e;
	}

	@Override
	public Expr transform(ParenExpr e) {
		source.enterExpr(e);
		try {
			return translateParen(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateParen(ParenExpr e) {
		e.multiExpr().accept(this);

		if (multis.isEmpty()) {
			throw new IllegalStateException("empty multival stack");
		}

		Val dest = newVal();
		MultiVal mv = multis.pop();
		insns.add(new MultiGet(dest, mv, 0));

		vals.push(dest);

//		Val dest = popVal();
//		vals.push(dest);

		return e;
	}

	private VList vlist(@Nullable Val prefix, List<Expr> exprs) {
		List<Val> as = new ArrayList<>();
		if (prefix != null) {
			as.add(prefix);
		}

		MultiVal multi = null;
		Iterator<Expr> it = exprs.iterator();
		while (it.hasNext()) {
			Expr e = it.next();
			e.accept(this);

			if (e instanceof MultiExpr && !it.hasNext() && onStack()) {
				// multi-value expression in tail position
				MultiVal mv = multis.pop();
				multis.clear();  // FIXME
				multi = mv;
			}
			else {
				// single value
				as.add(popVal());
			}
		}

		return new VList(Collections.unmodifiableList(as), multi);
	}

	private VList vlist(List<Expr> exprs) {
		return vlist(null, exprs);
	}

	private Call call(CallExpr.FunctionCallExpr e) {
		e.fn().accept(this);
		Val fn = popVal();
		VList vl = vlist(e.args());

		MultiVal result = provider.newMultiVal();
		return newCall(result, fn, vl, e.sourceInfo(), source.call(e));
	}

	/** The line of an error of the call, as in PUC-Lua: where the called expression starts. */
	private int callLine(CallExpr e) {
		SourceInfo start = parserPositions != null ? parserPositions.callStart(e.sourceInfo()) : null;
		return start != null ? start.line() : e.line();
	}

	// a call; with debug hooks, it knows where it starts (a frame that waits in it is there) and
	// where its arguments end (a stop after it is there).
	private Call newCall(MultiVal result, Val fn, VList args, @Nullable SourceInfo call, @Nullable Origin site) {
		SourceInfo start = positions != null ? positions.callStart(call) : null;
		SourceInfo end = positions != null ? positions.callEnd(call) : null;
		return new Call(result, fn, args, start != null ? start.line() : 0,
				start != null ? start.column() : column(call), site, end != null ? end.line() : 0,
				end != null ? end.column() : 0);
	}

	private Call call(CallExpr.MethodCallExpr e) {
		e.target().accept(this);
		Val obj = popVal();

		transform(StringLiteral.fromName(e.methodName()));
		Val method = popVal();

		Val fn = newVal();
		insns.add(new TabGet(fn, obj, method));

		VList vl = vlist(obj, e.args());

		MultiVal result = provider.newMultiVal();
		return newCall(result, fn, vl, e.sourceInfo(), source.call(e));
	}

	@Override
	public Expr transform(CallExpr.FunctionCallExpr e) {
		source.enterExpr(e);
		try {
			return translateFunctionCall(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateFunctionCall(CallExpr.FunctionCallExpr e) {
		Call c = call(e);
		insns.atLine(callLine(e));
		insns.add(c);
		multis.push(c.dest());
		return e;
	}

	@Override
	public Expr transform(CallExpr.MethodCallExpr e) {
		source.enterExpr(e);
		try {
			return translateMethodCall(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateMethodCall(CallExpr.MethodCallExpr e) {
		Call c = call(e);
		insns.atLine(callLine(e));
		insns.add(c);
		multis.push(c.dest());
		return e;
	}

	private FunctionId nestedFunc(FunctionVarInfo fi, int idx, FunctionDefExpr e) {
		IRTranslatorTransformer visitor = new IRTranslatorTransformer(moduleBuilder, id.child(idx),
				parserPositions, positions != null, source.ofNested(e));
		visitor.addParamsAndUpvals(fi);
		visitor.mainBlock(e.block());
		IRFunc result = visitor.result();
		moduleBuilder.add(result);
		return result.id();
	}

	@Override
	public Expr transform(FunctionDefExpr e) {
		source.enterExpr(e);
		try {
			return translateFunctionDef(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateFunctionDef(FunctionDefExpr e) {
		FunctionVarInfo info = TranslationUtils.funcVarInfo(e);

		FunctionId id = nestedFunc(info, nextNestedFnIdx++, e);

		Val dest = newVal();
		source.closure(dest, e);

		List<AbstractVar> args = new ArrayList<>();
		for (Variable.Ref uv : info.upvalues()) {
//			// FIXME
//			uvs.add(var(uv.var()));

			if (uvs.containsKey(uv)) {
				// it's an upvalue
				args.add(uvs.get(uv));
			}
			else if (vars.containsKey(uv.var())) {
				// it's a variable
				args.add(vars.get(uv.var()));
			}
			else {
				throw new IllegalStateException("Illegal upvalue: " + uv);
			}
		}

		insns.atLine(e.line());
		insns.add(new Closure(dest, id, Collections.unmodifiableList(args)));

		vals.push(dest);
		return e;
	}

	@Override
	public Expr transform(TableConstructorExpr e) {
		source.enterExpr(e);
		try {
			return translateTableConstructor(e);
		}
		finally {
			source.leaveExpr();
		}
	}

	private Expr translateTableConstructor(TableConstructorExpr e) {
		int array = 0;
		int hash = 0;

		Val dest = newVal();
		source.table(dest, e);

		TableConstructorExpr.FieldInitialiser last = null;
		for (TableConstructorExpr.FieldInitialiser fi : e.fields()) {
			if (fi.key() == null) {
				array += 1;
			}
			else {
				hash += 1;
			}
			last = fi;
		}
		if (last != null && last.key() == null && last.value() instanceof MultiExpr) {
			// the values of a multi-value expression at the end are not counted
			array -= 1;
		}

//		vals.push(dest);
		insns.atLine(e.line());
		insns.add(new TabNew(dest, constructorSize(array), constructorSize(hash)));

		// As in PUC-Lua, the fields are evaluated in order: keyed fields are stored at once,
		// positional ones in groups of FIELDS_PER_FLUSH when the next field starts, and at the end.
		// A positional field that no keyed field follows before its group is stored is stored at once.

		List<TableConstructorExpr.FieldInitialiser> fields = e.fields();
		boolean[] waiting = waitingListFields(fields);

		List<TabRawSetInt> pending = new ArrayList<>();
		int count = 0;
		int i = 1;
		for (int j = 0; j < fields.size(); j++) {
			TableConstructorExpr.FieldInitialiser fi = fields.get(j);

			if (count == FIELDS_PER_FLUSH) {
				storeListFields(pending);
				count = 0;
			}

			if (fi.key() != null) {
				fi.key().accept(this);
				Val k = popVal();

				fi.value().accept(this);
				Val v = popVal();

				insns.add(new TabRawSet(dest, k, v));
			}
			else {
				Expr ve = fi.value();
				ve.accept(this);

				if (ve instanceof MultiExpr && j == fields.size() - 1 && onStack()) {
					// appending stack contents
					MultiVal mv = multis.pop();
					storeListFields(pending);
					insns.add(new TabRawAppendMulti(dest, i, mv));
				}
				else {
					// single value
					TabRawSetInt store = new TabRawSetInt(dest, i++, popVal());
					if (waiting[j]) {
						pending.add(store);
					}
					else {
						insns.add(store);
					}
					count++;
				}
			}
		}

		storeListFields(pending);

		vals.push(dest);

		return e;
	}

	// the size a table constructor in PUC-Lua reserves for n fields: n rounded up to a
	// "floating point byte" (eeeeexxx: (1xxx) * 2^(eeeee - 1))
	private static int constructorSize(int n) {
		if (n < 8) {
			return n;
		}
		int e = 0;
		while (n >= (8 << 4)) {
			n = (n + 0xf) >> 4;
			e += 4;
		}
		while (n >= (8 << 1)) {
			n = (n + 1) >> 1;
			e++;
		}
		return n << e;
	}

	// for each positional field, whether a keyed field comes after it before its group is stored
	private static boolean[] waitingListFields(List<TableConstructorExpr.FieldInitialiser> fields) {
		boolean[] waiting = new boolean[fields.size()];
		int count = 0;
		int first = -1;
		for (int j = 0; j < fields.size(); j++) {
			if (count == FIELDS_PER_FLUSH) {
				count = 0;
				first = -1;
			}
			if (fields.get(j).key() == null) {
				if (first < 0) {
					first = j;
				}
				count++;
			}
			else if (first >= 0) {
				Arrays.fill(waiting, first, j, true);
				first = -1;
			}
		}
		return waiting;
	}

	private void storeListFields(List<TabRawSetInt> stores) {
		for (TabRawSetInt store : stores) {
			insns.add(store);
		}
		stores.clear();
	}

	private void nestedBlock(Block b) {
		nestedBlock(b, FunctionSourceBuilder.endOf(b));
	}

	private void nestedBlock(Block b, Position end) {
		int mark = scopeMark();
		Position outerEnd = source.blockEnd();
		source.setBlockEnd(end);
		blockStatements(b, mark, true);
		source.setBlockEnd(outerEnd);
		endScope(mark);
	}

	/**
	 * Translates the statements of a block. If {@code localsEndBeforeTrailingLabels}, the locals
	 * declared since {@code mark} go out of scope after the block's last statement that is not a
	 * label or goto, as in {@code LabelResolutionTransformer}: a goto may jump to a label at the
	 * end of a block past a local, which is then not in scope at that label. A block that ends
	 * with a return statement has no such labels: its locals are in scope there.
	 */
	private void blockStatements(Block b, int mark, boolean localsEndBeforeTrailingLabels) {
		Statement localScopeEnd = null;
		if (localsEndBeforeTrailingLabels && b.returnStatement() == null) {
			for (BodyStatement bs : b.statements()) {
				if (!(bs instanceof LabelStatement || bs instanceof GotoStatement)) {
					localScopeEnd = bs;
				}
			}
		}
		for (BodyStatement bs : b.statements()) {
			FunctionSourceBuilder.StatementContext outer = source.statement();
			startStatement(bs, bs.sourceInfo());
			bs.accept(this);
			leaveStatement(outer);
			insns.keepScope();
			if (bs == localScopeEnd) {
				endScope(mark);
			}
		}
		if (b.returnStatement() != null) {
			FunctionSourceBuilder.StatementContext outer = source.statement();
			startStatement(b.returnStatement(), b.returnStatement().sourceInfo());
			b.returnStatement().accept(this);
			leaveStatement(outer);
		}
		else if (positions != null && b.end() != null) {
			// the end of the block: where a debugger moves a frame whose statement is gone and
			// no statement of the block follows (a loop goes on with its next round)
			insns.atBlockEnd(b.end().line(), b.end().column());
		}
	}

	@Override
	public BodyStatement transform(DoStatement node) {
		nestedBlock(node.block());
		return node;
	}

	private void mainBlock(Block b) {
		nestedBlock(b, Position.END);
		if (b.returnStatement() == null) {
			if (positions != null) {
				// the end of the function: where a debugger moves a frame whose statement is gone
				// and no statement follows
				insns.setBlockAnchor(null);
				insns.atFunctionEnd();
			}
			insns.add(new Ret(vlist(Collections.<Expr>emptyList())));
		}
	}

	private void addParamsAndUpvals(FunctionVarInfo fi) {
		declared(fi.params(), source.parameters());
		for (Variable v : fi.params()) {
			Var w = var(v);
			params.add(w);
			declare(w);
		}

		vararg = fi.isVararg();
		keptUpvalues = fi.keptUpvalues();

		for (Variable.Ref uv : fi.upvalues()) {
			UpVar u = upVar(uv);  // FIXME: is this correct?
			upvals.add(u);
		}
	}

	@Override
	public Chunk transform(Chunk chunk) {
		addParamsAndUpvals(TranslationUtils.funcVarInfo(chunk));
		mainBlock(chunk.block());
		moduleBuilder.add(result());
		return chunk;
	}

	@Override
	public ReturnStatement transform(ReturnStatement node) {
		if (node.exprs().size() == 1 && node.exprs().get(0) instanceof CallExpr) {
			// tail call

			CallExpr ce = (CallExpr) node.exprs().get(0);

			final Call c;
			if (ce instanceof CallExpr.FunctionCallExpr) {
				c = call((CallExpr.FunctionCallExpr) ce);
			}
			else if (ce instanceof CallExpr.MethodCallExpr) {
				c = call((CallExpr.MethodCallExpr) ce);
			}
			else {
				throw new IllegalStateException("Illegal call expression: " + ce);
			}

			insns.atLine(callLine(ce));
			insns.add(new TCall(c.fn(), c.args(), c.line(), c.column(), c.site()));
		}
		else {
			VList args = vlist(node.exprs());
			insns.atLine(node.line());
			insns.keepScope();
			insns.add(new Ret(args));
		}

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(AssignStatement node) {
		List<Val> ts = new ArrayList<>();
		source.nameFunctions(node.vars(), node.exprs());
		source.declareAssigned(node);

		// the tables and keys of all targets come first, as in Lua: a store doesn't change them
		// (in "a, a[1] = x, y", a[1] is in the table a refers to before the assignment)
		List<Val> objs = new ArrayList<>();
		List<Val> keys = new ArrayList<>();
		for (LValueExpr lv : node.vars()) {
			if (lv instanceof IndexExpr) {
				IndexExpr ie = (IndexExpr) lv;
				source.enterExpr(ie);
				try {
					ie.object().accept(this);
					objs.add(popVal());
					ie.key().accept(this);
					keys.add(popVal());
				}
				finally {
					source.leaveExpr();
				}
			}
			else {
				objs.add(null);
				keys.add(null);
			}
		}

		Iterator<Expr> eit = node.exprs().iterator();
		while (eit.hasNext()) {
			Expr e = eit.next();
			e.accept(this);

			if (e instanceof MultiExpr && !eit.hasNext() && onStack()) {
				// multiple values at tail position
				// -> ignore for now, will be handled below
			}
			else {
				ts.add(popVal());
			}
		}

		Iterator<Val> it = ts.iterator();

		vals.clear();  // FIXME: needed?

		// take all values before the first store: a store may call a function (a __newindex
		// metamethod, or a call in the target expression), which overwrites the multiple values
		List<Val> srcs = new ArrayList<>();
		int i = 0;
		for (int j = 0; j < node.vars().size(); j++) {
			final Val src;
			if (it.hasNext()) {
				src = it.next();
			}
			else {
				src = newVal();
				if (onStack()) {
					insns.add(new MultiGet(src, multis.peek(), i++));
				}
				else {
					insns.add(new LoadConst.Nil(src));
				}
			}
			srcs.add(src);
		}

		// the stores, from the last target to the first, at the line of the last value: as in Lua,
		// where they follow the whole list of values
		insns.atLine(node.exprs().get(node.exprs().size() - 1).line());
		for (int k = node.vars().size() - 1; k >= 0; k--) {
			LValueExpr lv = node.vars().get(k);
			if (lv instanceof IndexExpr) {
				insns.add(new TabSet(objs.get(k), keys.get(k), srcs.get(k)));
			}
			else {
				vals.push(srcs.get(k));
				assigning = true;
				lv.accept(this);
				assigning = false;
			}
		}

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(LocalDeclStatement node) {
		List<Val> ts = new ArrayList<>();
		declared(TranslationUtils.varMapping(node).vars(), source.names(node.sourceInfo()));
		source.declareLocals(TranslationUtils.varMapping(node).vars(), node);
		List<VarExpr> targets = new ArrayList<>();
		for (Name n : node.names()) {
			targets.add(new VarExpr(Attributes.empty(), n));
		}
		source.nameFunctions(targets, node.initialisers());

		Iterator<Expr> eit = node.initialisers().iterator();
		while (eit.hasNext()) {
			Expr e = eit.next();
			e.accept(this);

			if (e instanceof MultiExpr && !eit.hasNext() && onStack()) {
				// multiple values at tail position
				// -> ignore for now, will be handled below
			}
			else {
				ts.add(popVal());
			}
		}

		Iterator<Val> it = ts.iterator();

		int i = 0;
		List<Var> declared = new ArrayList<>();
		for (Variable w : TranslationUtils.varMapping(node).vars()) {
			Var v = var(w);
			declared.add(v);

			final Val src;
			if (it.hasNext()) {
				src = it.next();
			}
			else {
				src = newVal();
				if (onStack()) {
					insns.add(new MultiGet(src, multis.peek(), i++));
				}
				else {
					insns.add(new LoadConst.Nil(src));
				}
			}

			insns.add(new VarInit(v, src));
		}
		for (Var v : declared) {
			declare(v);
		}

		endStatement();
		return node;
	}

	private void condBlock(ConditionalBlock cb, @Nullable Label l_else, Label l_done) {
		Objects.requireNonNull(l_done);

		insns.atLine(cb.condition().line());

		cb.condition().accept(this);
		Val c = popVal();

		insns.addBranch(new Branch.Condition.Bool(c, false), l_else != null ? l_else : l_done);
		nestedBlock(cb.block());

		if (l_else != null && insns.isInBlock()) {
			insns.add(new Jmp(l_done));
		}
	}

	private @Nullable Label nextLabel(Iterator<Label> ls) {
		return ls.hasNext() ? ls.next() : null;
	}

	@Override
	public BodyStatement transform(IfStatement node) {
		Label l_done = insns.newLabel();

		List<Label> nexts = new ArrayList<>();
		for (int i = 0; i < node.elifs().size(); i++) {
			nexts.add(insns.newLabel());
		}
		if (node.elseBlock() != null) {
			nexts.add(insns.newLabel());
		}

		Iterator<Label> ls = nexts.iterator();

		Label l_next = nextLabel(ls);
		condBlock(node.main(), l_next, l_done);
		for (ConditionalBlock cb : node.elifs()) {
			assert (l_next != null);
			insns.add(l_next);
			l_next = nextLabel(ls);

			condBlock(cb, l_next, l_done);
		}

		if (node.elseBlock() != null) {
			assert (l_next != null);
			insns.add(l_next);
			nestedBlock(node.elseBlock());
		}

		insns.add(l_done);

		endStatement();
		return node;
	}

	private Val toNumber(Val addr, String desc, boolean floatOfString) {
		Val t = newVal();
		insns.add(new ToNumber(t, addr, desc, floatOfString));
		return t;
	}

	private Val loadConst(int i) {
		Val t = newVal();
		insns.add(new LoadConst.Int(t, i));
		return t;
	}

	@Override
	public BodyStatement transform(NumericForStatement node) {
		Label l_top = insns.newLabel();
		Label l_done = insns.newLabel();

		insns.atLine(node.line());
		// TODO: any more lines to insert?

		// Note: we coerce parameters to numbers in the same order as in PUC Lua to get
		// the same error reporting. As in PUC Lua, the loop counts with integers only if
		// the initial value and the step are integers: a string there gives a float.

		node.limit().accept(this);
		Val t_limit = toNumber(popVal(), "'for' limit", false);

		final Val t_step;
		if (node.step() != null) {
			node.step().accept(this);
			t_step = toNumber(popVal(), "'for' step", true);
		}
		else {
			t_step = loadConst(1);
		}

		node.init().accept(this);
		Val t_var0 = toNumber(popVal(), "'for' initial value", true);

		// as in PUC Lua, an integer loop whose limit lies beyond the integers behind it
		// starts at zero
		Val t_start = newVal();
		insns.add(new NumLoopStart(t_start, t_var0, t_limit, t_step));

		// var = var - step
		Val t_var1 = newVal();
		insns.add(new BinOp(BinOp.Op.SUB, t_var1, t_start, t_step));

		Var v_var = provider.newVar();  // the hidden loop counter
		insns.add(new VarInit(v_var, t_var1));

		// a debugger carries the loop's hidden state over to the same loop
		source.loopState(t_limit, "limit");
		source.loopState(t_step, "step");
		source.loopState(v_var, "var");
		declared(TranslationUtils.varMapping(node).vars(), source.names(node.sourceInfo()));

		loopHead(l_top);

		Val t_var2 = newVal();
		insns.add(new VarLoad(t_var2, v_var));

		Val t_var3 = newVal();
		insns.add(new BinOp(BinOp.Op.ADD, t_var3, t_var2, t_step));

		// check end-condition (as in PUC Lua: see Dispatch.continue_loop)
		insns.addBranch(new Branch.Condition.NumLoopEnd(t_var3, t_limit, t_step), l_done);

		insns.add(new VarStore(v_var, t_var3));

		VarMapping vm = TranslationUtils.varMapping(node);
		Var v_v = var(vm.get());
		insns.add(new VarInit(v_v, t_var3));

		int mark = scopeMark();
		declare(v_v);
		breakLabels.push(l_done);
		nestedBlock(node.block());
		breakLabels.pop();
		endScope(mark);

		insns.add(new Jmp(l_top));

		insns.add(l_done);

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(GenericForStatement node) {
		Label l_top = insns.newLabel();
		Label l_done = insns.newLabel();

		insns.atLine(node.line());
		// TODO: any more lines to insert?

		VarMapping vm = TranslationUtils.varMapping(node);

		Val t_f = newVal();
		Val t_s = newVal();
		Val t_var0 = newVal();

		Var v_var = provider.newVar();  // FIXME

		// local f, s, var = explist
		{
			int i = 0;
			Iterator<Expr> eit = node.exprs().iterator();
			while (eit.hasNext()) {
				Expr e = eit.next();
				e.accept(this);

				if (e instanceof MultiExpr && !eit.hasNext() && onStack()) {
					// multiple values at tail position
					// -> ignore, will be dealt with below
				}
				else {
					// single value
					switch (i) {
						case 0: t_f = popVal(); break;
						case 1: t_s = popVal(); break;
						case 2: t_var0 = popVal(); break;
						default: popVal(); break;  // discard result
					}
					i += 1;
				}

			}

			if (onStack()) {
				// fill in the rest from the stack, whose first value is at position i;
				// note that the cases fall through
				MultiVal mv = multis.pop();
				switch (i) {
					case 0: insns.add(new MultiGet(t_f, mv, 0 - i));
					case 1: insns.add(new MultiGet(t_s, mv, 1 - i));
					case 2: insns.add(new MultiGet(t_var0, mv, 2 - i));
					default:
				}
			}
			else {
				// pad with nils if necessary; note that the cases fall through
				switch (i) {
					case 0: insns.add(new LoadConst.Nil(t_f));
					case 1: insns.add(new LoadConst.Nil(t_s));
					case 2: insns.add(new LoadConst.Nil(t_var0));
					default:
				}
			}

			multis.clear();  // FIXME
//			onStack = false;

			insns.add(new VarInit(v_var, t_var0));
		}

		// a debugger carries the loop's hidden state over to the same loop
		source.loopState(t_f, "f");
		source.loopState(t_s, "s");
		source.loopState(v_var, "ctl");
		declared(vm.vars(), source.names(node.sourceInfo()));

		loopHead(l_top);

		Val t_var1 = newVal();
		insns.add(new VarLoad(t_var1, v_var));

		List<Val> ts = new ArrayList<>();
		ts.add(t_s);
		ts.add(t_var1);
		MultiVal mv = provider.newMultiVal();
		insns.add(new Call(mv, t_f, new VList(Collections.unmodifiableList(ts), null),
				column(source.statementStart()), source.iteratorCall()));

		for (int i = 0; i < node.names().size(); i++) {
			Var v = var(vm.get(i));
			Val t = newVal();
			insns.add(new MultiGet(t, mv, i));
			insns.add(new VarInit(v, t));
		}

		Val t_v1 = newVal();
		insns.add(new VarLoad(t_v1, var(vm.get(0))));

		insns.addBranch(new Branch.Condition.Nil(t_v1), l_done);

		insns.add(new VarStore(v_var, t_v1));

		int mark = scopeMark();
		for (int i = 0; i < node.names().size(); i++) {
			declare(var(vm.get(i)));
		}
		breakLabels.push(l_done);
		nestedBlock(node.block());
		breakLabels.pop();
		endScope(mark);

		insns.add(new Jmp(l_top));

		insns.add(l_done);

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(WhileStatement node) {
		Label l_test = insns.newLabel();
		Label l_done = insns.newLabel();

		insns.atLine(node.line());
		// TODO: any more lines to insert?

		loopHead(l_test);
		node.condition().accept(this);
		Val c = popVal();
		insns.addBranch(new Branch.Condition.Bool(c, false), l_done);

		breakLabels.push(l_done);
		nestedBlock(node.block());
		breakLabels.pop();

		insns.add(new Jmp(l_test));

		insns.add(l_done);

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(RepeatUntilStatement node) {
		Label l_body = insns.newLabel();
		Label l_done = insns.newLabel();

		insns.atLine(node.line());
		// TODO: any more lines to insert?

		loopHead(l_body);
		int mark = scopeMark();
		breakLabels.push(l_done);
		// the condition sees the locals of the block
		Position outerEnd = source.blockEnd();
		source.setBlockEnd(FunctionSourceBuilder.endOf(node.block()));
		blockStatements(node.block(), mark, false);
		source.setBlockEnd(outerEnd);
		breakLabels.pop();

		node.condition().accept(this);
		Val c = popVal();
		insns.addBranch(new Branch.Condition.Bool(c, true), l_done);
		endScope(mark);

		insns.add(new Jmp(l_body));

		insns.add(l_done);

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(LabelStatement node) {
		ResolvedLabel rl = TranslationUtils.resolvedLabel(node);

		insns.add(userLabel(rl));
		insns.atLine(node.line());

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(GotoStatement node) {
		ResolvedLabel rl = TranslationUtils.resolvedLabel(node);

		insns.atLine(node.line());
		insns.add(new Jmp(userLabel(rl)));

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(BreakStatement node) {
		insns.atLine(node.line());

		if (breakLabels.isEmpty()) {
			throw new NameResolutionException("<break> at line " + node.line() + " not inside a loop", node.line());
		}
		else {
			Label l = breakLabels.peek();
			insns.add(new Jmp(l));
		}

		endStatement();
		return node;
	}

	@Override
	public BodyStatement transform(CallStatement node) {
		insns.atLine(node.line());

		node.callExpr().accept(this);

		// results are discarded

		endStatement();
		return node;
	}

}
