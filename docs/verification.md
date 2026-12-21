# Bootstrap verification

Local verification on 2026-10-20; this is not a production compatibility report.

## Toolchain and pins
- JDK 21, Maven 3.9.9.
- Sonar Plugin API 13.8.0.4399, scope provided.
- Sonar packaging Maven plugin 1.25.1.3002.
- Sensor test fixtures 13.4.0.3968; JUnit 5.11.4.
- Build image: `maven:3.9.9-eclipse-temurin-21@sha256:3a4ab3276a087bf276f79cae96b1af04f53731bec53fb2e651aca79e4b10211e`.

The [official API compatibility table](https://github.com/SonarSource/sonar-plugin-api#compatibility)
is the source for selecting the development target's API; deployment must still
be tested independently.

## Executed checks
`mvn -B -ntp -Dmaven.repo.local=/maven/repository verify` was executed in the
pinned build container with source mounted at /workspace and a separate user-owned
Maven cache. Result: **BUILD SUCCESS; 6 tests, 0 failures, 0 errors, 0 skipped**.

Tests exercise registration/profile and sensor behavior, including a real original
GDScript fixture whose expected issue is on line 2; threshold boundaries, Unicode,
CRLF, empty input, inactive rule, invalid configuration and file-type filtering.

Generated artifact: `target/sonar-gdscript-plugin-0.1.0-SNAPSHOT.jar`.
Inspected manifest includes `Plugin-Key: gdscript`,
`Plugin-Class: org.orebron.gdscript.GDScriptPlugin`, `Sonar-Version: 13.8`,
`Jre-Min-Version: 21` and `Plugin-RequiredForLanguages: gdscript`.
The build does not bundle the provided Sonar API as a dependency JAR.

The local Markdown-link checker and actionlint validation of the GitHub Actions
workflow also passed. CI results must be read from the actual workflow run rather
than inferred from these local checks.

## Not verified
- Server loading/startup or scanner download on Community Build 26.7.
- End-to-end report upload, Compute Engine processing or UI finding display.
- AST parsing, Godot semantic correctness, security analysis, metrics or coverage.
- Godot editor/LSP/gdlint integration; no game was executed.

The existing working SonarQube was not modified or restarted by this bootstrap.

## Metrics M1 (local, 2026-11-02)
Roadmap Phase 1 was deferred because no SonarQube is available locally, so M1
was verified by unit tests only.

- Toolchain: Apache Maven 3.9.9 (archive download, SHA-512 checked) on
  OpenJDK 27 compiling `--release 21`, with a separate local repository. This is
  not the pinned bootstrap container.
- `mvn -B -ntp verify`: **BUILD SUCCESS; 41 tests, 0 failures** (lexer 23,
  sensor 12, incomplete-file computer 3, size metrics 2, registration 1).
- The plugin JAR bundles `META-INF/lib/gdscript-lexer-0.1.0-SNAPSHOT.jar`, listed
  under `Plugin-Dependencies`; the provided Sonar API and slf4j are not bundled.
- The lexer produces the same token counts as the ADR 0002 prototype on all
  eight corpus files it accepts.

Not verified for M1: constructor injection of `FileLinesContextFactory`, measure
display and `ncloc_data` on a server, `IncompleteFilesComputer` in the Compute
Engine, quality-gate use of `gdscript_incomplete_files`, the tokei comparison
and the performance and memory gates.

## Metrics M3 (local, 2026-11-02)
Same toolchain and limits as M1.

- `mvn -B -ntp verify`: **BUILD SUCCESS; 66 tests, 0 failures** (lexer 23,
  parser 17, sensor 13, complexity examples 7, incomplete-file computer 3, size
  metrics 2, registration 1).
- Every valid corpus file parses with the expected class, function, accessor and
  lambda counts; the parser-level invalid files fail at the same lines as the
  prototype; 255 nested parentheses parse and 256 fail.
- On the 227 ADR 0002 mutants, the production parser accepts exactly the
  prototype's 50, which Godot judged syntactically valid.
- All worked complexity examples of the metrics plan give the documented values.
- The plugin JAR bundles the lexer and parser JARs under `Plugin-Dependencies`.

Not verified for M3: the measures on a server, a real-project pilot with zero
parser failures, and the gdradon comparison (gdtoolkit is not installed).

### Public corpus check (2026-11-03)
A user scan reported `Expected end of line near ')'` across a project. The
same error reproduced on the official demo projects
(`godotengine/godot-demo-projects`, commit b761b4c, read-only, not committed):
3 of 461 `.gd` files failed, all on multi-line lambdas inside brackets that end
before `)` or `,` instead of a dedent. After the parser fix, all 461 files
parse, the 227 ADR 0002 mutants still give exactly the same 50 accepted files,
and `mvn verify` passes 69 tests.

### Godot test-suite conformance (2026-11-03)
Godot 4.7.2's own GDScript tests (`modules/gdscript/tests/scripts`, from a local
engine checkout, read-only) state each test's expected outcome in a `.out`
file. Lexing plus parsing was compared with it:

