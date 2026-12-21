# Changelog

## 1.0.0 (not released yet)

First version for production use.

- The GDScript language (`.gd`) and the default quality profile "GDScript way".
- 42 rules: 9 bugs, 11 vulnerabilities and 22 code smells, with fixtures,
  exceptions and remediation efforts. `too-many-returns` is off by default.
- Metrics: lines of code, comment lines, classes, functions, cyclomatic
  complexity, duplication, and `gdscript_incomplete_files`, the number of files
  that could not be fully analyzed.
- Syntax highlighting, `# NOSONAR` and Godot's `@warning_ignore` annotations.
- Strict mode, `sonar.gdscript.failOnIncompleteAnalysis`, fails the scan when a
  file cannot be fully analyzed.

Tested with SonarQube Community Build 26.7 and 26.12 and the syntax of Godot
4.7.2. The analyzer has no type information, project context, taint analysis or
coverage import.
