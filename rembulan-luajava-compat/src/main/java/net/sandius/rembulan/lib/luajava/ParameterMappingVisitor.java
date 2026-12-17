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

interface ParameterMappingVisitor<T> {

	@Nullable T visitReferenceParameter(Class<?> clazz, @Nullable Object arg);

	@Nullable T visitLongParameter(@Nullable Object arg);
	@Nullable T visitIntParameter(@Nullable Object arg);
	@Nullable T visitShortParameter(@Nullable Object arg);
	@Nullable T visitByteParameter(@Nullable Object arg);
	@Nullable T visitCharParameter(@Nullable Object arg);

	@Nullable T visitDoubleParameter(@Nullable Object arg);
	@Nullable T visitFloatParameter(@Nullable Object arg);

	@Nullable T visitBooleanParameter(@Nullable Object arg);

}
