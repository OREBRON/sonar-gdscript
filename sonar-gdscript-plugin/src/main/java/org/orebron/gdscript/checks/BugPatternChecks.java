package org.orebron.gdscript.checks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.orebron.gdscript.checks.Symbols.Declaration;
import org.orebron.gdscript.checks.Symbols.Kind;
import org.orebron.gdscript.lexer.Keywords;
import org.orebron.gdscript.lexer.Token;
import org.orebron.gdscript.lexer.TokenKind;
import org.orebron.gdscript.parser.SyntaxKind;
import org.orebron.gdscript.parser.SyntaxNode;
import org.sonar.api.rules.RuleType;

/** Code that repeats itself where a difference was almost certainly meant, usually after copying and pasting. */
final class BugPatternChecks {
  private BugPatternChecks() {}

  abstract static class BugPatternCheck implements Check {
    @Override public RuleType type() { return RuleType.BUG; }
    @Override public String severity() { return "MAJOR"; }
    @Override public String remediationEffort() { return "5min"; }
    @Override public List<String> tags() { return List.of("suspicious"); }
  }

  static final class IdenticalExpressionsCheck extends BugPatternCheck {
    /** Not '+', '*', '**' and shifts: doubling, squaring and {@code 1 << 1} are normal code. */
    private static final Set<String> OPERATORS = Set.of("==", "!=", "<", ">", "<=", ">=", "and", "&&", "or", "||", "in", "not",
        "-", "/", "%", "&", "|", "^");
    private static final Set<String> LITERALS = Set.of("true", "false", "null", "and", "or", "not", "in");

    @Override public String key() { return "identical-expressions"; }
    @Override public String name() { return "Identical expressions should not be used on both sides of an operator"; }

    @Override public String htmlDescription() {
      return "<p>An operator with the same expression on both sides, such as <code>a.x == a.x</code>, "
          + "<code>ready and ready</code> or <code>end - end</code>, always gives the same result or repeats itself. It is "
          + "usually a copy-paste mistake where one side was meant to be different. Correct one side, or remove the "
          + "operation. To test for NaN, write <code>is_nan(x)</code> instead of <code>x != x</code>.</p>"
          + Check.exceptions("<code>+</code>, <code>*</code>, <code>**</code>, <code>&lt;&lt;</code> and <code>&gt;&gt;</code> are "
              + "not checked, since doubling and squaring are normal. Expressions with a call, an <code>await</code> or a "
              + "lambda are not reported, since two calls such as <code>randi()</code> may give different values. Neither are "
              + "expressions made of literals only, such as <code>1 == 1</code>, which are written on purpose.");
    }

    @Override public List<Violation> check(SourceFile file, int unused) {
      var violations = new ArrayList<Violation>();
      if (file.tree() == null) return violations;
      List<Token> tokens = file.tokens();
      file.tree().descendantsAndSelf().filter(node -> node.kind() == SyntaxKind.BINARY_OPERATION).forEach(operation -> {
        Token operator = operation.token();
        if (!OPERATORS.contains(operator.text())) return;
        SyntaxNode left = operation.children().get(0);
        int right = nextSignificant(tokens, TokenRanges.indexOf(tokens, operator));
        if (operator.text().equals("not")) right = nextSignificant(tokens, right); // 'not in' is one operator
        if (same(tokens, left, right, operation.last()) && !isLiteral(TokenRanges.of(tokens, left))
            && !mayChange(TokenRanges.of(tokens, left))) {
          String text = operator.text().equals("not") ? "not in" : operator.text();
          violations.add(Violation.at(this, operator, "Correct one of the identical expressions on both sides of \"" + text + "\"."));
        }
      });
      return violations;
    }

    /** Stops at the first difference, so a long chain of operators costs one step per operator. */
    private static boolean same(List<Token> tokens, SyntaxNode left, int right, Token rightLast) {
      int l = TokenRanges.indexOf(tokens, left.token());
      int r = right;
      while (tokens.get(l).text().equals(tokens.get(r).text())) {
        boolean leftEnds = tokens.get(l).offset() == left.last().offset();
        boolean rightEnds = tokens.get(r).offset() == rightLast.offset();
        if (leftEnds || rightEnds) return leftEnds && rightEnds;
        l = nextSignificant(tokens, l);
        r = nextSignificant(tokens, r);
      }
      return false;
    }

    private static int nextSignificant(List<Token> tokens, int index) {
      int i = index + 1;
      while (!TokenRanges.isSignificant(tokens.get(i))) i++;
      return i;
    }

