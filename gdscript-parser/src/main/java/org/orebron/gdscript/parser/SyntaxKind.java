package org.orebron.gdscript.parser;

/**
 * Constructs the tree keeps. Everything else is parsed and checked but not kept; kinds are added when an analysis
 * needs them. CONDITIONAL_EXPRESSION, LOGICAL_OPERATOR and PARAMETER are leaves at their token.
 */
public enum SyntaxKind {
  SCRIPT, CLASS, FUNCTION, ACCESSOR, LAMBDA,
  /** A parameter name, kept as a child of its function, accessor or lambda. */
  PARAMETER,
  IF, ELIF, ELSE, WHILE, FOR,
  /** A match statement; its branches are its children. */
  MATCH, MATCH_BRANCH,
  /** A match branch without a guard whose pattern list contains {@code _} or a bare {@code var name}. */
  CATCH_ALL_BRANCH,
  CONDITIONAL_EXPRESSION, LOGICAL_OPERATOR,
  /**
   * A binary operator between two expressions ({@code in} and {@code not in} too, but not {@code is}, {@code as} or a
   * conditional), at the operator token and ending with the right operand. Its only child is its LEFT_OPERAND; nodes
   * inside the operands are its siblings, so blocks keep the same children with or without it.
   */
  BINARY_OPERATION,
  /** The first to the last token of the left operand. */
  LEFT_OPERAND
}
