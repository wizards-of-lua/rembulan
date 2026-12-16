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

import net.sandius.rembulan.compiler.gen.CodeSegmenter;
import net.sandius.rembulan.compiler.gen.SegmentedCode;
import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import net.sandius.rembulan.compiler.ir.BasicBlock;
import net.sandius.rembulan.compiler.ir.Label;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.Resumable;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import static org.objectweb.asm.Opcodes.*;

class RunMethod {

	public final int LV_CONTEXT = 1;
	public final int LV_RESUME = 2;
	public final int LV_VARARGS = 3;  // index of the varargs argument, if present

	// The state of a segmented function is an int: the segment index, then the index of a block
	// in that segment (the target of a jump from another segment), then the resumption point in
	// that segment. The bits of each field are counted per function, since fixed widths (8 bits
	// for segments and blocks) overflowed in large functions, which then looped endlessly.
	private final int stShiftSegment;
	private final int stShiftLabelIdx;

	private final ASMBytecodeEmitter context;
	private final List<MethodNode> methodNodes;
	private final boolean resumable;

	private final List<ClosureFieldInstance> closureFields;
	private final CachedConstants constants;

	interface LabelResolver {
		boolean isLocalLabel(Label l);
		int labelStateIndex(Label l);
	}

	int labelStateIdx(SegmentedCode.LabelEntry le) {
		return (le.segmentIdx << stShiftSegment) | (le.idx << stShiftLabelIdx);
	}

	int resumptionStateIdx(int segmentIdx, int resumptionIdx) {
		return (segmentIdx << stShiftSegment) | resumptionIdx;
	}

	// the number of bits needed for the values from 0 to max
	private static int bitsFor(int max) {
		return Integer.SIZE - Integer.numberOfLeadingZeros(max);
	}

	public RunMethod(ASMBytecodeEmitter context) {
		this.context = Objects.requireNonNull(context);

		final SegmentedCode segmentedCode = CodeSegmenter.segment(
				context.fn.code(),
				context.compilerSettings.nodeSizeLimit());

		this.methodNodes = new ArrayList<>();

		this.closureFields = new ArrayList<>();
		this.constants = new CachedConstants(context.thisClassType());

		{
			// each node creates at most one resumption point, numbered from 1
			int maxNodes = 0;
			int maxBlocks = 0;
			for (List<BasicBlock> segment : segmentedCode.segments()) {
				int nodes = 0;
				for (BasicBlock blk : segment) {
					nodes += blk.body().size() + 1;
				}
				maxNodes = Math.max(maxNodes, nodes);
				maxBlocks = Math.max(maxBlocks, segment.size());
			}
			int numOfSegments = segmentedCode.segments().size();

			this.stShiftLabelIdx = bitsFor(maxNodes);
			this.stShiftSegment = stShiftLabelIdx + bitsFor(maxBlocks - 1);
			if (stShiftSegment + bitsFor(numOfSegments - 1) >= Integer.SIZE) {
				throw new IllegalStateException("Function too large: " + numOfSegments
						+ " segments of up to " + maxBlocks + " blocks and " + maxNodes + " nodes");
			}
		}

		if (segmentedCode.isSingleton()) {
			// as before
			BytecodeEmitVisitor visitor = new BytecodeEmitVisitor(
					context, this, context.slots, context.types, closureFields, constants, -1,
					new LabelResolver() {
						@Override
						public boolean isLocalLabel(Label l) {
							return true;
						}

						@Override
						public int labelStateIndex(Label l) {
							throw new IllegalStateException();
						}
					});

			this.methodNodes.add(emitSingletonRunMethod(visitor, segmentedCode.segments().get(0)));
			this.resumable = visitor.isResumable();
		}
		else {
			// split up into multiple segments

			boolean resumable = false;
			for (int i = 0; i < segmentedCode.segments().size(); i++) {

				final int thisSegmentIdx = i;

				BytecodeEmitVisitor visitor = new BytecodeEmitVisitor(
						context, this, context.slots, context.types, closureFields, constants, i,
						new LabelResolver() {
							@Override
							public boolean isLocalLabel(Label l) {
								return segmentedCode.labelEntry(l).segmentIdx == thisSegmentIdx;
							}

							@Override
							public int labelStateIndex(Label l) {
								return labelStateIdx(segmentedCode.labelEntry(l));
							}
						});

				this.methodNodes.add(emitSegmentedSubRunMethod(i, visitor, segmentedCode.segments().get(i)));
				resumable |= visitor.isResumable();
			}

			this.resumable = resumable;

			this.methodNodes.add(emitSegmentedRunMethod(segmentedCode.segments().size()));

//			throw new UnsupportedOperationException();  // TODO
		}
	}

