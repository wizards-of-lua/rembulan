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

package net.sandius.rembulan.runtime;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Objects;

/**
 * Makes closures of a compiled function; of one without upvalues, there is only one.
 */
final class ClosureFactory {

	private final @Nullable Field instance;
	private final @Nullable Constructor<?> constructor;

	/**
	 * @param type  the class of the function
	 * @param numOfUpvalues  the number of its upvalues
	 * @throws IllegalArgumentException  if it has no constructor for them
	 */
	ClosureFactory(Class<?> type, int numOfUpvalues) {
		this.instance = numOfUpvalues == 0 ? instanceField(type) : null;
		this.constructor = instance == null ? constructor(type, numOfUpvalues) : null;
	}

	private static @Nullable Field instanceField(Class<?> type) {
		for (Field f : type.getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
				f.setAccessible(true);
				return f;
			}
		}
		return null;
	}

	private static Constructor<?> constructor(Class<?> type, int numOfUpvalues) {
		for (Constructor<?> c : type.getDeclaredConstructors()) {
			if (c.getParameterTypes().length == numOfUpvalues) {
				c.setAccessible(true);
				return c;
			}
		}
		throw new IllegalArgumentException("no constructor: " + type.getName());
	}

	Object newClosure(Object[] upvalues) throws ReflectiveOperationException {
		return instance != null
				? instance.get(null)
				: Objects.requireNonNull(constructor).newInstance(upvalues);
	}

}
