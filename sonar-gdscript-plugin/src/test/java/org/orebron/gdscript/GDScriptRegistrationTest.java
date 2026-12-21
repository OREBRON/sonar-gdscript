package org.orebron.gdscript;

import com.sonarsource.scanner.engine.sensor.test.fixtures.TestConfigurationImpl;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.orebron.gdscript.checks.Checks;
import org.sonar.api.Plugin;
import org.sonar.api.SonarEdition;
import org.sonar.api.SonarRuntime;
import org.sonar.api.SonarQubeSide;
import org.sonar.api.SonarProduct;
import org.sonar.api.config.PropertyDefinition;
import org.sonar.api.issue.impact.Severity;
import org.sonar.api.issue.impact.SoftwareQuality;
import org.sonar.api.rules.CleanCodeAttribute;
import org.sonar.api.rules.RuleType;
import org.sonar.api.server.debt.DebtRemediationFunction;
import org.sonar.api.server.rule.RuleParamType;
import org.sonar.api.utils.Version;
import org.sonar.api.server.rule.RulesDefinition;
import org.sonar.api.server.profile.BuiltInQualityProfilesDefinition;
import static org.junit.jupiter.api.Assertions.*;

class GDScriptRegistrationTest {
  private static final Set<String> RULE_KEYS = Set.of("line-length", "function-complexity", "function-length",
      "too-many-parameters", "nesting-depth", "task-comment", "naming-convention", "empty-block", "commented-code",
      "duplicate-string", "collapsible-if", "too-many-returns", "boolean-literal-comparison", "identical-branches",
      "unused-variable", "unused-local-constant", "unused-parameter", "unused-private-class-variable", "unused-signal",
      "shadowed-variable", "unassigned-variable", "unreachable-code", "unreachable-pattern", "standalone-expression",
      "empty-file", "get-node-without-onready", "onready-with-export", "identical-expressions", "duplicate-condition",
      "self-assignment", "process-execution", "shell-command", "shell-open-dynamic",
      "javascript-eval", "resource-pack-loading", "object-decoding", "rpc-any-peer", "hardcoded-credential",
      "weak-hash", "aes-ecb-reference", "tls-unsafe-options", "parsing-failure");

  /** The rules for code that does not do what it looks like it does; docs/rules.md lists them under "Rule types". */
  private static final Set<String> BUG_KEYS = Set.of("identical-expressions", "duplicate-condition", "self-assignment",
      "unassigned-variable", "unreachable-code", "unreachable-pattern", "standalone-expression", "get-node-without-onready",
      "onready-with-export");

  /** The documented security review rules that flag a call to review rather than a weakness with a CWE. */
  private static final Set<String> REVIEW_RULES_WITHOUT_CWE = Set.of("process-execution", "shell-open-dynamic");

  @Test void languageKeyIsGdscript() {
    assertEquals("gdscript", new GDScriptLanguage(TestConfigurationImpl.build()).getKey());
  }

  @Test void languageSuffixDefaultsToGdWithoutTheSetting() {
    assertArrayEquals(new String[]{".gd"}, new GDScriptLanguage(TestConfigurationImpl.build()).getFileSuffixes());
  }

  @Test void languageSuffixesComeFromTheSettingTheScannerReads() {
    assertArrayEquals(new String[]{".gd", ".gdscript"}, suffixesFor(".gd, .gdscript ,"));
  }

  @Test void languageFallsBackToTheDefaultSuffixWhenTheSettingHoldsOnlyBlanks() {
    assertArrayEquals(new String[]{".gd"}, suffixesFor(" , ,"));
  }

  @Test void languageSuffixesKeepTheCaseAndOrderTheSettingGives() {
    assertArrayEquals(new String[]{".GD", ".gd"}, suffixesFor(" .GD , .gd "));
  }

  @Test void ruleRepositoryIsForTheGDScriptLanguage() {
    assertEquals("gdscript", repository().language());
  }

  @Test void ruleRepositoryDefinesExactlyTheDocumentedRules() {
    assertEquals(RULE_KEYS, repository().rules().stream().map(RulesDefinition.Rule::key).collect(Collectors.toSet()));
  }

  @Test void everyCheckBecomesExactlyOneRule() {
    assertEquals(Checks.ALL.size(), repository().rules().size());
  }

  @Test void ruleKeysAreUnique() {
    var keys = ruleKeys();
    assertEquals(keys.size(), new HashSet<>(keys).size(), "rule keys repeat: " + keys);
  }

  @Test void ruleKeysAreLowercaseHyphenated() {
    for (var key : ruleKeys()) {
      assertTrue(key.matches("[a-z]+(-[a-z]+)*"), key + " is not lowercase-hyphenated");
    }
  }

  @Test void shellCommandIsAVulnerabilityWithItsCweAndOwaspCategory() {
    var shell = repository().rule("shell-command");
    assertEquals(RuleType.VULNERABILITY, shell.type());
    assertEquals(Set.of("cwe:78", "owaspTop10-2021:a3"), shell.securityStandards());
  }

