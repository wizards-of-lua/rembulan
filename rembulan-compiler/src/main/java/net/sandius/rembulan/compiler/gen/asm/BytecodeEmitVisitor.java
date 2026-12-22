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

package net.sandius.rembulan.compiler.gen.asm;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerSettings;
import net.sandius.rembulan.compiler.FunctionId;
import net.sandius.rembulan.compiler.FunctionSource;
import net.sandius.rembulan.compiler.analysis.SlotAllocInfo;
import net.sandius.rembulan.compiler.analysis.TypeInfo;
import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import net.sandius.rembulan.compiler.gen.asm.helpers.BoxedPrimitivesMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.ConversionMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.DispatchMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.ExecutionContextMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.ReturnBufferMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.TableMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.VariableMethods;
import net.sandius.rembulan.compiler.ir.*;
import net.sandius.rembulan.runtime.DebugHooks;
import net.sandius.rembulan.runtime.DebugInfo;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.LocalInfo;
import net.sandius.rembulan.runtime.Origin;
import net.sandius.rembulan.runtime.Position;
import net.sandius.rembulan.runtime.ReturnBuffer;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import static net.sandius.rembulan.compiler.gen.asm.helpers.DispatchMethods.*;
import static org.objectweb.asm.Opcodes.*;

class BytecodeEmitVisitor extends CodeVisitor {

	private final ASMBytecodeEmitter context;
	private final RunMethod runMethod;

	private final SlotAllocInfo slots;
	private final TypeInfo types;

	private final int segmentIdx;
	private final RunMethod.LabelResolver resolver;

	final Map<Object, LabelNode> labels;
	private final ArrayList<LabelNode> resumptionPoints;

	private final InsnList il;
	private final List<LocalVariableNode> locals;

	private final CachedConstants constants;

	/** The line of the code emitted last, for the debug info of the resumption points. */
	private int currentLine;
	/** The IR node being emitted, for the debug info of the resumption points. */
	private @Nullable IRNode currentNode;
	/**
	 * Code compiled with debug hooks: the anchor of the block being emitted (that of its first
	 * line with one), for a pause at its start (CPU accounting); or {@code null}.
	 */
	private @Nullable Origin blockAnchor;
	/**
	 * Code compiled with debug hooks: the position of the statement being emitted, or the end of
	 * the function.
	 */
	private Position statement = Position.UNKNOWN;

	// with debug hooks: where the code stops at an error, by the anchor of the statement or loop
	// head; the same in the order they were made; per place, the start of its statement, where
	// it runs again
	private final Map<Origin, ResumptionPoint> errorPlaces;
	private final List<ResumptionPoint> errorPlaceList;
	private final Map<ResumptionPoint, LabelNode> errorRetries;
	// the code emitted so far, in ranges with the error place of their statement; the place of
	// the code being emitted and where its range starts
	private final List<ErrorRange> errorRanges;
	private @Nullable ResumptionPoint errorPlace;
	private @Nullable LabelNode errorRangeStart;

	private static final class ErrorRange {
		final LabelNode start;
		final LabelNode end;
		final ResumptionPoint place;

		ErrorRange(LabelNode start, LabelNode end, ResumptionPoint place) {
			this.start = start;
			this.end = end;
			this.place = place;
		}
	}

	@Override
	public void visit(BasicBlock block) {
		// a pause at the start of the block (CPU accounting) is in the block's line
		for (IRNode n : block.body()) {
			if (n instanceof Line) {
				currentLine = ((Line) n).lineNumber();
				break;
			}
		}
		blockAnchor = null;
		for (IRNode n : block.body()) {
			if (n instanceof Line && ((Line) n).anchor() != null) {
				blockAnchor = ((Line) n).anchor();
				statement = blockAnchor.position();
				break;
			}
		}
		visit(block.label());
		for (IRNode n : block.body()) {
			currentNode = n;
			n.accept(this);
		}
		currentNode = block.end();
		block.end().accept(this);
		currentNode = null;
	}

	public BytecodeEmitVisitor(
			ASMBytecodeEmitter context,
			RunMethod runMethod,
			SlotAllocInfo slots,
			TypeInfo types,
			CachedConstants constants,
			int segmentIdx,
			RunMethod.LabelResolver resolver) {

		this.context = Objects.requireNonNull(context);
		this.runMethod = Objects.requireNonNull(runMethod);
		this.slots = Objects.requireNonNull(slots);
		this.types = Objects.requireNonNull(types);

		this.segmentIdx = segmentIdx;
		this.resolver = Objects.requireNonNull(resolver);

		this.labels = new HashMap<>();
		this.resumptionPoints = new ArrayList<>();
		this.errorPlaces = new HashMap<>();
		this.errorPlaceList = new ArrayList<>();
		this.errorRetries = new HashMap<>();
		this.errorRanges = new ArrayList<>();

		this.il = new InsnList();
		this.locals = new ArrayList<>();

		this.constants = Objects.requireNonNull(constants);
	}

	private boolean isSub() {
		return segmentIdx >= 0;
	}

	public InsnList instructions() {
		return il;
	}

	public List<LocalVariableNode> locals() {
		return locals;
	}

	protected int slot(AbstractVal v) {
		return runMethod.slotOffset() + slots.slotOf(v);
	}

	protected int slot(Var v) {
		return runMethod.slotOffset() + slots.slotOf(v);
	}

	protected int nextLocalVariableIndex() {
		return runMethod.slotOffset() + slots.numSlots();
	}

	private LabelNode l(Object o) {
		LabelNode l = labels.get(o);

		if (l != null) {
			return l;
		}
		else {
			LabelNode nl = new LabelNode();
			labels.put(o, nl);
			return nl;
		}
	}