    /** Without any name or node path, such as {@code 1 == 1}: a constant written on purpose, not a mixed-up name. */
    private static boolean isLiteral(List<Token> operand) {
      return operand.stream().noneMatch(token -> token.kind() == TokenKind.NODE_PATH
          || (token.kind() == TokenKind.IDENTIFIER && !LITERALS.contains(token.text())));
    }

    private static boolean mayChange(List<Token> operand) {
      List<Token> tokens = TokenRanges.significant(operand);
      for (int i = 0; i < tokens.size(); i++) {
        if (TokenRanges.is(tokens.get(i), "await") || TokenRanges.is(tokens.get(i), "func") || isCall(tokens, i)) return true;
      }
      return false;
    }
  }

  static final class DuplicateConditionCheck extends BugPatternCheck {
    /** Calls whose next result differs by design: random numbers, and taking the next item of a queue or stream. */
    private static final List<String> CHANGING_CALLS = List.of("pop", "next", "read");

    @Override public String key() { return "duplicate-condition"; }
    @Override public String name() { return "An \"if\"/\"elif\" chain should not test the same condition twice"; }

    @Override public String htmlDescription() {
      return "<p>The branches of an <code>if</code>/<code>elif</code> chain are tested in order, so a condition that already "
          + "appeared earlier in the chain is false when it is reached again, and its branch does not run, unless testing it "
          + "changes something. It is usually a copy-paste mistake. Correct the condition, or remove the branch.</p>"
          + Check.exceptions("Conditions are compared as written, so <code>a == b</code> and <code>b == a</code> count as "
              + "different. Conditions that call a function whose name contains <code>rand</code> or starts with "
              + "<code>pop</code>, <code>next</code> or <code>read</code>, or that use <code>await</code> or a lambda, are not "
              + "reported, since they may give another value the second time. Separate <code>if</code> statements and "
              + "<code>match</code> branches are not compared.");
    }

    @Override public List<Violation> check(SourceFile file, int unused) {
      var violations = new ArrayList<Violation>();
      if (file.tree() == null) return violations;
      file.tree().descendantsAndSelf().forEach(parent -> IdenticalBranchesCheck.ifChains(parent.children()).forEach(chain -> {
        if (chain.size() == 1) return;
        var lines = new HashMap<List<String>, Integer>();
        for (SyntaxNode branch : chain) {
          if (branch.kind() == SyntaxKind.ELSE) continue;
          List<Token> condition = condition(file.tokens(), branch);
          if (mayChange(condition)) continue;
          Integer first = lines.putIfAbsent(condition.stream().map(Token::text).toList(), branch.token().line());
          if (first != null) {
            violations.add(Violation.at(this, branch.token(), "Correct this condition, which is the same as the one on line "
                + first + ", or remove this branch."));
          }
        }
      }));
      return violations;
    }

    /** The significant tokens between the branch's keyword and its ':'. */
    private static List<Token> condition(List<Token> tokens, SyntaxNode branch) {
      int bodyStart = TokenRanges.indexOf(tokens, branch.last()) + 1 - TokenRanges.body(tokens, branch).size();
      return TokenRanges.significant(tokens.subList(TokenRanges.indexOf(tokens, branch.token()) + 1, bodyStart - 1));
    }

    private static boolean mayChange(List<Token> condition) {
      for (int i = 0; i < condition.size(); i++) {
        if (TokenRanges.is(condition.get(i), "await") || TokenRanges.is(condition.get(i), "func")) return true;
        if (!isCall(condition, i)) continue;
        String name = condition.get(i - 1).text().toLowerCase(Locale.ROOT);
        if (name.contains("rand") || CHANGING_CALLS.stream().anyMatch(name::startsWith)) return true;
      }
      return false;
    }
  }

  static final class SelfAssignmentCheck extends BugPatternCheck {
    private static final Set<Kind> VARIABLES = Set.of(Kind.LOCAL_VARIABLE, Kind.PARAMETER, Kind.LOOP_VARIABLE, Kind.BIND,
        Kind.MEMBER_VARIABLE);

    @Override public String key() { return "self-assignment"; }
    @Override public String name() { return "Variables should not be assigned to themselves"; }

    @Override public String htmlDescription() {
      return "<p>Assigning a variable to itself does nothing. It is usually a mistake for another variable: "
          + "<code>self.health = health</code> in a function whose parameter has another name, so that both sides are the "
          + "class variable, or <code>health = health</code> where a parameter hides the class variable and "
          + "<code>self.health = health</code> was meant. Assign the value that was meant, or remove the statement. A "
          + "parameter that is assigned to itself only to look used can be renamed with a leading underscore instead.</p>"
          + Check.exceptions("Only local names and class variables declared in the same file are checked. A class variable with "
              + "a <code>set</code> or <code>get</code> accessor is not reported, since the assignment runs its setter. The "
              + "same goes for inherited properties such as <code>position</code>, members of other objects and "
              + "elements such as <code>a[0]</code>.");
    }

