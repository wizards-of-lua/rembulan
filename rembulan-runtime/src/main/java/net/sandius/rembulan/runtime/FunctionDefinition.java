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

import java.lang.reflect.Field;

/**
 * Where a function compiled from Lua is defined, and its parameters: what
 * {@code debug.getinfo} tells about a function.
 */
public final class FunctionDefinition {

	/**
	 * The name of the constant string field of a compiled function that holds its definition
	 * ({@link #encode(int, int, int, boolean)}).
	 */
	public static final String FIELD_NAME = "$defined";

	/** The chunk the function is in. */
	public final String chunkName;
	/**
	 * The line where it is defined, as Lua gives it ({@code linedefined}): the line of its parameter
	 * list, or of the keyword {@code function} in a function statement; 0 for a main chunk.
	 */
	public final int line;
	/** The line of its {@code end}; 0 for a main chunk. */
	public final int lastLine;
	/** The number of its parameters, {@code self} of a method included. */
	public final int params;
	/** Whether it takes a variable number of arguments ({@code ...}). */
	public final boolean vararg;

	private FunctionDefinition(String chunkName, String encoded) {
		String[] parts = encoded.split(":");
		this.chunkName = chunkName;
		this.line = Integer.parseInt(parts[0]);
		this.lastLine = Integer.parseInt(parts[1]);
		this.params = Integer.parseInt(parts[2]);
		this.vararg = parts[3].equals("1");
	}

	/**
	 * Returns the definition of a function as a string:
	 * {@code <line>:<last line>:<parameters>:<vararg>}, {@code vararg} {@code 1} or {@code 0}.
	 *
	 * @param line  the line where it is defined, 0 for a main chunk
	 * @param lastLine  the line of its {@code end}, 0 for a main chunk
	 * @param params  the number of its parameters
	 * @param vararg  whether it takes a variable number of arguments
	 * @return  the string
	 */
	public static String encode(int line, int lastLine, int params, boolean vararg) {
		return line + ":" + lastLine + ":" + params + ":" + (vararg ? 1 : 0);
	}

	/**
	 * Returns whether the function is the main chunk of its chunk.
	 *
	 * @return  {@code true} for a main chunk
	 */
	public boolean isMainChunk() {
		return line == 0;
	}

	/**
	 * Returns the definition of a function compiled from Lua.
	 *
	 * @param function  the function, may be any value
	 * @return  its definition, or {@code null} if {@code function} is not compiled from Lua
	 */
	public static @Nullable FunctionDefinition of(@Nullable Object function) {
		return function != null ? of(function.getClass()) : null;
	}

	/**
	 * Returns the definition of the functions of a class compiled from Lua.
	 *
	 * @param type  the class, must not be {@code null}
	 * @return  their definition, or {@code null} if {@code type} is not compiled from Lua
	 *
	 * @throws NullPointerException  if {@code type} is {@code null}
	 */
	public static @Nullable FunctionDefinition of(Class<?> type) {
		return DEFINITIONS.get(type);
	}

	private static final ClassValue<FunctionDefinition> DEFINITIONS = new ClassValue<FunctionDefinition>() {
		@Override
		protected @Nullable FunctionDefinition computeValue(Class<?> type) {
			try {
				Field chunk = type.getField(DebugFrame.CHUNK_FIELD_NAME);
				Field definition = type.getField(FIELD_NAME);
				return new FunctionDefinition((String) chunk.get(null), (String) definition.get(null));
			}
			catch (NoSuchFieldException | IllegalAccessException | RuntimeException ex) {
				return null;
			}
		}
	};

}
