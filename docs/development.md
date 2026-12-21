# Development and validation

## Build
JDK 21 and Maven 3.9.x, from repository root:

```sh
mvn --batch-mode --no-transfer-progress verify
python3 scripts/check_docs.py
```

Inspect each module's target/ test reports and the manifest of
`sonar-gdscript-plugin/target/*.jar`, which must list the bundled lexer and
parser under `Plugin-Dependencies`. Building must not require
a running SonarQube, Python analyzer dependencies or private game credentials.

CI builds/tests on every push and pull request. Artifact storage is optional:
manual workflow dispatch can enable `upload_artifact` when organization quota is
available. The initial CI build/tests passed but artifact upload failed because
the organization's storage quota was full. Existing artifacts were not deleted;
normal verification no longer requires artifact storage. Local JARs remain in
target/ and are intentionally not committed.

## Isolated integration gate (required before release)
`python3 scripts/server_test.py` installs the JAR of `target/` in a throwaway
SonarQube container and scans with the real SonarScanner. The container has a
random name and loopback port, and its database lives in memory; the script
removes it and never contacts another server. Never reuse a working server's
database or extensions volume for a test.

It asserts the installed plugin, language, rules, types and profile, the exact
issues of [its/rules](../its/README.md), ratings and efforts, a deactivated rule
and changed limits, the quality gate on `gdscript_incomplete_files`, strict mode,
an invalid setting, and that the server logged no error.

- `--scanner docker` uses the pinned scanner image instead of `sonar-scanner`.
- `--image` tests another server version. Pull requests must pass on the versions
  in `.github/workflows/verify.yml`; when a new Community Build is out, add it
  there and to the README's compatibility table.
- `--scan FOLDER` also scans that folder and prints its measures.

It needs about 5 GB of memory and 1 GB of disk under `target/`.

## Release
1. In CHANGELOG.md, put the date in the section of the version. Set
   `project.build.outputTimestamp` in `pom.xml` to that day.
2. Replace `1.0.0-SNAPSHOT` by `1.0.0` in the four `pom.xml` files, commit, and
   wait until CI passes on `main`.
3. Push the tag `v1.0.0`. The release workflow tests, packages and attests the
   JAR and drafts a GitHub release. It stops when the tag, the POMs and the
   changelog do not agree. "Run workflow" on the same workflow is a trial run
   without the attestation and the draft.
4. Review the draft, publish it, and set the POMs to the next `-SNAPSHOT`
   version. Update the status line in the README.

## Real-project pilot
Only after isolated integration, use a user-authorized project. Record Git status
and source/config hashes, keep work artifacts outside source and verify unchanged
files afterward. Respect exclusions and distinguish failed/unsupported files from
clean files. The analysis never runs the engine or the editor.
