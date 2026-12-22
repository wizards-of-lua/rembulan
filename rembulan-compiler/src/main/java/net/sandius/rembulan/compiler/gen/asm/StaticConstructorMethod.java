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

import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import net.sandius.rembulan.runtime.DebugFrame;
import net.sandius.rembulan.runtime.DebugHooks;
import net.sandius.rembulan.runtime.HotReload;
import net.sandius.rembulan.runtime.SuspendedCallers;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.Objects;

import static org.objectweb.asm.Opcodes.ACC_STATIC;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.INVOKESPECIAL;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;
import static org.objectweb.asm.Opcodes.INVOKEVIRTUAL;
import static org.objectweb.asm.Opcodes.NEW;
import static org.objectweb.asm.Opcodes.PUTSTATIC;
import static org.objectweb.asm.Opcodes.RETURN;

class StaticConstructorMethod {

	private final ASMBytecodeEmitter context;
	private final ConstructorMethod ctorMethod;
	private final RunMethod runMethod;

	public StaticConstructorMethod(ASMBytecodeEmitter context, ConstructorMethod ctorMethod, RunMethod runMethod) {
		this.context = Objects.requireNonNull(context);
		this.ctorMethod = Objects.requireNonNull(ctorMethod);
		this.runMethod = Objects.requireNonNull(runMethod);
	}

	public boolean isEmpty() {
		return context.hasUpvalues() && runMethod.constants().isEmpty()
				&& context.debugInfo().resumptionLines().isEmpty()
				&& !context.compilerSettings.debugHooks();
	}

	public MethodNode methodNode() {

		MethodNode node = new MethodNode(ACC_STATIC, "<clinit>", "()V", null, null);

		InsnList il = node.instructions;

		LabelNode begin = new LabelNode();
		LabelNode end = new LabelNode();

		il.add(begin);

		if (!context.hasUpvalues()) {
			il.add(new TypeInsnNode(NEW, context.thisClassType().getInternalName()));
			il.add(new InsnNode(DUP));

			il.add(new MethodInsnNode(
					INVOKESPECIAL,
					context.thisClassType().getInternalName(),
					"<init>",
					ctorMethod.methodType().getDescriptor(),
					false));

			il.add(new FieldInsnNode(
					PUTSTATIC,
					context.thisClassType().getInternalName(),
					context.instanceFieldName(),
					context.thisClassType().getDescriptor()));
		}

		il.add(runMethod.constants().instantiateInsns());

		if (!context.debugInfo().resumptionLines().isEmpty()) {
			// the line of each resumption point (SuspendedCallers)
			il.add(longString(SuspendedCallers.encodeLines(context.debugInfo().resumptionLines())));
			il.add(new FieldInsnNode(
					PUTSTATIC,
					context.thisClassType().getInternalName(),
					SuspendedCallers.LINES_FIELD_NAME,
					Type.getDescriptor(String.class)));
		}

		if (context.compilerSettings.debugHooks()) {
			// the debug info and the function's description
			il.add(longString(context.debugInfo().build().encode()));
			il.add(new FieldInsnNode(
					PUTSTATIC,
					context.thisClassType().getInternalName(),
					DebugFrame.DEBUG_FIELD_NAME,
					Type.getDescriptor(String.class)));
			il.add(longString(context.functionInfo().encode()));
			il.add(new FieldInsnNode(
					PUTSTATIC,
					context.thisClassType().getInternalName(),
					HotReload.FUNCTION_FIELD_NAME,
					Type.getDescriptor(String.class)));

			// the breakpoints of the chunk, one per line
			il.add(new LdcInsnNode(context.sourceFile()));
			il.add(ASMUtils.loadInt(context.debugInfo().maxLine() + 1));
			il.add(new MethodInsnNode(
					INVOKESTATIC,
					Type.getInternalName(DebugHooks.class),
					"lines",
					Type.getMethodDescriptor(Type.getType("[Z"), Type.getType(String.class), Type.INT_TYPE),
					false));
			il.add(new FieldInsnNode(
					PUTSTATIC,
					context.thisClassType().getInternalName(),
					DebugHooks.LINES_FIELD_NAME,
					"[Z"));
		}

		il.add(new InsnNode(RETURN));
		il.add(end);

		return node;
	}


	/** Loads a string that may be too long for a constant: in pieces (it is ASCII). */
	private static InsnList longString(String s) {
		InsnList il = new InsnList();
		final int piece = 60000;
		il.add(new LdcInsnNode(s.substring(0, Math.min(piece, s.length()))));
		for (int i = piece; i < s.length(); i += piece) {
			il.add(new LdcInsnNode(s.substring(i, Math.min(i + piece, s.length()))));
			il.add(new MethodInsnNode(
					INVOKEVIRTUAL,
					Type.getInternalName(String.class),
					"concat",
					Type.getMethodDescriptor(Type.getType(String.class), Type.getType(String.class)),
					false));
		}
		return il;
	}

}
