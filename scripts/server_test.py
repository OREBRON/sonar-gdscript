#!/usr/bin/env python3
"""Install the built plugin in a throwaway SonarQube container, scan real files and check what the server publishes.

The container gets its own name, a random loopback port and anonymous volumes, and is removed at the end together with
the scanner's work files; no other server is contacted. Needs Docker, and either sonar-scanner on the PATH or
--scanner docker. Build the plugin first:

    mvn --batch-mode --no-transfer-progress verify
    python3 scripts/server_test.py
"""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
# The version the plugin is developed against; the digest pins the exact image (docs/development.md).
IMAGE = 'sonarqube:26.7.0.124771-community@sha256:d4899d380ad9d7b63ebaa751e047f5a4f064f8902cdf7c1a3c3c96f7d71600ed'
SCANNER_IMAGE = 'sonarsource/sonar-scanner-cli:12.5.0.4351_8.5.0@sha256:8bb84373f00346f9a579adb7ccb2999f8cd050ab7167fa9ae08a16069de03c84'
JAVA = ROOT / 'sonar-gdscript-plugin' / 'src' / 'main' / 'java' / 'org' / 'orebron' / 'gdscript'
START_TIMEOUT = 300
# The scanner's exit code for a failed quality gate and for an error in a sensor.
SCAN_FAILED = 3


class Server:
    """A SonarQube container and its web API."""

    def __init__(self, image, jar):
        self.name = f'sonar-gdscript-test-{secrets.token_hex(4)}'
        self.password = 'admin'  # the image's documented initial password, replaced as soon as the server is up
        self.token = None
        # Elasticsearch creates no index on a disk that is over 85 % full, so its data goes to a memory file system.
        run('docker', 'create', '--name', self.name, '--memory', '5g', '-p', '127.0.0.1::9000', '--tmpfs', '/opt/sonarqube/data:size=2g',
            '-e', 'SONAR_TELEMETRY_ENABLE=false', '-e', 'SONAR_UPDATECENTER_ACTIVATE=false', image)
        run('docker', 'cp', str(jar), f'{self.name}:/opt/sonarqube/extensions/plugins/{jar.name}')
        run('docker', 'start', self.name)
        self.url = 'http://' + run('docker', 'port', self.name, '9000/tcp').split()[0]

    def wait(self):
        deadline = time.monotonic() + START_TIMEOUT
        while time.monotonic() < deadline and run('docker', 'inspect', '-f', '{{.State.Running}}', self.name) == 'true':
            try:
                if self.get('/api/system/status')['status'] == 'UP':
                    break
            except (OSError, URLError, ValueError):
                pass
            time.sleep(2)
        else:
            raise SystemExit('The server did not start:\n' + self.logs()[-4000:])
        password = 'Aa1!' + secrets.token_urlsafe(24)
        self.post('/api/users/change_password', login='admin', previousPassword=self.password, password=password)
        self.password = password
        self.token = self.post('/api/user_tokens/generate', name='server-test')['token']

    def logs(self):
        return subprocess.run(['docker', 'logs', self.name], capture_output=True, text=True).stdout

    def remove(self):
        subprocess.run(['docker', 'rm', '--force', '--volumes', self.name], capture_output=True)

    def get(self, path, **params):
        return self._call('GET', f'{path}?{urlencode(params)}', None)

    def post(self, path, **params):
        return self._call('POST', path, urlencode(params).encode())

    def _call(self, method, path, body):
        request = Request(self.url + path, data=body, method=method)
        user = f'{self.token}:' if self.token else f'admin:{self.password}'
        request.add_header('Authorization', 'Basic ' + base64.b64encode(user.encode()).decode())
        try:
            with urlopen(request, timeout=30) as response:
                text = response.read()
        except HTTPError as error:
            raise SystemExit(f'{method} {path.split("?")[0]}: HTTP {error.code} {error.read().decode(errors="replace")[:500]}')
        return json.loads(text) if text else {}


