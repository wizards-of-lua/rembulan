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

package net.sandius.rembulan.lib.io;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.Table;
import net.sandius.rembulan.lib.IoFile;
import net.sandius.rembulan.runtime.WorkMeter;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

public class InputStreamIoFile extends IoFile {

	private final InputStreamChannel channel;
	private final ChannelReader reader;

	public InputStreamIoFile(InputStream in, Table metatable, @Nullable Object userValue) {
		super(metatable, userValue);
		this.channel = new InputStreamChannel(Objects.requireNonNull(in));
		this.reader = new ChannelReader(channel);
	}

	@Override
	public boolean isClosed() {
		return false;
	}

	@Override
	public void close() throws IOException {
		throw new UnsupportedOperationException("cannot close standard file");
	}

	@Override
	public void flush() throws IOException {
		// no-op
	}

	@Override
	public void write(ByteString s) throws IOException {
		throw new UnsupportedOperationException("Bad file descriptor");
	}

	@Override
	public long seek(IoFile.Whence whence, long offset) throws IOException {
		// Only the unread bytes the channel still holds can be reached, see InputStreamChannel
		switch (whence) {
			case BEGINNING:
				channel.position(offset);
				break;
			case END:
				channel.position(channel.size() + offset);
				break;
			case CURRENT_POSITION:
				channel.position(channel.position() + offset);
				break;
			default:
				throw new IllegalArgumentException("Illegal whence: " + whence);
		}
		return channel.position();
	}

	@Override
	public @Nullable ByteString readLine(boolean returnEol) throws IOException {
		return reader.readLine(returnEol);
	}

	@Override
	public @Nullable Number readNumber() throws IOException {
		return reader.readNumber();
	}

	@Override
	public @Nullable ByteString readRestOfFile() throws IOException {
		return reader.readRestOfFile();
	}

	@Override
	protected void setReadMeter(@Nullable WorkMeter meter) {
		reader.setMeter(meter);
	}

	@Override
	public @Nullable ByteString readChunk(long len) throws IOException {
		return reader.readChunk(len);
	}

}
