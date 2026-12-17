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

import net.sandius.rembulan.runtime.ReturnBuffer;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Objects;

class DelegatingReturnBuffer implements ReturnBuffer {

	protected final ReturnBuffer buffer;

	public DelegatingReturnBuffer(ReturnBuffer buffer) {
		this.buffer = Objects.requireNonNull(buffer);
	}

	@Override
	public int size() {
		return buffer.size();
	}

	@Override
	public boolean isCall() {
		return buffer.isCall();
	}

	@Override
	public @Nullable Object getCallTarget() {
		return buffer.getCallTarget();
	}

	@Override
	public void setTo() {
		buffer.setTo();
	}

	@Override
	public void setTo(@Nullable Object a) {
		buffer.setTo(a);
	}

	@Override
	public void setTo(@Nullable Object a, @Nullable Object b) {
		buffer.setTo(a, b);
	}

	@Override
	public void setTo(@Nullable Object a, @Nullable Object b, @Nullable Object c) {
		buffer.setTo(a, b, c);
	}

	@Override
	public void setTo(@Nullable Object a, @Nullable Object b, @Nullable Object c, @Nullable Object d) {
		buffer.setTo(a, b, c, d);
	}

	@Override
	public void setTo(@Nullable Object a, @Nullable Object b, @Nullable Object c, @Nullable Object d, @Nullable Object e) {
		buffer.setTo(a, b, c, d, e);
	}

	@Override
	public void setToContentsOf(@Nullable Object[] array) {
		buffer.setToContentsOf(array);
	}

	@Override
	public void setToContentsOf(Collection<?> collection) {
		buffer.setToContentsOf(collection);
	}

	@Override
	public void setToCall(@Nullable Object target) {
		buffer.setToCall(target);
	}

	@Override
	public void setToCall(@Nullable Object target, @Nullable Object arg1) {
		buffer.setToCall(target, arg1);
	}

	@Override
	public void setToCall(@Nullable Object target, @Nullable Object arg1, @Nullable Object arg2) {
		buffer.setToCall(target, arg1, arg2);
	}

	@Override
	public void setToCall(@Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3) {
		buffer.setToCall(target, arg1, arg2, arg3);
	}

	@Override
	public void setToCall(@Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4) {
		buffer.setToCall(target, arg1, arg2, arg3, arg4);
	}

	@Override
	public void setToCall(@Nullable Object target, @Nullable Object arg1, @Nullable Object arg2, @Nullable Object arg3, @Nullable Object arg4, @Nullable Object arg5) {
		buffer.setToCall(target, arg1, arg2, arg3, arg4, arg5);
	}

	@Override
	public void setToCallWithContentsOf(@Nullable Object target, @Nullable Object[] args) {
		buffer.setToCallWithContentsOf(target, args);
	}

	@Override
	public void setToCallWithContentsOf(@Nullable Object target, Collection<?> args) {
		buffer.setToCallWithContentsOf(target, args);
	}

	@Override
	public @Nullable Object[] getAsArray() {
		return buffer.getAsArray();
	}

	@Override
	public @Nullable Object get(int idx) {
		return buffer.get(idx);
	}

	@Override
	public @Nullable Object get0() {
		return buffer.get0();
	}

	@Override
	public @Nullable Object get1() {
		return buffer.get1();
	}

	@Override
	public @Nullable Object get2() {
		return buffer.get2();
	}

	@Override
	public @Nullable Object get3() {
		return buffer.get3();
	}

	@Override
	public @Nullable Object get4() {
		return buffer.get4();
	}

}
