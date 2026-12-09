package org.orebron.gdscript.checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.orebron.gdscript.checks.Symbols.Declaration;
import org.orebron.gdscript.checks.Symbols.Kind;

/** A local declaration with the name of a member of its own class; base classes and engine names need type data. */
public final class ShadowedVariableCheck extends GodotWarningCheck {
  private static final Map<Kind, String> LOCAL_KINDS = Map.of(Kind.LOCAL_VARIABLE, "variable", Kind.LOCAL_CONSTANT, "constant",
      Kind.PARAMETER, "function parameter", Kind.LOOP_VARIABLE, "\"for\" iterator variable", Kind.BIND, "pattern bind");
  private static final Map<Kind, String> MEMBER_KINDS = Map.of(Kind.MEMBER_VARIABLE, "variable", Kind.MEMBER_CONSTANT, "constant",
      Kind.SIGNAL, "signal", Kind.FUNCTION, "function", Kind.ENUM, "enum", Kind.ENUM_VALUE, "enum value", Kind.CLASS, "class");

  @Override public String key() { return "shadowed-variable"; }
  @Override public String name() { return "Local names should not shadow class members"; }
  @Override public String severity() { return "MAJOR"; }
  @Override public String remediationEffort() { return "5min"; }
  @Override String warning() { return "shadowed_variable"; }

  @Override public String htmlDescription() {
    return "<p>A local variable, constant, parameter, loop variable or pattern bind with the name of a member of the "
        + "same class hides that member: code that seems to use the member uses the local instead. Rename the local.</p>"
        + Check.exceptions("Members of base classes and engine names are not checked, because that needs type "
            + "information the analyzer does not have.")
        + godotNote(warning());
  }

  @Override List<Violation> find(SourceFile file) {
    Symbols symbols = file.symbols();
    var violations = new ArrayList<Violation>();
    if (symbols == null) return violations;
    for (Declaration local : symbols.declarations) {
      if (!LOCAL_KINDS.containsKey(local.kind)) continue;
      Declaration member = symbols.member(symbols.scopes.classOf(local.scope), local.text());
      if (member == null || !MEMBER_KINDS.containsKey(member.kind)) continue; // every non-local kind is listed
      violations.add(Violation.at(this, local.name, "The local " + LOCAL_KINDS.get(local.kind) + " \""
          + local.text() + "\" shadows the " + MEMBER_KINDS.get(member.kind) + " declared at line " + member.name.line() + "; rename it."));
    }
    return violations;
  }
}
