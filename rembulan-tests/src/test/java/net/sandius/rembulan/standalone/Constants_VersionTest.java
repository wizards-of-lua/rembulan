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

package net.sandius.rembulan.standalone;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.Test;

/**
 * The console reports the version of the build (#59), not a constant that gets out of date.
 */
public class Constants_VersionTest {

  @Test
  public void test_version_is_the_build_s() {
    // the test task passes the project version
    String expected = System.getProperty("rembulan.version");
    assertThat(expected).isNotEmpty();
    assertThat(Constants.VERSION).isEqualTo(expected);
  }

}
