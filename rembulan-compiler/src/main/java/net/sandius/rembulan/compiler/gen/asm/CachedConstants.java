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

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.compiler.gen.asm.helpers.ASMUtils;
import net.sandius.rembulan.compiler.gen.asm.helpers.BoxedPrimitivesMethods;
import net.sandius.rembulan.impl.PackedConstants;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.objectweb.asm.Opcodes.*;

/**
 * The constants of a compiled function, created once in the static initialiser of its class.
 *
 * <p>The first {@link #MAX_FIELDS} constants get a static field each. Further constants, and
 * long strings, are packed into the static array {@code _k} (see {@link PackedConstants}), so that
 * a large chunk exceeds neither the size limit of the static initialiser, nor that of the constant
 * pool, nor that of a string constant.</p>
 *
 * <p>Code compiled without const caching creates its constants where it uses them, and asks
 * {@link #loadsInline(Object)} first: the same limits keep the constants the class file can't
 * hold in the code (beyond the first {@link #MAX_FIELDS}, and long strings) here.</p>
 */
class CachedConstants {

	static final int MAX_FIELDS = 1000;
	static final int MAX_FIELD_STRING_LENGTH = 1024;

	private static final String ARRAY_FIELD_NAME = "_k";
	private static final Type ARRAY_TYPE = ASMUtils.arrayTypeFor(Object.class);

	private final Type ownerClassType;

	private final List<RunMethod.ConstFieldInstance> fields;
	private final Map<Object, RunMethod.ConstFieldInstance> fieldsByValue;

	private final List<Object> packed;
	private final Map<Object, Integer> packedIndices;

	/** Code compiled without const caching: the constants it creates where it uses them, by key. */
	private final Set<Object> inline;

	CachedConstants(Type ownerClassType) {
		this.ownerClassType = Objects.requireNonNull(ownerClassType);
		this.fields = new ArrayList<>();
		this.fieldsByValue = new HashMap<>();
		this.packed = new ArrayList<>();
		this.packedIndices = new HashMap<>();
		this.inline = new HashSet<>();
	}

	/**
	 * For code compiled without const caching: returns {@code true} if the code creates the
	 * constant {@code value} where it uses it, {@code false} if it takes it from these constants
	 * ({@link #accessInsns(Object)}). As many constants as get a field with const caching are
	 * created in the code; further ones and long strings would exceed the limits of the class file.
	 *
	 * @param value  the constant
	 * @return  {@code true} if the code creates {@code value} where it uses it
	 */
	public boolean loadsInline(Object value) {
		if (isLongString(value)) {
			return false;
		}
		Object key = keyOf(value);
		if (inline.contains(key)) {
			return true;
		}
		else if (inline.size() < MAX_FIELDS) {
			inline.add(key);
			return true;
		}
		else {
			return false;
		}
	}

	public boolean isEmpty() {
		return fields.isEmpty() && packed.isEmpty();
	}

	public InsnList accessInsns(Object value) {
		Object key = keyOf(value);
		RunMethod.ConstFieldInstance cfi = fieldsByValue.get(key);
		if (cfi != null) {
			return cfi.accessInsns();
		}

		Integer idx = packedIndices.get(key);
		if (idx != null) {
			return packedAccessInsns(value, idx);
		}

		if (fields.size() < MAX_FIELDS && !isLongString(value)) {
			cfi = newConstFieldInstance(value, fields.size());
			fields.add(cfi);
			fieldsByValue.put(key, cfi);
			return cfi.accessInsns();
		}
		else {
			idx = packed.size();
			packed.add(Objects.requireNonNull(value));
			packedIndices.put(key, idx);
			return packedAccessInsns(value, idx);
		}
	}

	/**
	 * The key of a constant: a float by its bits, as {@code Double.equals} takes all NaNs as
	 * equal, whatever their sign.
	 */
	private static Object keyOf(Object value) {
		return value instanceof Double ? new FloatKey((Double) value) : value;
	}

	private static final class FloatKey {

