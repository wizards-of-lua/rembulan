/*
 * Copyright 2019 Michael Karneim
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

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
import net.sandius.rembulan.testenv.TestBase;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class StringLib_Issue_4_Test extends TestBase {
  @Test
  public void test_string_match__a_match_a() throws Exception {
    // Given:
    String program = "return string.match('a','a')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"a"});
  }

  @Test
  public void test_string_match__1_match_not_1() throws Exception {

    // Given:
    String program = "return string.match('1','[^1]')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {null});
  }

  @Test
  public void test_string_match__1_match_not_0() throws Exception {

    // Given:
    String program = "return string.match('1','[^0]')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"1"});
  }

  @Test
  public void test_string_match__1_match_1() throws Exception {

    // Given:
    String program = "return string.match('1','[1]')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"1"});
  }

  @Test
  public void test_string_match__1_match_0() throws Exception {

    // Given:
    String program = "return string.match('1','[0]')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {null});
  }

  @Test
  public void test_string_match__plus_match_plus() throws Exception {

    // Given:
    String program = "return string.match('+','[+]')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"+"});
  }

  @Test
  public void test_string_match__tostring_0_5() throws Exception {
    // Given:
    String program = "return string.match(tostring(0.5), '([^05+])')";

    // When:
    Object[] actual = run(program);

    // Then:
    assertThat(actual).isEqualTo(new Object[] {"."});
  }
}