| Expected by Godot | Tests | Before | After the fixes |
|---|---|---|---|
| Syntax valid (`GDTEST_OK`, analyzer or runtime error) | 423 | 403 accepted | 423 accepted |
| `GDTEST_PARSER_ERROR` | 73 | 40 rejected | 40 rejected |

- The 20 false rejections came from 12 constructs: raw line breaks in regular
  strings, `$%"…"`, trailing-dot floats such as `123.`, continuations across
  comment lines, `match`, `when`, `PI`, `TAU`, `INF` and `NAN` as names,
  `name : = value`, Lua-style dictionaries with string keys, annotations before
  match branches, a match with only `pass`, repeated `;`, class-level strings,
  and an empty lambda body before a closer. `valid/godot_extras.gd` covers the
  engine-valid ones.
- The 33 accepted parser-error tests were checks Godot's parser makes beyond
  the grammar. 14 of them no longer pass (see "Stricter parsing" below).
- After the fixes: all 461 demo files, a private game project with its addons
  (501 files, read-only) and a 13-file plugin project parse; the 227 mutants
  still give exactly the same 50 accepted files; `mvn verify` passes 76 tests.

### First server scan (2026-11-03)
A proof-of-concept scan used Community Build 26.7.0.124771, SonarScanner CLI
8.3.0.16463 (scanner engine 13.1.3.3768), `sonar.inclusions=**/*.gd` and the
installed plugin. The scanner indexed the 501 `.gd` files but reported
"0 languages detected", so it never downloaded the plugin: no GDScript sensor
ran and no measures were saved. The engine's `DefaultLanguagesLoader` takes
suffixes only from `sonar.<language>.file.suffixes`, which the plugin did not
define. The plugin now defines `sonar.gdscript.file.suffixes` (default `.gd`)
and `GDScriptLanguage` reads it.

Rescan with that JAR (commit 3d951c1): "1 language detected in 501
preprocessed files", the GDScript sensor ran in 354 ms, the Compute Engine task
succeeded and the quality gate passed. The project measures on the server equal
a local recomputation with the same lexer, parser and metric classes:

| Measure | Server | Local |
|---|---|---|
| files | 501 | 501 |
| ncloc | 58,640 | 58,640 |
| comment_lines | 5,811 | 5,811 |
| classes | 709 | 709 |
| functions | 4,321 | 4,321 |
| complexity | 17,653 | 17,653 |
| gdscript_incomplete_files | 0 | 0 |
| open `gdscript:line-length` issues | 2,851 | 2,851 lines over 120 |

This also shows, on this server, that the scanner injects
`FileLinesContextFactory` and that `IncompleteFilesComputer` writes the
project value. Still not checked: `ncloc_data` line by line, quality-gate use of
`gdscript_incomplete_files`, and a parser or lexer failure seen on the server.

The [roadmap](roadmap.md) and [development guide](development.md) define the
isolated end-to-end gate needed before deployment or a compatibility claim.

## Highlighting, duplication tokens and NOSONAR (local, 2026-11-03)
The sensor runs through `SensorContextTester`, which validates every saved
range, on the 461 demo files and the private project (495 readable files):
no file fails, and 77,781 lines carry CPD tokens. The second server scan below
shows highlighting and duplication on a server; NOSONAR filtering is still
unchecked there, since the project has no NOSONAR comment.

## Stricter parsing (local, 2026-11-03)
The lexer and parser now also reject what Godot 4.7.2's tokenizer and parser
reject without a semantic model; each rule was confirmed with
`godot --headless --check-only`:

- Strings: escapes other than Godot's (`\a \b \f \n \r \t \v \' \" \\`,
  `\uXXXX`, `\UXXXXXX`, an escaped line break) outside raw strings, and
  invisible text direction controls.
- Numbers: adjacent `_` separators, `0x_`/`0b_`, `10._5`, a missing exponent,
  a second decimal point, a decimal point in hex or binary, and a letter right
  after a number, so `5.abs()` is an error while `123.e4` is a float.
- Node paths: a `/` after a path segment continues the path, spaces allowed,
  so `$A/23` and `$A / 2` are errors; `/=` still ends the path.