		private final long bits;

		FloatKey(double value) {
			this.bits = Double.doubleToRawLongBits(value);
		}

		@Override
		public boolean equals(@Nullable Object o) {
			return o instanceof FloatKey && ((FloatKey) o).bits == bits;
		}

		@Override
		public int hashCode() {
			return Long.hashCode(bits);
		}

	}

	private static boolean isLongString(Object value) {
		return value instanceof ByteString && ((ByteString) value).length() > MAX_FIELD_STRING_LENGTH;
	}

	private static Type typeOf(Object value) {
		if (value instanceof Long) return Type.getType(Long.class);
		else if (value instanceof Double) return Type.getType(Double.class);
		else if (value instanceof ByteString) return Type.getType(ByteString.class);
		else throw new UnsupportedOperationException("Illegal constant: " + value);
	}

	private RunMethod.ConstFieldInstance newConstFieldInstance(final Object value, int idx) {
		Objects.requireNonNull(value);

		String fieldName = "_k_" + idx;

		if (value instanceof Double || value instanceof Long) {
			return new RunMethod.ConstFieldInstance(value, fieldName, ownerClassType, typeOf(value)) {
				@Override
				public void doInstantiate(InsnList il) {
					il.add(BoxedPrimitivesMethods.loadBoxedConstant(value));
				}
			};
		}
		else if (value instanceof ByteString) {
			return new RunMethod.ConstFieldInstance(value, fieldName, ownerClassType, typeOf(value)) {
				@Override
				public void doInstantiate(InsnList il) {
					il.add(BytecodeEmitVisitor.newByteString((ByteString) value));
				}
			};
		}
		else {
			throw new UnsupportedOperationException("Illegal constant: " + value);
		}
	}

	private InsnList packedAccessInsns(Object value, int idx) {
		InsnList il = new InsnList();
		il.add(new FieldInsnNode(
				GETSTATIC,
				ownerClassType.getInternalName(),
				ARRAY_FIELD_NAME,
				ARRAY_TYPE.getDescriptor()));
		il.add(ASMUtils.loadIntWithoutConstant(idx));
		il.add(new InsnNode(AALOAD));
		il.add(new TypeInsnNode(CHECKCAST, typeOf(value).getInternalName()));
		return il;
	}

	public List<FieldNode> fieldNodes() {
		List<FieldNode> result = new ArrayList<>();
		for (RunMethod.ConstFieldInstance cfi : fields) {
			result.add(cfi.fieldNode());
		}
		if (!packed.isEmpty()) {
			result.add(new FieldNode(
					ACC_PRIVATE + ACC_STATIC + ACC_FINAL,
					ARRAY_FIELD_NAME,
					ARRAY_TYPE.getDescriptor(),
					null,
					null));
		}
		return result;
	}

	public InsnList instantiateInsns() {
		InsnList il = new InsnList();

		for (RunMethod.ConstFieldInstance cfi : fields) {
			il.add(cfi.instantiateInsns());
		}

		if (!packed.isEmpty()) {
			List<String> chunks = PackedConstants.pack(packed);
			il.add(ASMUtils.loadInt(chunks.size()));
			il.add(new TypeInsnNode(ANEWARRAY, Type.getInternalName(String.class)));
			for (int i = 0; i < chunks.size(); i++) {
				il.add(new InsnNode(DUP));
				il.add(ASMUtils.loadInt(i));
				il.add(new LdcInsnNode(chunks.get(i)));
				il.add(new InsnNode(AASTORE));
			}
			il.add(new MethodInsnNode(
					INVOKESTATIC,
					Type.getInternalName(PackedConstants.class),
					"unpack",
					Type.getMethodDescriptor(ARRAY_TYPE, ASMUtils.arrayTypeFor(String.class)),
					false));
			il.add(new FieldInsnNode(
					PUTSTATIC,
					ownerClassType.getInternalName(),
					ARRAY_FIELD_NAME,
					ARRAY_TYPE.getDescriptor()));
		}

		return il;
	}

}