class Scanner:
    def __init__(self, server, kind, work):
        self.server, self.kind, self.work = server, kind, work

    def scan(self, project, sources, *settings):
        """Runs the scanner on a copy of the sources; returns its exit code and log."""
        base = self.work / project
        if not base.exists():
            shutil.copytree(sources, base)
        options = [f'-Dsonar.projectKey={project}', '-Dsonar.sources=.', '-Dsonar.scm.disabled=true',
                   '-Dsonar.qualitygate.wait=true', *settings]
        environment = {'SONAR_TOKEN': self.server.token, 'SONAR_HOST_URL': self.server.url,
                       'SONAR_USER_HOME': str(self.work / 'cache')}
        if self.kind == 'docker':
            environment.update(SONAR_HOST_URL='http://localhost:9000', SONAR_USER_HOME='/tmp/sonar')
            command = ['docker', 'run', '--rm', '--network', f'container:{self.server.name}', '-u', f'{os.getuid()}:{os.getgid()}',
                       '-v', f'{base}:/usr/src', *(part for key in environment for part in ('-e', key)), SCANNER_IMAGE]
        else:
            command = [self.kind]
        result = subprocess.run([*command, *options], cwd=base, env={**os.environ, **environment}, capture_output=True, text=True)
        return result.returncode, result.stdout + result.stderr


class Report:
    def __init__(self):
        self.failures = 0

    def check(self, what, expected, actual):
        passed = expected == actual
        self.failures += not passed
        print(f"{'PASS' if passed else 'FAIL'}  {what}" + ('' if passed else f'\n      expected {expected}\n      actual   {actual}'), flush=True)

    def scanned(self, what, result, expected=0):
        code, log = result
        self.check(f'{what}: the scanner exits with {expected}', expected, code)
        if code != expected:
            print(log[-4000:])
        return log


def run(*command):
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode:
        raise SystemExit(f"{' '.join(command[:3])} failed: {result.stderr.strip()}")
    return result.stdout.strip()


def source_rules():
    """The rule keys in the source code, so a rule that the server does not load is noticed."""
    text = ''.join(path.read_text(encoding='utf-8') for path in (JAVA / 'checks').glob('*.java'))
    return set(re.findall(r'String key\(\) \{ return "([a-z-]+)"; \}', text))


def measures(server, component, *keys):
    result = server.get('/api/measures/component', component=component, metricKeys=','.join(keys))
    return {measure['metric']: measure.get('value') for measure in result['component']['measures']}


def issue_lines(server, project, rule):
    found = server.get('/api/issues/search', components=project, rules=f'gdscript:{rule}', resolved='false', ps=500)['issues']
    return sorted((issue['component'].rsplit(':', 1)[-1], issue.get('line', 0)) for issue in found)


def check_registration(server, report, version):
    plugins = {plugin['key']: plugin for plugin in server.get('/api/plugins/installed')['plugins']}
    report.check('the plugin is installed', version, plugins.get('gdscript', {}).get('version'))
    languages = {language['key'] for language in server.get('/api/languages/list')['languages']}
    report.check('the language is registered', True, 'gdscript' in languages)
    rules = {rule['key'].split(':')[1]: rule for rule in server.get('/api/rules/search', repositories='gdscript', ps=500)['rules']}
    report.check('every rule of the source code is on the server', source_rules(), set(rules))
    impacts = {'BUG': ['RELIABILITY'], 'VULNERABILITY': ['SECURITY'], 'CODE_SMELL': ['MAINTAINABILITY']}
    wrong = {key: rule for key, rule in rules.items() if [impact['softwareQuality'] for impact in rule['impacts']] != impacts[rule['type']]}
    report.check('every rule has the one impact of its type', {}, {key: (rule['type'], rule['impacts']) for key, rule in wrong.items()})
    profile = server.get('/api/qualityprofiles/search', language='gdscript', defaults='true')['profiles'][0]
    report.check('"GDScript way" is the built-in default profile with every rule but too-many-returns',
                 ('GDScript way', True, len(rules) - 1), (profile['name'], profile['isBuiltIn'], profile['activeRuleCount']))


