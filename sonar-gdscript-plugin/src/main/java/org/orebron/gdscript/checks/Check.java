package org.orebron.gdscript.checks;

import java.util.List;
import java.util.Optional;
import org.sonar.api.batch.rule.ActiveRule;
import org.sonar.api.config.Configuration;
import org.sonar.api.rule.RuleKey;
import org.sonar.api.rules.RuleType;
import org.sonar.api.server.rule.RulesDefinition.OwaspTop10;

/**
 * One GDScript rule: the metadata that the rules definition and the profile read, and the analysis that finds
 * violations. Adding a rule means adding a Check to {@link Checks#ALL}, its specification and its tests.
 */
public interface Check {
  String REPOSITORY = "gdscript";

  String key();
  String name();
  String htmlDescription();

  /** Legacy severity: INFO, MINOR, MAJOR, CRITICAL or BLOCKER. */
  String severity();

  /**
   * The estimated time to fix one issue, in Sonar's duration format such as {@code 5min}. SonarQube adds it up into
   * the technical debt of code smells and the reliability and security remediation efforts of bugs and vulnerabilities;
   * without it every issue costs nothing and the maintainability rating stays A.
   */
  String remediationEffort();

  default List<String> tags() { return List.of(); }

  /** The description section that names the similar-looking code a rule does not report. */
  static String exceptions(String text) { return "<h2>Exceptions</h2><p>" + text + "</p>"; }

  /**
   * Code smell unless the rule says otherwise. A rule that finds code that does not do what it looks like it does is a
   * bug with a RELIABILITY impact; security rules are vulnerabilities with a SECURITY impact.
   */
  default RuleType type() { return RuleType.CODE_SMELL; }

  /** The CWE numbers of a security rule. */
  default List<Integer> cwe() { return List.of(); }

  /** The OWASP Top 10 2021 categories of a security rule. */
  default List<OwaspTop10> owasp2021() { return List.of(); }

  /** Whether the default "GDScript way" profile activates the rule. */
  default boolean activeByDefault() { return true; }

  /** The rule's integer parameter, if it has one. */
  default Optional<Limit> limit() { return Optional.empty(); }

  /** The limit an analysis uses: the active rule's parameter, validated, or its default; 0 without a parameter. */
  default int configuredLimit(ActiveRule rule, Configuration configuration) {
    return limit().map(limit -> Limit.parse(key() + "." + limit.key(), rule.param(limit.key()), limit.defaultValue())).orElse(0);
  }

  List<Violation> check(SourceFile file, int limit);

  default RuleKey ruleKey() { return RuleKey.of(REPOSITORY, key()); }
}
