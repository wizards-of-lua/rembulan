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

import net.sandius.rembulan.compiler.gen.asm.helpers.ExecutionContextMethods;
import net.sandius.rembulan.runtime.ExecutionContext;
import net.sandius.rembulan.runtime.ResolvedControlThrowable;
import net.sandius.rembulan.runtime.UnresolvedControlThrowable;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ATHROW;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.F_FULL;
import static org.objectweb.asm.Opcodes.F_SAME1;
import static org.objectweb.asm.Opcodes.IFNE;
import static org.objectweb.asm.Opcodes.INSTANCEOF;
import static org.objectweb.asm.Opcodes.RETURN;

/**
 * The call and return hooks of code compiled with debug hooks, in the {@code invoke} and
 * {@code resume} methods (local 0 = this, local 1 = the execution context): a function that
 * starts calls {@link ExecutionContext#callHook()}; one that ends, by a return, a tail call or an
 * error, calls {@link ExecutionContext#returnHook()}. A pause or a yield (a control throwable)
 * doesn't end it.
 */
final class DebugHookInsns {

	private DebugHookInsns() {
	}

	/** The call of the call hook, at the start of {@code invoke}. */
	static InsnList callHook() {
		InsnList il = new InsnList();
		il.add(new VarInsnNode(ALOAD, 1));
		il.add(ExecutionContextMethods.callHook());
		return il;
	}

	/**
	 * The call of the run method {@code runInvoke} (its arguments already on the stack), the
	 * return hook after it, and the return; the return hook is also called when it throws
	 * anything but a control throwable.
	 */
	static InsnList runAndReturn(MethodNode node, Type thisType, AbstractInsnNode runInvoke) {
		InsnList il = new InsnList();
		LabelNode tryStart = new LabelNode();
		LabelNode tryEnd = new LabelNode();
		LabelNode handler = new LabelNode();
		LabelNode rethrow = new LabelNode();

		il.add(tryStart);
		il.add(runInvoke);
		il.add(tryEnd);
		il.add(new VarInsnNode(ALOAD, 1));
		il.add(ExecutionContextMethods.returnHook());
		il.add(new InsnNode(RETURN));

		il.add(handler);
		il.add(new FrameNode(F_FULL,
				2, new Object[] { thisType.getInternalName(), Type.getInternalName(ExecutionContext.class) },
				1, new Object[] { Type.getInternalName(Throwable.class) }));
		il.add(new InsnNode(DUP));
		il.add(new TypeInsnNode(INSTANCEOF, Type.getInternalName(ResolvedControlThrowable.class)));
		il.add(new JumpInsnNode(IFNE, rethrow));
		il.add(new InsnNode(DUP));
		il.add(new TypeInsnNode(INSTANCEOF, Type.getInternalName(UnresolvedControlThrowable.class)));
		il.add(new JumpInsnNode(IFNE, rethrow));
		il.add(new VarInsnNode(ALOAD, 1));
		il.add(ExecutionContextMethods.returnHook());
		il.add(rethrow);
		il.add(new FrameNode(F_SAME1, 0, null, 1, new Object[] { Type.getInternalName(Throwable.class) }));
		il.add(new InsnNode(ATHROW));

		node.tryCatchBlocks.add(new TryCatchBlockNode(tryStart, tryEnd, handler, null));
		return il;
	}

}
