#!/usr/bin/env python3
"""bin/test/verify.py — the test of bin/verify.

Copies bin/verify into a throwaway repository where everything it runs is a stand-in: bin/lint, bin/test/test-select,
bin/metatron-docker and the landing scripts' suites each record their name and arguments, then exit as the test
says (bin/test/test-select prints a -Dtest= list when it exits 0, as the real one does). Needs git, bash and python3;
runs no build and touches nothing outside its temporary directory. A stand-in answers wherever bin/verify looks, so
one test holds each to a script of this checkout.

    python3 bin/test/verify.py
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / 'verify'

STAND_IN = r'''
import json, os, sys

name = os.path.normpath(sys.argv[0])
with open(os.environ['VERIFY_LOG'], 'a') as log:
    log.write(json.dumps({'name': name, 'args': sys.argv[1:]}) + '\n')
code = json.loads(os.environ.get('STAND_IN_EXITS', '{}')).get(name, 0)
if name == 'bin/test/test-select' and code == 0:
    print('-Dtest=mInstSetTest')
sys.exit(code)
'''

STAND_INS = ('bin/lint', 'bin/test/test-select', 'bin/metatron-docker', 'bin/test/test-select.py',
             'bin/test/hunk-revert-check.py', 'bin/test/verify.py', 'bin/test/metatron-remote.py',
             'bin/test/metatron-apps.py',
             'bin/test/portal-browser', 'bin/test/build-wsplus.sh')
SUBMISSION = ['--harness', 'claude', '--desc', 'verify: the tide fix']


class Gate:
    """A repository on main with bin/verify and a stand-in for everything it runs."""

    def __init__(self, tmp: Path):
        self.repo = tmp / 'repo'
        self.log = tmp / 'runs.jsonl'
        (tmp / 'gitconfig').write_text('[user]\n\tname = Gate Keeper\n\temail = keeper@gate.test\n'
                                       '[init]\n\tdefaultBranch = main\n')
        self.env = dict(os.environ, GIT_CONFIG_GLOBAL=str(tmp / 'gitconfig'), GIT_CONFIG_NOSYSTEM='1',
                        VERIFY_LOG=str(self.log))
        for name in ('METATRON_HARNESS', 'METATRON_TASK_DESC', 'STAND_IN_EXITS'):  # a test gives them itself
            self.env.pop(name, None)
        (self.repo / 'bin' / 'test').mkdir(parents=True)
        shutil.copy2(SCRIPT, self.repo / 'bin' / 'verify')
        for name in STAND_INS:
            (self.repo / name).write_text(f'#!{sys.executable}\n{STAND_IN}')
            (self.repo / name).chmod(0o755)
        for args in (['init', '-q'], ['add', '-A'], ['commit', '-qm', 'the gate']):
            subprocess.run(['git', *args], cwd=self.repo, env=self.env, check=True, capture_output=True)

    def verify(self, *args: str, changed: tuple = (), exits: dict | None = None, env: dict | None = None,
               cwd: Path | None = None, command: str | None = None) -> subprocess.CompletedProcess:
        """Runs bin/verify (or `command`, from `cwd`) after adding a line to each `changed` file (bin/verify takes
        a comment)."""
        for path in changed:
            (self.repo / path).parent.mkdir(parents=True, exist_ok=True)
            with open(self.repo / path, 'a') as f:
                f.write('# changed\n')
        return subprocess.run([command or str(self.repo / 'bin' / 'verify'), *args], cwd=cwd or self.repo,
                              capture_output=True, text=True, timeout=60,
                              env=dict(self.env, STAND_IN_EXITS=json.dumps(exits or {}), **(env or {})))

    def runs(self) -> list[dict]:
        return [json.loads(line) for line in self.log.read_text().splitlines()] if self.log.exists() else []

    def ran(self) -> list[str]:
        return [run['name'] for run in self.runs()]


class VerifyTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='verify-test-')
        self.gate = Gate(Path(self.tmp.name))

    def tearDown(self):
        self.tmp.cleanup()

    def test_refuses_before_lint_without_a_harness_and_a_description(self):
        for args, env, missing in (([], {}, '--harness, --desc'), (['--harness', 'claude'], {}, '--desc'),
                                   ([], {'METATRON_TASK_DESC': 'verify: the tide fix'}, '--harness')):
            r = self.gate.verify(*args, env=env)
            self.assertEqual(r.returncode, 2, (args, env, r.stdout, r.stderr))
            self.assertIn(f'(missing {missing})', r.stderr)
            self.assertIn('--harness dsh|claude|codex|opencode and --desc', r.stderr)
            self.assertIn('METATRON_HARNESS and METATRON_TASK_DESC', r.stderr)
        self.assertEqual(self.gate.runs(), [])  # not even lint

    def test_the_build_gets_the_harness_and_the_description(self):
        r = self.gate.verify(*SUBMISSION, cwd=Path(self.tmp.name))  # it runs from the root of its own checkout
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.gate.ran(), ['bin/lint', 'bin/test/test-select.py', 'bin/test/test-select',
                                           'bin/metatron-docker'])
        self.assertEqual(self.gate.runs()[-1]['args'], [*SUBMISSION, 'build', 'test', '-Dtest=mInstSetTest'])
        self.gate.verify(env={'METATRON_HARNESS': 'codex', 'METATRON_TASK_DESC': 'from the environment'})
        self.gate.verify('--harness=dsh', '--desc=an option beats the environment',
                         env={'METATRON_HARNESS': 'codex', 'METATRON_TASK_DESC': 'from the environment'})
        self.assertEqual([run['args'][:4] for run in self.gate.runs() if run['name'] == 'bin/metatron-docker'][1:],
                         [['--harness', 'codex', '--desc', 'from the environment'],
                          ['--harness', 'dsh', '--desc', 'an option beats the environment']])

    def test_refuses_a_flag_without_a_value_and_an_unknown_argument(self):
        r = self.gate.verify('--desc', 'verify: the tide fix', '--harness')
        self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
        self.assertIn('--harness needs a value', r.stderr)
        r = self.gate.verify(*SUBMISSION, '-Dtest=mInstSetTest')
        self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
        self.assertIn("unknown argument '-Dtest=mInstSetTest'", r.stderr)
        self.assertEqual(self.gate.runs(), [])

    def test_help_prints_the_usage(self):
        for r in (self.gate.verify('--help'),
                  self.gate.verify('--help', cwd=self.gate.repo / 'bin', command='./verify')):  # a path from elsewhere
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertTrue(r.stdout.startswith('bin/verify — the landing check'), r.stdout[:60] + r.stderr)
            self.assertIn('./bin/verify --harness claude --desc "verify: the tide fix"', r.stdout)
            self.assertNotIn('set -euo', r.stdout)
        self.assertEqual(self.gate.runs(), [])

    def test_without_a_selection_it_lints_and_says_so(self):
        r = self.gate.verify(*SUBMISSION, exits={'bin/test/test-select': 3})  # 3: no test class uses the change
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn('no test class uses this change', r.stderr)
        self.assertNotIn('bin/metatron-docker', self.gate.ran())

    def test_a_selector_that_breaks_fails_the_gate(self):
        # read as "no test class uses this change", a crash (1), a usage error (2) or a missing selector (127) passed
        # the gate after lint with no test run
        for code in (1, 2, 127):
            r = self.gate.verify(*SUBMISSION, exits={'bin/test/test-select': code})
            self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
            self.assertIn(f'bin/test/test-select failed (exit {code})', r.stderr)
            self.assertNotIn('no test class uses this change', r.stderr)
        (self.gate.repo / 'bin' / 'test' / 'test-select').unlink()  # missing for real: bash's own 127
        r = self.gate.verify(*SUBMISSION)
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('bin/test/test-select failed (exit 127)', r.stderr)
        self.assertNotIn('bin/metatron-docker', self.gate.ran())

    def test_a_failed_stage_stops_the_gate(self):
        r = self.gate.verify(*SUBMISSION, exits={'bin/lint': 1})
        self.assertNotEqual(r.returncode, 0)
        self.assertEqual(self.gate.ran(), ['bin/lint'])

    def test_each_landing_suite_runs_when_a_change_can_break_it(self):
        for changed, suites in ((('src/main/Tide.java',), ['bin/test/test-select.py']),
                                (('bin/lib/tide.py',), ['bin/test/test-select.py', 'bin/test/hunk-revert-check.py']),
                                (('bin/verify',), ['bin/test/test-select.py', 'bin/test/verify.py']),
                                (('bin/test/verify.py',), ['bin/test/test-select.py', 'bin/test/verify.py']),
                                (('bin/metatron-remote',), ['bin/test/test-select.py', 'bin/test/metatron-remote.py']),
                                (('bin/test/metatron-remote.py',),
                                 ['bin/test/test-select.py', 'bin/test/metatron-remote.py']),
                                (('bin/metatron-apps',), ['bin/test/test-select.py', 'bin/test/metatron-apps.py']),
                                (('bin/metatron-console',), ['bin/test/test-select.py', 'bin/test/metatron-apps.py']),
                                (('bin/test/metatron-apps.py',),
                                 ['bin/test/test-select.py', 'bin/test/metatron-apps.py'])):
            self.gate.log.unlink(missing_ok=True)
            self.gate.verify(*SUBMISSION, changed=changed)
            self.assertEqual([name for name in self.gate.ran() if name.endswith('.py')], suites, changed)
            subprocess.run(['git', 'checkout', '-q', '--', '.'], cwd=self.gate.repo, check=True)
            subprocess.run(['git', 'clean', '-qfd'], cwd=self.gate.repo, check=True)

    def test_the_portal_browser_checks_run_when_the_portal_changes(self):
        for changed, runs in ((('docs/website/js/app/page.js',), True), (('docs/website/css/portal.css',), True),
                              (('boot/space/web/index.html',), True), (('src/test/js/portal_page_flow.py',), True),
                              (('src/main/Tide.java',), False), (('docs/website/index.html',), False)):
            self.gate.log.unlink(missing_ok=True)
            self.gate.verify(*SUBMISSION, changed=changed)
            self.assertEqual('bin/test/portal-browser' in self.gate.ran(), runs, changed)
            subprocess.run(['git', 'checkout', '-q', '--', '.'], cwd=self.gate.repo, check=True)
            subprocess.run(['git', 'clean', '-qfd'], cwd=self.gate.repo, check=True)

    def test_the_wsplus_smoke_test_runs_when_the_bundle_can_break(self):
        # bin/wsplus is bundled with bin/lib and conf/nanorc/mtron.nanorc, whose rules python's re must compile: a
        # lookbehind that is not fixed-width left bin/wsplus unable to load its highlighter while the gate passed
        for changed, runs in ((('conf/nanorc/mtron.nanorc',), True), (('bin/lib/nanorc_highlight.py',), True),
                              (('bin/wsplus',), True), (('bin/build-wsplus.py',), True),
                              (('bin/test/build-wsplus.sh',), True), (('conf/nanorc/java.nanorc',), False),
                              (('docs/website/skills/mtron/scripts/wsplus',), False), (('src/main/Tide.java',), False)):
            self.gate.log.unlink(missing_ok=True)
            self.gate.verify(*SUBMISSION, changed=changed)
            self.assertEqual('bin/test/build-wsplus.sh' in self.gate.ran(), runs, changed)
            subprocess.run(['git', 'checkout', '-q', '--', '.'], cwd=self.gate.repo, check=True)
            subprocess.run(['git', 'clean', '-qfd'], cwd=self.gate.repo, check=True)
        # a smoke test that failed fails the gate before the build
        self.gate.log.unlink(missing_ok=True)
        r = self.gate.verify(*SUBMISSION, changed=('conf/nanorc/mtron.nanorc',), exits={'bin/test/build-wsplus.sh': 1})
        self.assertNotEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertNotIn('bin/metatron-docker', self.gate.ran())

    def test_a_host_without_the_browser_says_the_checks_were_skipped(self):
        # bin/test/portal-browser exits 3 when it finds no engine: the gate goes on, and says last that they never ran
        r = self.gate.verify(*SUBMISSION, changed=('docs/website/js/app/page.js',), exits={'bin/test/portal-browser': 3})
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn('bin/metatron-docker', self.gate.ran())
        self.assertTrue(r.stderr.rstrip().endswith("the portal's browser checks were SKIPPED: this host has no "
                                                   "chrome-headless-shell (docs/agents/testing.md)"), r.stderr)
        # a check that failed fails the gate before the build
        self.gate.log.unlink(missing_ok=True)
        r = self.gate.verify(*SUBMISSION, changed=('docs/website/js/app/page.js',), exits={'bin/test/portal-browser': 1})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertNotIn('bin/metatron-docker', self.gate.ran())
        self.assertNotIn('SKIPPED', r.stderr)

    def test_each_stand_in_is_a_script_of_this_checkout(self):
        # after 6bd32de9b moved bin/test-select to bin/test/, bin/verify still ran ./bin/test-select and this suite
        # passed: its stand-in answered at the old path
        repo = SCRIPT.parent.parent
        for name in STAND_INS:
            self.assertTrue((repo / name).is_file(), name)
            if not name.endswith('.py'):  # bin/verify runs these itself; the suites go through python3
                self.assertTrue(os.access(repo / name, os.X_OK), name)


if __name__ == '__main__':
    unittest.main(verbosity=2)
