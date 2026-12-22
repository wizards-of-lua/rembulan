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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Finds the functions of a chunk in a new version of it: a function is the same if its
 * {@code function} keyword is at the same place, else if it has the same name among the functions
 * defined in the same function.
 */
final class VersionMatcher {

	private final HotReload.Positions positions;

	private final Map<Class<?>, Class<?>> pairs = new HashMap<>();
	private final Map<Class<?>, List<Class<?>>> outer = new HashMap<>();
	private final List<Class<?>> deleted = new ArrayList<>();

	VersionMatcher(Class<?> oldMain, Class<?> newMain, HotReload.Positions positions) {
		this.positions = Objects.requireNonNull(positions);
		match(oldMain, newMain, Collections.<Class<?>>emptyList());
	}

	// the new version of each function that has one
	Map<Class<?>, Class<?>> pairs() {
		return pairs;
	}

	// the functions around a new version, the innermost first
	List<Class<?>> outer(Class<?> newClass) {
		return Objects.requireNonNull(outer.get(newClass));
	}

	// the functions not found in the new version
	List<Class<?>> deleted() {
		return deleted;
	}

	private void match(Class<?> oldClass, Class<?> newClass, List<Class<?>> around) {
		pairs.put(oldClass, newClass);
		outer.put(newClass, around);
		List<Class<?>> inner = new ArrayList<>();
		inner.add(newClass);
		inner.addAll(around);
		List<Class<?>> olds = FunctionInfo.nested(oldClass);
		List<Class<?>> news = FunctionInfo.nested(newClass);
		Map<Class<?>, Class<?>> found = new HashMap<>();
		// by the position of the function keyword
		for (Class<?> o : olds) {
			FunctionInfo of = FunctionInfo.of(o);
			if (of == null || of.isMainChunk()) {
				continue;
			}
			Position mapped = of.position.map(positions);
			for (Class<?> n : news) {
				FunctionInfo nf = FunctionInfo.of(n);
				if (nf != null && nf.position.equals(mapped)) {
					found.put(o, n);
					news.remove(n);
					break;
				}
			}
		}
		// else by name
		for (Class<?> o : olds) {
			FunctionInfo of = FunctionInfo.of(o);
			if (found.containsKey(o) || of == null || of.name.isEmpty()) {
				continue;
			}
			for (Class<?> n : news) {
				FunctionInfo nf = FunctionInfo.of(n);
				if (nf != null && nf.name.equals(of.name)) {
					found.put(o, n);
					news.remove(n);
					break;
				}
			}
		}
		for (Class<?> o : olds) {
			Class<?> n = found.get(o);
			if (n != null) {
				match(o, n, inner);
			}
			else {
				delete(o);
			}
		}
	}

	private void delete(Class<?> type) {
		deleted.add(type);
		for (Class<?> n : FunctionInfo.nested(type)) {
			delete(n);
		}
	}

}