	public int numOfRegisters() {
		return context.slots.numSlots();
	}

	public int slotOffset() {
		return context.isVararg() ? LV_VARARGS + 1 : LV_VARARGS;
	}

	public boolean isResumable() {
		return resumable;
	}

	public String[] throwsExceptions() {
		return new String[] { Type.getInternalName(ResolvedControlThrowable.class) };
	}

	public boolean usesSnapshotMethod() {
		return isResumable();
	}

	private String snapshotMethodName() {
		return "snapshot";
	}

	private Type snapshotMethodType() {
		ArrayList<Type> args = new ArrayList<>();

		args.add(Type.INT_TYPE);
		if (context.isVararg()) {
			args.add(ASMUtils.arrayTypeFor(Object.class));
		}
		for (int i = 0; i < numOfRegisters(); i++) {
			args.add(Type.getType(Object.class));
		}
		return Type.getMethodType(context.savedStateClassType(), args.toArray(new Type[0]));
	}

	public MethodInsnNode snapshotMethodInvokeInsn() {
		return new MethodInsnNode(
				INVOKESPECIAL,
				context.thisClassType().getInternalName(),
				snapshotMethodName(),
				snapshotMethodType().getDescriptor(),
				false);
	}

	public MethodNode snapshotMethodNode() {
		MethodNode node = new MethodNode(
				ACC_PRIVATE,
				snapshotMethodName(),
				snapshotMethodType().getDescriptor(),
				null,
				null);

		InsnList il = node.instructions;
		LabelNode begin = new LabelNode();
		LabelNode end = new LabelNode();

		il.add(begin);

		il.add(new TypeInsnNode(NEW, Type.getInternalName(DefaultSavedState.class)));
		il.add(new InsnNode(DUP));

		// resumption point
		il.add(new VarInsnNode(ILOAD, 1));

		// registers
		int numRegs = numOfRegisters() + (context.isVararg() ? 1 : 0);
		int regOffset = context.isVararg() ? 3 : 2;

		il.add(ASMUtils.loadInt(numRegs));
		il.add(new TypeInsnNode(ANEWARRAY, Type.getInternalName(Object.class)));
		{
			for (int i = 0; i < numRegs; i++) {
				il.add(new InsnNode(DUP));
				il.add(ASMUtils.loadInt(i));
				il.add(new VarInsnNode(ALOAD, 2 + i));
				il.add(new InsnNode(AASTORE));
			}
		}

		il.add(ASMUtils.ctor(
				Type.getType(DefaultSavedState.class),
				Type.INT_TYPE,
				ASMUtils.arrayTypeFor(Object.class)));

		il.add(new InsnNode(ARETURN));

		il.add(end);

		List<LocalVariableNode> locals = node.localVariables;

		locals.add(new LocalVariableNode("this", context.thisClassType().getDescriptor(), null, begin, end, 0));
		locals.add(new LocalVariableNode("rp", Type.INT_TYPE.getDescriptor(), null, begin, end, 1));
		if (context.isVararg()) {
			locals.add(new LocalVariableNode("varargs", ASMUtils.arrayTypeFor(Object.class).getDescriptor(), null, begin, end, 2));
		}
		for (int i = 0; i < numOfRegisters(); i++) {
			locals.add(new LocalVariableNode("r_" + i, Type.getDescriptor(Object.class), null, begin, end, regOffset + i));
		}

		node.maxLocals = 2 + numOfRegisters();
		node.maxStack = 4 + 3;  // 4 to get register array at top, +3 to add element to it

		return node;
	}

	public String methodName() {
		return "run";
	}

	// the most registers: ASMBytecodeEmitter.maxRegisters(boolean)
	private Type methodType(Type returnType) {
		ArrayList<Type> args = new ArrayList<>();

		args.add(Type.getType(ExecutionContext.class));
		args.add(Type.INT_TYPE);
		if (context.isVararg()) {
			args.add(ASMUtils.arrayTypeFor(Object.class));
		}
		for (int i = 0; i < numOfRegisters(); i++) {
			args.add(Type.getType(Object.class));
		}
		return Type.getMethodType(returnType, args.toArray(new Type[0]));
	}