    @Override public List<Violation> check(SourceFile file, int unused) {
      var violations = new ArrayList<Violation>();
      Symbols symbols = file.symbols();
      if (symbols == null) return violations;
      Scopes scopes = symbols.scopes;
      file.tree().descendantsAndSelf().filter(block -> StandaloneExpressionCheck.STATEMENT_BLOCKS.contains(block.kind())).forEach(block -> {
        for (int start : scopes.statements(block)) {
          if (assignsToItself(symbols, block, start)) {
            violations.add(Violation.at(this, scopes.tokens.get(start), "Correct or remove this assignment of \""
                + variable(scopes, start).text() + "\" to itself."));
          }
        }
      });
      return violations;
    }

    private static boolean assignsToItself(Symbols symbols, SyntaxNode block, int start) {
      Scopes scopes = symbols.scopes;
      Token target = variable(scopes, start);
      if (target == null) return false;
      Token equals = scopes.significantAfter(scopes.indexOf(target));
      if (equals == null || !TokenRanges.is(equals, "=")) return false;
      Token valueStart = scopes.significantAfter(scopes.indexOf(equals));
      Token value = valueStart == null ? null : variable(scopes, scopes.indexOf(valueStart));
      if (value == null || !value.text().equals(target.text()) || !endsStatement(scopes, scopes.indexOf(value))) return false;
      Declaration declaration = resolve(symbols, block, scopes.tokens.get(start), target);
      return declaration != null && declaration == resolve(symbols, block, valueStart, value) && VARIABLES.contains(declaration.kind)
          && !(declaration.kind == Kind.MEMBER_VARIABLE && hasAccessor(scopes, declaration));
    }

    /** The name in {@code name} or {@code self.name} at the index, or null when something else is there. */
    private static Token variable(Scopes scopes, int start) {
      Token token = scopes.tokens.get(start);
      if (TokenRanges.is(token, "self")) {
        Token dot = scopes.significantAfter(start);
        token = dot != null && TokenRanges.is(dot, ".") ? scopes.significantAfter(scopes.indexOf(dot)) : null;
      }
      return token != null && token.kind() == TokenKind.IDENTIFIER && !Keywords.isReserved(token.text()) ? token : null;
    }

    private static Declaration resolve(Symbols symbols, SyntaxNode block, Token first, Token name) {
      return first == name ? symbols.declarationOf(name) : symbols.member(symbols.scopes.classOf(block), name.text());
    }

    /** A line break, ';', the end of the file, or the bracket or comma after a lambda's one-line body. */
    private static boolean endsStatement(Scopes scopes, int index) {
      for (int i = index + 1; i < scopes.tokens.size(); i++) {
        Token token = scopes.tokens.get(i);
        switch (token.kind()) {
          case COMMENT, CONTINUATION -> { }
          case NEWLINE, EOF -> { return true; }
          default -> { return Set.of(";", ")", "]", "}", ",").contains(token.text()); }
        }
      }
      return true;
    }

    /** {@code var x: set = f}, {@code var x: int = 1: get: ...} and the like: a ':' outside brackets before set or get. */
    private static boolean hasAccessor(Scopes scopes, Declaration declaration) {
      int name = scopes.indexOf(declaration.name);
      int end = scopes.statementEnd(name);
      int depth = 0;
      for (int i = name + 1; i < end; i++) {
        Token token = scopes.tokens.get(i);
        if (token.kind() != TokenKind.OPERATOR) continue;
        switch (token.text()) {
          case "(", "[", "{" -> depth++;
          case ")", "]", "}" -> depth--;
          case ":" -> {
            Token next = scopes.significantAfter(i);
            if (depth == 0 && next != null && (next.text().equals("set") || next.text().equals("get"))) return true;
          }
          default -> { }
        }
      }
      return false;
    }
  }

  /** Whether the '(' at the index opens a call's arguments rather than a group. */
  private static boolean isCall(List<Token> tokens, int index) {
    if (index == 0 || !TokenRanges.is(tokens.get(index), "(")) return false;
    Token before = tokens.get(index - 1);
    return switch (before.kind()) {
      case IDENTIFIER -> !Keywords.isReserved(before.text()) || before.text().equals("super") || before.text().equals("preload")
          || (index > 1 && TokenRanges.is(tokens.get(index - 2), "."));
      case OPERATOR -> before.text().equals(")") || before.text().equals("]");
      default -> false;
    };
  }
}