def check_fixtures(server, scanner, report):
    project = 'rule-fixtures'
    fixtures = ROOT / 'its' / 'rules'
    report.scanned('rule fixtures', scanner.scan(project, fixtures))
    if project not in {found['key'] for found in server.get('/api/components/search', qualifiers='TRK')['components']}:
        raise SystemExit('The scan did not create the project; see the scanner log above.')
    result = subprocess.run([sys.executable, str(ROOT / 'scripts' / 'verify_rule_fixtures.py'), '--host', server.url, '--project', project],
                            env={**os.environ, 'SONAR_TOKEN': server.token}, capture_output=True, text=True)
    report.check('every fixture line has exactly the issues it is marked with', 0, result.returncode)
    if result.returncode:
        print(result.stdout + result.stderr)
    values = measures(server, project, 'files', 'gdscript_incomplete_files', 'reliability_rating', 'security_rating', 'sqale_index',
                      'reliability_remediation_effort', 'security_remediation_effort', 'bugs', 'vulnerabilities')
    report.check('all fixtures are analyzed and the broken one is counted', (str(len(list(fixtures.glob('*.gd')))), '1'),
                 (values.get('files'), values.get('gdscript_incomplete_files')))
    report.check('bugs and vulnerabilities lower their ratings', (True, True),
                 (values.get('reliability_rating', '1.0') != '1.0', values.get('security_rating', '1.0') != '1.0'))
    efforts = ('sqale_index', 'reliability_remediation_effort', 'security_remediation_effort')
    report.check('issues add up to technical debt and to both remediation efforts', dict.fromkeys(efforts, True),
                 {key: int(values.get(key, 0)) > 0 for key in efforts})
    print('      ' + ', '.join(f'{key} {value}' for key, value in sorted(values.items())))


def check_configuration(server, scanner, report):
    """A copied profile with a rule switched off and a limit changed, and the project's own line length."""
    project = 'configuration'
    source = scanner.work / 'configuration-source'
    source.mkdir()
    (source / 'a.gd').write_text('func f(a, b):\n\tif a == a:\n\t\treturn b\n\treturn a if b else 1\n', encoding='utf-8')
    (source / 'lines.gd').write_text('# comment\nvar a = 1\n\nvar b = \"\"\"x\ny\"\"\"\n', encoding='utf-8')
    report.scanned('default configuration', scanner.scan(project, source))
    report.check('a multi-line string counts as code, comments and blank lines do not', {'ncloc': '3', 'comment_lines': '1'},
                 measures(server, f'{project}:lines.gd', 'ncloc', 'comment_lines'))
    rules = ('identical-expressions', 'function-complexity', 'line-length')
    report.check('defaults report the bug only', [[('a.gd', 2)], [], []], [issue_lines(server, project, rule) for rule in rules])
    way = server.get('/api/qualityprofiles/search', language='gdscript', defaults='true')['profiles'][0]['key']
    copy = server.post('/api/qualityprofiles/copy', fromKey=way, toName='Test')['key']
    server.post('/api/qualityprofiles/deactivate_rule', key=copy, rule='gdscript:identical-expressions')
    server.post('/api/qualityprofiles/activate_rule', key=copy, rule='gdscript:function-complexity', params='max=2')
    server.post('/api/qualityprofiles/add_project', language='gdscript', qualityProfile='Test', project=project)
    report.scanned('changed profile', scanner.scan(project, source, '-Dsonar.gdscript.maxLineLength=20'))
    report.check('the inactive rule is silent and both lower limits apply', [[], [('a.gd', 1)], [('a.gd', 4)]],
                 [issue_lines(server, project, rule) for rule in rules])


