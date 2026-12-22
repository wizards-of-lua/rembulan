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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The shape of an expression or statement in the debug info of code compiled with debug hooks:
 * a hash of its text, in which each local and each function literal is a placeholder, and the
 * positions the placeholders stand for (of a local, where it is declared). Two versions of the
 * code have the same expression if the shapes are equal once the positions of the old one are
 * mapped. Its string form is {@code <hash>}, then {@code /<position>} per placeholder.
 */
public final class Shape {

	private final long hash;
	private final List<Position> positions;

	/**
	 * @param hash  the hash of the text
	 * @param positions  the positions of the placeholders, in their order in the text
	 */
	public Shape(long hash, List<Position> positions) {
		this.hash = hash;
		this.positions = Collections.unmodifiableList(new ArrayList<>(positions));
	}

	static Shape parse(String s) {
		String[] parts = s.split("/");
		List<Position> positions = new ArrayList<>();
		for (int i = 1; i < parts.length; i++) {
			positions.add(Position.parse(parts[i]));
		}
		return new Shape(Long.parseUnsignedLong(parts[0], 16), positions);
	}

	Shape map(HotReload.Positions mapping) {
		List<Position> mapped = new ArrayList<>();
		for (Position p : positions) {
			mapped.add(p.map(mapping));
		}
		return new Shape(hash, mapped);
	}

	@Override
	public boolean equals(@Nullable Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		Shape that = (Shape) o;
		return hash == that.hash && positions.equals(that.positions);
	}

	@Override
	public int hashCode() {
		return Objects.hash(hash, positions);
	}

	@Override
	public String toString() {
		StringBuilder sb = new StringBuilder(Long.toHexString(hash));
		for (Position p : positions) {
			sb.append('/').append(p);
		}
		return sb.toString();
	}

}
