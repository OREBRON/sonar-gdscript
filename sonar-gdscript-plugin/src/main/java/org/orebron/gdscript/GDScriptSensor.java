package org.orebron.gdscript;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import org.orebron.gdscript.checks.ActiveCheck;
import org.orebron.gdscript.checks.Check;
import org.orebron.gdscript.checks.Checks;
import org.orebron.gdscript.lexer.SourceException;
import org.sonar.api.batch.fs.InputFile;
import org.sonar.api.batch.rule.ActiveRule;
import org.sonar.api.batch.sensor.Sensor;
import org.sonar.api.batch.sensor.SensorContext;
import org.sonar.api.batch.sensor.SensorDescriptor;
import org.sonar.api.issue.NoSonarFilter;
import org.sonar.api.measures.FileLinesContextFactory;
import org.sonar.api.utils.MessageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tokenizes and parses main GDScript files, publishes metrics, highlighting and duplication tokens, and runs the active
 * checks; nothing is executed.
 */
public final class GDScriptSensor implements Sensor {
  public static final String FAIL_ON_INCOMPLETE = "sonar.gdscript.failOnIncompleteAnalysis";
  private static final Logger LOG = LoggerFactory.getLogger(GDScriptSensor.class);
  private static final int REPORTED_FILES = 20;
  private final FileLinesContextFactory fileLinesContextFactory;
  private final NoSonarFilter noSonarFilter;

  public GDScriptSensor(FileLinesContextFactory fileLinesContextFactory, NoSonarFilter noSonarFilter) {
    this.fileLinesContextFactory = fileLinesContextFactory;
    this.noSonarFilter = noSonarFilter;
  }

  @Override public void describe(SensorDescriptor descriptor) {
    descriptor.name("GDScript sensor").onlyOnLanguage(GDScriptLanguage.KEY).onlyOnFileType(InputFile.Type.MAIN);
  }

  @Override public void execute(SensorContext context) {
    List<ActiveCheck> checks = activeChecks(context);
    var publisher = new AnalysisPublisher(context, fileLinesContextFactory, noSonarFilter);
    var incomplete = new IncompleteFiles();
    for (InputFile file : mainFiles(context)) {
      Optional<FileAnalysis> analysis = analyze(context, file, checks);
      if (analysis.isEmpty()) return;
      FileAnalysis result = analysis.get();
      publisher.publish(result);
      if (!result.complete()) incomplete.add(file, result.failure());
    }
    incomplete.report(context.config().getBoolean(FAIL_ON_INCOMPLETE).orElse(false), LOG);
  }

  /** Checks whose rule is active, with their limits; settings are validated only for active rules. */
  private static List<ActiveCheck> activeChecks(SensorContext context) {
    var checks = new ArrayList<ActiveCheck>();
    for (Check check : Checks.ALL) {
      ActiveRule rule = context.activeRules().find(check.ruleKey());
      if (rule != null) checks.add(new ActiveCheck(check, check.configuredLimit(rule, context.config())));
    }
    return checks;
  }

  /** Empty when the analysis is cancelled; nothing of the current file is published then. */
  private static Optional<FileAnalysis> analyze(SensorContext context, InputFile file, List<ActiveCheck> checks) {
    if (context.isCancelled()) return Optional.empty();
    try {
      var analysis = FileAnalysis.of(file, checks, context::isCancelled);
      return context.isCancelled() ? Optional.empty() : Optional.of(analysis);
    } catch (CancellationException e) {
      return Optional.empty();
    } catch (OutOfMemoryError e) {
      throw new IllegalStateException("Out of memory while analyzing " + printable(file), e);
    }
  }

  private static Iterable<InputFile> mainFiles(SensorContext context) {
    var predicates = context.fileSystem().predicates();
    return context.fileSystem().inputFiles(
        predicates.and(predicates.hasLanguage(GDScriptLanguage.KEY), predicates.hasType(InputFile.Type.MAIN)));
  }

  /** Keep only the diagnostics we will print so each file's tokens can be released after publication. */
  static final class IncompleteFiles {
    private record Diagnostic(String file, String message) {}
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private int total;

    void add(InputFile file, FileAnalysis.Failure failure) {
      total++;
      if (total <= REPORTED_FILES) diagnostics.add(new Diagnostic(printable(file), failure.message()));
    }

    void report(boolean failOnIncomplete, Logger log) {
      for (Diagnostic diagnostic : diagnostics) {
        log.warn("Incomplete GDScript analysis of {}: {}", diagnostic.file(), diagnostic.message());
      }
      int remaining = total - diagnostics.size();
      if (remaining > 0) log.warn("{} more GDScript files were analyzed incompletely", remaining);
      if (failOnIncomplete && total > 0) {
        String names = diagnostics.stream().map(Diagnostic::file).collect(Collectors.joining(", "));
        // The scanner prints a MessageException as one line, without the stack trace of a plugin bug.
        throw MessageException.of(total + " GDScript files were analyzed incompletely and " + FAIL_ON_INCOMPLETE
            + " is true: " + names);
      }
    }
  }

  /** File names may contain line breaks or control characters that would forge scanner log lines (CWE-117). */
  private static String printable(InputFile file) { return SourceException.printable(file.toString(), 1000); }
}
