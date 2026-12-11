package net.sandius.rembulan.compiler;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.sandius.rembulan.parser.ast.SourceInfo;

/**
 * Positions in the source that the parser knows and the syntax tree doesn't keep, for the debug
 * info of code compiled with debug hooks: where each statement starts, where the names of
 * locals and parameters are declared, and where the arguments of each call end.
 */
public final class SourcePositions {

	private final Map<SourceInfo, SourceInfo> statementStarts;
	private final Map<SourceInfo, List<SourceInfo>> namePositions;
	private final Map<SourceInfo, SourceInfo> callStarts;
	private final Map<SourceInfo, SourceInfo> callEnds;

	/**
	 * @param statementStarts  the first token of each statement, by the statement's source info
	 * @param namePositions  the positions of declared names, by the source info of their
	 *                       statement or function
	 * @param callStarts  the first token of the expression each call calls, by the call's source
	 *                    info
	 * @param callEnds  the position right after the arguments of each call, by the call's source
	 *                  info
	 */
	public SourcePositions(Map<SourceInfo, SourceInfo> statementStarts,
			Map<SourceInfo, List<SourceInfo>> namePositions, Map<SourceInfo, SourceInfo> callStarts,
			Map<SourceInfo, SourceInfo> callEnds) {
		this.statementStarts = Objects.requireNonNull(statementStarts);
		this.namePositions = Objects.requireNonNull(namePositions);
		this.callStarts = Objects.requireNonNull(callStarts);
		this.callEnds = Objects.requireNonNull(callEnds);
	}

	/**
	 * Returns where a statement starts.
	 *
	 * @param statement  the source info of the statement
	 * @return  the position of its first token; {@code statement} if unknown
	 */
	public SourceInfo start(SourceInfo statement) {
		SourceInfo result = statement != null ? statementStarts.get(statement) : null;
		return result != null ? result : statement;
	}

	/**
	 * Returns the positions of the names a statement or function declares.
	 *
	 * @param owner  the source info of the statement or function
	 * @return  the positions, in the order of the names; empty if unknown
	 */
	public List<SourceInfo> names(SourceInfo owner) {
		List<SourceInfo> result = owner != null ? namePositions.get(owner) : null;
		return result != null ? result : Collections.<SourceInfo>emptyList();
	}

	/**
	 * Returns where a call starts: the first token of the expression it calls.
	 *
	 * @param call  the source info of the call
	 * @return  the position, or {@code null} if unknown
	 */
	public SourceInfo callStart(SourceInfo call) {
		return call != null ? callStarts.get(call) : null;
	}

	/**
	 * Returns where the arguments of a call end: right after their last token (the closing
	 * parenthesis, brace or string).
	 *
	 * @param call  the source info of the call
	 * @return  the position after its arguments, or {@code null} if unknown
	 */
	public SourceInfo callEnd(SourceInfo call) {
		return call != null ? callEnds.get(call) : null;
	}

}
