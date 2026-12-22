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

package net.sandius.rembulan.compiler.gen.asm;

import net.sandius.rembulan.Variable;
import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.ref.WeakReference;
import java.util.Objects;

import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_STATIC;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ARETURN;
import static org.objectweb.asm.Opcodes.ASTORE;
import static org.objectweb.asm.Opcodes.CHECKCAST;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.F_APPEND;
import static org.objectweb.asm.Opcodes.GETFIELD;
import static org.objectweb.asm.Opcodes.GETSTATIC;
import static org.objectweb.asm.Opcodes.IFNULL;
import static org.objectweb.asm.Opcodes.IF_ACMPNE;
import static org.objectweb.asm.Opcodes.INVOKESPECIAL;
import static org.objectweb.asm.Opcodes.INVOKEVIRTUAL;
import static org.objectweb.asm.Opcodes.NEW;
import static org.objectweb.asm.Opcodes.PUTSTATIC;

/**
 * The static method that gives a closure of a function with upvalues: the closure it gave
 * last if that closure's upvalues are the given ones, a new closure otherwise, as Lua 5.3
 * caches the last closure of each prototype. The class is the only object per prototype, so
 * the cache is a static field that is not final ({@link ASMBytecodeEmitter#cacheFieldName()}).
 * That is safe: it holds the closure by a weak reference, so it keeps nothing alive; it gives
 * a closure again only for the very same upvalues; and a race between threads, as it is not
 * synchronised, can only make a closure new.
 */
class ClosureMethod {

	private final ASMBytecodeEmitter context;
	private final ConstructorMethod ctorMethod;

	public ClosureMethod(ASMBytecodeEmitter context, ConstructorMethod ctorMethod) {
		this.context = Objects.requireNonNull(context);
		this.ctorMethod = Objects.requireNonNull(ctorMethod);
	}

	public static String methodName() {
		return "closure";
	}

	public static Type methodType(Type fnType, int numOfUpvalues) {
		return Type.getMethodType(
				fnType,
				ASMUtils.fillTypes(Type.getType(Variable.class), numOfUpvalues));
	}

	public MethodNode methodNode() {
		Type fnType = context.thisClassType();
		int numOfUpvalues = context.fn.upvals().size();

		MethodNode node = new MethodNode(
				ACC_PUBLIC + ACC_STATIC,
				methodName(),
				methodType(fnType, numOfUpvalues).getDescriptor(),
				null,
				null);

		InsnList il = node.instructions;

		int lv_cache = numOfUpvalues;
		int lv_closure = numOfUpvalues + 1;

		LabelNode miss = new LabelNode();

		il.add(new FieldInsnNode(
				GETSTATIC,
				fnType.getInternalName(),
				ASMBytecodeEmitter.cacheFieldName(),
				Type.getDescriptor(WeakReference.class)));
		il.add(new VarInsnNode(ASTORE, lv_cache));
		il.add(new VarInsnNode(ALOAD, lv_cache));
		il.add(new JumpInsnNode(IFNULL, miss));

		il.add(new VarInsnNode(ALOAD, lv_cache));
		il.add(new MethodInsnNode(
				INVOKEVIRTUAL,
				Type.getInternalName(WeakReference.class),
				"get",
				Type.getMethodDescriptor(Type.getType(Object.class)),
				false));
		il.add(new TypeInsnNode(CHECKCAST, fnType.getInternalName()));
		il.add(new VarInsnNode(ASTORE, lv_closure));
		il.add(new VarInsnNode(ALOAD, lv_closure));
		il.add(new JumpInsnNode(IFNULL, miss));

		// the same upvalues, as they are now; not the kept ones: a closure given again keeps them
		// as they were
		int used = numOfUpvalues - context.fn.keptUpvalues();
		for (int idx = 0; idx < used; idx++) {
			il.add(new VarInsnNode(ALOAD, lv_closure));
			il.add(new FieldInsnNode(
					GETFIELD,
					fnType.getInternalName(),
					context.getUpvalueFieldName(context.fn.upvals().get(idx)),
					Type.getDescriptor(Variable.class)));
			il.add(new VarInsnNode(ALOAD, idx));
			il.add(new JumpInsnNode(IF_ACMPNE, miss));
		}

		il.add(new VarInsnNode(ALOAD, lv_closure));
		il.add(new InsnNode(ARETURN));

		il.add(miss);
		il.add(new FrameNode(F_APPEND, 1, new Object[] { Type.getInternalName(WeakReference.class) }, 0, null));

		il.add(new TypeInsnNode(NEW, fnType.getInternalName()));
		il.add(new InsnNode(DUP));
		for (int i = 0; i < numOfUpvalues; i++) {
			il.add(new VarInsnNode(ALOAD, i));
		}
		il.add(new MethodInsnNode(
				INVOKESPECIAL,
				fnType.getInternalName(),
				"<init>",
				ctorMethod.methodType().getDescriptor(),
				false));
		il.add(new VarInsnNode(ASTORE, lv_closure));

		il.add(new TypeInsnNode(NEW, Type.getInternalName(WeakReference.class)));
		il.add(new InsnNode(DUP));
		il.add(new VarInsnNode(ALOAD, lv_closure));
		il.add(ASMUtils.ctor(WeakReference.class, Object.class));
		il.add(new FieldInsnNode(
				PUTSTATIC,
				fnType.getInternalName(),
				ASMBytecodeEmitter.cacheFieldName(),
				Type.getDescriptor(WeakReference.class)));

		il.add(new VarInsnNode(ALOAD, lv_closure));
		il.add(new InsnNode(ARETURN));

		return node;
	}

}
