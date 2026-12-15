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

package net.sandius.rembulan.compiler;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.sandius.rembulan.parser.analysis.ResolvedVariable;
import net.sandius.rembulan.parser.analysis.Variable;
import net.sandius.rembulan.parser.ast.FunctionDefExpr;
import net.sandius.rembulan.parser.ast.SourceInfo;
import net.sandius.rembulan.parser.ast.SyntaxElement;
import net.sandius.rembulan.parser.ast.VarExpr;
import net.sandius.rembulan.parser.util.FormattingPrinterVisitor;

/**
 * The shape of an expression or statement, for the debug info of code compiled with debug hooks:
 * a hash of its text, in which a local is a placeholder for the position of its declaration and
 * a function literal one for its own position, followed by those positions. A debugger compares
 * the shapes of two versions of the code after it has mapped the positions of the old one to the
 * new one: so a renamed local keeps the shape, and a function whose body changed too.
 *
 * <p>Format: {@code <hash>} then {@code /<line>.<column>} per placeholder.</p>
 */
final class ShapePrinter extends FormattingPrinterVisitor {

	private final PrintWriter out;
	private final Map<Variable, SourceInfo> declarations;
	private final List<SourceInfo> positions = new ArrayList<>();

	private ShapePrinter(PrintWriter out, Map<Variable, SourceInfo> declarations) {
		super(out, false);
		this.out = out;
		this.declarations = declarations;
	}

	/**
	 * Returns the shape of an expression or statement.
	 *
	 * @param node  the expression or statement
	 * @param declarations  where the locals are declared
	 * @return  its shape
	 */
	static String shape(SyntaxElement node, Map<Variable, SourceInfo> declarations) {
		StringWriter sw = new StringWriter();
		PrintWriter pw = new PrintWriter(sw);
		ShapePrinter p = new ShapePrinter(pw, declarations);
		if (node instanceof net.sandius.rembulan.parser.ast.Expr) {
			((net.sandius.rembulan.parser.ast.Expr) node).accept(p);
		}
		else if (node instanceof net.sandius.rembulan.parser.ast.BodyStatement) {
			((net.sandius.rembulan.parser.ast.BodyStatement) node).accept(p);
		}
		else if (node instanceof net.sandius.rembulan.parser.ast.ReturnStatement) {
			((net.sandius.rembulan.parser.ast.ReturnStatement) node).accept(p);
		}
		pw.flush();
		StringBuilder sb = new StringBuilder(hash(sw.toString()));
		for (SourceInfo si : p.positions) {
			sb.append('/').append(si.line()).append('.').append(si.column());
		}
		return sb.toString();
	}

	/** A 64-bit FNV-1a hash, in hex. */
	static String hash(String s) {
		long h = 0xcbf29ce484222325L;
		for (int i = 0; i < s.length(); i++) {
			h ^= s.charAt(i);
			h *= 0x100000001b3L;
		}
		return Long.toHexString(h);
	}

	@Override
	public void visit(VarExpr node) {
		ResolvedVariable rv = node.attributes().get(ResolvedVariable.class);
		SourceInfo decl = rv != null ? declarations.get(rv.variable()) : null;
		if (decl != null) {
			out.print("{}");
			positions.add(decl);
		}
		else {
			super.visit(node);
		}
	}

	@Override
	public void visit(FunctionDefExpr node) {
		out.print("function{}");
		positions.add(node.sourceInfo() != null ? node.sourceInfo() : new SourceInfo(0, 0));
	}

}
