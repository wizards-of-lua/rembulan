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

package net.sandius.rembulan.util;

import org.assertj.core.api.Assertions;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The iterators' {@code remove} removes the entry that {@code next} returned last, as
 * {@link Iterator#remove()} says.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TraversableHashMapTest extends Assertions {

	private static TraversableHashMap<String, Integer> abc() {
		TraversableHashMap<String, Integer> m = new TraversableHashMap<>();
		m.put("a", 1);
		m.put("b", 2);
		m.put("c", 3);
		return m;
	}

	private static List<String> keys(TraversableHashMap<String, Integer> m) {
		return new ArrayList<>(m.keySet());
	}

	@Test
	public void test_remove_removes_the_entry_next_returned() throws Exception {
		TraversableHashMap<String, Integer> m = abc();
		Iterator<String> it = m.keySet().iterator();

		assertThat(it.next()).isEqualTo("a");
		it.remove();
		assertThat(it.next()).isEqualTo("b");
		assertThat(it.next()).isEqualTo("c");
		assertThat(it.hasNext()).isFalse();
		assertThat(keys(m)).containsExactly("b", "c");
	}

	@Test
	public void test_remove_in_the_middle_and_at_the_end() throws Exception {
		TraversableHashMap<String, Integer> m = abc();
		Iterator<Integer> it = m.values().iterator();

		it.next();
		it.next();
		it.remove();
		it.next();
		it.remove();
		assertThat(keys(m)).containsExactly("a");

		m.put("d", 4);
		assertThat(keys(m)).containsExactly("a", "d");
	}

	@Test
	public void test_remove_if() throws Exception {
		TraversableHashMap<String, Integer> m = abc();

		m.values().removeIf(v -> v % 2 == 1);
		assertThat(keys(m)).containsExactly("b");
		assertThat(m.get("a")).isNull();
		assertThat(m.size()).isEqualTo(1);
	}

	@Test
	public void test_remove_only_once_after_next() throws Exception {
		TraversableHashMap<String, Integer> m = abc();
		Iterator<String> it = m.keySet().iterator();

		assertThatThrownBy(it::remove).isInstanceOf(IllegalStateException.class);
		it.next();
		it.remove();
		assertThatThrownBy(it::remove).isInstanceOf(IllegalStateException.class);
		assertThat(keys(m)).containsExactly("b", "c");
	}

}
