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

import java.util.Objects;

/**
 * A local variable in the debug info of code compiled with debug hooks: its name and where it is
 * declared. Its string form is {@code <name>@<position>}.
 */
public final class LocalInfo {

	private final String name;
	private final Position position;

	/**
	 * @param name  the name
	 * @param position  the position of the name in the declaration, {@link Position#UNKNOWN}
	 *                  for {@code _ENV}
	 */
	public LocalInfo(String name, Position position) {
		this.name = Objects.requireNonNull(name);
		this.position = Objects.requireNonNull(position);
	}

	static LocalInfo parse(String s) {
		int at = s.indexOf('@');
		return new LocalInfo(s.substring(0, at), Position.parse(s.substring(at + 1)));
	}

	String name() {
		return name;
	}

	Position position() {
		return position;
	}

	LocalInfo map(HotReload.Positions positions) {
		return new LocalInfo(name, position.map(positions));
	}

	@Override
	public boolean equals(@Nullable Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		LocalInfo that = (LocalInfo) o;
		return name.equals(that.name) && position.equals(that.position);
	}

	@Override
	public int hashCode() {
		return Objects.hash(name, position);
	}

	@Override
	public String toString() {
		return name + "@" + position;
	}

}