	public Type methodType() {
		return methodType(Type.VOID_TYPE);
	}

	private Type subMethodType() {
		return methodType(context.savedStateClassType());
	}

	public AbstractInsnNode methodInvokeInsn() {
		return new MethodInsnNode(
				INVOKESPECIAL,
				context.thisClassType().getInternalName(),
				methodName(),
				methodType().getDescriptor(),
				false);
	}

	private InsnList errorState(LabelNode label) {
		InsnList il = new InsnList();
		il.add(label);
		il.add(ASMUtils.frameSame());
		il.add(new TypeInsnNode(NEW, Type.getInternalName(IllegalStateException.class)));
		il.add(new InsnNode(DUP));
		il.add(ASMUtils.ctor(IllegalStateException.class));
		il.add(new InsnNode(ATHROW));
		return il;
	}

	private InsnList dispatchTable(List<LabelNode> extLabels, List<LabelNode> resumptionLabels, LabelNode errorStateLabel) {
		InsnList il = new InsnList();

		assert (!extLabels.isEmpty());

		ArrayList<LabelNode> labels = new ArrayList<>();
		labels.addAll(extLabels);
		labels.addAll(resumptionLabels);
		LabelNode[] labelArray = labels.toArray(new LabelNode[labels.size()]);

		int min = 1 - extLabels.size();
		int max = resumptionLabels.size();

		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(new TableSwitchInsnNode(min, max, errorStateLabel, labelArray));
		return il;
	}

	InsnList createSnapshot() {
		InsnList il = new InsnList();

		il.add(new VarInsnNode(ALOAD, 0));  // this
		il.add(new VarInsnNode(ALOAD, 0));
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		if (context.isVararg()) {
			il.add(new VarInsnNode(ALOAD, LV_VARARGS));
		}
		for (int i = 0; i < numOfRegisters(); i++) {
			il.add(new VarInsnNode(ALOAD, slotOffset() + i));
		}
		il.add(snapshotMethodInvokeInsn());

		return il;
	}

	protected InsnList resumptionHandler(LabelNode label) {
		InsnList il = new InsnList();

		il.add(label);
		il.add(ASMUtils.frameSame1(UnresolvedControlThrowable.class));

		il.add(createSnapshot());

		// register snapshot with the control exception
		il.add(new MethodInsnNode(
				INVOKEVIRTUAL,
				Type.getInternalName(UnresolvedControlThrowable.class),
				"resolve",
				Type.getMethodType(
						Type.getType(ResolvedControlThrowable.class),
						Type.getType(Resumable.class),
						Type.getType(Object.class)).getDescriptor(),
				false));

		// rethrow
		il.add(new InsnNode(ATHROW));

		return il;
	}

	static class ClosureFieldInstance {

		private final FieldNode fieldNode;
		private final InsnList instantiateInsns;

		public ClosureFieldInstance(FieldNode fieldNode, InsnList instantiateInsns) {
			this.fieldNode = Objects.requireNonNull(fieldNode);
			this.instantiateInsns = Objects.requireNonNull(instantiateInsns);
		}

		public FieldNode fieldNode() {
			return fieldNode;
		}

		public InsnList instantiateInsns() {
			return instantiateInsns;
		}

	}

	public List<ClosureFieldInstance> closureFields() {
		return closureFields;
	}

	abstract static class ConstFieldInstance {

		private final Object value;
		private final String fieldName;
		private final Type ownerClassType;
		private final Type fieldType;

		public ConstFieldInstance(Object value, String fieldName, Type ownerClassType, Type fieldType) {
			this.value = Objects.requireNonNull(value);
			this.fieldName = Objects.requireNonNull(fieldName);
			this.ownerClassType = Objects.requireNonNull(ownerClassType);
			this.fieldType = Objects.requireNonNull(fieldType);
		}

		public Object value() {
			return value;
		}

		public FieldNode fieldNode() {
			return new FieldNode(
					ACC_PRIVATE + ACC_STATIC + ACC_FINAL,
					fieldName,
					fieldType.getDescriptor(),
					null,
					null);
		}

		public abstract void doInstantiate(InsnList il);

		public InsnList instantiateInsns() {
			InsnList il = new InsnList();
			doInstantiate(il);
			il.add(new FieldInsnNode(
					PUTSTATIC,
					ownerClassType.getInternalName(),
					fieldName,
					fieldType.getDescriptor()));
	        return il;
		}

