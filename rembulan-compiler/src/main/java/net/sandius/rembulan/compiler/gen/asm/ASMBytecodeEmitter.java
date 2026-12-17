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

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.CompilerSettings;
import net.sandius.rembulan.compiler.FunctionId;
import net.sandius.rembulan.compiler.IRFunc;
import net.sandius.rembulan.compiler.analysis.DependencyInfo;
import net.sandius.rembulan.compiler.analysis.LivenessAnalyser;
import net.sandius.rembulan.compiler.analysis.LivenessInfo;
import net.sandius.rembulan.compiler.analysis.SlotAllocInfo;
import net.sandius.rembulan.compiler.analysis.TypeInfo;
import net.sandius.rembulan.compiler.gen.BytecodeEmitter;
import net.sandius.rembulan.compiler.gen.ClassNameTranslator;
import net.sandius.rembulan.compiler.gen.CompiledClass;
import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import net.sandius.rembulan.compiler.gen.asm.helpers.InvokableMethods;
import net.sandius.rembulan.compiler.gen.asm.helpers.InvokeKind;
import net.sandius.rembulan.compiler.ir.AbstractVar;
import net.sandius.rembulan.compiler.ir.BasicBlock;
import net.sandius.rembulan.compiler.ir.BodyNode;
import net.sandius.rembulan.compiler.ir.Closure;
import net.sandius.rembulan.compiler.ir.UpLoad;
import net.sandius.rembulan.compiler.ir.UpStore;
import net.sandius.rembulan.compiler.ir.UpVar;
import net.sandius.rembulan.compiler.ir.Var;
import net.sandius.rembulan.impl.DefaultSavedState;
import net.sandius.rembulan.runtime.DebugFrame;
import net.sandius.rembulan.runtime.DebugHooks;
import net.sandius.rembulan.runtime.FunctionDefinition;
import net.sandius.rembulan.runtime.HotReload;
import net.sandius.rembulan.runtime.SuspendedCallers;
import net.sandius.rembulan.util.ByteVector;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.util.CheckClassAdapter;
import org.objectweb.asm.util.TraceClassVisitor;

import java.io.PrintWriter;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.objectweb.asm.Opcodes.ACC_FINAL;
import static org.objectweb.asm.Opcodes.ACC_PRIVATE;
import static org.objectweb.asm.Opcodes.ACC_PROTECTED;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_STATIC;
import static org.objectweb.asm.Opcodes.ACC_SUPER;
import static org.objectweb.asm.Opcodes.ACC_TRANSIENT;
import static org.objectweb.asm.Opcodes.ACC_VOLATILE;
import static org.objectweb.asm.Opcodes.V1_7;

public class ASMBytecodeEmitter extends BytecodeEmitter {

	/** The parameter slots a JVM method may have, {@code this} included. */
	private static final int JVM_PARAMETER_SLOTS = 255;

	/**
	 * Returns the most registers a function may have: each is a parameter of its {@code run}
	 * method (and of its segments), after {@code this}, the execution context, the resumption
	 * point and, for a vararg function, the varargs ({@link RunMethod}).
	 *
	 * @param vararg  {@code true} for a vararg function
	 * @return  the most registers
	 */
	public static int maxRegisters(boolean vararg) {
		return JVM_PARAMETER_SLOTS - 3 - (vararg ? 1 : 0);
	}

	/**
	 * Returns the most upvalues a function may have: each is a parameter of its constructor,
	 * after {@code this} ({@link ConstructorMethod}).
	 *
	 * @return  the most upvalues
	 */
	public static int maxUpvalues() {
		return JVM_PARAMETER_SLOTS - 1;
	}

	public final IRFunc fn;
	public final SlotAllocInfo slots;
	public final TypeInfo types;
	public final DependencyInfo deps;

	public final CompilerSettings compilerSettings;
	public final ClassNameTranslator classNameTranslator;

	private final String sourceFile;

	private final ClassNode classNode;

	private final HashMap<UpVar, String> upvalueFieldNames;

	private boolean verifyAndPrint;

	private final DebugInfoBuilder debugInfo = new DebugInfoBuilder();