  @Test void everyRuleHasAName() {
    for (var rule : repository().rules()) {
      assertFalse(rule.name() == null || rule.name().isBlank(), rule.key() + " has no name");
    }
  }

  @Test void everyRuleHasADescription() {
    for (var rule : repository().rules()) {
      var description = rule.htmlDescription();
      assertFalse(description == null || description.isBlank(), rule.key() + " has no description");
    }
  }

  @Test void everyRuleHasALegacySeverity() {
    var severities = Set.of("INFO", "MINOR", "MAJOR", "CRITICAL", "BLOCKER");
    for (var rule : repository().rules()) {
      assertTrue(severities.contains(rule.severity()), rule.key() + " has severity " + rule.severity());
    }
  }

  @Test void everyVulnerabilityHasACweUnlessItIsADocumentedReviewRuleWithout() {
    for (var rule : repository().rules()) {
      if (rule.type() != RuleType.VULNERABILITY) continue;
      boolean hasCwe = rule.securityStandards().stream().anyMatch(standard -> standard.startsWith("cwe:"));
      boolean exempt = REVIEW_RULES_WITHOUT_CWE.contains(rule.key());
      assertEquals(!exempt, hasCwe, rule.key() + ": " + rule.securityStandards());
    }
  }

  @Test void reviewRulesWithoutCweAreVulnerabilities() {
    for (var key : REVIEW_RULES_WITHOUT_CWE) {
      assertEquals(RuleType.VULNERABILITY, repository().rule(key).type(), key);
    }
  }

  @Test void reviewRulesWithoutCweHaveNoSecurityStandards() {
    for (var key : REVIEW_RULES_WITHOUT_CWE) {
      assertEquals(Set.of(), repository().rule(key).securityStandards(), key);
    }
  }

  @Test void onlyVulnerabilitiesHaveSecurityStandards() {
    for (var rule : repository().rules()) {
      if (rule.type() != RuleType.VULNERABILITY) assertEquals(Set.of(), rule.securityStandards(), rule.key());
    }
  }

  @Test void everyVulnerabilityHasASecurityImpactMatchingItsSeverity() {
    var impacts = Map.of("BLOCKER", Severity.BLOCKER, "CRITICAL", Severity.HIGH, "MAJOR", Severity.MEDIUM,
        "MINOR", Severity.LOW, "INFO", Severity.LOW);
    for (var rule : repository().rules()) {
      if (rule.type() != RuleType.VULNERABILITY) continue;
      assertEquals(impacts.get(rule.severity()), rule.defaultImpacts().get(SoftwareQuality.SECURITY), rule.key());
    }
  }

  @Test void exactlyTheDocumentedRulesAreBugs() {
    assertEquals(BUG_KEYS, repository().rules().stream().filter(rule -> rule.type() == RuleType.BUG)
        .map(RulesDefinition.Rule::key).collect(Collectors.toSet()));
  }

  @Test void everyBugHasOnlyAMediumReliabilityImpact() {
    for (var key : BUG_KEYS) {
      assertEquals(Map.of(SoftwareQuality.RELIABILITY, Severity.MEDIUM), repository().rule(key).defaultImpacts(), key);
    }
  }

  @Test void everyBugIsALogicalProblemInTheCleanCodeTaxonomy() {
    for (var key : BUG_KEYS) assertEquals(CleanCodeAttribute.LOGICAL, repository().rule(key).cleanCodeAttribute(), key);
  }

  @Test void limitedRulesDefaultToTheDocumentedParameterValues() {
    var parameters = new HashMap<String, String>();
    for (var rule : repository().rules()) {
      rule.params().forEach(param -> parameters.put(rule.key() + "." + param.key(), param.defaultValue()));
    }
    assertEquals(Map.of("function-complexity.max", "10", "function-length.max", "75", "too-many-parameters.max", "7",
        "nesting-depth.max", "3", "too-many-returns.max", "3", "duplicate-string.threshold", "3"), parameters);
  }

  @Test void everyRuleParameterIsAnInteger() {
    for (var rule : repository().rules()) {
      rule.params().forEach(param -> assertEquals(RuleParamType.INTEGER, param.type(), rule.key() + "." + param.key()));
    }
  }

  @Test void everyRuleParameterHasADescription() {
    for (var rule : repository().rules()) {
      for (var param : rule.params()) {
        var description = param.description();
        assertFalse(description == null || description.isBlank(), rule.key() + "." + param.key());
      }
    }
  }

  @Test void everyRuleHasAConstantPerIssueRemediationFunction() {
    for (var rule : repository().rules()) {
      var function = rule.debtRemediationFunction();
      assertNotNull(function, rule.key() + " has no remediation function, so its issues would add no debt");
      assertEquals(DebtRemediationFunction.Type.CONSTANT_ISSUE, function.type(), rule.key());
    }
  }

