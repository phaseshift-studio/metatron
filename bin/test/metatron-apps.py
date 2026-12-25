#!/usr/bin/env python3
"""bin/test/metatron-apps.py — the test of bin/metatron-apps.

Copies bin/metatron-apps into a throwaway repository with published apps and a stand-in bin/metatron-docker: the
stand-in records its arguments and answers as the console harness does, printing a count of its checks and exiting
as the test says. Needs git, bash and python3; runs no build and touches nothing outside its temporary directory.

    python3 bin/test/metatron-apps.py
"""
import datetime
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / 'metatron-apps'

HARNESS = r'''
import json, os, sys

with open(os.environ['APPS_LOG'], 'a') as log:
    log.write(json.dumps(sys.argv[1:]) + '\n')
answer = json.loads(os.environ.get('HARNESS_ANSWER', '{"checks": 7, "failed": 0}'))
if answer.get('checks') is not None:
    print('  12.00  PASS  wait:==>')
    print(f"===== {answer['checks']} checks, {answer['failed']} failed =====")
sys.exit(1 if answer.get('failed') else answer.get('exit', 0))
'''

STEPS = '''# the checks
WAIT for console features 900
ELAPSED console up
MARK a
SEND 1.plus(1)
WAIT_SINCE a ==>2 60
ELAPSED done
'''


class Repo:
    """A repository with bin/metatron-apps, three apps (crawl and chat published, draft not) and the stand-in."""

    def __init__(self, tmp: Path):
        self.root = tmp / 'repo'
        self.log = tmp / 'runs.jsonl'
        (tmp / 'gitconfig').write_text('[user]\n\tname = Apps Keeper\n\temail = keeper@apps.test\n'
                                       '[init]\n\tdefaultBranch = main\n')
        self.env = dict(os.environ, GIT_CONFIG_GLOBAL=str(tmp / 'gitconfig'), GIT_CONFIG_NOSYSTEM='1',
                        APPS_LOG=str(self.log))
        for name in ('HARNESS_ANSWER', 'DRY_RUN'):  # a test gives them itself
            self.env.pop(name, None)
        (self.root / 'bin').mkdir(parents=True)
        shutil.copy2(SCRIPT, self.root / 'bin' / 'metatron-apps')
        (self.root / 'bin' / 'metatron-docker').write_text(f'#!{sys.executable}\n{HARNESS}')
        (self.root / 'bin' / 'metatron-docker').chmod(0o755)
        for slug in ('crawl', 'chat', 'draft'):
            app = self.root / 'docs' / 'apps' / slug
            app.mkdir(parents=True)
            (app / f'{slug}.app.mtron').write_text(f'[== {slug} ==]\n')
            (app / 'acceptance.steps').write_text(STEPS)
        (self.root / 'docs' / 'published-apps.json').write_text(json.dumps(
            [{'slug': 'crawl'}, {'slug': 'chat', 'enabled': True}, {'slug': 'draft', 'enabled': False}]))
        (self.root / 'src').mkdir()
        (self.root / 'src' / 'Tide.java').write_text('class Tide {}\n')
        self.git('init', '-q')
        self.commit('the apps')

    def git(self, *args) -> str:
        return subprocess.run(['git', *args], cwd=self.root, env=self.env, check=True, capture_output=True,
                              text=True).stdout.strip()

    def commit(self, message: str):
        self.git('add', '-A')
        self.git('commit', '-qm', message)

    def apps(self, *args, answer=None, dry_run=False) -> subprocess.CompletedProcess:
        env = dict(self.env)
        if answer is not None:
            env['HARNESS_ANSWER'] = json.dumps(answer)
        if dry_run:
            env['DRY_RUN'] = '1'
        return subprocess.run(['bash', 'bin/metatron-apps', *args], cwd=self.root, env=env, capture_output=True,
                              text=True)

    def booted(self) -> list:
        if not self.log.exists():
            return []
        return [run[run.index('--boot') + 1] for run in map(json.loads, self.log.read_text().splitlines())]

    def stamp(self, path: str) -> dict:
        return json.loads((self.root / path).read_text())


