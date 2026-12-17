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

package net.sandius.rembulan.impl;

import net.sandius.rembulan.LuaObject;
import net.sandius.rembulan.LuaType;
import net.sandius.rembulan.MetatableAccessor;
import net.sandius.rembulan.Table;
import org.jspecify.annotations.Nullable;

class DefaultMetatableAccessor implements MetatableAccessor {

	/**
	 * The {@code nil} metatable.
	 */
	protected @Nullable Table nilMetatable;

	/**
	 * The {@code boolean} metatable.
	 */
	protected @Nullable Table booleanMetatable;

	/**
	 * The {@code number} metatable.
	 */
	protected @Nullable Table numberMetatable;

	/**
	 * The {@code string} metatable.
	 */
	protected @Nullable Table stringMetatable;

	/**
	 * The {@code function} metatable.
	 */
	protected @Nullable Table functionMetatable;

	/**
	 * The {@code thread} metatable.
	 */
	protected @Nullable Table threadMetatable;

	/**
	 * The light userdata metatable.
	 */
	protected @Nullable Table lightuserdataMetatable;

	@Override
	public @Nullable Table getNilMetatable() {
		return nilMetatable;
	}

	@Override
	public @Nullable Table getBooleanMetatable() {
		return booleanMetatable;
	}

	@Override
	public @Nullable Table getNumberMetatable() {
		return numberMetatable;
	}

	@Override
	public @Nullable Table getStringMetatable() {
		return stringMetatable;
	}

	@Override
	public @Nullable Table getFunctionMetatable() {
		return functionMetatable;
	}

	@Override
	public @Nullable Table getThreadMetatable() {
		return threadMetatable;
	}

	@Override
	public @Nullable Table getLightUserdataMetatable() {
		return lightuserdataMetatable;
	}

	@Override
	public @Nullable Table getMetatable(@Nullable Object o) {
		if (o instanceof LuaObject) {
			return ((LuaObject) o).getMetatable();
		}
		else {
			LuaType type = LuaType.typeOf(o);
			switch (type) {
				case NIL: return getNilMetatable();
				case BOOLEAN: return getBooleanMetatable();
				case NUMBER: return getNumberMetatable();
				case STRING: return getStringMetatable();
				case FUNCTION: return getFunctionMetatable();
				case THREAD: return getThreadMetatable();
				case USERDATA: return getLightUserdataMetatable();
				default: throw new IllegalStateException("Illegal type: " + type);
			}
		}
	}

	@Override
	public @Nullable Table setNilMetatable(@Nullable Table table) {
		Table old = nilMetatable;
		nilMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setBooleanMetatable(@Nullable Table table) {
		Table old = booleanMetatable;
		booleanMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setNumberMetatable(@Nullable Table table) {
		Table old = numberMetatable;
		numberMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setStringMetatable(@Nullable Table table) {
		Table old = stringMetatable;
		stringMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setFunctionMetatable(@Nullable Table table) {
		Table old = functionMetatable;
		functionMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setThreadMetatable(@Nullable Table table) {
		Table old = threadMetatable;
		threadMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setLightUserdataMetatable(@Nullable Table table) {
		Table old = lightuserdataMetatable;
		lightuserdataMetatable = table;
		return old;
	}

	@Override
	public @Nullable Table setMetatable(@Nullable Object o, @Nullable Table table) {
		if (o instanceof LuaObject) {
			return ((LuaObject) o).setMetatable(table);
		}
		else {
			LuaType type = LuaType.typeOf(o);
			switch (type) {
				case NIL: return setNilMetatable(table);
				case BOOLEAN: return setBooleanMetatable(table);
				case NUMBER: return setNumberMetatable(table);
				case STRING: return setStringMetatable(table);
				case FUNCTION: return setFunctionMetatable(table);
				case THREAD: return setThreadMetatable(table);
				case USERDATA: return setLightUserdataMetatable(table);
				default: throw new IllegalStateException("Illegal type: " + type);
			}
		}
	}

}
