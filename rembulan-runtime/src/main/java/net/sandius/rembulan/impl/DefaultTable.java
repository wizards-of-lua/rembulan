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

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Conversions;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.TableFactory;
import net.sandius.rembulan.util.Check;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Default implementation of the Lua table, laid out as the tables of PUC-Lua 5.3.
 *
 * <p>The table has an array part holding the values of the integer keys from 1 to its size,
 * and a node part, a hash table with chained scatter and Brent's variation, holding the other
 * keys. The sizes of both parts change only when a new key finds no free node: then the array
 * part gets the largest size <i>n</i> such that more than <i>n</i>/2 of the keys from 1
 * to <i>n</i> are in use. The border returned by {@link #rawlen()} and the traversal order
 * of integer, float and boolean keys are therefore those of PUC-Lua; other keys are hashed
 * by their {@link Object#hashCode()}.</p>
 *
 * <p>A key assigned <b>nil</b> stays in the table until the next resize, so that a traversal
 * may clear existing fields.</p>
 *
 * <p>The table implementation does not support weak keys or values.</p>
 */
public class DefaultTable extends Table {

	// the array part holds at most the keys from 1 to 2^MAX_ARRAY_BITS
	private static final int MAX_ARRAY_BITS = 31;

	private static final Object[] EMPTY_ARRAY = new Object[0];

	// the node part of a table without nodes: one free node, never written to
	private static final Object[] DUMMY_KEYS = new Object[1];
	private static final Object[] DUMMY_VALUES = new Object[1];
	private static final int[] DUMMY_NEXT = new int[1];

	private @Nullable Object[] array;

	private Object[] keys;
	private @Nullable Object[] values;
	private int[] next;  // the offset of the next node in the chain, 0 at its end

	// the nodes from lastFree on are taken; -1 for the dummy node part
	private int lastFree;

	/**
	 * Constructs a new empty table.
	 */
	public DefaultTable() {
		this.array = EMPTY_ARRAY;
		setNodes(0);
	}

	/**
	 * Constructs a new empty table with an array part of the size {@code array} and room
	 * for {@code hash} keys in its node part.
	 *
	 * @param array  the size of the array part, must not be negative
	 * @param hash  the number of keys the node part has room for, must not be negative
	 *
	 * @throws IllegalArgumentException  if {@code array} or {@code hash} is negative
	 */
	public DefaultTable(int array, int hash) {
		this();
		Check.nonNegative(array);
		Check.nonNegative(hash);
		if (array > 0 || hash > 0) {
			resize(array, hash);
		}
	}

	static class Factory implements TableFactory {
		@Override
		public Table newTable() {
			return newTable(0, 0);
		}

		@Override
		public Table newTable(int array, int hash) {
			return new DefaultTable(array, hash);
		}
	}

	private static final TableFactory FACTORY_INSTANCE = new Factory();

	/**
	 * Returns the table factory for constructing instances of {@code DefaultTable}.
	 *
	 * @return  the table factory for {@code DefaultTable}s
	 */
	public static TableFactory factory() {
		return FACTORY_INSTANCE;
	}

	private static int ceilLog2(long x) {
		return 64 - Long.numberOfLeadingZeros(x - 1);
	}

	private static int floatHash(double d) {
		if (d == 0.0 || Double.isInfinite(d) || Double.isNaN(d)) {
			return 0;
		}

		// d = m * 2^e with 0.5 <= |m| < 1
		int e = Math.getExponent(d);
		if (e < Double.MIN_EXPONENT) {
			// subnormal
			e = Math.getExponent(d * 0x1p64) - 64;
		}
		e += 1;
		long m = (long) (Math.scalb(d, -e) * 0x1p31);

		int u = e + (int) m;
		return u >= 0 ? u : ~u;
	}

	private int mainPosition(Object key) {
		int size = keys.length;
		if (key instanceof Long) {
			return (int) ((Long) key).longValue() & (size - 1);
		}
		else if (key instanceof ByteString) {
			int h = key.hashCode();
			return (h ^ (h >>> 16)) & (size - 1);
		}
		else if (key instanceof Double) {
			return floatHash(((Double) key).doubleValue()) % ((size - 1) | 1);
		}
		else if (key instanceof Boolean) {
			return ((Boolean) key).booleanValue() ? 1 & (size - 1) : 0;
		}
		else {
			return (key.hashCode() & Integer.MAX_VALUE) % ((size - 1) | 1);
		}
	}

	private int intNode(long key) {
		int n = (int) key & (keys.length - 1);
		while (true) {
			Object k = keys[n];
			if (k instanceof Long && ((Long) k).longValue() == key) {
				return n;
			}
			int nx = next[n];
			if (nx == 0) {
				return -1;
			}
			n += nx;
		}
	}

	private int node(Object key) {
		if (key instanceof Long) {
			return intNode(((Long) key).longValue());
		}

		int n = mainPosition(key);
		while (true) {
			if (key.equals(keys[n])) {
				return n;
			}
			int nx = next[n];
			if (nx == 0) {
				return -1;
			}
			n += nx;
		}
	}

	private int freeNode() {
		while (lastFree > 0) {
			lastFree--;
			if (keys[lastFree] == null) {
				return lastFree;
			}
		}
		return -1;
	}

	private void setNodes(int size) {
		if (size == 0) {
			keys = DUMMY_KEYS;
			values = DUMMY_VALUES;
			next = DUMMY_NEXT;
			lastFree = -1;
		}
		else {
			size = 1 << ceilLog2(size);
			keys = new Object[size];
			values = new Object[size];
			next = new int[size];
			lastFree = size;
		}
	}

	private int nodeCount() {
		return lastFree < 0 ? 0 : keys.length;
	}

	private void resize(int arraySize, int nodeCount) {
		@Nullable Object[] oldArray = array;
		Object[] oldKeys = keys;
		@Nullable Object[] oldValues = values;
		int oldNodeCount = nodeCount();

		if (arraySize > oldArray.length) {
			array = Arrays.copyOf(oldArray, arraySize);
		}
		setNodes(nodeCount);
		if (arraySize < oldArray.length) {
			// move the vanishing slice to the node part
			array = Arrays.copyOf(oldArray, arraySize);
			for (int i = arraySize; i < oldArray.length; i++) {
				if (oldArray[i] != null) {
					set(i + 1, oldArray[i]);
				}
			}
		}
		for (int j = oldNodeCount - 1; j >= 0; j--) {
			if (oldValues[j] != null) {
				set(oldKeys[j], oldValues[j]);
			}
		}
	}

	private static int countIntKey(Object key, int[] nums) {
		if (key instanceof Long) {
			long k = ((Long) key).longValue();
			if (k > 0 && k <= 1L << MAX_ARRAY_BITS) {
				nums[ceilLog2(k)]++;
				return 1;
			}
		}
		return 0;
	}

	// nums[i] += the number of keys k in the array part with 2^(i - 1) < k <= 2^i
	private int countArrayKeys(int[] nums) {
		int total = 0;
		long i = 1;
		for (int lg = 0; lg <= MAX_ARRAY_BITS; lg++) {
			int count = 0;
			long lim = 1L << lg;
			if (lim > array.length) {
				lim = array.length;
				if (i > lim) {
					break;
				}
			}
			for (; i <= lim; i++) {
				if (array[(int) i - 1] != null) {
					count++;
				}
			}
			nums[lg] += count;
			total += count;
		}
		return total;
	}

	private void rehash(Object newKey) {
		int[] nums = new int[MAX_ARRAY_BITS + 1];

		int intKeys = countArrayKeys(nums);
		int total = intKeys;
		for (int i = keys.length - 1; i >= 0; i--) {
			if (values[i] != null) {
				intKeys += countIntKey(keys[i], nums);
				total++;
			}
		}
		intKeys += countIntKey(newKey, nums);
		total++;

		// the largest 2^i such that more than half of the keys from 1 to 2^i are in use
		long arraySize = 0;
		int arrayKeys = 0;
		int a = 0;
		for (int i = 0; i <= MAX_ARRAY_BITS && intKeys > (1L << i) / 2; i++) {
			if (nums[i] > 0) {
				a += nums[i];
				if (a > (1L << i) / 2) {
					arraySize = 1L << i;
					arrayKeys = a;
				}
			}
		}

		resize((int) arraySize, total - arrayKeys);
	}

	// key must not be in the table
	private void insert(Object key, @Nullable Object value) {
		int mp = mainPosition(key);
		if (values[mp] != null || lastFree < 0) {
			// the main position is taken
			int f = freeNode();
			if (f < 0) {
				rehash(key);
				set(key, value);
				return;
			}

			int other = mainPosition(keys[mp]);
			if (other != mp) {
				// the colliding node is out of its main position: move it to the free node
				while (other + next[other] != mp) {
					other += next[other];
				}
				next[other] = f - other;
				keys[f] = keys[mp];
				values[f] = values[mp];
				if (next[mp] != 0) {
					next[f] = next[mp] + mp - f;
					next[mp] = 0;
				}
				values[mp] = null;
			}
			else {
				// the colliding node is in its main position: the new key goes to the free node
				if (next[mp] != 0) {
					next[f] = mp + next[mp] - f;
				}
				next[mp] = f - mp;
				mp = f;
			}
		}
		keys[mp] = key;
		values[mp] = value;
	}

	private void set(long key, @Nullable Object value) {
		if (key > 0 && key <= array.length) {
			array[(int) key - 1] = value;
		}
		else {
			int n = intNode(key);
			if (n >= 0) {
				values[n] = value;
			}
			else {
				insert(Long.valueOf(key), value);
			}
		}
	}

	private void set(Object key, @Nullable Object value) {
		if (key instanceof Long) {
			set(((Long) key).longValue(), value);
		}
		else {
			int n = node(key);
			if (n >= 0) {
				values[n] = value;
			}
			else {
				insert(key, value);
			}
		}
	}

	@Override
	public @Nullable Object rawget(@Nullable Object key) {
		key = Conversions.normaliseKey(key);
		if (key instanceof Long) {
			return rawget(((Long) key).longValue());
		}
		else if (key != null) {
			int n = node(key);
			return n >= 0 ? values[n] : null;
		}
		else {
			return null;
		}
	}

	@Override
	public @Nullable Object rawget(long idx) {
		if (idx > 0 && idx <= array.length) {
			return array[(int) idx - 1];
		}
		else {
			int n = intNode(idx);
			return n >= 0 ? values[n] : null;
		}
	}

	@Override
	public void rawset(@Nullable Object key, @Nullable Object value) {
		key = Conversions.normaliseKey(key);

		if (key == null) {
			throw new IllegalArgumentException("table index is nil");
		}
		if (key instanceof Double && Double.isNaN(((Double) key).doubleValue())) {
			throw new IllegalArgumentException("table index is NaN");
		}

		value = Conversions.canonicalRepresentationOf(value);
		set(key, value);

		updateBasetableModes(key, value);
	}

	@Override
	public void rawset(long idx, @Nullable Object value) {
		set(idx, Conversions.canonicalRepresentationOf(value));
	}

	/**
	 * Grows the array part to the size {@code capacity} if it is smaller.
	 *
	 * @param capacity  the size of the array part
	 */
	@Override
	public void ensureArrayCapacity(int capacity) {
		if (capacity > array.length) {
			resize(capacity, nodeCount());
		}
	}

	/**
	 * Returns a border of this table: if the array part ends with <b>nil</b>, a border in
	 * the array part (by binary search), otherwise a border after it (by unbound search).
	 *
	 * @return  a border of this table
	 */
	@Override
	public long rawlen() {
		int j = array.length;
		if (j > 0 && array[j - 1] == null) {
			int i = 0;
			while (j - i > 1) {
				int m = (i + j) >>> 1;
				if (array[m - 1] == null) {
					j = m;
				}
				else {
					i = m;
				}
			}
			return i;
		}
		else if (lastFree < 0) {
			return j;
		}
		else {
			return unboundSearch(j);
		}
	}

	private long unboundSearch(long j) {
		long i = j;
		j++;

		// find i present and j absent
		while (rawget(j) != null) {
			i = j;
			if (j > Long.MAX_VALUE / 2) {
				// resort to a linear search
				i = 1;
				while (rawget(i) != null) {
					i++;
				}
				return i - 1;
			}
			j *= 2;
		}

		// binary search between them
		while (j - i > 1) {
			long m = (i + j) >>> 1;
			if (rawget(m) == null) {
				j = m;
			}
			else {
				i = m;
			}
		}
		return i;
	}

	// the first key from the index on: the array part first, then the node part
	private @Nullable Object keyFrom(int index) {
		int i = index;
		for (; i < array.length; i++) {
			if (array[i] != null) {
				return Long.valueOf(i + 1);
			}
		}
		for (i -= array.length; i < keys.length; i++) {
			if (values[i] != null) {
				return keys[i];
			}
		}
		return null;
	}

	@Override
	public @Nullable Object initialKey() {
		return keyFrom(0);
	}

	// as in Lua, a float key is looked for in the chain of its own hash, even if it has
	// an integer value
	private int traversalNode(Object key) {
		if (!(key instanceof Double)) {
			return node(key);
		}

		Long i = Conversions.integerValueOf((Double) key);
		int n = mainPosition(key);
		while (true) {
			Object k = keys[n];
			if (key.equals(k) || i != null && i.equals(k)) {
				return n;
			}
			int nx = next[n];
			if (nx == 0) {
				return -1;
			}
			n += nx;
		}
	}

	@Override
	public @Nullable Object successorKeyOf(Object key) {
		key = Conversions.canonicalRepresentationOf(key);

		if (key instanceof Long) {
			long k = ((Long) key).longValue();
			if (k > 0 && k <= array.length) {
				return keyFrom((int) k);
			}
		}

		int n = key != null ? traversalNode(key) : -1;
		if (n < 0) {
			throw new IllegalArgumentException("invalid key to 'next'");
		}
		return keyFrom(array.length + n + 1);
	}

	@Override
	protected void setMode(boolean weakKeys, boolean weakValues) {
		// TODO
	}

}