- `assert`, `preload`, `namespace`, `trait` and `yield` are keywords.
- Parameters: none after a rest parameter, no default on it, no mandatory
  parameter after an optional one; signal parameters have neither.
- `break`/`continue` outside a loop (a lambda body starts outside), a value
  returned from `_init`/`_static_init`, a non-static or parameterized
  `_static_init`, and a standalone lambda statement.
- Match patterns: a variable bind in a multi-pattern branch, `..` outside an
  array or dictionary pattern, `..` before the last element or as a value.

| Expected by Godot | Tests | Before | Now |
|---|---|---|---|
| Syntax valid | 423 | 423 accepted | 423 accepted |
| `GDTEST_PARSER_ERROR` | 73 | 40 rejected | 54 rejected |

The 19 still accepted need a semantic model or engine data: annotations (10:
unknown names and wrong targets 5, which depend on the Godot version;
placement and duplicates 3; `@warning_ignore_start` regions 2), name conflicts
in a scope (8) and an identifier visually similar to a keyword (1, Unicode
confusables data). All 12,132 `.gd` files still parse: the local Godot
projects outside build and cache folders plus the 461 demo files.

Lone carriage returns (2026-11-06, `godot --headless --check-only`, then run):
Godot 4.7.2 ends a `#` comment only at `\n`, so a lone `\r` inside a comment
does not end it and Godot runs the code on the next line; the lexer now reads
such a comment the same way (issue #13). In a string Godot keeps a lone `\r`
as text. In code Godot rejects it ("Stray carriage return character in source
code"), while the lexer reads it as a line break, which only analyzes a file
Godot refuses to load.

Accessor lists (2026-11-08, `godot --headless --check-only`): in an indented
property block Godot 4.7.2 allows a line break after the `,` of
`get = getter,` when `set = setter` starts the next line at the same indent
(comment and blank lines between are fine); the parser rejected it and now
accepts it (Godot's own `tests/scripts/lsp/properties.gd`). Godot still rejects,
and so does the parser, such a break in a one-line `var a: get = g,` and a
next line indented deeper or less. Godot also rejects `get = g` and
`set = s` on two lines without the `,`, which the parser accepts. All 14,204
local `.gd` files were lexed and parsed again: every file outside the engine's
own test suites and this repository's invalid fixtures parses (12,649 outside
build, export and cache folders); the 54 `GDTEST_PARSER_ERROR` rejections are
unchanged.

## Second server scan (2026-11-03)
The same server, scanner and scope as the first scan, with the plugin of
commit 1b7d7c6 (code-smell rules, highlighting, CPD tokens, stricter parsing)
on the private project, now 502 `.gd` files. "1 language detected", the
GDScript sensor ran in 545 ms and the Compute Engine task succeeded. Every
measure and every rule's open-issue count equals a local recomputation with
the same classes at the rules' default limits:

| Measure | Server | Local |
|---|---|---|
| files | 502 | 502 |
| ncloc | 58,764 | 58,764 |
| comment_lines | 5,839 | 5,839 |
| classes | 710 | 710 |
| functions | 4,329 | 4,329 |
| complexity | 17,687 | 17,687 |
| gdscript_incomplete_files | 0 | 0 |
| `gdscript:line-length` | 2,855 | 2,855 |
| `gdscript:function-complexity` | 317 | 317 |
| `gdscript:nesting-depth` | 103 | 103 |
| `gdscript:function-length` | 79 | 79 |
| `gdscript:too-many-parameters` | 3 | 3 |
| `gdscript:task-comment` | 0 | 0 |

- The new rules reached the built-in "GDScript way" profile after the plugin
  update without manual activation.
- Highlighting: `api/sources/lines` returns keyword, string and structured
  comment spans for the first file (`extends`, `const`, `preload`, `static`,
  `var`, `##` comments and string literals).
- Duplication: the CPD executor computed blocks for 466 files (36 had none);
  the server reports 116 `duplicated_blocks`, 3,507 `duplicated_lines` and
  4.8 % density. These values were not checked against an oracle.
- The quality gate failed and the scanner exited with 3 because
  `sonar.qualitygate.wait=true`; the failing condition was not read.
- Still not checked: NOSONAR filtering, the failing gate condition, and the
  duplication blocks one by one.

## Third server scan (2026-11-03)
The plugin of commit 4c5f04c (fourteen rules, `too-many-returns` not in the
default profile) on the same private project, with third-party `addons/**`
excluded as well: 343 `.gd` files. The sensor ran in 548 ms and the Compute
Engine task succeeded. Every measure and every rule's open-issue count equals
the local recomputation:

| Measure | Server | Local |
|---|---|---|
| files | 343 | 343 |
| ncloc | 41,482 | 41,482 |
| comment_lines | 2,467 | 2,467 |
| classes | 365 | 365 |
| functions | 2,911 | 2,911 |
| complexity | 11,982 | 11,982 |
| gdscript_incomplete_files | 0 | 0 |
| open issues | 3,590 | 3,590 |
| `gdscript:line-length` | 2,540 | 2,540 |
| `gdscript:duplicate-string` | 640 | 640 |
| `gdscript:function-complexity` | 223 | 223 |
| `gdscript:function-length` | 66 | 66 |
| `gdscript:nesting-depth` | 55 | 55 |
| `gdscript:boolean-literal-comparison` | 44 | 44 |
| `gdscript:naming-convention` | 11 | 11 |
| `gdscript:empty-block` | 5 | 5 |
| `gdscript:collapsible-if` | 3 | 3 |
| `gdscript:too-many-parameters` | 2 | 2 |
| `gdscript:identical-branches` | 1 | 1 |
| `gdscript:too-many-returns` (inactive) | 0 | 75 if activated |

- Duplication: 31 `duplicated_blocks`, 1,095 `duplicated_lines`, 2.3 %
  density, down from 116 blocks with the add-ons included.
- The quality gate failed on one condition, `new_violations` = 8 (threshold
  0); `new_duplicated_lines_density` = 1.6 % passed (threshold 3 %). Issues of
  the newly added rules on unchanged code did not count as new. Which 8 issues
  are new was not read.
- About two thirds of the issues are in `tests/`, which the scan treats as main
  code because `sonar.tests` is not set. NOSONAR filtering is still unchecked.

## Fourth server scan (2026-11-03)
The plugin of commit 93bfcd7 (37 rules: the Godot-warning rules and the
security review rules added) with the third scan's scope, 343 `.gd` files. The
sensor ran in 1,166 ms (548 ms before the semantic rules) and the Compute
Engine task succeeded. Measures and duplication are unchanged, and every
rule's open-issue count equals the local recomputation:

| Rule | Server | Local |
|---|---|---|
| open issues | 3,622 | 3,622 |
| the eleven rules of the third scan | 3,590 | 3,590 |
| `gdscript:unused-signal` | 12 | 12 |
| `gdscript:shadowed-variable` | 12 | 12 |
| `gdscript:hardcoded-credential` | 7 | 7 |
| `gdscript:unused-variable` | 1 | 1 |

- The seven `hardcoded-credential` findings are the first `VULNERABILITY`
  issues on the server; all are fake purchase tokens in `tests/`. The other ten
  security rules and nine of the Godot-warning rules found nothing in this
  project, so they are verified on the server only as registered rules.
- The quality gate still fails on the same 8 new issues; issues of the newly
  added rules on unchanged code did not count as new.

## Rule fixtures on the server (2026-11-03)
The [rule fixtures](../its/README.md) were scanned as their own project
(`gdscript-rule-fixtures`, 38 files, plugin of commit 93bfcd7) on the same
server, and `scripts/verify_rule_fixtures.py` compared the published issues
with the `# Noncompliant` markers: all 37 rules report exactly the marked lines
(`too-many-returns`, inactive in "GDScript way", reports nothing), and no issue
is left on the `# NOSONAR` lines of `nosonar.gd`, each of which has a finding in
a local analysis. This is the first server evidence for the rules that found
nothing in the private project and for NOSONAR filtering.

## Remediation effort (local, 2026-12-09)
Until now no rule declared a remediation function, so SonarQube had no effort
to add up: technical debt and security remediation effort would stay at 0 and
the maintainability rating at A whatever the issues. The scans above did not
read `sqale_index`, so this was not observed on the server. Every rule now has
a constant effort per issue ([rules](rules.md), "Remediation effort").

- `mvn -B -ntp verify` in the pinned build container
  (`maven:3.9.9-eclipse-temurin-21`): **BUILD SUCCESS; 225 tests, 0 failures**
  (lexer 50, parser 48, plugin 127).
- `GDScriptRegistrationTest` checks that every rule has a constant-per-issue
  function and the efforts of five rules, `task-comment`'s `0min` among them.

Not verified: the debt, the security remediation effort and the ratings on a
server after a scan.

## Incomplete files and Godot warnings (local, 2026-12-20 UTC)

With JDK 21.0.8 and Maven 3.9.11, `mvn verify` passed all 265 tests both with
the default JVM locale and with `-DargLine="-Duser.language=tr -Duser.country=TR"`.
The tests cover upper-case warning names, sharing suppression ranges across
rules, and reporting all 25 parse failures while listing the first 20 files.

In a separate sensor-fixture run with Serial GC, each of 25 files contained
a large array followed by a syntax error. A live heap histogram taken while
publishing file 25 counted 250,325 lexer tokens before the change and 10,013
after it, the same count as for file 1. The sensor published all 25 analysis
errors in both runs. These checks ran locally without a SonarQube server.

## Unassigned variables (local, 2026-12-21)

`unassigned-variable` follows the analyzer of Godot 4.7.2 (`gdscript_analyzer.cpp`
at tag `4.7.2-stable`): assignments to a local count in source order, a read at
count 0 warns unless the type is built in, a compound assignment that is the
first one warns for every type, and a lambda's body is resolved after the
statement the lambda is in.

- `mvn verify` passes 274 tests (lexer 50, parser 48, plugin 176).
- All 357 Godot tests that pass (337) or end in a runtime error (20 of them with
  a `.gd` file that parses) were compared with their `.out` files for the
  thirteen Godot-warning rules: 53 warnings expected, the same 53 reported, 4 of
  them from this rule.
- The rule reports nothing in 1,643 public `.gd` files that all parse: the demo
  projects (462), gdUnit4 `0cd4eb7`, GUT `cf45f66`, Dialogue Manager `48d7f71`
  and Dialogic `d0f4063`. So these projects show no false positive, and no real
  finding either.
- One function with 20,000 variables and one statement with 60,000 reads each
  take under 0.5 s.

One known difference from Godot: a lambda in the header of an `if`, `for` or
`while` is resolved by Godot after the first statement of the body, here before
it. Not verified: the rule on a server.

## Bug patterns and reliability (local, 2026-12-22)

`identical-expressions`, `duplicate-condition` and `self-assignment` are new,
and nine rules are now bugs with a RELIABILITY impact ([rules](rules.md), "Rule
types"). The parser now also keeps each binary operation with its left operand.

- `mvn verify` passes 289 tests (lexer 50, parser 50, plugin 189).
- The 39 older rules at their default limits and the `classes`, `functions` and
  `complexity` measures give the same 8,679 lines of output as commit 3395f2d on
  the public projects below and all of Godot's GDScript tests (2,140 files, 178
  of which are not meant to parse).
- The thirteen Godot-warning rules still report the same 53 warnings that
  Godot's own tests expect.
- In the 1,643 public `.gd` files of the previous section the three rules report
  one line, a real mistake: `mouse_filter = mouse_filter` in Dialogic's
  `text_bubble.gd:243`, where the parameter hides the inherited property that
  was meant to be set. GUT's `logger = logger # force setter logic` has a setter
  and is not reported. A first version also reported six comparisons of literals
  such as `1 == 1` in test code; expressions made of literals only are now left
  out.
- The six older rules that became bugs report three lines there, all
  `unreachable-code` in GUT: statements left after a `return`.
- One expression with 60,000 operators, one chain with 20,000 branches and
  30,000 self-assignments each take under 0.5 s per rule.

`identical-expressions` and `duplicate-condition` found nothing in that code, so
only fixtures show that they work. Not verified: the rule types, the impacts and
the reliability rating on a server.

## Automated server test (local, 2026-12-22)

`scripts/server_test.py` installed the plugin in a throwaway container of
Community Build 26.7.0.124771 and scanned with SonarScanner CLI 8.5.0.16571. All
checks pass, for the first time on a server for everything added since commit
`93bfcd7`:

- The server has all 42 rules, each with the one impact of its type.
- The issues of `its/rules` are exactly the marked ones, `parsing-failure` and
  the three bug patterns included, and none is left on the `# NOSONAR` lines.
- That project gets 32 bugs, 23 vulnerabilities, reliability and security rating
  C, and 492 minutes of technical debt, 148 of reliability and 585 of security
  remediation effort.
- A deactivated rule is silent, and a lower profile limit and line length apply.
- A quality gate on `gdscript_incomplete_files` fails for a project with a file
  that does not parse. Strict mode and an invalid setting fail the scan with one
  line that names the file or the setting, without a stack trace.
- The public projects of the previous section, 1,641 files with 120,176 lines of
  code (the scanner skips two in a hidden folder), are scanned and processed in
  24 s with no incomplete file.

The server does not return `ncloc_data`, so only the resulting `ncloc` per file is
compared, not the lines one by one.

Separately, with `-Xmx512m`, every rule together takes 0.7 s on a generated file
of 50,000 lines and 322,001 tokens, and under 1 s on each of 16 hostile ones, such
as 255 nested brackets, 15,000 `elif` branches or 80,000 chained operators.

Two builds of the same sources give JARs with the same checksum after
`scripts/release_files.py`.
