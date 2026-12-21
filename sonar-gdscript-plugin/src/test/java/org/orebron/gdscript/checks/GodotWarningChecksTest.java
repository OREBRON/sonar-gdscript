package org.orebron.gdscript.checks;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.AbstractList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.orebron.gdscript.lexer.GDScriptLexer;
import org.orebron.gdscript.lexer.Token;
import org.orebron.gdscript.metrics.SizeMetrics;
import org.orebron.gdscript.parser.GDScriptParser;

/** The rules that follow Godot's GDScript warnings; Godot's own warning tests were the reference for each case. */
class GodotWarningChecksTest {
  private static final String UNUSED = """
      signal used_by_name
      signal used_directly
      signal unused
      var _private_used
      var _private_unused
      var public_unused
      func f(used, unused_parameter, _ignored):
      \tvar used_local = used
      \tvar unused_local = 1
      \tvar _ignored_local = 2
      \tconst UNUSED_CONSTANT = 3
      \tvar cb = func(lambda_unused): return used_local
      \tmatch used:
      \t\t[var bound]:
      \t\t\tpass
      \t\t{"key": var read}:
      \t\t\tprint(read)
      \temit_signal("used_by_name")
      \tused_directly.emit()
      \tprint(self._private_used, cb, {used_local = 1})
      \t@warning_ignore("unused_variable")
      \tvar silenced = 4
      var setter_only:
      \tset(value):
      \t\tpass
      """;

  @Test void unusedNamesFollowGodot() throws Exception {
    var file = parse(UNUSED);
    assertEquals(List.of(9, 14), lines(new UnusedSymbolChecks.UnusedVariableCheck().check(file, 0)));
    assertEquals(List.of(11), lines(new UnusedSymbolChecks.UnusedLocalConstantCheck().check(file, 0)));
    var parameters = new UnusedSymbolChecks.UnusedParameterCheck().check(file, 0);
    assertEquals(List.of(7, 12), lines(parameters));
    assertEquals("Remove the unused parameter \"lambda_unused\" of \"<anonymous lambda>()\", or rename it \"_lambda_unused\".",
        parameters.get(1).message());
    assertEquals(List.of(5), lines(new UnusedSymbolChecks.UnusedPrivateClassVariableCheck().check(file, 0)));
    assertEquals(List.of(3), lines(new UnusedSymbolChecks.UnusedSignalCheck().check(file, 0)));
  }

  /** The code of Godot 4.7.2's tests unassigned_variable, unassigned_variable_op_assign and unassigned_builtin_typed. */
  @Test void unassignedVariablesFollowGodotsTests() throws Exception {
    var violations = unassigned("""
        func test():
        \tvar unassigned
        \tprint(unassigned)
        \tunassigned = "something"
        \tvar a
        \tprint(a)
        \tif a:
        \t\ta = 1
        \t\tprint(a)
        \tprint(a)
        \tvar __: int
        \t__ += 15
        \tvar array: Array
        \tarray.assign([1, 2, 3])
        """);
    assertEquals(List.of(3, 6, 7, 12), lines(violations));
    assertEquals("Assign a value to \"unassigned\" before using it.", violations.get(0).message());
    assertEquals("Initialize the variable \"__\" before changing it with \"+=\".", violations.get(3).message());
  }

  @Test void onlyBuiltInTypesStartWithAValue() throws Exception {
    assertEquals(List.of(3, 7, 9), lines(unassigned("""
        func f():
        \tvar node: Node
        \tprint(node)
        \tvar items: Array[Node]
        \tprint(items)
        \tvar anything: Variant
        \tprint(anything)
        \tvar axis: Vector2.Axis
        \tprint(axis)
        """)));
  }

  @Test void anInitializerAssigns() throws Exception {
    assertEquals(List.of(), lines(unassigned("""
        func f():
        \tvar a = 1
        \tvar b := 1
        \tvar c: Node = null
        \tvar d : = 1
        \ta += 1
        \tprint(a, b, c, d)
        """)));
  }

