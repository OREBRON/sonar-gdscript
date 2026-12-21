# sonar-gdscript

An independent GDScript analyzer plugin for SonarQube, built for Godot projects.

**Status: 1.0.0 is ready but not released yet; until then, build the JAR from source.**
Every push installs the plugin in SonarQube Community Build 26.7 and 26.12 and
checks the rules, measures and quality gate of real scans
([compatibility](#compatibility)). [Changes](CHANGELOG.md) lists what is in it.

This is not a replacement for SonarScanner, the command-line tool that runs an
analysis and uploads its report, and is not an official SonarSource or Godot product.

## What this repository is for

SonarQube stores/configures the plugin. During analysis, the existing SonarScanner
retrieves its scanner-side components and runs the plugin's sensor, the part
that analyzes the files, next to the source, and sends the analysis report back
to SonarQube. The server processes that report in its background Compute
Engine and evaluates the quality gate: the project's pass/fail conditions, such
as "no new issues". It does not receive a raw project and run our source
analyzer as a server-side job.

```text
Godot source (.gd)
  -> existing SonarScanner
     -> our scanner-side GDScript sensor / checks
  -> SonarQube analysis report
  -> server processing, quality gate, UI
```

## What it does

- Native `.gd` language registration, a rule repository and a default quality
  profile, "GDScript way" (a quality profile is the set of rules a project
  runs).
- Fourteen code-smell rules ([rules](docs/rules.md)): line length, function
  complexity, function length, parameter count, nesting depth, TODO/FIXME
  comments, naming conventions, empty blocks, commented-out code, duplicated
  strings, collapsible ifs, too many returns (opt-in), boolean literal
  comparisons and identical branches.
- Thirteen rules matching Godot's own GDScript warnings, on a scope and symbol
  model: unused variables, constants, parameters, private class variables and
  signals, shadowed members, variables used before they are assigned,
  unreachable code and patterns, standalone expressions, empty files, and
  `@onready` mistakes. `@warning_ignore` is honoured.
- Three bug-pattern rules: identical expressions on both sides of an operator,
  a condition repeated in one `if`/`elif` chain, and self-assignment. Together
  with six of the Godot-warning rules they are bugs with a reliability impact
  ([rule types](docs/rules.md#rule-types)).
- Eleven security review rules from the [security plan](docs/security-plan.md):
  process execution, shell commands, `shell_open`,
  `JavaScriptBridge.eval`, resource packs, object decoding, `any_peer` RPCs,
  hard-coded credentials, weak hashes, AES-ECB and unsafe TLS options.
- A `parsing-failure` rule that reports each file the analyzer could not read,
  tokenize or parse, where the tree and security rules do not run, so new-code
  quality gates and pull-request decoration (issues shown on a pull request)
  see it.
- A Sonar-free GDScript lexer module, which turns the source text into tokens,
  and size metrics from those tokens ([metrics plan](docs/metrics-plan.md)):
  `ncloc` (non-comment lines of code), `ncloc_data` (which lines those are) and
  `comment_lines`. `gdscript_incomplete_files` counts the files that were not
  fully analyzed, and strict mode (`sonar.gdscript.failOnIncompleteAnalysis`)
  fails the analysis when there is one.
- A Sonar-free parser module, which builds the syntax tree from the tokens and
  must consume every token, and parser-based `classes`, `functions` and
  cyclomatic `complexity`.
- Syntax highlighting, duplication tokens and `# NOSONAR` suppression, all
  from the lexer's tokens. SonarQube's copy-paste detector
  (CPD) compares these tokens to find duplicated blocks; a comment containing
  `NOSONAR` drops the issues on its line.
- A remediation effort on every rule, so issues add up to technical debt,
  reliability and security remediation effort ([rules](docs/rules.md#remediation-effort)).
- Unit and sensor-fixture tests, Maven packaging, and documentation checks.
- Research, architecture decisions and an acceptance-driven roadmap.

[`scripts/server_test.py`](scripts/server_test.py) checks all of this on a real
server: that the server has every rule with its type and impact, that the issues
in [its/rules](its/README.md) are exactly the marked ones, `# NOSONAR`, ratings
and remediation efforts, a changed profile and limit, a quality-gate condition on
`gdscript_incomplete_files`, and strict mode. Not compared: the measures with
other line-counting and complexity tools.

The rules and metrics use lines, tokens, the parser tree and name scopes, but no
types: Godot warnings that need types are not implemented. A passing
analysis is not proof of valid GDScript, correct gameplay or absence of
security vulnerabilities. There is no Godot process execution, lint-tool
execution, type checking, cognitive complexity, coverage collection, taint
analysis or project-context (scene) analysis yet.

## Supported Godot versions

The lexer and parser follow the grammar of Godot 4.7.2. Godot's own GDScript
test suite for that version is the reference
([parser decision](docs/adr/0002-hand-written-parser.md),
[verification](docs/verification.md#godot-test-suite-conformance-2026-11-03)).
Godot 4 syntax such as annotations, typed arrays and dictionaries
(`Dictionary[String, int]`), lambdas, `match` with `when` guards, variadic
functions and `@abstract` is covered
([syntax support matrix](docs/metrics-plan.md#syntax-support-matrix-minimum-before-m3-ships)).
Other Godot 4 releases were not tested separately. Syntax added after 4.7.2
can fail to parse.

Godot 3 is not supported. Its keyword forms do not parse: `tool`, `export var`
and `onready var` (Godot 4 uses `@tool`, `@export` and `@onready`), `setget`
after a variable, and `yield(...)`, which is a reserved word. A file that does
not parse gets one `parsing-failure` issue on the line where parsing stopped,
and the rules that need the syntax tree do not run on it.

## Build and test

Prerequisites: JDK 21 and Maven 3.9.x. Exact dependency versions are pinned in
[pom.xml](pom.xml); do not copy obsolete Java/API requirements from old tutorials.

```sh
mvn --batch-mode --no-transfer-progress verify
python3 scripts/check_docs.py
```

The build has three modules: `gdscript-lexer` and `gdscript-parser` (no Sonar
dependency), and `sonar-gdscript-plugin`, which bundles both and creates the
plugin JAR under `sonar-gdscript-plugin/target/`. With Docker, the server test
runs against that JAR in a container of its own, which it removes at the end:

```sh
python3 scripts/server_test.py --scanner docker
```

## Compatibility

| | Tested | Notes |
|---|---|---|
| SonarQube Community Build | 26.7.0.124771 and 26.12.0.136340 | The plugin needs plugin API 13.8, so older builds may refuse to load it. |
| SonarQube Server | — | Not tested. 2026.4 and later have the [plugin API](https://github.com/SonarSource/sonar-plugin-api#compatibility) it needs; the LTA 2026.1 does not. |
| SonarScanner CLI | 8.5 | The scanner downloads its Java 21 runtime from the server. |
| Godot | 4.7.2 syntax | See [supported Godot versions](#supported-godot-versions). |

SonarQube for IDE does not load the plugin (`SonarLint-Supported: false`).

## Install

1. Build the JAR (above). Once a release is published, download the JAR from the
   [releases](https://github.com/OREBRON/sonar-gdscript/releases) instead and
   check it: `sha256sum --check sonar-gdscript-plugin-*.jar.sha256`, and
   `gh attestation verify sonar-gdscript-plugin-*.jar --repo OREBRON/sonar-gdscript`
   for proof that this repository's workflow built it.
2. Copy it to `extensions/plugins/` of the SonarQube installation. Remove an
   older `sonar-gdscript-plugin-*.jar` there; two versions stop the server from
   starting.
3. Restart the server. An administrator may have to accept the risk of
   third-party plugins under Administration > Marketplace.
4. Scan a project as shown below. To make a scan with unreadable files fail, add
   the condition "GDScript incomplete files is greater than 0" to the quality
   gate, or set `sonar.gdscript.failOnIncompleteAnalysis=true`.

Try an upgrade on a test server first: new rules raise new issues, and a changed
rule type moves a rating.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `sonar.gdscript.file.suffixes` | `.gd` | Files that are GDScript. |
| `sonar.gdscript.maxLineLength` | `120` | Limit of the `line-length` rule. |
| `sonar.gdscript.failOnIncompleteAnalysis` | `false` | Fail the scan when a file cannot be fully analyzed. |

The limits of the other rules are parameters in the quality profile
([rules](docs/rules.md)).

## Try it on a disposable server

To see the plugin on your own project before installing it for a team:

1. Build the plugin from the repository root:
   `mvn --batch-mode --no-transfer-progress verify`. The JAR is
   `sonar-gdscript-plugin/target/*.jar`.
2. Start a disposable SonarQube Community Build 26.7.0.124771 with its own
   volumes on a loopback port. Never reuse a working server's database or
   extensions volume.
3. Copy the JAR into that instance's `extensions/plugins` folder and restart
   only that instance.
4. When the server is up, check that the plugin with key `gdscript`, the
   GDScript language, its rules and the "GDScript way" profile are listed.
   Create a token for the scanner.
5. In the root of a Godot project, add a `sonar-project.properties`:

   ```properties
   sonar.projectKey=my-godot-game
   sonar.sources=.
   sonar.exclusions=addons/**,tests/**
   sonar.tests=tests
   sonar.sourceEncoding=UTF-8
   ```

   The scanner picks up `.gd` files through `sonar.gdscript.file.suffixes`
   (default `.gd`). The GDScript sensor analyzes only main code, so
   `sonar.tests` keeps a test folder out of the issues and measures; without it
   the third [server scan](docs/verification.md#third-server-scan-2026-11-03)
   counted the tests as main code. Leave `addons/**` out of the exclusions to
   analyze third-party add-ons, and drop the two test settings if the project
   has no `tests` folder. `sonar.inclusions=**/*.gd` limits the scan to
   GDScript, as in the verification scans.
6. Run the scanner with the server address and token in the environment, not
   in committed files:

   ```sh
   SONAR_HOST_URL=http://localhost:9000 SONAR_TOKEN=... sonar-scanner -Dsonar.qualitygate.wait=true
   ```

   With `sonar.qualitygate.wait=true` the scanner waits for the server to
   process the report and fails when the quality gate fails. The issues and
   measures then appear on the project's page.

## Example result

The default profile reports four issues on this script:

```gdscript
const API_KEY = "Zq8vLm2Pw4Kd"

func check(done):
	var unused_local = 1
	if done == true:
		pass
```

| Line | Rule | Message |
|---|---|---|
| 1 | `gdscript:hardcoded-credential` | Remove this hard-coded value of "API_KEY"; load the credential from a secure source. |
| 4 | `gdscript:unused-variable` | Remove the unused local variable "unused_local", or rename it "_unused_local". |
| 5 | `gdscript:boolean-literal-comparison` | Remove the unnecessary boolean literal. |
| 5 | `gdscript:empty-block` | Either remove or fill this block of code. |

The first is a vulnerability, the others are code smells. The messages are the
rules' own; [its/rules](its/rules) holds a fixture for every rule, and
[rules](docs/rules.md) describes what each rule reports and leaves out.

## License

[LGPL-3.0-only](LICENSE), which adds permissions to the [GPL](LICENSE.GPL).
Report vulnerabilities as the [security policy](SECURITY.md) says.

## Read next

- [Research and sources](docs/research.md)
- [Architecture](docs/architecture.md)
- [Rule scope and specification](docs/rules.md)
- [Roadmap and acceptance criteria](docs/roadmap.md)
- [Metrics plan](docs/metrics-plan.md) and [security analysis plan](docs/security-plan.md)
- [Local verification and remaining gaps](docs/verification.md)
- [Development and validation](docs/development.md)
- [Architecture decision record (ADR): native language plugin](docs/adr/0001-native-language-plugin.md)
- [ADR: hand-written lexer and parser](docs/adr/0002-hand-written-parser.md)
- [Contributing](CONTRIBUTING.md)
- [Security boundaries](SECURITY.md)

## Licensing

This is an original implementation. No source from the old LGPL-licensed
`darkiyy/sonar-gdscript` plugin has been copied. A distribution license has not
been selected yet; do not assume this repository is MIT/Apache-licensed or
publish a reusable release before that decision. Dependencies retain their own
licenses. See [research](docs/research.md) for third-party references.