	public ASMBytecodeEmitter(
			IRFunc fn,
			SlotAllocInfo slots,
			TypeInfo types,
			DependencyInfo deps,
			CompilerSettings compilerSettings,
			ClassNameTranslator classNameTranslator,
			String sourceFile) {

		this.fn = Objects.requireNonNull(fn);
		this.slots = Objects.requireNonNull(slots);
		this.types = Objects.requireNonNull(types);
		this.deps = Objects.requireNonNull(deps);

		this.compilerSettings = Objects.requireNonNull(compilerSettings);
		this.classNameTranslator = Objects.requireNonNull(classNameTranslator);
		this.sourceFile = Objects.requireNonNull(sourceFile);

		classNode = new ClassNode();

		upvalueFieldNames = new HashMap<>();

		String s = System.getProperty("net.sandius.rembulan.compiler.VerifyAndPrint");
		verifyAndPrint = s != null && "true".equals(s.trim().toLowerCase());
	}

	DebugInfoBuilder debugInfo() {
		return debugInfo;
	}

	private LivenessInfo liveness;

	/** The liveness of the variables, for the debug info (computed when first asked). */
	LivenessInfo liveness() {
		if (liveness == null) {
			liveness = LivenessAnalyser.computeLiveness(fn);
		}
		return liveness;
	}

	String sourceFile() {
		return sourceFile;
	}

	int kind() {
		return InvokeKind.adjust_nativeKind(InvokeKind.encode(fn.params().size(), fn.isVararg()));
	}

	String thisClassName() {
		return fn.id().toClassName(classNameTranslator);
	}

	Type thisClassType() {
		return ASMUtils.typeForClassName(thisClassName());
	}

	Type superClassType() {
		return Type.getType(InvokeKind.nativeClassForKind(kind()));
	}

	Type parentClassType() {
		FunctionId parentId = fn.id().parent();
		return parentId != null
				? ASMUtils.typeForClassName(parentId.toClassName(classNameTranslator))
				: null;
	}

	public Type savedStateClassType() {
		return Type.getType(DefaultSavedState.class);
	}

	Type invokeMethodType() {
		return InvokableMethods.invoke_method(kind()).getMethodType();
	}

	public boolean hasUpvalues() {
		return !fn.upvals().isEmpty();
	}

	public int numOfParameters() {
		return fn.params().size();
	}

	public boolean isVararg() {
		return fn.isVararg();
	}

	private void addInnerClassLinks() {
		String ownInternalName = thisClassType().getInternalName();

		// parent
		if (parentClassType() != null) {
			String parentInternalName = parentClassType().getInternalName();

			// assume (parentInternalName + "$") is the prefix of ownInternalName
			String suffix = ownInternalName.substring(parentInternalName.length() + 1);

			classNode.innerClasses.add(new InnerClassNode(
					ownInternalName,
					parentInternalName,
					suffix,
					ACC_PUBLIC + ACC_STATIC));
		}

		List<FunctionId> nestedIds = new ArrayList<>(deps.nestedRefs());
		Collections.sort(nestedIds, FunctionId.LEXICOGRAPHIC_COMPARATOR);

		for (FunctionId childId : nestedIds) {
			String childClassName = childId.toClassName(classNameTranslator);
			String childInternalName = ASMUtils.typeForClassName(childClassName).getInternalName();

			// assume (ownInternalName + "$") is the prefix of childName
			String suffix = childInternalName.substring(ownInternalName.length() + 1);

			classNode.innerClasses.add(new InnerClassNode(
					childInternalName,
					ownInternalName,
					suffix,
					ACC_PUBLIC + ACC_STATIC));
		}
	}

	enum NestedInstanceKind {
		Pure,
		Closed,
		Open
	}

	protected static NestedInstanceKind functionKind(IRFunc fn) {
		if (fn.upvals().isEmpty()) {
			return NestedInstanceKind.Pure;
		}
		else {
			for (AbstractVar uv : fn.upvals()) {
				if (uv instanceof Var) {
					return NestedInstanceKind.Open;
				}
			}
			return NestedInstanceKind.Closed;
		}
	}

	public static String instanceFieldName() {
		return "INSTANCE";
	}

