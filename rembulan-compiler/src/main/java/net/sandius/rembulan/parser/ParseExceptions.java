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

package net.sandius.rembulan.parser;

import net.sandius.rembulan.ByteString;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Parse exceptions for errors that have a line but no parser state: lexical errors, errors found
 * in a grammar action or after parsing.
 *
 * <p>Chunk loaders take the line of a {@link ParseException} from its {@code currentToken}, and
 * whether the input may be partial (an unexpected end of input) from that token's {@code next}
 * being {@link ParserConstants#EOF}. The exceptions made here carry just that.</p>
 */
@NullMarked
public final class ParseExceptions {

	private ParseExceptions() {
		// not to be instantiated
	}

	/**
	 * Returns a parse exception with the message {@code message} for an error at the line
	 * {@code line}.
	 *
	 * @param message  the error message, without source information
	 * @param line  the line of the error (non-positive if not known)
	 * @param atEndOfInput  {@code true} if the error is the end of the input, i.e., the input may
	 *                      be partial
	 * @return  the parse exception
	 */
	public static ParseException at(@Nullable String message, int line, boolean atEndOfInput) {
		Token at = new Token();
		at.beginLine = line;
		at.endLine = line;
		if (atEndOfInput) {
			Token eof = new Token(ParserConstants.EOF);
			eof.beginLine = line;
			eof.endLine = line;
			at.next = eof;
		}
		ParseException ex = new ParseException(message);
		ex.currentToken = at;
		return ex;
	}

	/**
	 * Returns a parse exception for a syntax error at the token {@code t}, with a message as in
	 * PUC-Lua: {@code message near 'token'}, or {@code message near <eof>}.
	 *
	 * @param message  the error message, without source information
	 * @param t  the token where the error is
	 * @return  the parse exception
	 */
	static ParseException near(String message, Token t) {
		boolean eof = t.kind == ParserConstants.EOF;
		// the parser reads the raw form of the chunk's bytes: the message is text
		String near = eof ? "<eof>" : "'" + ByteString.fromRaw(t.image).toString() + "'";
		return at(message + " near " + near, t.beginLine, eof);
	}

}
