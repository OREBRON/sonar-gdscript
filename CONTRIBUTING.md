# Contributing

Read the [architecture](docs/architecture.md) and [roadmap](docs/roadmap.md).

Each roadmap phase ends with a "Status:" line that says what is done, what is
missing and what is not started. Contributions that fit today: lexer and parser fixes where they
disagree with Godot 4.7.2, false-positive fixes and new rules that need only the
parser tree and name scopes, each with a fixture in [its/rules](its/rules), and
the scripted isolated-integration run that Phase 1 still lacks. Reading scenes
and resources (Phase 3) and a release (Phase 4) are not started.

1. Pick one acceptance criterion and add a failing test.
2. Implement the smallest change without altering scanned projects.
3. Run Maven verify and the documentation check described in the README.
4. Review negative fixtures, unsupported syntax and false positives.
5. Update the rule specification and compatibility evidence.

Use Conventional Commits. Keep source, tests and documentation together. Do not
commit target/, tokens, private game source or report archives. Fixtures must be
original/minimal or have explicit license/provenance permission.

No public reusable release until the distribution license and exact-version
integration gates are resolved. CI must not require org secrets or execute games.