	private FieldNode instanceField() {
		return new FieldNode(
				ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
				instanceFieldName(),
				thisClassType().getDescriptor(),
				null,
				null);
	}

	/** The last closure of a function with upvalues, held weakly ({@link ClosureMethod}). */
	static String cacheFieldName() {
		return "$cache";
	}

	private FieldNode cacheField() {
		return new FieldNode(
				ACC_PRIVATE + ACC_STATIC,
				cacheFieldName(),
				Type.getDescriptor(WeakReference.class),
				null,
				null);
	}

	private static String toFieldName(String n) {
		return n;  // TODO
	}

	private static String ensureUnique(Collection<String> ss, String s) {
		int idx = 0;
		String prefix = s;

		while (ss.contains(s)) {
			s = prefix + "_" + (idx++);
		}

		return s;
	}

	/** Where the function is defined, and its parameters ({@link FunctionDefinition#FIELD_NAME}). */
	private String definition() {
		int line = fn.id().isRoot() ? 0 : fn.line();
		String origin = fn.origin();
		if (line == 0 && origin != null && !fn.id().isRoot()) {
			int dot = origin.indexOf('.');
			try {
				line = Integer.parseInt(origin.substring(0, dot > 0 ? dot : origin.length()));
			}
			catch (NumberFormatException ex) {
				// not known
			}
		}
		return line + ":" + (fn.id().isRoot() ? 0 : fn.endLine()) + ":" + fn.params().size() + ":"
				+ (fn.hasVarargParameter() ? 1 : 0);
	}

	/** The description of the function for a hot reload ({@link HotReload#FUNCTION_FIELD_NAME}). */
	private void describeFunction() {
		List<String> upvalues = new ArrayList<>();
		for (UpVar uv : fn.upvals()) {
			upvalues.add(getUpvalueFieldName(uv) + "=" + uv.name().value() + "@"
					+ (uv.origin() != null ? uv.origin() : "0.0"));
		}
		List<String> nested = new ArrayList<>();
		for (Iterator<BasicBlock> it = fn.code().blockIterator(); it.hasNext(); ) {
			for (BodyNode n : it.next().body()) {
				if (n instanceof Closure) {
					String name = ((Closure) n).id().toClassName(classNameTranslator);
					if (!nested.contains(name)) {
						nested.add(name);
					}
				}
			}
		}
		debugInfo.function(fn.origin() != null ? fn.origin() : "0.0|", fn.isVararg(),
				slots.numSlots() + (fn.isVararg() ? 1 : 0), upvalues, nested);
	}

	private static String preferredUpvalueName(UpVar uv) {
		return uv.name().value();
	}

	/**
	 * The upvalues the function's code uses: with debug hooks, every function captures
	 * {@code _ENV} for a hot reload (a new version may use a global); one the code doesn't use
	 * gets a field name with a leading {@code $}, which the debug library does not see.
	 */
	private Set<UpVar> usedUpvalues() {
		Set<UpVar> used = new HashSet<>();
		for (Iterator<BasicBlock> it = fn.code().blockIterator(); it.hasNext(); ) {
			for (BodyNode n : it.next().body()) {
				if (n instanceof UpLoad) {
					used.add(((UpLoad) n).upval());
				}
				else if (n instanceof UpStore) {
					used.add(((UpStore) n).upval());
				}
				else if (n instanceof Closure) {
					for (Object a : ((Closure) n).args()) {
						if (a instanceof UpVar) {
							used.add((UpVar) a);
						}
					}
				}
			}
		}
		return used;
	}

	private void addUpvalueFields() {
		Set<UpVar> used = compilerSettings.debugHooks() ? usedUpvalues() : null;
		for (UpVar uv : fn.upvals()) {
			String preferred = preferredUpvalueName(uv);
			if (used != null && !used.contains(uv) && uv.name().value().equals("_ENV")) {
				preferred = "$" + preferred;
			}
			String name = toFieldName(ensureUnique(upvalueFieldNames.values(), preferred));
			upvalueFieldNames.put(uv, name);

			FieldNode fieldNode = new FieldNode(
					ACC_PROTECTED + ACC_FINAL,
					name,
					Type.getDescriptor(Variable.class),
					null,
					null);

			classNode.fields.add(fieldNode);
		}
	}

