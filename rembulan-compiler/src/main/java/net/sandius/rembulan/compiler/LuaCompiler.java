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

package net.sandius.rembulan.compiler;

import net.sandius.rembulan.ByteString;
import net.sandius.rembulan.compiler.analysis.DependencyAnalyser;
import net.sandius.rembulan.compiler.analysis.DependencyInfo;
import net.sandius.rembulan.compiler.analysis.LivenessAnalyser;
import net.sandius.rembulan.compiler.analysis.LivenessInfo;
import net.sandius.rembulan.compiler.analysis.SlotAllocInfo;
import net.sandius.rembulan.compiler.analysis.SlotAllocator;
import net.sandius.rembulan.compiler.analysis.TypeInfo;
import net.sandius.rembulan.compiler.analysis.Typer;
import net.sandius.rembulan.compiler.gen.BytecodeEmitter;
import net.sandius.rembulan.compiler.gen.ClassNameTranslator;
import net.sandius.rembulan.compiler.gen.CompiledClass;
import net.sandius.rembulan.compiler.gen.SuffixingClassNameTranslator;
import net.sandius.rembulan.compiler.gen.asm.ASMBytecodeEmitter;
import net.sandius.rembulan.compiler.tf.BranchInliner;
import net.sandius.rembulan.compiler.tf.CPUAccounter;
import net.sandius.rembulan.compiler.tf.CodeSimplifier;
import net.sandius.rembulan.compiler.tf.ConstFolder;
import net.sandius.rembulan.compiler.tf.DeadCodePruner;
import net.sandius.rembulan.parser.LexicalError;
import net.sandius.rembulan.parser.ParseException;
import net.sandius.rembulan.parser.ParseExceptions;
import net.sandius.rembulan.parser.Parser;
import net.sandius.rembulan.parser.TokenMgrError;
import net.sandius.rembulan.parser.analysis.NameResolutionException;
import net.sandius.rembulan.parser.analysis.NameResolver;
import net.sandius.rembulan.parser.ast.Chunk;
import net.sandius.rembulan.util.ByteVector;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Lua-to-Java-bytecode compiler.
 */
public class LuaCompiler {

	private final CompilerSettings settings;

	/**
	 * Constructs a new compiler instance with the given settings.
	 *
	 * @param settings  the settings, must not be {@code null}
	 *
	 * @throws NullPointerException  if {@code settings} is {@code null}
	 */
	public LuaCompiler(CompilerSettings settings) {
		this.settings = Objects.requireNonNull(settings);
	}

	/**
	 * Constructs a new compiler instance with
	 * {@linkplain CompilerSettings#defaultSettings() default settings}.
	 */
	public LuaCompiler() {
		this(CompilerSettings.defaultSettings());
	}

	/**
	 * Returns the settings used in this compiler instance.
	 *
	 * @return  the settings used by this compiler
	 */
	public CompilerSettings settings() {
		return settings;
	}

	/** The line in the message of a lexical error (JavaCC's {@code TokenMgrError.LexicalErr}). */
	private static final Pattern LEXICAL_ERROR_LINE = Pattern.compile("^Lexical error at line (\\d+),");

	/** A parsed chunk, and the positions the parser found for the debug info. */
	private static final class Parsed {
		final Chunk chunk;
		final SourcePositions positions;

		Parsed(Chunk chunk, SourcePositions positions) {
			this.chunk = chunk;
			this.positions = positions;
		}
	}

