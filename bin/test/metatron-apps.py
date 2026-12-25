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

# a ledger as the apps' files are written by hand: an array of plain values on one line, the text as typed
LEDGER = '''[
  {
    "id": 1,
    "title": "the tide turns early",
    "found": {
      "at": "2026-12-20T09:00:00-07:00",
      "during": "the first run"
    },
    "workaround": "wait – then ‘retry’",
    "status": "open"
  },
  {
    "id": 2,
    "title": "the moon is late",
    "found": {
      "at": "2026-12-20T09:30:00-07:00",
      "during": "the second run"
    },
    "fix": {
      "commits": ["0123abc", "4567def"],
      "committed": "2026-12-20T10:00:00-07:00",
      "merged": "2026-12-20T10:05:00-07:00"
    },
    "status": "fixed"
  }
]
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

    def git(self, *args, at=None) -> str:
        env = self.env if at is None else dict(self.env, GIT_AUTHOR_DATE=at, GIT_COMMITTER_DATE=at)
        return subprocess.run(['git', *args], cwd=self.root, env=env, check=True, capture_output=True,
                              text=True).stdout.strip()

    def commit(self, message: str, at=None):
        self.git('add', '-A')
        self.git('commit', '-qm', message, at=at)

    def write(self, path: str, content: str):
        (self.root / path).parent.mkdir(parents=True, exist_ok=True)
        (self.root / path).write_text(content, encoding='utf-8')

    def read(self, path: str) -> str:
        return (self.root / path).read_text(encoding='utf-8')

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
        # crawl's new stamp is no change to the tree chat's run reads
        head = self.repo.git('rev-parse', '--short', 'HEAD')
        for slug in ('crawl', 'chat'):
            self.assertEqual(self.repo.stamp(f'docs/apps/{slug}/verified.json')['commit'], head, slug)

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

    def test_a_revision_named_with_its_number_boots_its_own_file_and_holds_its_stamp(self):
        for number in ('1', '2'):
            self.repo.write(f'docs/apps/crawl/revision/{number}/crawl.app.mtron', '[== crawl ==]\n')
        self.repo.commit('two revisions')
        r = self.repo.apps('verify', 'crawl@1')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.booted(), ['docs/apps/crawl/revision/1/crawl.app.mtron'])
        self.assertEqual(self.repo.stamp('docs/apps/crawl/revision/1/verified.json')['checks'], 5)
        self.assertFalse((self.repo.root / 'docs/apps/crawl/revision/2/verified.json').exists())
        self.assertIn('crawl@1 passed 5 checks', r.stdout)

    def test_a_revision_that_is_no_number_or_not_there_fails(self):
        r = self.repo.apps('verify', 'crawl@0')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('crawl@0: a revision is a number from 1', r.stderr)
        r = self.repo.apps('verify', 'crawl@3')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('needs revision/3/crawl.app.mtron and acceptance.steps', r.stderr)
        self.assertEqual(self.repo.booted(), [])

    def test_revise_keeps_the_app_as_it_stands_as_the_next_revision(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        r = self.repo.apps('revise', 'crawl', 'the application as the agent built it')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.read('docs/apps/crawl/revision/1/crawl.app.mtron'), '[== crawl ==]\n')
        first = self.repo.stamp('docs/apps/crawl/revision/1/revision.json')
        self.assertRegex(first.pop('at'), r'^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d[+-]\d\d:\d\d$')
        self.assertEqual(first, {'by': 'Apps Keeper', 'why': 'the application as the agent built it', 'gaps': []})
        self.repo.write('docs/apps/crawl/crawl.app.mtron', '[== crawl, the workaround gone ==]\n')
        r = self.repo.apps('revise', 'crawl', 'gap 1 is fixed', '--gaps', '1,2', '--by', 'claude-opus-5-5')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.read('docs/apps/crawl/revision/2/crawl.app.mtron'),
                         '[== crawl, the workaround gone ==]\n')
        self.assertIn('"gaps": [1, 2]\n}\n', self.repo.read('docs/apps/crawl/revision/2/revision.json'))
        self.assertEqual(self.repo.stamp('docs/apps/crawl/revision/2/revision.json')['by'], 'claude-opus-5-5')
        self.assertIn('crawl: revision 2, gap 1 is fixed', r.stdout)

    def test_revise_refuses_an_unchanged_app_and_a_gap_the_ledger_does_not_hold(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.apps('revise', 'crawl', 'as built')
        r = self.repo.apps('revise', 'crawl', 'again')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('revision 1 already holds docs/apps/crawl/crawl.app.mtron', r.stderr)
        self.repo.write('docs/apps/crawl/crawl.app.mtron', '[== crawl, changed ==]\n')
        r = self.repo.apps('revise', 'crawl', 'uses a fix', '--gaps', '3')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('docs/apps/crawl/gaps.json holds no gap 3', r.stderr)
        self.assertFalse((self.repo.root / 'docs/apps/crawl/revision/2').exists())

    def test_gaps_fills_a_fix_from_its_trailers_on_main_and_from_main_reflog(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.commit('the ledger')
        self.repo.git('checkout', '-qb', 'tide')
        self.repo.write('src/Tide.java', 'class Tide { int ebb; }\n')
        self.repo.commit('fix(tide): the ebb\n\nFixes-App-Gap: crawl#1\nCo-Authored-By: @dr-stynx',
                         at='2026-12-21T10:00:00-07:00')
        ebb = self.repo.git('rev-parse', '--short', 'HEAD')
        self.repo.write('src/Tide.java', 'class Tide { int ebb, flood; }\n')
        self.repo.commit('fix(tide): the flood\n\nFixes-App-Gap: crawl#1', at='2026-12-21T11:30:00-07:00')
        flood = self.repo.git('rev-parse', '--short', 'HEAD')
        self.repo.write('src/Moon.java', 'class Moon {}\n')
        self.repo.commit('feat(moon): a moon, never merged\n\nFixes-App-Gap: crawl#2')
        self.repo.git('checkout', '-q', 'main')
        self.repo.git('merge', '-q', '--ff-only', flood, at='2026-12-21T12:00:00-07:00')
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        first, second = json.loads(self.repo.read('docs/apps/crawl/gaps.json'))
        # the fix goes before the status, where the ledger keeps it
        self.assertEqual(list(first), ['id', 'title', 'found', 'workaround', 'fix', 'status'])
        self.assertEqual(first['fix'], {'commits': [ebb, flood], 'committed': '2026-12-21T11:30:00-07:00',
                                        'merged': '2026-12-21T12:00:00-07:00'})
        self.assertEqual(first['status'], 'fixed')
        # the moon's commit never reached main, so its gap keeps what it had
        self.assertEqual(second, json.loads(LEDGER)[1])
        self.assertIn(f'crawl: gap 1 fixed in {ebb} {flood}, merged 2026-12-21T12:00:00-07:00', r.stdout)

    def test_gaps_reports_a_trailer_naming_a_gap_the_ledger_does_not_hold(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.commit('fix(tide): a gap nobody found\n\nFixes-App-Gap: crawl#9')
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('a commit fixes crawl#9, a gap docs/apps/crawl/gaps.json does not hold', r.stderr)

    def test_gaps_keeps_a_merge_older_than_the_reflog_and_a_ledger_no_commit_names(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.write('docs/apps/chat/gaps.json', LEDGER)
        self.repo.commit('fix(moon): the moon on time\n\nFixes-App-Gap: crawl#2')
        moon = self.repo.git('rev-parse', '--short', 'HEAD')
        self.repo.git('reflog', 'expire', '--expire=all', '--all')
        r = self.repo.apps('gaps')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        second = json.loads(self.repo.read('docs/apps/crawl/gaps.json'))[1]
        self.assertEqual(second['fix']['commits'], [moon])
        self.assertEqual(second['fix']['merged'], '2026-12-20T10:05:00-07:00')
        # a ledger no commit names is written back as it was: the en dash and the quotes stay as typed
        self.assertEqual(self.repo.read('docs/apps/chat/gaps.json'), LEDGER)

    def test_help_prints_the_header_and_nothing_after_it(self):
        r = self.repo.apps('--help')
        self.assertEqual(r.returncode, 0)
        self.assertTrue(r.stdout.startswith('bin/metatron-apps — check, revise and update the website'), r.stdout)
        for line in ('bin/metatron-apps revise <slug> <why>', 'Fixes-App-Gap: <slug>#<id>',
                     'DRY_RUN=1 bin/metatron-apps verify'):
            self.assertIn(line, r.stdout)
        self.assertNotIn('set -euo pipefail', r.stdout)


if __name__ == '__main__':
    unittest.main(verbosity=2)
