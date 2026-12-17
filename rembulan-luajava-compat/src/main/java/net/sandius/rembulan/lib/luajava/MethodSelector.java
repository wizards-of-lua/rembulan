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

package net.sandius.rembulan.lib.luajava;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

class MethodSelector {

	private static @Nullable Integer distance(List<ParameterMapping> parameterMappings, @Nullable Object[] arguments) {
		if (parameterMappings.size() != arguments.length) {
			return null;
		}

		int result = 0;

		for (int i = 0; i < parameterMappings.size(); i++) {
			Integer d = parameterMappings.get(i).accept(DistanceMappingVisitor.INSTANCE, arguments[i]);
			if (d != null) {
				result += d;
			}
			else {
				return null;
			}
		}

		return result;
	}

	// a bridge method with the same parameters as a method that is not a bridge: it only
	// narrows the return type of the method it bridges to. (A bridge method that is the only
	// one with its parameters makes a method of a non-public superclass accessible.)
	private static boolean isCovariantBridge(Method m, Method[] methods) {
		if (m.isBridge()) {
			for (Method other : methods) {
				if (!other.isBridge()
						&& other.getName().equals(m.getName())
						&& Arrays.equals(other.getParameterTypes(), m.getParameterTypes())) {
					return true;
				}
			}
		}
		return false;
	}

	// the index of the candidate whose parameter types are subtypes of all the others' (the most
	// specific one, as in Java), or -1 if there is none
	private static int mostSpecific(List<Class<?>[]> parameterTypes) {
		for (int i = 0; i < parameterTypes.size(); i++) {
			boolean mostSpecific = true;
			for (int j = 0; j < parameterTypes.size() && mostSpecific; j++) {
				mostSpecific = i == j || isMoreSpecific(parameterTypes.get(i), parameterTypes.get(j));
			}
			if (mostSpecific) {
				return i;
			}
		}
		return -1;
	}

	private static boolean isMoreSpecific(Class<?>[] a, Class<?>[] b) {
		for (int i = 0; i < a.length; i++) {
			if (!b[i].isAssignableFrom(a[i])) {
				return false;
			}
		}
		return !Arrays.equals(a, b);
	}

	public static <T> MappedConstructor<T> selectConstructor(Class<T> clazz, @Nullable Object[] arguments)
				throws MethodSelectionException {

		// filter out non-matching methods

		int distance = Integer.MAX_VALUE;
		List<MappedConstructor<T>> best = new ArrayList<>();
		for (Constructor<?> ctor : clazz.getConstructors()) {

			@SuppressWarnings("unchecked")
			MappedConstructor<T> invoker = MappedConstructor.of((Constructor<T>) ctor);

			Integer d = distance(invoker.parameterMappings(), arguments);
			if (d != null) {
				int dd = d;
				if (dd < distance) {
					// the best so far
					best.clear();
					best.add(invoker);
					distance = dd;
				}
				else if (dd == distance) {
					// ambiguous call
					best.add(invoker);
				}
				else {
					// already have a better one than this
				}
			}
		}

		if (best.size() > 1) {
			List<Class<?>[]> parameterTypes = new ArrayList<>();
			for (MappedConstructor<T> c : best) {
				parameterTypes.add(c.constructor().getParameterTypes());
			}
			int i = mostSpecific(parameterTypes);
			if (i >= 0) {
				return best.get(i);
			}

			// ambiguous call
			throw new MethodSelectionException("Ambiguous constructor for class " + clazz.getName());
			// TODO: list conflicting methods
		}
		else if (best.size() == 0) {
			// no method found
			throw new MethodSelectionException("No matching constructor for class " + clazz.getName());
		}
		else {
			return best.get(0);
		}

	}

	public static MappedMethod select(Class<?> clazz, String methodName, boolean isStatic, @Nullable Object[] arguments)
			throws MethodSelectionException {

		int distance = Integer.MAX_VALUE;
		List<MappedMethod> best = new ArrayList<>();

		Method[] methods = clazz.getMethods();
		for (Method m : methods) {
			int mod = m.getModifiers();

			// filter out non-matching methods
			if (Modifier.isPublic(mod)
					&& Modifier.isStatic(mod) == isStatic
					&& m.getName().equals(methodName)
					&& !isCovariantBridge(m, methods)) {

				MappedMethod invoker = MappedMethod.of(m);

				Integer d = distance(invoker.parameterMappings(), arguments);
				if (d != null) {
					int dd = d;
					if (dd < distance) {
						// the best so far
						best.clear();
						best.add(invoker);
						distance = dd;
					}
					else if (dd == distance) {
						// ambiguous call
						best.add(invoker);
					}
					else {
						// already have a better one than this
					}
				}
			}
		}

		if (best.size() > 1) {
			List<Class<?>[]> parameterTypes = new ArrayList<>();
			for (MappedMethod m : best) {
				parameterTypes.add(m.method().getParameterTypes());
			}
			int i = mostSpecific(parameterTypes);
			if (i >= 0) {
				return best.get(i);
			}

			// ambiguous call

			StringBuilder bld = new StringBuilder();
			bld.append("Ambiguous call to method '").append(methodName).append("', candidates are:").append('\n');
			Iterator<MappedMethod> it = best.iterator();
			while (it.hasNext()) {
				MappedMethod m = it.next();
				bld.append('\t').append(m.method());
				if (it.hasNext()) {
					bld.append('\n');
				}
			}
			throw new MethodSelectionException(bld.toString());
		}
		else if (best.size() == 0) {
			// no method found
			throw new IllegalArgumentException("No matching method for name '" + methodName + "'");
		}
		else {
			return best.get(0);
		}
	}

}
