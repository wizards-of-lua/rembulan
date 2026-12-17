/*
 * Copyright 2018 Michael Karneim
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

package net.sandius.rembulan.lib.io;

import net.sandius.rembulan.runtime.WorkMeter;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.util.Objects;

public abstract class AbstractTokenizer<R> {

	protected static final byte LINE_FEED = (byte) '\n';

	protected final ByteBuffer byteBuffer;
	protected final ByteArrayOutputStream output = new ByteArrayOutputStream();
	protected long skip;
	private @Nullable WorkMeter meter;

	public AbstractTokenizer(ByteBuffer byteBuffer) {
		super();
		this.byteBuffer = Objects.requireNonNull(byteBuffer);
	}

	/**
	 * Sets the meter that charges the bytes the following tokens take, so that the scheduler can
	 * stop a read that takes too long; {@code null} for none.
	 */
	public void setMeter(@Nullable WorkMeter meter) {
		this.meter = meter;
	}

	public final @Nullable R nextToken(SeekableByteChannel channel) throws IOException {
		reset();
		output.reset();

		long mark = channel.position();
		skip = 0;

		while (true) {
			// clear, not rewind: a short read must not shrink the next one
			byteBuffer.clear();
			int bytesReadFromChannel = channel.read(byteBuffer);
			if (bytesReadFromChannel == -1) {
				break;
			}
			byteBuffer.flip();
			if (!byteBuffer.hasRemaining()) {
				continue;
			}

			long before = skip + output.size();
			int from = byteBuffer.arrayOffset() + byteBuffer.position();
			boolean doContinue = handleBytes(byteBuffer.array(), from, from + byteBuffer.remaining());
			if (meter != null) {
				meter.steps(skip + output.size() - before);
			}
			if (!doContinue) {
				break;
			}
		}

		// the token took skip + output.size() bytes: the rest of the buffer is read again next time
		channel.position(mark + skip + output.size());

		if (!hasResult()) {
			return null;
		}
		else {
			return toResult();
		}
	}

	/**
	 * Handles the bytes {@code buf[from]} to {@code buf[to - 1]} (at least one): writes those
	 * of the token to {@link #output} and counts those it skips in {@link #skip}.
	 *
	 * @return  {@code true} if the token goes on after these bytes, {@code false} if it has
	 *          ended
	 */
	protected abstract boolean handleBytes(byte[] buf, int from, int to);

	/** Whether the last token has a result, or else reading it failed at the end of the file. */
	protected boolean hasResult() {
		return output.size() != 0 || skip != 0;
	}

	protected abstract void reset();

	protected abstract @Nullable R toResult();

}