def check_incomplete_files(server, scanner, report):
    project = 'incomplete'
    source = scanner.work / 'incomplete-source'
    source.mkdir()
    (source / 'broken.gd').write_text('func f(:\n\tpass\n', encoding='utf-8')
    (source / 'fine.gd').write_text('func f():\n\tprint(1)\n', encoding='utf-8')
    report.scanned('a file that does not parse', scanner.scan(project, source))
    report.check('parsing-failure is reported where parsing stopped', [('broken.gd', 1)], issue_lines(server, project, 'parsing-failure'))
    gate = 'Complete analysis'
    server.post('/api/qualitygates/create', name=gate)
    server.post('/api/qualitygates/create_condition', gateName=gate, metric='gdscript_incomplete_files', op='GT', error='0')
    server.post('/api/qualitygates/select', gateName=gate, projectKey=project)
    log = report.scanned('a quality gate on gdscript_incomplete_files', scanner.scan(project, source), SCAN_FAILED)
    report.check('the quality gate is what failed', True, 'QUALITY GATE STATUS: FAILED' in log)
    log = report.scanned('strict mode', scanner.scan(project, source, '-Dsonar.gdscript.failOnIncompleteAnalysis=true'), SCAN_FAILED)
    report.check('strict mode names the setting and the file', True, 'failOnIncompleteAnalysis is true: broken.gd' in log)
    log = report.scanned('an invalid setting', scanner.scan(project, source, '-Dsonar.gdscript.maxLineLength=0'), SCAN_FAILED)
    report.check('an invalid setting is named', True, 'sonar.gdscript.maxLineLength must be a positive integer' in log)
    report.check('neither failure shows a stack trace of the plugin', False, 'at org.orebron' in log)


def built_jar():
    jars = list((ROOT / 'sonar-gdscript-plugin' / 'target').glob('sonar-gdscript-plugin-*.jar'))
    if len(jars) != 1:
        raise SystemExit(f'Expected one plugin JAR in sonar-gdscript-plugin/target, found {len(jars)}; run mvn clean verify first.')
    return jars[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('--image', default=IMAGE, help='SonarQube image to test with (default: the pinned Community Build)')
    parser.add_argument('--jar', type=Path, help='plugin JAR (default: the one in sonar-gdscript-plugin/target)')
    parser.add_argument('--scanner', default='sonar-scanner', help='scanner command, or "docker" for the scanner image')
    parser.add_argument('--scan', type=Path, action='append', default=[], metavar='FOLDER', help='also scan this folder and print its measures')
    arguments = parser.parse_args()
    jar = arguments.jar or built_jar()
    version = jar.stem.removeprefix('sonar-gdscript-plugin-')
    report = Report()
    server = Server(arguments.image, jar)
    # The scanner unpacks a Java runtime of about 200 MB, which a small /tmp may not hold.
    target = ROOT / 'target'
    target.mkdir(exist_ok=True)
    try:
        with tempfile.TemporaryDirectory(prefix='server-test-', dir=target) as work:
            server.wait()
            print(f"SonarQube {server.get('/api/system/status')['version']}, plugin {version}", flush=True)
            scanner = Scanner(server, arguments.scanner, Path(work))
            check_registration(server, report, version)
            check_fixtures(server, scanner, report)
            check_configuration(server, scanner, report)
            check_incomplete_files(server, scanner, report)
            for folder in arguments.scan:
                project = f'scan-{folder.resolve().name}'
                started = time.monotonic()
                report.scanned(f'{folder.name}', scanner.scan(project, folder, '-Dsonar.inclusions=**/*.gd'))
                values = measures(server, project, 'files', 'ncloc', 'functions', 'complexity', 'violations', 'bugs', 'vulnerabilities',
                                  'code_smells', 'gdscript_incomplete_files', 'duplicated_lines_density')
                print('      ' + ', '.join(f'{key} {value}' for key, value in sorted(values.items())))
                print(f'      scanned in {time.monotonic() - started:.0f} s')
            errors = [line for line in server.logs().splitlines() if ' ERROR ' in line]
            report.check('the server logged no error', [], errors[:5])
    finally:
        server.remove()
    print(f'{report.failures} checks failed' if report.failures else 'All checks passed')
    return 1 if report.failures else 0


if __name__ == '__main__':
    sys.exit(main())
