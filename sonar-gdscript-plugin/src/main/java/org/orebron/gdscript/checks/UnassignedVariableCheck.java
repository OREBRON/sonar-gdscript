package org.orebron.gdscript.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.orebron.gdscript.checks.Symbols.Declaration;
import org.orebron.gdscript.checks.Symbols.Kind;
import org.orebron.gdscript.lexer.Token;
import org.orebron.gdscript.lexer.TokenKind;
import org.sonar.api.rules.RuleType;

/**
 * Local variables read, or changed with a compound assignment, before their first assignment. Like Godot's analyzer
 * this goes by source order, not by control flow: an assignment in any earlier branch counts.
 */
public final class UnassignedVariableCheck extends GodotWarningCheck {
  /** Godot's built-in types; a variable of one starts with that type's default value instead of null. */
  private static final Set<String> BUILT_IN_TYPES = Set.of("bool", "int", "float", "String", "Vector2", "Vector2i", "Rect2",
      "Rect2i", "Vector3", "Vector3i", "Transform2D", "Vector4", "Vector4i", "Plane", "Quaternion", "AABB", "Basis",
      "Transform3D", "Projection", "Color", "StringName", "NodePath", "RID", "Callable", "Signal", "Dictionary", "Array",
      "PackedByteArray", "PackedInt32Array", "PackedInt64Array", "PackedFloat32Array", "PackedFloat64Array",
      "PackedStringArray", "PackedVector2Array", "PackedVector3Array", "PackedColorArray", "PackedVector4Array");
  private static final String COMPOUND = "Initialize";

  @Override public String key() { return "unassigned-variable"; }
  @Override public RuleType type() { return RuleType.BUG; }
  @Override public String name() { return "Local variables should be assigned before they are used"; }
  @Override public String severity() { return "MAJOR"; }
  @Override public String remediationEffort() { return "5min"; }
  @Override String warning() { return "unassigned_variable"; }
  @Override String warningOf(Violation violation) {
    return violation.message().startsWith(COMPOUND) ? "unassigned_variable_op_assign" : warning();
  }

  @Override public String htmlDescription() {
    return "<p>A local variable declared without a value holds <code>null</code>, or its built-in type's default, until it "
        + "is assigned. Reading it earlier usually means that the assignment is missing or in the wrong place, and using the "
        + "<code>null</code> can fail at run time. Give the variable a value where it is declared, or assign it before the "
        + "first use.</p>"
        + Check.exceptions("Assignments count in source order, not by control flow: once any earlier line assigns the "
            + "variable, even in a branch that may not run, later reads are not reported. Reads of a variable with a built-in "
            + "type such as <code>int</code> or <code>Array</code> are not reported, since it starts with a default value; "
            + "<code>+=</code> and the other compound assignments to it are. Class variables are not checked.")
        + godotNote(warning())
        + "<p>For compound assignments it is <code>UNASSIGNED_VARIABLE_OP_ASSIGN</code>, silenced with "
        + "<code>@warning_ignore(\"unassigned_variable_op_assign\")</code>.</p>";
  }

  @Override List<Violation> find(SourceFile file) {
    var violations = new ArrayList<Violation>();
    Symbols symbols = file.symbols();
    if (symbols == null) return violations;
    for (Declaration declaration : symbols.declarations) {
      if (declaration.kind == Kind.LOCAL_VARIABLE && !declaration.references.isEmpty()) check(declaration, symbols.scopes, violations);
    }
    return violations;
  }

  private void check(Declaration declaration, Scopes scopes, List<Violation> violations) {
    int name = scopes.indexOf(declaration.name);
    if (hasInitializer(scopes, name)) return;
    boolean builtIn = hasBuiltInType(scopes, name);
    Token assigned = null;
    int assignmentEnd = 0;
    for (Token reference : declaration.references) {
      int index = scopes.indexOf(reference);
      Token operator = scopes.significantAfter(index);
      boolean assignment = operator != null && operator.kind() == TokenKind.OPERATOR
          && StandaloneExpressionCheck.ASSIGNMENTS.contains(operator.text());
      if (assigned == null && assignment) {
        assigned = reference;
        assignmentEnd = scopes.statementEnd(index);
        if (!operator.text().equals("=")) {
          violations.add(Violation.at(this, reference, COMPOUND + " the variable \"" + declaration.text() + "\" before changing it with \""
              + operator.text() + "\"."));
        }
        continue;
      }
      // The assigned value is computed before the assignment, so "x = x" reads an unassigned x. A lambda in the
      // value runs later, and Godot resolves its body after the whole statement.
      boolean before = assigned == null
          || (index < assignmentEnd && function(scopes, reference) == function(scopes, assigned));
      if (before && !assignment && !builtIn) {
        violations.add(Violation.at(this, reference, "Assign a value to \"" + declaration.text() + "\" before using it."));
      }
      if (index >= assignmentEnd && assigned != null) return;
    }
  }

  private static Object function(Scopes scopes, Token token) {
    return scopes.functionOf(scopes.blockAt(scopes.indexOf(token)));
  }

  /** Whether a value follows the name and its optional type: {@code var x = 1}, {@code var x := 1}, {@code var x: int = 1}. */
  private static boolean hasInitializer(Scopes scopes, int name) {
    int end = scopes.statementEnd(name);
    for (int i = name + 1; i < end; i++) {
      if (TokenRanges.is(scopes.tokens.get(i), "=") || TokenRanges.is(scopes.tokens.get(i), ":=")) return true;
    }
    return false;
  }

  /** {@code Vector2.Axis} is an enum, which Godot does not treat as a built-in type here. */
  private static boolean hasBuiltInType(Scopes scopes, int name) {
    Token colon = scopes.significantAfter(name);
    if (colon == null || !TokenRanges.is(colon, ":")) return false;
    Token type = scopes.significantAfter(scopes.indexOf(colon));
    if (type == null || !BUILT_IN_TYPES.contains(type.text())) return false;
    Token next = scopes.significantAfter(scopes.indexOf(type));
    return next == null || !TokenRanges.is(next, ".");
  }
}