	static InsnList newByteString(ByteString value) {
		InsnList il = new InsnList();
		il.add(new LdcInsnNode(value.toRawString()));
		il.add(new MethodInsnNode(INVOKESTATIC,
				Type.getInternalName(ByteString.class),
				"fromRaw",
				Type.getMethodDescriptor(
						Type.getType(ByteString.class),
						Type.getType(String.class)),
				false));
		return il;
	}

	private InsnList loadCachedConst(Object constValue) {
		return constants.accessInsns(constValue);
	}

	/**
	 * Whether the code takes the constant {@code value} from the cached constants: with const
	 * caching, and without it where the class file can't hold it in the code.
	 */
	private boolean loadsCachedConst(Object value) {
		return context.compilerSettings.constCaching() || !constants.loadsInline(value);
	}

	public AbstractInsnNode loadExecutionContext() {
		return new VarInsnNode(ALOAD, runMethod.LV_CONTEXT);
	}

	static AbstractInsnNode loadReturnBuffer() {
		return new MethodInsnNode(
				INVOKEINTERFACE,
				Type.getInternalName(ExecutionContext.class),
				"getReturnBuffer",
				Type.getMethodDescriptor(
						Type.getType(ReturnBuffer.class)),
				true);
	}

	public InsnList retrieve_0() {
		InsnList il = new InsnList();

		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		il.add(ReturnBufferMethods.get(0));

		return il;
	}

	public InsnList loadUpvalueRef(UpVar uv) {
		InsnList il = new InsnList();

		il.add(new VarInsnNode(ALOAD, 0));
		il.add(new FieldInsnNode(
				GETFIELD,
				context.thisClassType().getInternalName(),
				context.getUpvalueFieldName(uv),
				Type.getDescriptor(Variable.class)));

		return il;
	}

	private InsnList saveState(int state) {
		InsnList il = new InsnList();
		il.add(ASMUtils.loadInt(state));
		il.add(new VarInsnNode(ISTORE, runMethod.LV_RESUME));
		return il;
	}

	public void visitBlocks(List<BasicBlock> blocks) {
		Iterator<BasicBlock> it = blocks.iterator();
		while (it.hasNext()) {
			BasicBlock b = it.next();
			visit(b);
		}
	}

	class ResumptionPoint {

		public final int index;

		private ResumptionPoint(int index) {
			this.index = index;
		}

		public LabelNode label() {
			return l(this);
		}

		public int state() {
			return !isSub()
					? index + 1
					: runMethod.resumptionStateIdx(segmentIdx, index + 1);
		}

		public InsnList save() {
			return saveState(state());
		}

		public InsnList resume() {
			InsnList il = new InsnList();

			il.add(label());
			il.add(ASMUtils.frameSame());

			return il;
		}
	}

	/**
	 * A new resumption point with its line; with debug hooks, its debug info.
	 *
	 * @param kind  the kind of place
	 * @param column  the column of the statement or call, or 0
	 * @param anchor  which statement, loop, call or operation it is, or {@code null}
	 * @param after  {@code true} if the place is after the current node (the registers live
	 *               after it, but its result), else before it
	 */
	protected ResumptionPoint newResumptionPoint(DebugInfo.Kind kind, int column, @Nullable Origin anchor,
			boolean after) {
		return newResumptionPoint(kind, currentLine, column, anchor, after);
	}

	/** Like {@link #newResumptionPoint(DebugInfo.Kind, int, Origin, boolean)}, in another line. */
	private ResumptionPoint newResumptionPoint(DebugInfo.Kind kind, int line, int column,
			@Nullable Origin anchor, boolean after) {
		int idx = resumptionPoints.size();
		ResumptionPoint rp = new ResumptionPoint(idx);
		resumptionPoints.add(rp.label());
		context.debugInfo().resumptionLine(rp.state(), line);
		if (context.compilerSettings.debugHooks()) {
			context.debugInfo().resumptionPoint(rp.state(), line, column, kind, anchor,
					statement, registers(currentNode, after));
		}
		return rp;
	}

	// the registers in use at the node (before it, or after it without its result), for the debug
	// info: what each holds, by its index in the saved state (DefaultSavedState.registers(): the
	// varargs first, if any). With debug hooks, a local holds its value to the end of its scope
	// (Line.inScope()). Empty for a node without liveness info (code added when a large function
	// is split).
	private List<DebugInfo.Register> registers(@Nullable IRNode node, boolean after) {
		List<DebugInfo.Register> result = new ArrayList<>();
		if (node == null || !context.liveness().has(node)) {
			return result;
		}
		Set<Object> defined = new HashSet<>();
		if (after) {
			if (node instanceof BinOp) defined.add(((BinOp) node).dest());
			if (node instanceof UnOp) defined.add(((UnOp) node).dest());
			if (node instanceof TabGet) defined.add(((TabGet) node).dest());
		}
		List<Var> vars = new ArrayList<>();
		for (Var v : after ? context.liveness().liveOutVars(node) : context.liveness().liveInVars(node)) {
			vars.add(v);
		}
		Collections.sort(vars, new Comparator<Var>() {
			@Override
			public int compare(Var a, Var b) {
				return Integer.compare(a.idx(), b.idx());
			}
		});
		int offset = context.isVararg() ? 1 : 0;
		FunctionSource source = context.fn.source();
		TreeMap<Integer, DebugInfo.Register> others = new TreeMap<>();
		for (Var v : vars) {
			int index = offset + slots.slotOf(v);
			if (v.name() != null) {
				result.add(new DebugInfo.Register(index, new LocalInfo(v.name(), source.positionOf(v)),
						types.isReified(v)));
			}
			else {
				others.put(index, new DebugInfo.Register(index, source.originOf(v)));
			}
		}
		for (AbstractVal v : after ? context.liveness().liveOutVals(node) : context.liveness().liveInVals(node)) {
			if (!defined.contains(v)) {
				int index = offset + slots.slotOf(v);
				others.put(index, new DebugInfo.Register(index, source.originOf(v)));
			}
		}
		result.addAll(others.values());
		return result;
	}