	/**
	 * Returns {@code text} with each line break as a {@code \n}: as in Lua, each of {@code \n},
	 * {@code \r}, {@code \r\n} and {@code \n\r} is one line break, and it is a {@code \n} in
	 * a long string and after a backslash in a string (elsewhere it is whitespace).
	 */
	private static String withNewlines(String text) {
		if (text.indexOf('\r') < 0) {
			return text;
		}

		StringBuilder bld = new StringBuilder(text.length());
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i++);
			if (c == '\n' || c == '\r') {
				// the other one of the two right after it belongs to the same line break
				if (i < text.length() && (text.charAt(i) == '\n' || text.charAt(i) == '\r')
						&& text.charAt(i) != c) {
					i++;
				}
				bld.append('\n');
			}
			else {
				bld.append(c);
			}
		}
		return bld.toString();
	}

	private static Parsed parse(ByteString sourceText) throws ParseException {
		// a character per byte, as Lua reads a chunk: string literals keep their bytes
		Parser parser = new Parser(new StringReader(withNewlines(sourceText.toRawString())));
		try {
			Chunk chunk = parser.Chunk();
			return new Parsed(chunk, new SourcePositions(parser.statementStarts(), parser.namePositions(),
					parser.callStarts(), parser.callEnds()));
		}
		catch (LexicalError ex) {
			throw ParseExceptions.at(ex.getMessage(), ex.line(), ex.isAtEndOfInput());
		}
		catch (TokenMgrError ex) {
			// another lexical error: the token manager keeps its line only in the message
			String msg = Objects.requireNonNull(ex.getMessage());
			Matcher m = LEXICAL_ERROR_LINE.matcher(msg);
			int line = m.find() ? Integer.parseInt(m.group(1)) : 0;
			LexicalError unfinished = parser.token_source.unfinishedLongLiteral(line);
			if (unfinished != null) {
				throw ParseExceptions.at(unfinished.getMessage(), unfinished.line(), unfinished.isAtEndOfInput());
			}
			boolean atEndOfInput = msg.contains("Encountered: <EOF>");
			throw ParseExceptions.at(msg, line, atEndOfInput);
		}
	}

	private Module translate(Parsed parsed) throws ParseException {
		try {
			Chunk chunk = NameResolver.resolveNames(parsed.chunk, settings.debugHooks());
			return IRTranslator.translate(chunk, parsed.positions, settings.debugHooks());
		}
		catch (NameResolutionException ex) {
			// a compile error found after parsing (goto, label, break, varargs)
			throw ParseExceptions.at(ex.getMessage(), ex.line(), false);
		}
	}

	private Iterable<IRFunc> sortTopologically(Module module) {
		// TODO
		return module.fns();
	}

	private IRFunc optimise(IRFunc fn) {
		IRFunc oldFn;

		do {
			oldFn = fn;

			// the analyses see only reachable blocks: prune the others before the passes visit them
			fn = CodeSimplifier.pruneUnreachableCode(fn);

			// with debug hooks, a debugger may set a local to any value while the code is paused:
			// nothing may count on a local's type or value
			boolean debug = settings.debugHooks();
			TypeInfo typeInfo = Typer.analyseTypes(fn, debug);

			fn = CPUAccounter.collectCPUAccounting(fn);
			if (!debug) {
				fn = BranchInliner.inlineBranches(fn, typeInfo);
			}

			if (settings.constFolding() && !debug) {
				fn = ConstFolder.replaceConstOperations(fn, typeInfo);
				LivenessInfo liveness = LivenessAnalyser.computeLiveness(fn);
				fn = DeadCodePruner.pruneDeadCode(fn, typeInfo, liveness);
			}

			fn = CodeSimplifier.pruneUnreachableCode(fn);
			fn = CodeSimplifier.mergeBlocks(fn);

		} while (!oldFn.equals(fn));

		return fn;
	}

	private static class ProcessedFunc {

		public final IRFunc fn;
		public final SlotAllocInfo slots;
		public final TypeInfo types;
		public final DependencyInfo deps;

		private ProcessedFunc(IRFunc fn, SlotAllocInfo slots, TypeInfo types, DependencyInfo deps) {
			this.fn = Objects.requireNonNull(fn);
			this.slots = Objects.requireNonNull(slots);
			this.types = Objects.requireNonNull(types);
			this.deps = Objects.requireNonNull(deps);
		}

	}

	ProcessedFunc processFunction(IRFunc fn) {
		fn = CPUAccounter.insertCPUAccounting(fn);
		fn = optimise(fn);

		SlotAllocInfo slots = SlotAllocator.allocateSlots(fn);
		TypeInfo types = Typer.analyseTypes(fn, settings.debugHooks());
		DependencyInfo deps = DependencyAnalyser.analyse(fn);

		return new ProcessedFunc(fn, slots, types, deps);
	}

	private Iterable<ProcessedFunc> processModule(Module m) {
		Map<FunctionId, ProcessedFunc> pfs = new HashMap<>();

		for (IRFunc fn : sortTopologically(m)) {
			ProcessedFunc pf = processFunction(fn);
			pfs.put(fn.id(), pf);
		}

		ProcessedFunc main = pfs.get(FunctionId.root());
		assert (main != null);

		Set<ProcessedFunc> result = new HashSet<>();
		Deque<ProcessedFunc> open = new ArrayDeque<>();

		// only add functions reachable from main
		open.add(main);
		while (!open.isEmpty()) {
			ProcessedFunc pf = open.pop();
			if (!result.contains(pf)) {
				result.add(pf);
				for (FunctionId id : pf.deps.nestedRefs()) {
					open.push(Objects.requireNonNull(pfs.get(id)));
				}
			}
		}

		return result;
	}

	/**
	 * Rejects a function that the JVM would not load: every register of a function is a parameter
	 * of its {@code run} method and every upvalue one of its constructor, and a JVM method has at
	 * most 255 parameter slots ({@link ASMBytecodeEmitter#maxRegisters(boolean)},
	 * {@link ASMBytecodeEmitter#maxUpvalues()}). Instead of a {@code ClassFormatError} when its
	 * class is loaded, a compile error that names the function and the line where it needs too
	 * many; of several, the first in the chunk. With debug hooks, local variables keep their
	 * registers until the end of their block (a debugger shows them), so a function needs more.
	 */
	private void checkLimits(Iterable<ProcessedFunc> pfs) throws ParseException {
		String message = null;
		int messageLine = 0;
		String forDebugging = settings.debugHooks() ? " for debugging" : "";
		for (ProcessedFunc pf : pfs) {
			int registers = pf.slots.numSlots();
			int maxRegisters = ASMBytecodeEmitter.maxRegisters(pf.fn.isVararg());
			int upvalues = pf.fn.upvals().size();
			int maxUpvalues = ASMBytecodeEmitter.maxUpvalues();
			String m;
			int line;
			if (registers > maxRegisters) {
				line = pf.slots.firstLineBeyond(maxRegisters);
				if (line <= 0) {
					line = functionLine(pf.fn);
				}
				m = "too many local variables in " + functionDescription(pf.fn) + forDebugging
						+ " (" + registers + " registers, limit is " + maxRegisters + ")"
						+ ": move some of them into a table";
			}
			else if (upvalues > maxUpvalues) {
				line = functionLine(pf.fn);
				m = "too many upvalues in " + functionDescription(pf.fn) + forDebugging
						+ " (" + upvalues + ", limit is " + maxUpvalues + ")"
						+ ": move some of the local variables it uses from outside into a table";
			}
			else {
				continue;
			}
			if (message == null || before(line, messageLine)
					|| (line == messageLine && m.compareTo(message) < 0)) {
				message = m;
				messageLine = line;
			}
		}
		if (message != null) {
			throw ParseExceptions.at(message, messageLine, false);
		}
	}

	/** Whether the line {@code a} comes before {@code b} (0, not known, comes last). */
	private static boolean before(int a, int b) {
		return a > 0 && (b <= 0 || a < b);
	}

	/** The line of the {@code function} keyword of a function; 0 for the main chunk. */
	private static int functionLine(IRFunc fn) {
		String origin = fn.origin();
		if (origin == null || fn.id().isRoot()) {
			return 0;
		}
		int dot = origin.indexOf('.');
		try {
			return Integer.parseInt(origin.substring(0, dot > 0 ? dot : origin.length()));
		}
		catch (NumberFormatException ex) {
			return 0;
		}
	}

	/** A function in an error message: the main chunk, its name, or its line. */
	private static String functionDescription(IRFunc fn) {
		if (fn.id().isRoot()) {
			return "the main chunk";
		}
		String origin = fn.origin();
		int bar = origin != null ? origin.indexOf('|') : -1;
		String name = origin != null && bar >= 0 ? origin.substring(bar + 1) : "";
		int line = functionLine(fn);
		if (!name.isEmpty()) {
			return "function '" + name + "'" + (line > 0 ? " (line " + line + ")" : "");
		}
		return line > 0 ? "the function at line " + line : "a function";
	}

	private CompiledClass compileFunction(ProcessedFunc pf, String sourceFileName, String rootClassName) {
		ClassNameTranslator classNameTranslator = new SuffixingClassNameTranslator(rootClassName);
		BytecodeEmitter emitter = new ASMBytecodeEmitter(
				pf.fn, pf.slots, pf.types, pf.deps,
				settings, classNameTranslator,
				sourceFileName);
		return emitter.emit();
	}

	/**
	 * Compiles the Lua source string {@code sourceText} into Java bytecode, giving the main
	 * class the name {@code rootClassName}, and using {@code sourceFileName} as the name
	 * of the source file (for debugging information). The source is the text's UTF-8 bytes
	 * (see {@link #compile(ByteString, String, String)}).
	 *
	 * @param sourceText  source text, must not be {@code null}
	 * @param sourceFileName  file name of the source, must not be {@code null}
	 * @param rootClassName  class name of the main class, must not be {@code null}
	 * @return  {@code sourceText} compiled into a loadable module
	 *
	 * @throws NullPointerException  if {@code sourceText}, {@code sourceFileName}
	 *                               or {@code rootClassName} is {@code null}
	 * @throws ParseException  when {@code sourceText} cannot be lexically analysed or parsed
	 *                         following the Lua rules, or is not a valid chunk (e.g. a goto
	 *                         without a visible label, or code nested more deeply than Lua
	 *                         allows), or has a function that needs more registers or upvalues
	 *                         than a JVM method can take; its {@code currentToken} gives the line
	 */
	public CompiledModule compile(String sourceText, String sourceFileName, String rootClassName)
			throws ParseException {

		return compile(ByteString.of(sourceText), sourceFileName, rootClassName);
	}

	/**
	 * Compiles the Lua source {@code sourceText}, given as bytes, into Java bytecode, giving the
	 * main class the name {@code rootClassName}, and using {@code sourceFileName} as the name
	 * of the source file (for debugging information). As in Lua, a string literal keeps the
	 * bytes it has in {@code sourceText}.
	 *
	 * @param sourceText  source text, must not be {@code null}
	 * @param sourceFileName  file name of the source, must not be {@code null}
	 * @param rootClassName  class name of the main class, must not be {@code null}
	 * @return  {@code sourceText} compiled into a loadable module
	 *
	 * @throws NullPointerException  if {@code sourceText}, {@code sourceFileName}
	 *                               or {@code rootClassName} is {@code null}
	 * @throws ParseException  when {@code sourceText} cannot be lexically analysed or parsed
	 *                         following the Lua rules, or is not a valid chunk (e.g. a goto
	 *                         without a visible label, or code nested more deeply than Lua
	 *                         allows), or has a function that needs more registers or upvalues
	 *                         than a JVM method can take; its {@code currentToken} gives the line
	 */
	public CompiledModule compile(ByteString sourceText, String sourceFileName, String rootClassName)
			throws ParseException {

		Objects.requireNonNull(sourceText);

		try {
			return compileOnThisThread(sourceText, sourceFileName, rootClassName);
		}
		catch (StackOverflowError ex) {
			return compileOnNewThread(sourceText, sourceFileName, rootClassName, LARGE_STACK_SIZE);
		}
	}

	/**
	 * The stack size of the thread that compiles a chunk again when compiling it has overflowed
	 * the stack of the calling thread. Lua compiles a chain of binary operators, calls or
	 * indexing of any length; its syntax tree is as deep as the chain is long, and the compiler
	 * walks syntax trees recursively. (The thread takes memory for its stack as it goes.)
	 */
	private static final long LARGE_STACK_SIZE = 256L * 1024 * 1024;

	/**
	 * Compiles the chunk on a new thread with the stack size {@code stackSize}, waiting for it. A
	 * chunk that overflows that stack too is not valid: as Lua 5.1 said, it has too many syntax
	 * levels.
	 */
	CompiledModule compileOnNewThread(final ByteString sourceText, final String sourceFileName,
			final String rootClassName, long stackSize) throws ParseException {

		final Object[] outcome = new Object[1];
		Thread thread = new Thread(null, () -> {
			try {
				outcome[0] = compileOnThisThread(sourceText, sourceFileName, rootClassName);
			}
			catch (Throwable ex) {
				outcome[0] = ex;
			}
		}, "Rembulan compiler", stackSize);
		thread.setDaemon(true);
		thread.start();

		boolean interrupted = false;
		while (true) {
			try {
				thread.join();
				break;
			}
			catch (InterruptedException ex) {
				// the chunk is being compiled for the caller: wait for it all the same
				interrupted = true;
			}
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}

		Object result = outcome[0];
		if (result instanceof CompiledModule) {
			return (CompiledModule) result;
		}
		else if (result instanceof StackOverflowError) {
			throw ParseExceptions.at("chunk has too many syntax levels", 0, false);
		}
		else if (result instanceof ParseException) {
			throw (ParseException) result;
		}
		else if (result instanceof RuntimeException) {
			throw (RuntimeException) result;
		}
		else if (result instanceof Error) {
			throw (Error) result;
		}
		else {
			throw new IllegalStateException("Compiler thread failed", (Throwable) result);
		}
	}

	private CompiledModule compileOnThisThread(ByteString sourceText, String sourceFileName,
			String rootClassName) throws ParseException {

		// no locals for the syntax tree and the unprocessed module, so that the garbage collector
		// can reclaim them while the rest is compiled (a large chunk takes hundreds of megabytes)
		Iterable<ProcessedFunc> pfs = processModule(translate(parse(sourceText)));
		checkLimits(pfs);

		Map<String, ByteVector> classMap = new HashMap<>();
		String mainClass = null;
		for (ProcessedFunc pf : pfs) {
			CompiledClass cc = compileFunction(pf, sourceFileName, rootClassName);

			if (pf.fn.id().isRoot()) {
				assert (mainClass == null);
				mainClass = cc.name();
			}

			classMap.put(cc.name(), cc.bytes());
		}

		if (mainClass == null) {
			throw new IllegalStateException("Module main class not found");
		}

		return new CompiledModule(Collections.unmodifiableMap(classMap), mainClass);
	}

}
