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

package net.sandius.rembulan.impl;

import org.assertj.core.api.Assertions;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class ImmutableTableTest extends Assertions {

	@Test
	public void test_empty_tables_are_equal() throws Exception {
		ImmutableTable a = new ImmutableTable.Builder().build();
		ImmutableTable b = new ImmutableTable.Builder().build();

		assertThat(a).isEqualTo(b);
		assertThat(a.hashCode()).isEqualTo(b.hashCode());
	}

	@Test
	public void test_empty_table_is_not_equal_to_a_table_with_entries() throws Exception {
		ImmutableTable empty = new ImmutableTable.Builder().build();
		ImmutableTable t = new ImmutableTable.Builder().add(1L, "x").build();

		assertThat(empty).isNotEqualTo(t);
		assertThat(t).isNotEqualTo(empty);
	}

	@Test
	public void test_successor_of_a_key_not_in_the_table() throws Exception {
		ImmutableTable t = new ImmutableTable.Builder().add(1L, "x").build();

		assertThat(t.successorKeyOf(1L)).isNull();
		assertThatThrownBy(() -> t.successorKeyOf(2L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("invalid key to 'next'");
	}

	@Test
	public void test_nil_key_is_rejected() throws Exception {
		assertThatThrownBy(() -> new ImmutableTable.Builder().add(null, "x"))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("invalid table key: nil");
	}

}