  @Test void everyRemediationEffortIsASonarDuration() {
    for (var rule : repository().rules()) {
      var effort = rule.debtRemediationFunction().baseEffort();
      assertTrue(effort.matches("\\d+(min|h)"), rule.key() + " has effort " + effort);
    }
  }

  @ParameterizedTest
  @CsvSource({"line-length, 1min", "function-complexity, 10min", "task-comment, 0min", "hardcoded-credential, 30min",
      "parsing-failure, 30min"})
  void sampledRulesHaveTheirDocumentedRemediationEfforts(String key, String effort) {
    assertEquals(effort, repository().rule(key).debtRemediationFunction().baseEffort());
  }

  @Test void everyVulnerabilityDescriptionSaysWhatTheRuleLeavesOut() {
    for (var rule : repository().rules()) {
      if (rule.type() == RuleType.VULNERABILITY) {
        assertTrue(rule.htmlDescription().contains("<h2>Exceptions</h2>"),
            rule.key() + " does not say what it leaves out");
      }
    }
  }

  @Test void taskCommentDescriptionLeavesOutTagsInsideStrings() {
    var description = repository().rule("task-comment").htmlDescription();
    assertTrue(description.contains("<h2>Exceptions</h2><p>Tags inside strings"));
  }

  @Test void gdscriptWayIsTheDefaultProfile() {
    assertTrue(profile().isDefault());
  }

  @Test void gdscriptWayActivatesEveryRuleExceptTooManyReturns() {
    var expected = new HashSet<>(RULE_KEYS);
    expected.remove("too-many-returns");
    assertEquals(expected, profile().rules().stream().map(BuiltInQualityProfilesDefinition.BuiltInActiveRule::ruleKey)
        .collect(Collectors.toSet()));
  }

  @Test void gdscriptWayActivatesOnlyRulesOfTheRepository() {
    var repository = repository();
    for (var active : profile().rules()) {
      assertEquals("gdscript", active.repoKey(), active.ruleKey());
      assertNotNull(repository.rule(active.ruleKey()), active.ruleKey() + " is not defined");
    }
  }

  @Test void pluginRegistersLanguageRulesProfileSensorAndMetrics() {
    var extensions = pluginContext().getExtensions();
    for (Class<?> extension : List.of(GDScriptLanguage.class, GDScriptRules.class, GDScriptProfile.class,
        GDScriptSensor.class, GDScriptMetrics.class, IncompleteFilesComputer.class)) {
      assertTrue(extensions.contains(extension), extension.getSimpleName());
    }
  }

  @Test void pluginDefinesItsSettingsWithTheirDefaults() {
    var defaults = new HashMap<String, String>();
    for (Object extension : pluginContext().getExtensions()) {
      if (extension instanceof PropertyDefinition definition) defaults.put(definition.key(), definition.defaultValue());
    }
    assertEquals(Map.of("sonar.gdscript.file.suffixes", ".gd", "sonar.gdscript.maxLineLength", "120",
        "sonar.gdscript.failOnIncompleteAnalysis", "false"), defaults);
  }

  @Test void pluginRegistersNineExtensions() {
    assertEquals(9, pluginContext().getExtensions().size());
  }

  @Test void metricsAreTheIncompleteFilesCount() {
    assertEquals(List.of("gdscript_incomplete_files"),
        new GDScriptMetrics().getMetrics().stream().map(metric -> metric.key()).toList());
  }

  private static RulesDefinition.Repository repository() {
    var rules = new RulesDefinition.Context();
    new GDScriptRules().define(rules);
    return rules.repository("gdscript");
  }

  private static List<String> ruleKeys() {
    return repository().rules().stream().map(RulesDefinition.Rule::key).toList();
  }

  private static String[] suffixesFor(String setting) {
    var configuration = TestConfigurationImpl.build();
    configuration.setProperty("sonar.gdscript.file.suffixes", setting);
    return new GDScriptLanguage(configuration).getFileSuffixes();
  }

  private static BuiltInQualityProfilesDefinition.BuiltInQualityProfile profile() {
    var profiles = new BuiltInQualityProfilesDefinition.Context();
    new GDScriptProfile().define(profiles);
    return profiles.profile("gdscript", "GDScript way");
  }

  private static Plugin.Context pluginContext() {
    var context = new Plugin.Context(runtime());
    new GDScriptPlugin().define(context);
    return context;
  }

  private static SonarRuntime runtime() {
    return new SonarRuntime() {
      public SonarEdition getEdition() { return SonarEdition.COMMUNITY; }
      public Version getApiVersion() { return Version.parse("13.8"); }
      public SonarProduct getProduct() { return SonarProduct.SONARQUBE; }
      public SonarQubeSide getSonarQubeSide() { return SonarQubeSide.SERVER; }
    };
  }
}