  @Test void theAssignedValueIsReadBeforeTheAssignment() throws Exception {
    assertEquals(List.of(3, 5, 5, 8), lines(unassigned("""
        func f():
        \tvar a
        \ta = a
        \tvar b
        \tb += b
        \tvar c
        \tc = [
        \t\tc,
        \t]
        \tprint(a, b, c)
        """)));
  }

  @Test void aLambdaRunsAfterTheStatementItIsIn() throws Exception {
    assertEquals(List.of(7, 11), lines(unassigned("""
        func f():
        \tvar a
        \ta = func(): return a
        \tvar b
        \tb = call(func():
        \t\treturn b)
        \tvar c; print(func(): return c)
        \tvar d
        \tvar e = func():
        \t\tvar inner
        \t\tprint(inner)
        \t\td = 1
        \tprint(a, b, d, e)
        """)));
  }

  @Test void writingToAMemberOrElementReadsTheVariable() throws Exception {
    assertEquals(List.of(3, 5), lines(unassigned("""
        func f():
        \tvar a
        \ta.x = 1
        \tvar b
        \tb[0] = 1
        """)));
  }

  @Test void otherNamesAreNotTheVariable() throws Exception {
    assertEquals(List.of(), lines(unassigned("""
        var member
        func f(other):
        \tprint(member)
        \tvar a
        \tprint(other.a, {a = 1}, func a(): pass)
        \tfor item in other:
        \t\tprint(item)
        \ta = 1
        """)));
  }

  @Test void eachUnassignedWarningIsSilencedByItsOwnName() throws Exception {
    assertEquals(List.of(4, 9), lines(unassigned("""
        func f():
        \tvar a
        \t@warning_ignore("unassigned_variable_op_assign")
        \tprint(a)
        \t@warning_ignore("unassigned_variable")
        \tprint(a)
        \tvar b: int
        \t@warning_ignore("unassigned_variable")
        \tb += 1
        \tvar c: int
        \t@warning_ignore("unassigned_variable_op_assign")
        \tc += 1
        """)));
  }

  private static List<Violation> unassigned(String source) throws Exception {
    return new UnassignedVariableCheck().check(parse(source), 0);
  }

  @Test void shadowingComparesWithTheSameClassOnly() throws Exception {
    String source = """
        var health = 1
        func heal():
        \tpass
        func f(health):
        \tvar heal = 2
        \tfor value in health:
        \t\tprint(value, heal)
        class Inner:
        \tfunc g():
        \t\tvar health = 3
        \t\tprint(health)
        """;
    var violations = new ShadowedVariableCheck().check(parse(source), 0);
    assertEquals(List.of(4, 5), lines(violations));
    assertEquals("The local variable \"heal\" shadows the function declared at line 2; rename it.", violations.get(1).message());
  }

  @Test void unreachableCodeFollowsReturnsOnEveryPath() throws Exception {
    String source = """
        func f(x):
        \tif x:
        \t\treturn 1
        \t\tprint("after return")
        \tif x:
        \t\treturn 2
        \telif not x:
        \t\treturn 3
        \tprint("reachable: no else")
        \tmatch x:
        \t\t1:
        \t\t\treturn 4
        \t\t_:
        \t\t\treturn 5
        \tprint("unreachable")
        \tprint("reported once")
        var p:
        \tget:
        \t\treturn 1
        \t\tprint("accessors are left out")
        """;
    assertEquals(List.of(4, 15), lines(new UnreachableCodeCheck().check(parse(source), 0)));
  }

  /** Every enclosing block asked again whether a nested block returns, and rescanned it: seconds at 250 levels. */
  @Test void deeplyNestedBlocksAreCheckedInNearLinearTime() throws Exception {
    int depth = 250; // the parser stops at 256 levels of nesting
    var source = new StringBuilder("func f(x):\n");
    for (int i = 1; i <= depth; i++) {
      String indent = "\t".repeat(i);
      source.append((indent + "print(x)\n").repeat(60)).append(indent).append("if x:\n");
    }
    source.append("\t".repeat(depth + 1)).append("return 1\n");
    for (int i = depth; i >= 1; i--) {
      String indent = "\t".repeat(i);
      source.append(indent).append("else:\n").append(indent).append("\treturn 0\n").append(indent).append("x + 1\n");
    }
    assertChecksFinishInTime(parse(source.toString()), depth, depth);
  }