	public String getUpvalueFieldName(UpVar uv) {
		String name = upvalueFieldNames.get(uv);
		if (name == null) {
			throw new IllegalArgumentException("upvalue field name is null for upvalue " + uv);
		}
		return name;
	}

	public ClassNode classNode() {
		classNode.version = V1_7;
		classNode.access = ACC_PUBLIC + ACC_SUPER;
		classNode.name = thisClassType().getInternalName();
		classNode.superName = superClassType().getInternalName();
		classNode.sourceFile = sourceFile;

		addInnerClassLinks();

		if (!hasUpvalues()) {
			classNode.fields.add(instanceField());
		}
		else {
			classNode.fields.add(cacheField());
		}

		addUpvalueFields();

		RunMethod runMethod = new RunMethod(this);

		classNode.fields.addAll(runMethod.constants().fieldNodes());

		// the chunk and the lines where a call may wait: for the callers that an error passes
		// after a resume (SuspendedCallers)
		classNode.fields.add(new FieldNode(
				ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
				DebugFrame.CHUNK_FIELD_NAME,
				Type.getDescriptor(String.class),
				null,
				sourceFile));
		// where the function is defined, and its parameters: for debug.getinfo
		classNode.fields.add(new FieldNode(
				ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
				FunctionDefinition.FIELD_NAME,
				Type.getDescriptor(String.class),
				null,
				definition()));
		if (debugInfo.hasResumptionLines()) {
			// set in the static initialiser: it may be longer than a constant string can be
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
					SuspendedCallers.LINES_FIELD_NAME,
					Type.getDescriptor(String.class),
					null,
					null));
		}

		if (compilerSettings.debugHooks()) {
			// set in the static initialiser: it may be longer than a constant string can be
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
					DebugFrame.DEBUG_FIELD_NAME,
					Type.getDescriptor(String.class),
					null,
					null));
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_STATIC,
					DebugHooks.LINES_FIELD_NAME,
					"[Z",
					null,
					null));
			// hot reload: the function's description, the redirect to a new version
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_FINAL + ACC_STATIC,
					HotReload.FUNCTION_FIELD_NAME,
					Type.getDescriptor(String.class),
					null,
					null));
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_STATIC + ACC_VOLATILE,
					HotReload.SWAP_FIELD_NAME,
					Type.getDescriptor(Object.class),
					null,
					null));
			classNode.fields.add(new FieldNode(
					ACC_PUBLIC + ACC_VOLATILE + ACC_TRANSIENT,
					HotReload.NEXT_FIELD_NAME,
					Type.getDescriptor(Object.class),
					null,
					null));
			describeFunction();
		}

		ConstructorMethod ctor = new ConstructorMethod(this);

		classNode.methods.add(ctor.methodNode());
		if (hasUpvalues()) {
			classNode.methods.add(new ClosureMethod(this, ctor).methodNode());
		}
		classNode.methods.add(new InvokeMethod(this, runMethod).methodNode());
		classNode.methods.add(new ResumeMethod(this, runMethod).methodNode());
		classNode.methods.addAll(runMethod.methodNodes());

		if (runMethod.usesSnapshotMethod()) {
			classNode.methods.add(runMethod.snapshotMethodNode());
		}

		StaticConstructorMethod staticCtor = new StaticConstructorMethod(this, ctor, runMethod);
		if (!staticCtor.isEmpty()) {
			classNode.methods.add(staticCtor.methodNode());
		}

		return classNode;
	}

	private byte[] classNodeToBytes(ClassNode classNode) {
		ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		classNode.accept(writer);
		byte[] bytes = writer.toByteArray();

		// verify bytecode

		if (verifyAndPrint) {
			ClassReader reader = new ClassReader(bytes);
			ClassVisitor tracer = new TraceClassVisitor(new PrintWriter(System.out));
			ClassVisitor checker = new CheckClassAdapter(tracer, true);
			reader.accept(checker, 0);
		}

		return bytes;
	}

	@Override
	public CompiledClass emit() {
		ClassNode classNode = classNode();
		byte[] bytes = classNodeToBytes(classNode);
		return new CompiledClass(thisClassName(), ByteVector.wrap(bytes));
	}

}
