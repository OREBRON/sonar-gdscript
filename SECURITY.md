# Security policy

## Report a vulnerability
Use [GitHub's private form](https://github.com/OREBRON/sonar-gdscript/security/advisories/new);
only the maintainers see the report. Do not post credentials, private game
source or exploit details in public issues. A file that makes a scan hang, run
out of memory or write misleading log lines counts as a vulnerability.

Fixes go into the latest release only.

## Trust boundary
Scanning source is not permission to execute it. Default analysis must not run
Godot, project hooks, @tool scripts or GDExtensions. Headless editors are not a
sandbox. Future external backends need explicit opt-in, subprocess argument arrays,
timeouts, bounded output and isolation.

Future report readers must validate schemas and paths and reject project-root
escape. No executable deserialization. Pass SONAR_TOKEN through the scanner's
supported environment, never committed settings or logs. Keep container data and
credentials out of Git.

Style findings are not proof of vulnerabilities. Zero findings is not a security
audit. Report parser failures and unsupported files rather than hiding them.