	public boolean isResumable() {
		return isSub() || resumptionPoints.size() > 0;
	}

	public List<LabelNode> resumptionLabels() {
		return resumptionPoints;
	}

	private InsnList _return() {
		InsnList il = new InsnList();
		if (!isSub()) {
			il.add(new InsnNode(RETURN));
		}
		else {
			il.add(new InsnNode(ACONST_NULL));
			il.add(new InsnNode(ARETURN));
		}
		return il;
	}

	private InsnList _nonLocalGoto(Label label) {
		InsnList il = new InsnList();
		int st = resolver.labelStateIndex(label);
		il.add(saveState(st));
		il.add(runMethod.createSnapshot());
		il.add(new InsnNode(ARETURN));
		return il;
	}

	private InsnList _goto(Label label) {
		InsnList il = new InsnList();
		if (!isSub() || resolver.isLocalLabel(label)) {
			il.add(new JumpInsnNode(GOTO, l(label)));
		}
		else {
			il.add(_nonLocalGoto(label));
		}
		return il;
	}

	private InsnList _next(Label label) {
		InsnList il = new InsnList();
		if (!isSub() || resolver.isLocalLabel(label)) {
			// no-op
		}
		else {
			il.add(_nonLocalGoto(label));
		}
		return il;
	}

	@Override
	public void visit(PhiStore node) {
		il.add(new VarInsnNode(ALOAD, slot(node.src())));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(PhiLoad node) {
		il.add(new VarInsnNode(ALOAD, slot(node.src())));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(VarInit node) {
		if (types.isReified(node.var())) {
			il.add(new TypeInsnNode(NEW, Type.getInternalName(Variable.class)));
			il.add(new InsnNode(DUP));
			il.add(new VarInsnNode(ALOAD, slot(node.src())));
			il.add(VariableMethods.constructor());
			il.add(new VarInsnNode(ASTORE, slot(node.var())));
		}
		else {
			il.add(new VarInsnNode(ALOAD, slot(node.src())));
			il.add(new VarInsnNode(ASTORE, slot(node.var())));
		}
	}

	@Override
	public void visit(VarStore node) {
		if (types.isReified(node.var())) {
			il.add(new VarInsnNode(ALOAD, slot(node.var())));
			il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Variable.class)));
			il.add(new VarInsnNode(ALOAD, slot(node.src())));
			il.add(VariableMethods.set());
		}
		else {
			il.add(new VarInsnNode(ALOAD, slot(node.src())));
			il.add(new VarInsnNode(ASTORE, slot(node.var())));
		}
	}

	@Override
	public void visit(VarLoad node) {
		if (types.isReified(node.var())) {
			il.add(new VarInsnNode(ALOAD, slot(node.var())));
			il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Variable.class)));
			il.add(VariableMethods.get());
		}
		else {
			il.add(new VarInsnNode(ALOAD, slot(node.var())));
		}
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(UpLoad node) {
		il.add(loadUpvalueRef(node.upval()));
		il.add(VariableMethods.get());
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(UpStore node) {
		il.add(loadUpvalueRef(node.upval()));
		il.add(new VarInsnNode(ALOAD, slot(node.src())));
		il.add(VariableMethods.set());
	}

	@Override
	public void visit(LoadConst.Nil node) {
		il.add(new InsnNode(ACONST_NULL));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(LoadConst.Bool node) {
		il.add(BoxedPrimitivesMethods.loadBoxedBoolean(node.value()));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(LoadConst.Int node) {
		if (loadsCachedConst(node.value())) {
			il.add(loadCachedConst(node.value()));
		}
		else {
			il.add(ASMUtils.loadLong(node.value()));
			il.add(BoxedPrimitivesMethods.box(Type.LONG_TYPE, Type.getType(Long.class)));
		}
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(LoadConst.Flt node) {
		if (loadsCachedConst(node.value())) {
			il.add(loadCachedConst(node.value()));
		}
		else {
			il.add(ASMUtils.loadDouble(node.value()));
			il.add(BoxedPrimitivesMethods.box(Type.DOUBLE_TYPE, Type.getType(Double.class)));
		}
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(LoadConst.Str node) {
		// use byte strings?
		if (context.compilerSettings.byteStrings()) {
			if (loadsCachedConst(node.value())) {
				il.add(loadCachedConst(node.value()));
			}
			else {
				il.add(newByteString(node.value()));
			}
		}
		else {
			// java.lang.String
			il.add(new LdcInsnNode(node.value()));
		}

		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	private static String dispatchMethodName(BinOp.Op op) {
		switch (op) {
			case ADD:    return OP_ADD;
			case SUB:    return OP_SUB;
			case MUL:    return OP_MUL;
			case MOD:    return OP_MOD;
			case POW:    return OP_POW;
			case DIV:    return OP_DIV;
			case IDIV:   return OP_IDIV;
			case BAND:   return OP_BAND;
			case BOR:    return OP_BOR;
			case BXOR:   return OP_BXOR;
			case SHL:    return OP_SHL;
			case SHR:    return OP_SHR;

			case CONCAT: return OP_CONCAT;

			case EQ:     return OP_EQ;
			case NEQ:    return OP_NEQ;
			case LT:     return OP_LT;
			case LE:     return OP_LE;

			default:     throw new IllegalArgumentException("Illegal binary operation: " + op);
		}
	}

	private static String dispatchMethodName(UnOp.Op op) {
		switch (op) {
			case UNM:  return OP_UNM;
			case BNOT: return OP_BNOT;
			case LEN:  return OP_LEN;
			default:   throw new IllegalArgumentException("Illegal unary operation: " + op);
		}
	}

	// the place of an operation that may call a metamethod, with its result (or null)
	private ResumptionPoint newOperationPoint(@Nullable AbstractVal dest) {
		return newResumptionPoint(DebugInfo.Kind.OPERATION, 0,
				dest != null ? context.fn.source().originOf(dest) : null, true);
	}

	@Override
	public void visit(BinOp node) {
		ResumptionPoint rp = newOperationPoint(node.dest());
		il.add(rp.save());

		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.left())));
		il.add(new VarInsnNode(ALOAD, slot(node.right())));
		il.add(DispatchMethods.dynamic(dispatchMethodName(node.op()), 2));

		il.add(rp.resume());
		il.add(retrieve_0());
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(UnOp node) {
		if (node.op() == UnOp.Op.NOT) {
			il.add(new VarInsnNode(ALOAD, slot(node.arg())));
			il.add(ConversionMethods.booleanValueOf());
			il.add(new InsnNode(ICONST_1));
			il.add(new InsnNode(IXOR));
			il.add(BoxedPrimitivesMethods.box(Type.BOOLEAN_TYPE, Type.getType(Boolean.class)));
		}
		else {
			ResumptionPoint rp = newOperationPoint(node.dest());
			il.add(rp.save());

			il.add(loadExecutionContext());
			il.add(new VarInsnNode(ALOAD, slot(node.arg())));
			il.add(DispatchMethods.dynamic(dispatchMethodName(node.op()), 1));

			il.add(rp.resume());
			il.add(retrieve_0());
		}

		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(TabNew node) {
		il.add(loadExecutionContext());
		il.add(ExecutionContextMethods.newTable(node.array(), node.hash()));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(TabGet node) {
		ResumptionPoint rp = newOperationPoint(node.dest());
		il.add(rp.save());

		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.obj())));
		il.add(new VarInsnNode(ALOAD, slot(node.key())));
		il.add(DispatchMethods.index());

		il.add(rp.resume());
		il.add(retrieve_0());
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(TabSet node) {
		ResumptionPoint rp = newOperationPoint(null);
		il.add(rp.save());

		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.obj())));
		il.add(new VarInsnNode(ALOAD, slot(node.key())));
		il.add(new VarInsnNode(ALOAD, slot(node.value())));
		il.add(DispatchMethods.setindex());

		il.add(rp.resume());
	}

	@Override
	public void visit(TabRawSet node) {
		il.add(new VarInsnNode(ALOAD, slot(node.obj())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Table.class)));
		il.add(new VarInsnNode(ALOAD, slot(node.key())));
		il.add(new VarInsnNode(ALOAD, slot(node.value())));
		il.add(TableMethods.rawset());
	}

	@Override
	public void visit(TabRawSetInt node) {
		il.add(new VarInsnNode(ALOAD, slot(node.obj())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Table.class)));
		il.add(ASMUtils.loadLongWithoutConstant(node.idx()));
		il.add(new VarInsnNode(ALOAD, slot(node.value())));
		il.add(TableMethods.rawset_int());
	}

	@Override
	public void visit(TabRawAppendMulti node) {
		/*
		 In Java terms, we're translating this into the following loop:

			Table tab;
			ReturnBuffer rbuf = context.getReturnBuffer();
			int i = 0;
			context.registerTicks(rbuf.size());  // only when we care about ticks spent
			tab.ensureArrayCapacity(OFFSET - 1 + rbuf.size());
			while (i < rbuf.size()) {
				tab.rawset(OFFSET + i, rbuf.get(i));
				i++;
			}
		*/

		LabelNode begin = new LabelNode();
		LabelNode end = new LabelNode();
		LabelNode top = new LabelNode();

		int lv_idx_tab = nextLocalVariableIndex();
		int lv_idx_stack = nextLocalVariableIndex() + 1;
		int lv_idx_i = nextLocalVariableIndex() + 2;

		locals.add(new LocalVariableNode("tab", Type.getDescriptor(Table.class), null, begin, end, lv_idx_tab));
		locals.add(new LocalVariableNode("rbuf", Type.getDescriptor(ReturnBuffer.class), null, begin, end, lv_idx_stack));
		locals.add(new LocalVariableNode("i", Type.INT_TYPE.getDescriptor(), null, begin, end, lv_idx_i));

		il.add(begin);

		il.add(new VarInsnNode(ALOAD, slot(node.obj())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Table.class)));
		il.add(new VarInsnNode(ASTORE, lv_idx_tab));

		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		il.add(new VarInsnNode(ASTORE, lv_idx_stack));

		il.add(ASMUtils.loadInt(0));
		il.add(new VarInsnNode(ISTORE, lv_idx_i));

		// context.registerTicks(rbuf.size());
		if (countingTicks()) {
			il.add(loadExecutionContext());
			il.add(new VarInsnNode(ALOAD, lv_idx_stack));
			il.add(ReturnBufferMethods.size());
			il.add(ExecutionContextMethods.registerTicks());
		}

		// tab.ensureArrayCapacity(OFFSET - 1 + rbuf.size())
		il.add(new VarInsnNode(ALOAD, lv_idx_tab));
		il.add(ASMUtils.loadInt((int) node.firstIdx() - 1));
		il.add(new VarInsnNode(ALOAD, lv_idx_stack));
		il.add(ReturnBufferMethods.size());
		il.add(new InsnNode(IADD));
		il.add(TableMethods.ensureArrayCapacity());

		il.add(top);
		il.add(new FrameNode(F_APPEND, 3, new Object[] {
					Type.getInternalName(Table.class),
					Type.getInternalName(ReturnBuffer.class),
					Opcodes.INTEGER
				}, 0, null));

		il.add(new VarInsnNode(ILOAD, lv_idx_i));
		il.add(new VarInsnNode(ALOAD, lv_idx_stack));
		il.add(ReturnBufferMethods.size());
		il.add(new JumpInsnNode(IF_ICMPGE, end));

		il.add(new VarInsnNode(ALOAD, lv_idx_tab));

		// OFFSET + i
		il.add(ASMUtils.loadLong(node.firstIdx()));
		il.add(new VarInsnNode(ILOAD, lv_idx_i));
		il.add(new InsnNode(I2L));
		il.add(new InsnNode(LADD));

		// stack.get(i)
		il.add(new VarInsnNode(ALOAD, lv_idx_stack));
		il.add(new VarInsnNode(ILOAD, lv_idx_i));
		il.add(ReturnBufferMethods.get());

		// tab.rawset(offset + i, stack.get(i))
		il.add(TableMethods.rawset_int());

		// increment i
		il.add(new IincInsnNode(lv_idx_i, 1));

		il.add(new JumpInsnNode(GOTO, top));


		il.add(end);
		il.add(new FrameNode(F_CHOP, 3, null, 0, null));
	}

	@Override
	public void visit(Vararg node) {
		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		il.add(new VarInsnNode(ALOAD, runMethod.LV_VARARGS));
		il.add(ReturnBufferMethods.setTo(0));
	}

	private int loadVList(VList vl, int maxKind) {
		if (vl.isMulti()) {
			// variable number of arguments, stored on stack

			if (vl.addrs().size() == 0) {
				// no prefix, simply take the stack contents as an array
				il.add(loadExecutionContext());
				il.add(loadReturnBuffer());
				il.add(ReturnBufferMethods.toArray());
				return 0;
			}
			else {
				// a non-empty prefix followed by the stack contents

				LabelNode begin = new LabelNode();
				LabelNode end = new LabelNode();

				int lv_idx_stack = nextLocalVariableIndex();
				int lv_idx_args = nextLocalVariableIndex() + 1;

				Type arrayType = ASMUtils.arrayTypeFor(Object.class);

				locals.add(new LocalVariableNode("stack", arrayType.getDescriptor(), null, begin, end, lv_idx_stack));
				locals.add(new LocalVariableNode("args", arrayType.getDescriptor(), null, begin, end, lv_idx_args));

				il.add(begin);

				// get stack contents as an array
				il.add(loadExecutionContext());
				il.add(loadReturnBuffer());
				il.add(ReturnBufferMethods.toArray());
				il.add(new VarInsnNode(ASTORE, lv_idx_stack));

				// compute the overall arg list length
				il.add(new VarInsnNode(ALOAD, lv_idx_stack));
				il.add(new InsnNode(ARRAYLENGTH));
				il.add(ASMUtils.loadInt(vl.addrs().size()));
				il.add(new InsnNode(IADD));

				// instantiate the actual arg list (length is on stack top)
				il.add(new TypeInsnNode(ANEWARRAY, Type.getInternalName(Object.class)));
				il.add(new VarInsnNode(ASTORE, lv_idx_args));

				// fill in the prefix
				int idx = 0;
				for (Val v : vl.addrs()) {
					il.add(new VarInsnNode(ALOAD, lv_idx_args));
					il.add(ASMUtils.loadInt(idx++));
					il.add(new VarInsnNode(ALOAD, slot(v)));
					il.add(new InsnNode(AASTORE));
				}

				// call System.arraycopy(stack, 0, args, prefix_length, stack.length)
				il.add(new VarInsnNode(ALOAD, lv_idx_stack));
				il.add(ASMUtils.loadInt(0));
				il.add(new VarInsnNode(ALOAD, lv_idx_args));
				il.add(ASMUtils.loadInt(vl.addrs().size()));
				il.add(new VarInsnNode(ALOAD, lv_idx_stack));
				il.add(new InsnNode(ARRAYLENGTH));
				il.add(new MethodInsnNode(
						INVOKESTATIC,
						Type.getInternalName(System.class),
						"arraycopy",
						Type.getMethodDescriptor(
								Type.VOID_TYPE,
								Type.getType(Object.class), Type.INT_TYPE, Type.getType(Object.class), Type.INT_TYPE, Type.INT_TYPE),
						false));

				// push result to stack
				il.add(new VarInsnNode(ALOAD, lv_idx_args));
				il.add(end);

				return 0;
			}
		}
		else {
			// fixed number of arguments

			int k = vl.addrs().size() + 1;
			if (k <= maxKind) {
				// pass arguments on the JVM stack
				for (Val v : vl.addrs()) {
					il.add(new VarInsnNode(ALOAD, slot(v)));
				}
				return k;
			}
			else {
				// pass arguments packed in an array
				il.add(ASMUtils.loadInt(vl.addrs().size()));
				il.add(new TypeInsnNode(ANEWARRAY, Type.getInternalName(Object.class)));

				int idx = 0;
				for (Val v : vl.addrs()) {
					il.add(new InsnNode(DUP));
					il.add(ASMUtils.loadInt(idx++));
					il.add(new VarInsnNode(ALOAD, slot(v)));
					il.add(new InsnNode(AASTORE));
				}

				return 0;
			}
		}
	}

	@Override
	public void visit(Ret node) {
		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		int kind = loadVList(node.args(), ReturnBufferMethods.MAX_SETTO_KIND);  // values
		il.add(ReturnBufferMethods.setTo(kind));
		il.add(_return());
	}

	@Override
	public void visit(TCall node) {
		// as in Lua, only the call of a Lua function is a tail call; any other value is called
		// while this function waits, so that it shows in error positions and tracebacks
		LabelNode notTail = new LabelNode();
		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.target())));
		il.add(DispatchMethods.isTailCall());
		il.add(new JumpInsnNode(IFEQ, notTail));

		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		il.add(new VarInsnNode(ALOAD, slot(node.target())));  // call target
		int kind = loadVList(node.args(), ReturnBufferMethods.MAX_TAILCALL_KIND);  // call args
		il.add(ReturnBufferMethods.tailCall(kind));
		il.add(_return());

		il.add(notTail);
		il.add(ASMUtils.frameSame());
		ResumptionPoint rp = newResumptionPoint(DebugInfo.Kind.CALL,
				node.line() > 0 ? node.line() : currentLine, node.column(), node.site(), true);
		il.add(rp.save());
		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.target())));  // call target
		kind = loadVList(node.args(), DispatchMethods.MAX_CALL_KIND);  // call args
		il.add(DispatchMethods.call(kind));
		il.add(rp.resume());
		il.add(_return());  // the results are in the return buffer
	}

	@Override
	public void visit(Call node) {
		// a frame that waits in the call shows where the call starts
		ResumptionPoint rp = newResumptionPoint(DebugInfo.Kind.CALL,
				node.line() > 0 ? node.line() : currentLine, node.column(), node.site(), true);
		il.add(rp.save());

		il.add(loadExecutionContext());
		il.add(new VarInsnNode(ALOAD, slot(node.fn())));  // call target
		int kind = loadVList(node.args(), DispatchMethods.MAX_CALL_KIND);  // call args
		il.add(DispatchMethods.call(kind));

		il.add(rp.resume());

		if (context.compilerSettings.debugHooks()) {
			// a debugger that steps may stop right after the call has returned (its results
			// wait in the return buffer), right after its arguments: the hook, then a pause; only
			// while it steps
			int line = node.endLine() > 0 ? node.endLine() : currentLine;
			ResumptionPoint after = newResumptionPoint(DebugInfo.Kind.AFTER_CALL, line,
					node.endLine() > 0 ? node.endColumn() : node.column(), node.site(), true);
			LabelNode skip = new LabelNode();
			il.add(new FieldInsnNode(
					GETSTATIC,
					Type.getInternalName(DebugHooks.class),
					"stepping",
					Type.BOOLEAN_TYPE.getDescriptor()));
			il.add(new JumpInsnNode(IFEQ, skip));
			il.add(after.save());
			il.add(loadExecutionContext());
			il.add(new InsnNode(DUP));
			il.add(new LdcInsnNode(context.sourceFile()));
			il.add(ASMUtils.loadInt(line));
			il.add(ExecutionContextMethods.afterCallHook());
			il.add(ExecutionContextMethods.checkCallYield());
			il.add(after.resume());
			il.add(skip);
			il.add(ASMUtils.frameSame());
		}
	}

	@Override
	public void visit(MultiGet node) {
		il.add(loadExecutionContext());
		il.add(loadReturnBuffer());
		il.add(ReturnBufferMethods.get(node.idx()));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(Label node) {
		il.add(l(node));
		il.add(ASMUtils.frameSame());
	}

	@Override
	public void visit(Jmp node) {
		il.add(_goto(node.jmpDest()));
	}

	private class ClosureUse {

		private final FunctionId id;
		private final List<AbstractVar> upvals;

		private ClosureUse(FunctionId id, List<AbstractVar> upvals) {
			this.id = Objects.requireNonNull(id);
			this.upvals = Objects.requireNonNull(upvals);
		}

		public boolean isPure() {
			return upvals.isEmpty();
		}

		private InsnList instantiationInsns() {
			InsnList il = new InsnList();

			Type fnType = instanceType();

			for (AbstractVar var : upvals) {
				if (var instanceof UpVar) {
					il.add(loadUpvalueRef((UpVar) var));
				}
				else {
					Var v = (Var) var;
					assert (context.types.isReified(v));
					il.add(new VarInsnNode(ALOAD, slot(v)));
					il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Variable.class)));
				}
			}

			// the closure made last if it has the same upvalues, else a new one
			il.add(new MethodInsnNode(
					INVOKESTATIC,
					fnType.getInternalName(),
					ClosureMethod.methodName(),
					ClosureMethod.methodType(fnType, upvals.size()).getDescriptor(),
					false));

			return il;
		}

		private Type instanceType() {
			return ASMUtils.typeForClassName(id.toClassName(context.classNameTranslator));
		}

		private InsnList fetchInstanceInsns() {
			InsnList il = new InsnList();

			if (this.isPure()) {
				il.add(new FieldInsnNode(
						GETSTATIC,
						instanceType().getInternalName(),
						ASMBytecodeEmitter.instanceFieldName(),
						instanceType().getDescriptor()));
			}
			else {
				il.add(instantiationInsns());
			}

			return il;
		}

	}

	@Override
	public void visit(Closure node) {
		ClosureUse cu = new ClosureUse(node.id(), node.args());
		il.add(cu.fetchInstanceInsns());
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(ToNumber node) {
		il.add(new VarInsnNode(ALOAD, slot(node.src())));
		il.add(ConversionMethods.toNumericalValue(node.desc(), node.floatOfString()));
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(NumLoopStart node) {
		il.add(new VarInsnNode(ALOAD, slot(node.init())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		il.add(new VarInsnNode(ALOAD, slot(node.limit())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		il.add(new VarInsnNode(ALOAD, slot(node.step())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		il.add(DispatchMethods.loopStart());
		il.add(new VarInsnNode(ASTORE, slot(node.dest())));
	}

	@Override
	public void visit(ToNext node) {
		il.add(_next(node.label()));
	}

	private @Nullable Label destLabel;

	@Override
	public void visit(Branch branch) {
		assert (destLabel == null);

		try {
			destLabel = branch.jmpDest();
			branch.condition().accept(this);
			il.add(_next(branch.next()));
		}
		finally {
			destLabel = null;
		}
	}

	@Override
	public void visit(Branch.Condition.Nil cond) {
		assert (destLabel != null);
		il.add(new VarInsnNode(ALOAD, slot(cond.addr())));

		if (!isSub() || resolver.isLocalLabel(destLabel)) {
			// local jump
			il.add(new JumpInsnNode(IFNULL, l(destLabel)));
		}
		else {
			// non-local jump
			LabelNode l_nojump = new LabelNode();
			il.add(new JumpInsnNode(IFNONNULL, l_nojump));
			il.add(_nonLocalGoto(destLabel));
			il.add(l_nojump);
			il.add(new FrameNode(F_SAME, 0, null, 0, null));
		}
	}

	@Override
	public void visit(Branch.Condition.Bool cond) {
		assert (destLabel != null);
		il.add(new VarInsnNode(ALOAD, slot(cond.addr())));
		il.add(ConversionMethods.booleanValueOf());

		if (!isSub() || resolver.isLocalLabel(destLabel)) {
			// local jump
			il.add(new JumpInsnNode(cond.expected() ? IFNE : IFEQ, l(destLabel)));
		}
		else {
			// non-local jump
			LabelNode l_nojump = new LabelNode();
			il.add(new JumpInsnNode(cond.expected() ? IFEQ : IFNE, l_nojump));
			il.add(_nonLocalGoto(destLabel));
			il.add(l_nojump);
			il.add(new FrameNode(F_SAME, 0, null, 0, null));
		}

	}

	@Override
	public void visit(Branch.Condition.NumLoopEnd cond) {
		assert (destLabel != null);
		il.add(new VarInsnNode(ALOAD, slot(cond.var())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		il.add(new VarInsnNode(ALOAD, slot(cond.limit())));
		if (context.compilerSettings.debugHooks()) {
			// after a hot reload, a loop new around a paused place has no limit: a Lua error
			il.add(new MethodInsnNode(
					INVOKESTATIC,
					"net/sandius/rembulan/runtime/HotReload",
					"loopLimit",
					Type.getMethodDescriptor(Type.getType(Number.class), Type.getType(Object.class)),
					false));
		}
		else {
			il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		}
		il.add(new VarInsnNode(ALOAD, slot(cond.step())));
		il.add(new TypeInsnNode(CHECKCAST, Type.getInternalName(Number.class)));
		il.add(DispatchMethods.continueLoop());

		if (!isSub() || resolver.isLocalLabel(destLabel)) {
			// local jump
			il.add(new JumpInsnNode(IFEQ, l(destLabel)));
		}
		else {
			// non-local jump
			LabelNode l_nojump = new LabelNode();
			il.add(new JumpInsnNode(IFNE, l_nojump));
			il.add(_nonLocalGoto(destLabel));
			il.add(l_nojump);
			il.add(new FrameNode(F_SAME, 0, null, 0, null));
		}
	}

	private void staticCpuWithdraw(int cost) {
		switch (context.compilerSettings.cpuAccountingMode()) {
			case NO_CPU_ACCOUNTING: {
				// no-op
				break;
			}

			case IN_EVERY_BASIC_BLOCK: {
				// a pause at the start of a block: which block, from the block's first line
				ResumptionPoint rp = newResumptionPoint(DebugInfo.Kind.BLOCK_START, 0, blockAnchor, false);
				il.add(rp.save());

				il.add(loadExecutionContext());
				il.add(new InsnNode(DUP));
				il.add(ASMUtils.loadInt(cost));
				il.add(ExecutionContextMethods.registerTicks());
				il.add(ExecutionContextMethods.checkCallYield());

				il.add(rp.resume());
				break;
			}

			default: throw new UnsupportedOperationException("Unsupported CPU accounting mode: " + context.compilerSettings.cpuAccountingMode());
		}
	}

	// do we care about counting ticks?
	private boolean countingTicks() {
		return (context.compilerSettings.cpuAccountingMode()
				!= CompilerSettings.CPUAccountingMode.NO_CPU_ACCOUNTING);
	}

	@Override
	public void visit(CPUWithdraw node) {
		staticCpuWithdraw(node.cost());
	}

	@Override
	public void visit(Line node) {
		currentLine = node.lineNumber();
		LabelNode l = new LabelNode();
		il.add(l);
		il.add(new LineNumberNode(node.lineNumber(), l));

		Origin anchor = node.anchor();
		DebugInfo.Kind kind = kindOf(anchor);
		if (anchor != null) {
			statement = anchor.position();
		}
		ResumptionPoint start = null;
		if (context.compilerSettings.debugHooks() && !node.hook() && kind != DebugInfo.Kind.OTHER) {
			// a statement starts, a block ends...: a place where a debugger may resume the
			// code, no code
			ResumptionPoint rp = newResumptionPoint(kind, node.column(), anchor, false);
			il.add(rp.resume());
			start = rp;
		}

		if (context.compilerSettings.debugHooks() && node.hook()) {
			// a debugger may stop here: the hook, then a pause like the CPU accounting's; only
			// while a debugger steps or the line has a breakpoint
			ResumptionPoint rp = newResumptionPoint(kind, node.column(), anchor, false);
			LabelNode hook = new LabelNode();
			il.add(new FieldInsnNode(
					GETSTATIC,
					Type.getInternalName(DebugHooks.class),
					"stepping",
					Type.BOOLEAN_TYPE.getDescriptor()));
			il.add(new JumpInsnNode(IFNE, hook));
			il.add(new FieldInsnNode(
					GETSTATIC,
					context.thisClassType().getInternalName(),
					DebugHooks.LINES_FIELD_NAME,
					"[Z"));
			il.add(ASMUtils.loadInt(node.lineNumber()));
			il.add(new InsnNode(BALOAD));
			il.add(new JumpInsnNode(IFEQ, rp.label()));
			il.add(hook);
			il.add(ASMUtils.frameSame());
			il.add(rp.save());

			il.add(loadExecutionContext());
			il.add(new InsnNode(DUP));
			il.add(new LdcInsnNode(context.sourceFile()));
			il.add(ASMUtils.loadInt(node.lineNumber()));
			il.add(ExecutionContextMethods.lineHook());
			il.add(ExecutionContextMethods.checkCallYield());

			il.add(rp.resume());
			start = rp;
		}

		if (context.compilerSettings.debugHooks() && anchor != null) {
			// an error raised from here on stops at the error place of the statement
			ResumptionPoint place = errorPlaces.get(errorPlaceKey(anchor));
			if (place == null && start != null
					&& (kind == DebugInfo.Kind.STATEMENT || kind == DebugInfo.Kind.LOOP_HEAD)) {
				place = newResumptionPoint(DebugInfo.Kind.ERROR, node.column(), anchor, false);
				errorPlaces.put(anchor, place);
				errorPlaceList.add(place);
				errorRetries.put(place, start.label());
			}
			if (place != null && place != errorPlace) {
				endErrorRange(l);
				errorPlace = place;
				errorRangeStart = new LabelNode();
				il.add(errorRangeStart);
			}
		}
	}

	// OTHER if a line is no place to resume the code at (a block start inside a statement only
	// names the block)
	private static DebugInfo.Kind kindOf(@Nullable Origin anchor) {
		if (anchor == null) {
			return DebugInfo.Kind.OTHER;
		}
		switch (anchor.kind()) {
			case STATEMENT: return DebugInfo.Kind.STATEMENT;
			case LOOP: return DebugInfo.Kind.LOOP_HEAD;
			case BLOCK_END: return DebugInfo.Kind.BLOCK_END;
			case FUNCTION_END: return DebugInfo.Kind.FUNCTION_END;
			default: return DebugInfo.Kind.OTHER;
		}
	}

	// a block inside a statement belongs to the statement; null for the end of a block or of the
	// function (the code before goes on)
	private static @Nullable Origin errorPlaceKey(Origin anchor) {
		switch (anchor.kind()) {
			case STATEMENT:
			case LOOP:
				return anchor;
			case BLOCK:
				return Origin.statement(anchor.position());
			default:
				return null;
		}
	}

	private void endErrorRange(LabelNode end) {
		if (errorPlace == null || errorRangeStart == null) {
			return;
		}
		for (AbstractInsnNode n = errorRangeStart.getNext(); n != null && n != end; n = n.getNext()) {
			if (n.getOpcode() >= 0) {
				// not empty
				errorRanges.add(new ErrorRange(errorRangeStart, end, errorPlace));
				return;
			}
		}
	}

	// with debug hooks: the code after the function's code, in the range of its pause handler:
	// the handlers of the errors of each statement (ExecutionContext.errorHook) and the places
	// where an error goes on or its statement runs again (errorResumed); call it at the end
	public InsnList errorHandlers(List<TryCatchBlockNode> tryCatchBlocks) {
		InsnList code = new InsnList();
		if (errorPlaceList.isEmpty()) {
			return code;
		}
		LabelNode end = new LabelNode();
		il.add(end);
		endErrorRange(end);
		errorPlace = null;

		LabelNode check = new LabelNode();
		LabelNode rethrow = new LabelNode();
		Map<ResumptionPoint, LabelNode> handlers = new HashMap<>();
		for (ErrorRange r : errorRanges) {
			LabelNode handler = handlers.get(r.place);
			if (handler == null) {
				handler = new LabelNode();
				handlers.put(r.place, handler);
				code.add(handler);
				code.add(ASMUtils.frameSame1(RuntimeException.class));
				code.add(r.place.save());
				code.add(new JumpInsnNode(GOTO, check));
			}
			tryCatchBlocks.add(new TryCatchBlockNode(r.start, r.end, handler,
					Type.getInternalName(RuntimeException.class)));
		}
		if (!handlers.isEmpty()) {
			code.add(check);
			code.add(ASMUtils.frameSame1(RuntimeException.class));
			code.add(new InsnNode(DUP));
			code.add(loadExecutionContext());
			code.add(new InsnNode(SWAP));
			code.add(ExecutionContextMethods.errorHook());
			code.add(new JumpInsnNode(IFEQ, rethrow));
			code.add(new InsnNode(POP));
			code.add(loadExecutionContext());
			code.add(ExecutionContextMethods.pause());
			code.add(new TypeInsnNode(NEW, Type.getInternalName(IllegalStateException.class)));
			code.add(new InsnNode(DUP));
			code.add(ASMUtils.ctor(IllegalStateException.class));
			code.add(new InsnNode(ATHROW));
			code.add(rethrow);
			code.add(ASMUtils.frameSame1(RuntimeException.class));
			code.add(new InsnNode(ATHROW));
		}

		for (ResumptionPoint place : errorPlaceList) {
			LabelNode retry = new LabelNode();
			code.add(place.resume());
			code.add(loadExecutionContext());
			code.add(ExecutionContextMethods.errorResumed());
			code.add(new InsnNode(DUP));
			code.add(new JumpInsnNode(IFNULL, retry));
			code.add(new InsnNode(ATHROW));
			code.add(retry);
			code.add(ASMUtils.frameSame1(Throwable.class));
			code.add(new InsnNode(POP));
			code.add(new JumpInsnNode(GOTO, errorRetries.get(place)));
		}
		return code;
	}

}