		public InsnList accessInsns() {
			InsnList il = new InsnList();
			il.add(new FieldInsnNode(
					GETSTATIC,
					ownerClassType.getInternalName(),
					fieldName,
					fieldType.getDescriptor()));
			return il;
		}

	}

	public CachedConstants constants() {
		return constants;
	}

	private List<LocalVariableNode> baseLocals(LabelNode l_begin, LabelNode l_end) {
		List<LocalVariableNode> locals = new ArrayList<>();

		locals.add(new LocalVariableNode("this", context.thisClassType().getDescriptor(), null, l_begin, l_end, 0));
		locals.add(new LocalVariableNode("context", Type.getDescriptor(ExecutionContext.class), null, l_begin, l_end, LV_CONTEXT));
		locals.add(new LocalVariableNode("rp", Type.INT_TYPE.getDescriptor(), null, l_begin, l_end, LV_RESUME));

		if (context.isVararg()) {
			locals.add(new LocalVariableNode(
					"varargs",
					ASMUtils.arrayTypeFor(Object.class).getDescriptor(),
					null,
					l_begin,
					l_end,
					LV_VARARGS
					));
		}

		for (int i = 0; i < numOfRegisters(); i++) {
			locals.add(new LocalVariableNode("s_" + i, Type.getDescriptor(Object.class), null, l_begin, l_end, slotOffset() + i));
		}

		return locals;
	}

	private void addLocals(MethodNode node, LabelNode l_begin, LabelNode l_end, BytecodeEmitVisitor visitor) {
		List<LocalVariableNode> locals = node.localVariables;
		locals.addAll(baseLocals(l_begin, l_end));
		locals.addAll(visitor.locals());
	}

	private MethodNode emitRunMethod(String methodName, Type returnType, BytecodeEmitVisitor visitor, List<BasicBlock> blocks, boolean sub) {
		MethodNode node = new MethodNode(
				ACC_PRIVATE,
				methodName,
				methodType(returnType).getDescriptor(),
				null,
				throwsExceptions());

		InsnList insns = node.instructions;

		LabelNode l_begin = new LabelNode();
		LabelNode l_end = new LabelNode();

		visitor.visitBlocks(blocks);

		InsnList prefix = new InsnList();
		InsnList suffix = new InsnList();

		final LabelNode l_head;
		final List<LabelNode> els = new ArrayList<>();
		if (sub) {
			assert (!blocks.isEmpty());
			for (int i = blocks.size() - 1; i >= 0; i--) {
				BasicBlock blk = blocks.get(i);
				LabelNode l = visitor.labels.get(blk.label());
				assert (l != null);
				els.add(l);
			}
			l_head = visitor.labels.get(blocks.get(0).label());
		}
		else {
			l_head = new LabelNode();
			els.add(l_head);
		}

		assert (l_head != null);

		if (visitor.isResumable()) {
			LabelNode l_error_state = new LabelNode();
			LabelNode l_handler_begin = new LabelNode();

			List<LabelNode> rls = visitor.resumptionLabels();

			assert (!rls.isEmpty() || !els.isEmpty());

			prefix.add(dispatchTable(els, rls, l_error_state));

			final LabelNode l_entry = l_head;

			if (!sub) {
				prefix.add(l_entry);
				prefix.add(ASMUtils.frameSame());
			}

			suffix.add(errorState(l_error_state));
			suffix.add(resumptionHandler(l_handler_begin));

			node.tryCatchBlocks.add(new TryCatchBlockNode(l_entry, l_error_state, l_handler_begin, Type.getInternalName(UnresolvedControlThrowable.class)));
		}

		insns.add(l_begin);
		insns.add(prefix);
		insns.add(visitor.instructions());
		insns.add(suffix);
		insns.add(l_end);

		addLocals(node, l_begin, l_end, visitor);

		return node;
	}

	private MethodNode emitSingletonRunMethod(BytecodeEmitVisitor visitor, List<BasicBlock> blocks) {
		return emitRunMethod(methodName(), Type.VOID_TYPE, visitor, blocks, false);
	}

	private String subRunMethodName(int segmentIdx) {
		return "run_" + segmentIdx;
	}

