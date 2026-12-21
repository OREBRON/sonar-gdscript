# Roadmap and acceptance criteria

Each phase ends with its status on 2026-12-22; [verification](verification.md)
holds the evidence.

## Phase 0: native foundation
- Register .gd, a stable rule repository and default profile.
- Implement one deterministic line-length rule and validated threshold.
- Test clean/violating input, location, rule activation and invalid config.
- Package JAR metadata; CI runs Maven and documentation verification.
- Clearly mark no AST parsing, semantic rules or language metrics yet.

Gate: real unit/sensor tests pass and a plugin JAR is produced. This is not
end-to-end server compatibility certification.

Status: done. CI runs `mvn verify` and the documentation check on every push
and pull request.

## Phase 1: isolated integration
- Pin matching Community Build image identity; separate loopback port and volumes.
- Install only into disposable instance; verify UP, language/rules/profile via API.
- Scan original positive and negative .gd fixtures with the actual SonarScanner.
- Verify exact CE task SUCCESS and expected file/rule/line; test rule deactivation.
- Retain real logs without secrets and clean up only the disposable resources.

Gate: repeatable real server-plus-scanner run; no fabricated API responses.

Status: done, gate met. `scripts/server_test.py` does all of the above on a
disposable container, and CI runs it on every push with Community Build 26.7 and
26.12.

## Phase 2: parser-backed analysis
- Choose parser in a separate ADR using modern Godot 4 syntax fixtures.
- Cover strings/comments, annotations, typed dictionaries/arrays, lambdas,
  enums, setters/getters and every newly claimed syntax feature.
- Implement measured NCLOC/complexity and syntax-aware rules with negative tests.
- Make unsupported syntax and parser failures visible, bounded and reproducible.

Gate: syntax support matrix and authorized real-project read-only pilot.

Status: done, gate met. [ADR 0002](adr/0002-hand-written-parser.md) chose a
hand-written parser; the syntax support matrix is in the
[metrics plan](metrics-plan.md), pinned to Godot 4.7.2; NCLOC, complexity and
syntax-aware rules ship; parser failures raise `parsing-failure` issues and
count in `gdscript_incomplete_files`. A read-only pilot on a private game
project parsed all 501 files. The metrics plan's own gates stay open (tokei and
gdradon comparisons, harness checks).

## Phase 3: project context and useful rules
- Complexity, nesting, size, unused-argument rules where evidence supports them.
- Read scenes/resources/autoloads/signals as data; resolve paths and UIDs.
- Do not label methods/assets unused without dynamic-reference safeguards.
- Stable IDs, suppression policy, rationale and false-positive documentation.

Status: rules done, project context not started. Complexity, nesting, size and
unused-parameter rules ship with stable IDs, rationale, NOSONAR and
`@warning_ignore` suppression, and documented false-positive exclusions
([rules](rules.md)). Scenes, resources, autoloads and UIDs are not read.

## Phase 4: distribution
- Select project license and audit dependency provenance.
- Test declared server/scanner/JDK/Godot version combinations.
- Add release checksums, compatibility notes and reproducible packaging.
- Add coverage only from genuine test execution and validated line mapping.

Status: ready, nothing released. The license is LGPL-3.0-only and the JAR
bundles no third-party code. CI tests two server versions with one scanner, JDK
and Godot version each. `scripts/release_files.py` makes the same JAR from the
same classes, with a checksum; the release workflow adds a build attestation and
drafts the release ([development](development.md#release)). Coverage import is not
started.

No delivery date or security certification is implied.
