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

package net.sandius.rembulan.lib;

import net.sandius.rembulan.StateContext;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.env.RuntimeEnvironment;
import net.sandius.rembulan.load.ChunkLoader;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * The configuration of the Lua standard library.
 *
 * <p>This is an immutable class that provides transformation methods for manipulating
 * the configuration, and the {@link #install(StateContext)} and
 * {@link #installInto(StateContext)} methods for installing the standard library with the
 * specified configuration into a Lua state.</p>
 */
public class StandardLibrary {

	private final RuntimeEnvironment environment;

	private final @Nullable ChunkLoader chunkLoader;
	private final @Nullable ClassLoader moduleLoader;
	private final boolean withDebug;
	private final boolean withCompat52;

	private StandardLibrary(RuntimeEnvironment environment,
							@Nullable ChunkLoader chunkLoader, @Nullable ClassLoader moduleLoader,
							boolean withDebug, boolean withCompat52) {

		this.environment = Objects.requireNonNull(environment);
		this.chunkLoader = chunkLoader;
		this.moduleLoader = moduleLoader;
		this.withDebug = withDebug;
		this.withCompat52 = withCompat52;
	}

	private StandardLibrary(RuntimeEnvironment environment) {
		this(environment, null, null, false, false);
	}

	/**
	 * Returns a default configuration for the specified environment.
	 * The default configuration does not include the Debug library, has no chunk loader,
	 * has no module loader and does not include the compatibility with Lua 5.2.
	 *
	 * <p>If any of the standard streams defined by the runtime environment is {@code null},
	 * the corresponding file in the I/O library (such as {@code io.stdin}) will be undefined.
	 * Additionally, if {@code out} is {@code null}, then the global function {@code print}
	 * will be undefined.</p>
	 *
	 * @param environment  the runtime environment, must not be {@code null}
	 * @return  the default configuration
	 *
	 * @throws NullPointerException  if {@code environment} is {@code null}
	 */
	public static StandardLibrary in(RuntimeEnvironment environment) {
		return new StandardLibrary(environment);
	}

	/**
	 * Returns a configuration that differs from this configuration in that
	 * it uses the chunk loader {@code chunkLoader}. If {@code chunkLoader} is {@code null},
	 * no chunk loader is used.
	 *
	 * @param chunkLoader  the chunk loader, may be {@code null}
	 * @return  a configuration that uses {@code loader} as its chunk loader
	 */
	public StandardLibrary withLoader(@Nullable ChunkLoader chunkLoader) {
		return this.chunkLoader != chunkLoader
				? new StandardLibrary(environment, chunkLoader, moduleLoader, withDebug, withCompat52)
				: this;
	}

	/**
	 * Returns a configuration that differs from this configuration in that
	 * it uses the module loader {@code moduleLoader}. If {@code moduleLoader} is {@code null},
	 * no module loader is used.
	 *
	 * @param moduleLoader  the chunk loader, may be {@code null}
	 * @return  a configuration that uses {@code loader} as its chunk loader
	 */
	public StandardLibrary withModuleLoader(@Nullable ClassLoader moduleLoader) {
		return this.moduleLoader != moduleLoader
				? new StandardLibrary(environment, chunkLoader, moduleLoader, withDebug, withCompat52)
				: this;
	}

	/**
	 * Returns a configuration that includes the Debug library iff {@code hasDebug}
	 * is {@code true}.
	 *
	 * @param hasDebug  boolean flag indicating whether to include the Debug library
	 * @return  a configuration that includes the Debug library iff {@code hasDebug} is
	 *          {@code true}
	 */
	public StandardLibrary withDebug(boolean hasDebug) {
		return this.withDebug != hasDebug
				? new StandardLibrary(environment, chunkLoader, moduleLoader, hasDebug, withCompat52)
				: this;
	}

	/**
	 * Returns a configuration that includes the compatibility with Lua 5.2 iff
	 * {@code hasCompat52} is {@code true}: the functions and the behavior that PUC-Lua 5.3
	 * has when it is built with {@code LUA_COMPAT_5_2}, such as {@code math.pow}, the library
	 * {@code bit32} and the metamethod {@code __ipairs}. See {@link Compat52Lib}.
	 *
	 * @param hasCompat52  boolean flag indicating whether to include the compatibility
	 *                     with Lua 5.2
	 * @return  a configuration that includes the compatibility with Lua 5.2 iff
	 *          {@code hasCompat52} is {@code true}
	 */
	public StandardLibrary withCompat52(boolean hasCompat52) {
		return this.withCompat52 != hasCompat52
				? new StandardLibrary(environment, chunkLoader, moduleLoader, withDebug, hasCompat52)
				: this;
	}

	/**
	 * Installs the standard library into {@code state}, returning a new table suitable
	 * for use as the global upvalue.
	 *
	 * <p>The returned table is instantiated using the table factory provided by {@code state}.</p>
	 *
	 * <p>Nothing closes the files that the Lua program leaves open. To close them when the program
	 * ends, use {@link #install(StateContext)} instead.</p>
	 *
	 * @param state  the Lua state context to install into, must not be {@code null}
	 * @return  a new table containing the standard library
	 *
	 * @throws NullPointerException  if {@code state is null}
	 */
	public Table installInto(StateContext state) {
		return install(state).globals();
	}

	/**
	 * Installs the standard library into {@code state}, returning the installation: a new table
	 * suitable for use as the global upvalue, and a way to close what the Lua program left open
	 * when it ends.
	 *
	 * <p>The global table is instantiated using the table factory provided by {@code state}.</p>
	 *
	 * <p>A host that runs the program in one call can use try-with-resources:</p>
	 *
	 * <pre>
	 * try (StandardLibrary.Installation lib = StandardLibrary.in(env).install(state)) {
	 *   ... run the program with lib.globals() ...
	 * }
	 * </pre>
	 *
	 * <p>A host that runs the program over a longer time, for example in slices, keeps the
	 * installation and calls {@link Installation#close()} when the program ends.</p>
	 *
	 * @param state  the Lua state context to install into, must not be {@code null}
	 * @return  the installation
	 *
	 * @throws NullPointerException  if {@code state is null}
	 */
	public Installation install(StateContext state) {
		Objects.requireNonNull(state);
		Table env = state.newTable();

		BasicLib.installInto(state, env, environment, chunkLoader);
		ModuleLib.installInto(state, env, environment, chunkLoader, moduleLoader);
		CoroutineLib.installInto(state, env);
		StringLib.installInto(state, env);
		MathLib.installInto(state, env);
		TableLib.installInto(state, env);
		IoLib ioLib = IoLib.installInto(state, env, environment);
		OsLib.installInto(state, env, environment);
		Utf8Lib.installInto(state, env);
		if (withDebug) {
			DebugLib.installInto(state, env);
		}
		if (withCompat52) {
			Compat52Lib.installInto(state, env);
		}

		return new Installation(env, ioLib);
	}

	/**
	 * An installed standard library: its global table, and {@link #close()} for the end of the
	 * Lua program.
	 */
	public static final class Installation implements AutoCloseable {

		private final Table globals;
		private final IoLib ioLib;

		private Installation(Table globals, IoLib ioLib) {
			this.globals = Objects.requireNonNull(globals);
			this.ioLib = Objects.requireNonNull(ioLib);
		}

		/**
		 * Returns the global table, suitable for use as the global upvalue.
		 *
		 * @return  the global table
		 */
		public Table globals() {
			return globals;
		}

		/**
		 * Closes what the Lua program left open: the files it opened, which also removes its
		 * temporary files and kills the commands of {@code io.popen} that still run. The standard
		 * files stay open. Call this when the program ends: a closed file cannot be used again.
		 * Calling it again does nothing.
		 */
		@Override
		public void close() {
			ioLib.closeAll();
		}

	}

}
