package org.orebron.gdscript;
import org.orebron.gdscript.checks.LineLengthCheck;
import org.sonar.api.Plugin;
import org.sonar.api.PropertyType;
import org.sonar.api.config.PropertyDefinition;
/**
 * The plugin's entry point, named as {@code pluginClass} in the POM: registers the GDScript language, rules,
 * built-in profile, sensor, metrics and the Compute Engine step that sums incomplete files, plus the project
 * settings they read.
 */
public final class GDScriptPlugin implements Plugin {
  @Override public void define(Context context) {
    context.addExtensions(GDScriptLanguage.class, GDScriptRules.class, GDScriptProfile.class, GDScriptSensor.class,
        GDScriptMetrics.class, IncompleteFilesComputer.class,
        projectProperty(GDScriptLanguage.FILE_SUFFIXES_KEY).name("GDScript file suffixes")
            .description("Comma-separated suffixes of GDScript files. The scanner uses this setting to detect the language.")
            .multiValues(true).defaultValue(GDScriptLanguage.DEFAULT_FILE_SUFFIXES).build(),
        projectProperty(LineLengthCheck.MAX_LINE_LENGTH).name("Maximum GDScript line length")
            .description("Positive Unicode code-point limit. Tabs count as one character. Applies to main GDScript files.")
            .type(PropertyType.INTEGER).defaultValue(String.valueOf(LineLengthCheck.DEFAULT_MAXIMUM)).build(),
        projectProperty(GDScriptSensor.FAIL_ON_INCOMPLETE).name("Fail on incomplete GDScript analysis")
            .description("Fail the analysis when a main GDScript file cannot be read, tokenized or parsed, instead of only reporting it.")
            .type(PropertyType.BOOLEAN).defaultValue("false").build());
  }

  private static PropertyDefinition.Builder projectProperty(String key) {
    return PropertyDefinition.builder(key).category("GDScript").onConfigScopes(PropertyDefinition.ConfigScope.PROJECT);
  }
}