class MetatronAppsTest(unittest.TestCase):

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix='metatron-apps-'))
        self.repo = Repo(self.tmp)

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    def test_a_pass_stamps_the_commit_the_date_and_the_checks_that_can_fail(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 0})
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        # seven checks in the harness's count, two of them ELAPSED steps, which are times and no checks
        self.assertEqual(self.repo.stamp('docs/apps/crawl/verified.json'),
                         {'commit': self.repo.git('rev-parse', '--short', 'HEAD'),
                          'date': datetime.date.today().isoformat(), 'checks': 5})
        self.assertIn('crawl passed 5 checks', r.stdout)

    def test_the_stamp_goes_to_the_last_revision(self):
        for number in ('1', '2', '10'):
            revision = self.repo.root / 'docs' / 'apps' / 'crawl' / 'revision' / number
            revision.mkdir(parents=True)
            (revision / 'crawl.app.mtron').write_text('[== crawl ==]\n')
        self.repo.commit('three revisions')
        r = self.repo.apps('verify', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertTrue((self.repo.root / 'docs/apps/crawl/revision/10/verified.json').exists(),
                        'revisions are numbers, so 10 comes after 2')
        for left in ('docs/apps/crawl/verified.json', 'docs/apps/crawl/revision/2/verified.json'):
            self.assertFalse((self.repo.root / left).exists(), left)

    def test_a_failed_run_writes_no_stamp_and_fails(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 2})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertFalse((self.repo.root / 'docs/apps/crawl/verified.json').exists())
        self.assertIn('crawl failed', r.stderr)

    def test_a_pass_without_a_count_writes_no_stamp_and_fails(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': None, 'exit': 0})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertFalse((self.repo.root / 'docs/apps/crawl/verified.json').exists())
        self.assertIn('no count of its checks', r.stderr)

    def test_a_change_not_yet_committed_anywhere_in_the_tree_marks_the_stamp(self):
        # the run reads the whole tree, the java beside the app included
        (self.repo.root / 'src' / 'Tide.java').write_text('class Tide { int ebb; }\n')
        self.repo.apps('verify', 'crawl')
        head = self.repo.git('rev-parse', '--short', 'HEAD')
        self.assertEqual(self.repo.stamp('docs/apps/crawl/verified.json')['commit'], head + '+uncommitted')
        # committed, the tree is clean again: the stamp it wrote itself does not count
        self.repo.commit('the ebb')
        self.repo.apps('verify', 'crawl')
        self.repo.commit('the stamp')
        self.repo.apps('verify', 'crawl')
        self.assertEqual(self.repo.stamp('docs/apps/crawl/verified.json')['commit'],
                         self.repo.git('rev-parse', '--short', 'HEAD'))

    def test_without_a_slug_it_verifies_each_published_app(self):
        r = self.repo.apps('verify')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.booted(), ['docs/apps/crawl/crawl.app.mtron', 'docs/apps/chat/chat.app.mtron'])

    def test_a_dry_run_prints_the_harness_command_and_runs_nothing(self):
        r = self.repo.apps('verify', 'crawl', dry_run=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(r.stdout.strip(), '+ bin/metatron-docker build console --boot docs/apps/crawl/crawl.app.mtron '
                                           '--cwd repo --timeout 1500 --steps docs/apps/crawl/acceptance.steps')
        self.assertEqual(self.repo.booted(), [])

    def test_an_app_without_its_files_fails(self):
        (self.repo.root / 'docs/apps/chat/acceptance.steps').unlink()
        r = self.repo.apps('verify', 'chat')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('needs chat.app.mtron and acceptance.steps', r.stderr)

    def test_help_prints_the_header_and_nothing_after_it(self):
        r = self.repo.apps('--help')
        self.assertEqual(r.returncode, 0)
        self.assertTrue(r.stdout.startswith('bin/metatron-apps — check the website'), r.stdout)
        self.assertIn('DRY_RUN=1 bin/metatron-apps verify', r.stdout)
        self.assertNotIn('set -euo pipefail', r.stdout)


if __name__ == '__main__':
    unittest.main(verbosity=2)