  /** Each statement looked through all of its block's children: seconds for 30,000 ifs in one function. */
  @Test void manySiblingBlocksAreCheckedInLinearTime() throws Exception {
    int n = 60_000;
    var source = new StringBuilder("func f(x):\n");
    for (int i = 0; i < n; i++) source.append("\tif x:\n\t\tx + 1\n");
    source.append("\treturn 0\n\tx + 1\n");
    assertChecksFinishInTime(parse(source.toString()), 1, n + 1);
  }

  /** Each input takes over 10 s on the pre-fix code (4 s at a third or half the size) and well under 1 s after; 5 s separates the two on a loaded runner. */
  private static void assertChecksFinishInTime(SourceFile file, int unreachable, int standalone) {
    int[] issues = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> new int[] {
        new UnreachableCodeCheck().check(file, 0).size(), new StandaloneExpressionCheck().check(file, 0).size()});
    assertEquals(unreachable, issues[0]);
    assertEquals(standalone, issues[1]);
  }

  @Test void unreachablePatternFollowsACatchAll() throws Exception {
    String source = "func f(x):\n\tmatch x:\n\t\tvar y when y > 0:\n\t\t\tpass\n\t\t_:\n\t\t\tpass\n\t\t1:\n\t\t\tpass\n\t\t2:\n\t\t\tpass\n";
    assertEquals(List.of(7, 9), lines(new UnreachablePatternCheck().check(parse(source), 0)));
  }

  @Test void standaloneExpressionsHaveNoEffect() throws Exception {
    String source = """
        func f(a, b):
        \ta + b
        \ta == b
        \ta.b
        \tprint(a)
        \t((print(b)))
        \ta.b = 1
        \tawait a.done
        \t\"\"\"A string comment.\"\"\"
        \tmatch a:
        \t\t1:
        \t\t\tpass
        \ta if b else 1
        \t@warning_ignore("standalone_expression")
        \t-a
        \tvar cb = func(): print(a)
        \ta(); b
        """;
    var violations = new StandaloneExpressionCheck().check(parse(source), 0);
    assertEquals(List.of(2, 3, 4, 13, 17), lines(violations));
    assertTrue(violations.get(3).message().startsWith("Remove this conditional expression"));
  }

  @Test void emptyFileHasNoCode() throws Exception {
    assertEquals(List.of(1), lines(new EmptyFileCheck().check(parse("# Only a comment.\n\n"), 0)));
    assertTrue(new EmptyFileCheck().check(parse("pass\n"), 0).isEmpty());
  }

  @Test void onreadyRulesReadTheAnnotations() throws Exception {
    String source = """
        extends Node
        var a = $A
        var b := %B as Node2D
        var c = get_node("C")
        var d = self.get_node("D")
        var e = $E.position
        @onready var f = $F
        static var g = $G
        @export
        @onready var h = 1
        """;
    var file = parse(source);
    assertEquals(List.of(2, 3, 4, 5), lines(new OnreadyChecks.GetNodeWithoutOnreadyCheck().check(file, 0)));
    assertEquals("Add \"@onready\": the default value uses \"%\", which finds no node before \"_ready()\".",
        new OnreadyChecks.GetNodeWithoutOnreadyCheck().check(file, 0).get(1).message());
    assertEquals(List.of(10), lines(new OnreadyChecks.OnreadyWithExportCheck().check(file, 0)));
  }

  @Test void warningIgnoreCoversTheHeaderAndRegions() throws Exception {
    String source = """
        @warning_ignore("unused_parameter")
        func f(a,
        \t\tb):
        \tvar x = 1
        @warning_ignore_start("unused_variable")
        func g():
        \tvar y = 1
        @warning_ignore_restore("unused_variable")
        func h():
        \tvar z = 1
        """;
    var file = parse(source);
    assertTrue(new UnusedSymbolChecks.UnusedParameterCheck().check(file, 0).isEmpty());
    assertEquals(List.of(4, 10), lines(new UnusedSymbolChecks.UnusedVariableCheck().check(file, 0)));
  }

  @Test
  @ResourceLock(Resources.LOCALE)
  void warningNamesAreIndependentOfTheTurkishLocale() throws Exception {
    Locale previous = Locale.getDefault();
    try {
      Locale.setDefault(Locale.forLanguageTag("tr-TR"));
      var file = parse("""
          func f():
          \t@warning_ignore("UNUSED_VARIABLE")
          \tvar silenced = 1
          \tvar reported = 2
          """);
      var check = new UnusedSymbolChecks.UnusedVariableCheck();
      assertAll(
          () -> assertEquals(List.of(4), lines(check.check(file, 0))),
          () -> assertTrue(check.htmlDescription().contains("UNUSED_VARIABLE"), check.htmlDescription()));
    } finally {
      Locale.setDefault(previous);
    }
  }

  @Test void unusedNameChecksShareOneScanOfWarningAnnotations() throws Exception {
    String source = """
        func f(arg):
        \t@warning_ignore("unused_variable")
        \tvar silenced = 1
        \tvar reported = 2
        """;
    var tokens = GDScriptLexer.lex(source);
    var counted = new AbstractList<Token>() {
      int reads;
      @Override public Token get(int index) { reads++; return tokens.get(index); }
      @Override public int size() { return tokens.size(); }
    };
    var file = new SourceFile(source, counted, SizeMetrics.of(tokens), GDScriptParser.parse(tokens));
    assertEquals(List.of(1), lines(new UnusedSymbolChecks.UnusedParameterCheck().check(file, 0)));
    int firstPass = counted.reads;
    assertEquals(List.of(4), lines(new UnusedSymbolChecks.UnusedVariableCheck().check(file, 0)));
    assertEquals(firstPass, counted.reads, "The second check should reuse the file's warning ranges");
  }

  @Test void warningIgnoreGrowsWithTheAnnotationNotNamesTimesLines() throws Exception {
    int count = 3000;
    var names = IntStream.range(0, count).mapToObj(n -> "\"n" + n + "\"").toList();
    String source = "@warning_ignore(" + String.join(", ", names) + ")\n" + "# c\n".repeat(count) + "var x = 1\n";
    var ignores = WarningIgnores.of(GDScriptLexer.lex(source));
    assertTrue(ignores.ignores("n0", 1) && ignores.ignores("n" + (count - 1), count + 2));
    assertFalse(ignores.ignores("n0", count + 3));
    assertEquals(count, ignores.rangeCount());
  }

  @Test void warningIgnoreJoinsOverlappingRanges() throws Exception {
    String source = """
        @warning_ignore("a")
        func f(x,
        \t\ty):
        \tpass
        @warning_ignore_start("a")
        @warning_ignore("a")
        var z = 1
        @warning_ignore_restore("a")
        var w = 1
        @warning_ignore("a")
        var v = 1
        var u = 1
        """;
    var ignores = WarningIgnores.of(GDScriptLexer.lex(source));
    assertEquals(List.of(1, 2, 3, 5, 6, 7, 8, 10, 11), IntStream.rangeClosed(1, 12).filter(line -> ignores.ignores("a", line)).boxed().toList());
    assertEquals(3, ignores.rangeCount());
  }

  private static SourceFile parse(String source) throws Exception {
    var tokens = GDScriptLexer.lex(source);
    return new SourceFile(source, tokens, SizeMetrics.of(tokens), GDScriptParser.parse(tokens));
  }

  private static List<Integer> lines(List<Violation> violations) { return violations.stream().map(Violation::line).toList(); }
}
