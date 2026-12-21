# Contributing

Read the [architecture](docs/architecture.md) and [roadmap](docs/roadmap.md).

Each roadmap phase ends with a "Status:" line that says what is done, what is
missing and what is not started. Contributions that fit today: lexer and parser fixes where they
disagree with Godot 4.7.2, false-positive fixes and new rules that need only the
parser tree and name scopes, each with a fixture in [its/rules](its/rules).
Reading scenes and resources (Phase 3) is not started.

1. Pick one acceptance criterion and add a failing test.
2. Implement the smallest change without altering scanned projects.
3. Run Maven verify and the documentation check described in the README.
4. Review negative fixtures, unsupported syntax and false positives.
5. Update the rule specification and compatibility evidence.

Use Conventional Commits. Keep source, tests and documentation together. Do not
commit target/, tokens, private game source or report archives. Fixtures must be
original/minimal or have explicit license/provenance permission.

Contributions are licensed under [LGPL-3.0-only](LICENSE), like the project.
CI must not require org secrets or execute games.