	private MethodNode emitSegmentedSubRunMethod(int segmentIdx, BytecodeEmitVisitor visitor, List<BasicBlock> blocks) {
		return emitRunMethod(subRunMethodName(segmentIdx), context.savedStateClassType(), visitor, blocks, true);
	}

	private MethodNode emitSegmentedRunMethod(int numOfSegments) {
		MethodNode node = new MethodNode(
				ACC_PRIVATE,
				methodName(),
				methodType().getDescriptor(),
				null,
				throwsExceptions());

		InsnList il = node.instructions;

		int lvOffset = slotOffset() + numOfRegisters();

		int lv_rpp        = lvOffset + 0;
		int lv_methodIdx  = lvOffset + 1;
		int lv_jmpIdx     = lvOffset + 2;
		int lv_stateIdx   = lvOffset + 3;
		int lv_savedState = lvOffset + 4;

		LabelNode l_top = new LabelNode();
		LabelNode l_ret = new LabelNode();
		LabelNode l_end = new LabelNode();

		LabelNode l_rpp = new LabelNode();
		LabelNode l_methodIdx = new LabelNode();
		LabelNode l_jmpIdx = new LabelNode();
		LabelNode l_stateIdx = new LabelNode();
		LabelNode l_savedState = new LabelNode();

		il.add(l_top);
		il.add(new FrameNode(F_SAME, 0, null, 0, null));

		// rpp = rp & ((1 << stShiftSegment) - 1)
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt((1 << stShiftSegment) - 1));
		il.add(new InsnNode(IAND));
		il.add(new VarInsnNode(ISTORE, lv_rpp));
		il.add(l_rpp);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { Opcodes.INTEGER }, 0, null));

		// methodIdx = rp >>> stShiftSegment
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt(stShiftSegment));
		il.add(new InsnNode(IUSHR));
		il.add(new VarInsnNode(ISTORE, lv_methodIdx));
		il.add(l_methodIdx);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { Opcodes.INTEGER }, 0, null));

		// jmpIdx = rpp >>> stShiftLabelIdx
		il.add(new VarInsnNode(ILOAD, lv_rpp));
		il.add(ASMUtils.loadInt(stShiftLabelIdx));
		il.add(new InsnNode(IUSHR));
		il.add(new VarInsnNode(ISTORE, lv_jmpIdx));
		il.add(l_jmpIdx);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { Opcodes.INTEGER }, 0, null));

		// stateIdx = (rp & ((1 << stShiftLabelIdx) - 1)) - jmpIdx
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt((1 << stShiftLabelIdx) - 1));
		il.add(new InsnNode(IAND));
		il.add(new VarInsnNode(ILOAD, lv_jmpIdx));
		il.add(new InsnNode(ISUB));
		il.add(new VarInsnNode(ISTORE, lv_stateIdx));
		il.add(l_stateIdx);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { Opcodes.INTEGER }, 0, null));

		// savedState = null
		il.add(new InsnNode(ACONST_NULL));
		il.add(new VarInsnNode(ASTORE, lv_savedState));
		il.add(l_savedState);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { context.savedStateClassType().getInternalName() }, 0, null));

		// switch on methodIdx

		LabelNode l_after = new LabelNode();
		LabelNode l_error = new LabelNode();

		il.add(dispatch(0, numOfSegments - 1, lv_methodIdx, lv_stateIdx, l_error, () -> {
			InsnList afterCall = new InsnList();
			afterCall.add(new VarInsnNode(ASTORE, lv_savedState));
			afterCall.add(new JumpInsnNode(GOTO, l_after));
			return afterCall;
		}));

		// error state
		il.add(errorState(l_error));

		il.add(l_after);
		il.add(new FrameNode(F_SAME, 0, null, 0, null));

		il.add(new VarInsnNode(ALOAD, lv_savedState));
		il.add(new JumpInsnNode(IFNULL, l_ret));  // savedState == null ?

		// continuing: savedState != null

		// FIXME: taken from ResumeMethod -- beware of code duplication!

		il.add(new VarInsnNode(ALOAD, lv_savedState));  // saved state
		il.add(new MethodInsnNode(
				INVOKEVIRTUAL,
				Type.getInternalName(DefaultSavedState.class),
				"resumptionPoint",
				Type.getMethodDescriptor(
						Type.INT_TYPE),
				false
		));  // resumption point
		il.add(new VarInsnNode(ISTORE, LV_RESUME));

		// registers
		if (context.isVararg() || numOfRegisters() > 0) {
			il.add(new VarInsnNode(ALOAD, lv_savedState));
			il.add(new MethodInsnNode(
					INVOKEVIRTUAL,
					Type.getInternalName(DefaultSavedState.class),
					"registers",
					Type.getMethodDescriptor(
							ASMUtils.arrayTypeFor(Object.class)),
					false
			));

			int numRegs = numOfRegisters() + (context.isVararg() ? 1 : 0);

			for (int i = 0; i < numRegs; i++) {
				if (i + 1 < numRegs) {
					il.add(new InsnNode(DUP));
				}
				il.add(ASMUtils.loadInt(i));
				il.add(new InsnNode(AALOAD));
				if (i == 0 && context.isVararg()) {
					il.add(new TypeInsnNode(CHECKCAST, ASMUtils.arrayTypeFor(Object.class).getInternalName()));
				}
				il.add(new VarInsnNode(ASTORE, LV_VARARGS + i));
			}
		}

		// loop back to the beginning
		il.add(new JumpInsnNode(GOTO, l_top));

		// got a null, that's the end
		il.add(l_ret);
		il.add(new FrameNode(F_SAME, 0, null, 0, null));
		il.add(new InsnNode(RETURN));

		il.add(l_end);

		// add local variables
		node.localVariables.addAll(baseLocals(l_top, l_end));
		node.localVariables.add(new LocalVariableNode("rpp", Type.INT_TYPE.getDescriptor(), null, l_rpp, l_ret, lv_rpp));
		node.localVariables.add(new LocalVariableNode("methodIdx", Type.INT_TYPE.getDescriptor(), null, l_methodIdx, l_ret, lv_methodIdx));
		node.localVariables.add(new LocalVariableNode("jmpIdx", Type.INT_TYPE.getDescriptor(), null, l_jmpIdx, l_ret, lv_jmpIdx));
		node.localVariables.add(new LocalVariableNode("stateIdx", Type.INT_TYPE.getDescriptor(), null, l_stateIdx, l_ret, lv_stateIdx));
		node.localVariables.add(new LocalVariableNode("savedState", context.savedStateClassType().getDescriptor(), null, l_savedState, l_ret, lv_savedState));


		return node;
	}

	/**
	 * The bytes of code the calls of a method that dispatches to segments may take: a method has
	 * at most 64 KB of code, and the run method has more code than its calls.
	 */
	private static final int DISPATCH_CODE_SIZE = 48 * 1024;

	/**
	 * Returns the most calls of segments (or of dispatcher methods) in one method: as many as fit
	 * into {@link #DISPATCH_CODE_SIZE}, each loading all registers (up to two bytes each) and a few
	 * other arguments, and taking an entry of the switch.
	 */
	private int maxCallsPerMethod() {
		int bytesPerCall = 24 + 2 * (numOfRegisters() + 1);
		return Math.max(2, DISPATCH_CODE_SIZE / bytesPerCall);
	}

	/**
	 * Returns how many segments each call of a method that dispatches to the segments {@code lo}
	 * to {@code hi} reaches: 1 if the calls fit into one method (each calls a segment), otherwise
	 * a power of {@link #maxCallsPerMethod()} (each calls a dispatcher method for that many).
	 */
	private int segmentsPerCall(int lo, int hi) {
		int max = maxCallsPerMethod();
		int n = hi - lo + 1;
		int perCall = 1;
		while ((n + perCall - 1) / perCall > max) {
			perCall *= max;
		}
		return perCall;
	}

	/** Not {@code run_...}: it runs no Lua code (stack traces take those methods for Lua frames). */
	private String dispatcherMethodName(int lo, int hi) {
		return "dispatch_" + lo + "_" + hi;
	}

	/**
	 * Returns the code that calls the segment {@code methodIdx} (in the local variable
	 * {@code lv_methodIdx}), one of the segments {@code lo} to {@code hi}, passing it its state
	 * index (in {@code lv_stateIdx}). If the calls of all those segments don't fit into one
	 * method, it calls dispatcher methods instead, each doing the same for a part of them (they
	 * go to {@link #methodNodes}). After each call, the saved state that it returns is on the
	 * stack, and the code from {@code afterCall} follows.
	 */
	private InsnList dispatch(int lo, int hi, int lv_methodIdx, int lv_stateIdx, LabelNode l_error,
			Supplier<InsnList> afterCall) {

		InsnList il = new InsnList();

		int perCall = segmentsPerCall(lo, hi);
		int numOfCalls = (hi - lo) / perCall + 1;

		LabelNode[] l_calls = new LabelNode[numOfCalls];
		for (int k = 0; k < numOfCalls; k++) {
			l_calls[k] = new LabelNode();
		}

		// switch on (methodIdx - lo) / perCall
		il.add(new VarInsnNode(ILOAD, lv_methodIdx));
		if (lo != 0) {
			il.add(ASMUtils.loadInt(lo));
			il.add(new InsnNode(ISUB));
		}
		if (perCall != 1) {
			il.add(ASMUtils.loadInt(perCall));
			il.add(new InsnNode(IDIV));
		}
		il.add(new TableSwitchInsnNode(0, numOfCalls - 1, l_error, l_calls));

		for (int k = 0; k < numOfCalls; k++) {
			int first = lo + k * perCall;
			int last = Math.min(hi, first + perCall - 1);
			boolean segment = first == last;

			il.add(l_calls[k]);
			il.add(new FrameNode(F_SAME, 0, null, 0, null));
			// push arguments to stack
			il.add(new VarInsnNode(ALOAD, 0));
			il.add(new VarInsnNode(ALOAD, LV_CONTEXT));
			// a segment gets its state index, a dispatcher method the resumption point
			il.add(new VarInsnNode(ILOAD, segment ? lv_stateIdx : LV_RESUME));
			if (context.isVararg()) {
				il.add(new VarInsnNode(ALOAD, LV_VARARGS));
			}
			for (int j = 0; j < numOfRegisters(); j++) {
				il.add(new VarInsnNode(ALOAD, slotOffset() + j));
			}

			if (!segment) {
				methodNodes.add(emitDispatcherMethod(first, last));
			}
			il.add(new MethodInsnNode(INVOKESPECIAL,
					context.thisClassType().getInternalName(),
					segment ? subRunMethodName(first) : dispatcherMethodName(first, last),
					subMethodType().getDescriptor(),
					false));

			il.add(afterCall.get());
		}

		return il;
	}

	/**
	 * Returns a dispatcher method for the segments {@code lo} to {@code hi}: it has the parameters
	 * of a segment, but gets the resumption point instead of a state index; it calls the segment
	 * of the resumption point with its state index, and returns what the segment returns.
	 */
	private MethodNode emitDispatcherMethod(int lo, int hi) {
		MethodNode node = new MethodNode(
				ACC_PRIVATE,
				dispatcherMethodName(lo, hi),
				subMethodType().getDescriptor(),
				null,
				throwsExceptions());

		InsnList il = node.instructions;

		int lvOffset = slotOffset() + numOfRegisters();
		int lv_methodIdx = lvOffset + 0;
		int lv_stateIdx  = lvOffset + 1;

		// methodIdx = rp >>> stShiftSegment
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt(stShiftSegment));
		il.add(new InsnNode(IUSHR));
		il.add(new VarInsnNode(ISTORE, lv_methodIdx));

		// stateIdx = (rp & ((1 << stShiftLabelIdx) - 1)) - ((rp & ((1 << stShiftSegment) - 1)) >>> stShiftLabelIdx),
		// as in the run method
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt((1 << stShiftLabelIdx) - 1));
		il.add(new InsnNode(IAND));
		il.add(new VarInsnNode(ILOAD, LV_RESUME));
		il.add(ASMUtils.loadInt((1 << stShiftSegment) - 1));
		il.add(new InsnNode(IAND));
		il.add(ASMUtils.loadInt(stShiftLabelIdx));
		il.add(new InsnNode(IUSHR));
		il.add(new InsnNode(ISUB));
		il.add(new VarInsnNode(ISTORE, lv_stateIdx));

		il.add(new LabelNode());
		il.add(new FrameNode(F_APPEND, 2, new Object[] { Opcodes.INTEGER, Opcodes.INTEGER }, 0, null));

		LabelNode l_error = new LabelNode();
		il.add(dispatch(lo, hi, lv_methodIdx, lv_stateIdx, l_error, () -> {
			InsnList afterCall = new InsnList();
			afterCall.add(new InsnNode(ARETURN));
			return afterCall;
		}));
		il.add(errorState(l_error));

		return node;
	}

	public List<MethodNode> methodNodes() {
		return methodNodes;
	}

}
