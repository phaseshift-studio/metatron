#!/usr/bin/env python3
"""bin/test/metatron-apps.py — the test of bin/metatron-apps.

Copies bin/metatron-apps into a throwaway repository with published apps and a stand-in bin/metatron-docker: the
stand-in records its arguments and answers as the console harness does, printing its checks' lines and their count
and exiting as the test says. Needs git, bash and python3; runs no build and touches nothing outside its temporary
directory.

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
CONSOLE = Path(__file__).resolve().parent.parent / 'metatron-console'

# bin/metatron-console's lines that bin/metatron-apps reads, as it prints them
HARNESS = r'''
import json, os, sys

with open(os.environ['APPS_LOG'], 'a') as log:
    log.write(json.dumps(sys.argv[1:]) + '\n')
answer = json.loads(os.environ.get('HARNESS_ANSWER', '{"checks": 7, "failed": 0}'))
if answer.get('checks') is not None:
    print('  12.00  PASS  wait:==>')
    for _ in range(answer.get('elapsed', 2)):
        print('  12.00  PASS  elapsed:t0  12.00s')
    if answer.get('early'):
        print('      !! the vm exited early')
    print("\n===== %d checks, %d failed =====" % (answer['checks'], answer['failed']))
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
        self.nobody = tmp / 'nobody'
        self.nobody.write_text('[init]\n\tdefaultBranch = main\n')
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

    def git(self, *args, at=None, authored=None) -> str:
        env = self.env if at is None else dict(self.env, GIT_AUTHOR_DATE=authored or at, GIT_COMMITTER_DATE=at)
        return subprocess.run(['git', *args], cwd=self.root, env=env, check=True, capture_output=True,
                              text=True).stdout.strip()

    def commit(self, message: str, at=None, authored=None):
        self.git('add', '-A')
        self.git('commit', '-qm', message, at=at, authored=authored)

    def head(self) -> str:
        return self.git('rev-parse', '--short', 'HEAD')

    def write(self, path: str, content: str):
        (self.root / path).parent.mkdir(parents=True, exist_ok=True)
        (self.root / path).write_text(content, encoding='utf-8')

    def read(self, path: str) -> str:
        return (self.root / path).read_text(encoding='utf-8')

    def exists(self, path: str) -> bool:
        return (self.root / path).exists()

    def apps(self, *args, answer=None, dry_run=False, anonymous=False) -> subprocess.CompletedProcess:
        env = dict(self.env)
        if answer is not None:
            env['HARNESS_ANSWER'] = json.dumps(answer)
        if dry_run:
            env['DRY_RUN'] = '1'
        if anonymous:
            env['GIT_CONFIG_GLOBAL'] = str(self.nobody)
        return subprocess.run(['bash', 'bin/metatron-apps', *args], cwd=self.root, env=env, capture_output=True,
                              text=True)

    def booted(self) -> list:
        if not self.log.exists():
            return []
        return [run[run.index('--boot') + 1] for run in map(json.loads, self.log.read_text().splitlines())]

    def verification(self, path: str) -> dict:
        return json.loads(self.read(path))

    def revisions(self, *numbers, source='[== crawl ==]\n'):
        for number in numbers:
            self.write(f'docs/apps/crawl/revision/{number}/crawl.app.mtron', source)


class MetatronAppsTest(unittest.TestCase):

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix='metatron-apps-'))
        self.repo = Repo(self.tmp)

    def tearDown(self):
        shutil.rmtree(self.tmp, ignore_errors=True)

    # ---------------- verify ----------------

    def test_a_pass_writes_the_commit_the_date_and_the_checks_that_can_fail(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 0})
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        # seven checks in the harness's count, two of them ELAPSED steps, which are times and no checks
        self.assertEqual(self.repo.verification('docs/apps/crawl/verified.json'),
                         {'commit': self.repo.head(), 'date': datetime.date.today().isoformat(), 'checks': 5})
        self.assertIn('crawl passed 5 checks', r.stdout)

    def test_the_elapsed_steps_are_counted_from_what_the_harness_ran(self):
        # the harness reads its steps case-blind, split on ; and indented, so the transcript, not the file, counts them
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 0, 'elapsed': 3})
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.verification('docs/apps/crawl/verified.json')['checks'], 4)
        r = self.repo.apps('verify', 'chat', answer={'checks': 2, 'failed': 0, 'elapsed': 2})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('counted no check', r.stderr)
        self.assertFalse(self.repo.exists('docs/apps/chat/verified.json'))

    def test_a_pass_after_the_vm_exited_early_writes_no_verification(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 0, 'early': True})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('the vm exited before its steps were done', r.stderr)
        self.assertFalse(self.repo.exists('docs/apps/crawl/verified.json'))

    def test_the_verification_goes_to_the_last_revision(self):
        self.repo.revisions('1', '2', '10')
        self.repo.commit('three revisions')
        r = self.repo.apps('verify', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertTrue(self.repo.exists('docs/apps/crawl/revision/10/verified.json'),
                        'revisions are numbers, so 10 comes after 2')
        for left in ('docs/apps/crawl/verified.json', 'docs/apps/crawl/revision/2/verified.json'):
            self.assertFalse(self.repo.exists(left), left)

    def test_an_app_its_last_revision_does_not_hold_is_not_verified(self):
        self.repo.revisions('1', '2')
        self.repo.write('docs/apps/crawl/crawl.app.mtron', '[== crawl, changed ==]\n')
        self.repo.commit('a change revise has not kept')
        r = self.repo.apps('verify', 'crawl')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('crawl.app.mtron differs from revision 2: run bin/metatron-apps revise crawl first', r.stderr)
        self.assertEqual(self.repo.booted(), [])
        self.assertFalse(self.repo.exists('docs/apps/crawl/revision/2/verified.json'))

    def test_a_failed_run_writes_no_verification_and_fails(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': 7, 'failed': 2})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertFalse(self.repo.exists('docs/apps/crawl/verified.json'))
        self.assertIn('crawl failed', r.stderr)

    def test_a_pass_without_a_count_writes_no_verification_and_fails(self):
        r = self.repo.apps('verify', 'crawl', answer={'checks': None, 'exit': 0})
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertFalse(self.repo.exists('docs/apps/crawl/verified.json'))
        self.assertIn('counted no check', r.stderr)

    def test_a_change_not_yet_committed_anywhere_in_the_tree_marks_the_verification(self):
        # the run reads the whole tree, the java beside the app included
        self.repo.write('src/Tide.java', 'class Tide { int ebb; }\n')
        self.repo.apps('verify', 'crawl')
        self.assertEqual(self.repo.verification('docs/apps/crawl/verified.json')['commit'],
                         self.repo.head() + '+uncommitted')
        # committed, the tree is clean again, and the verification the first run wrote, not yet committed, is no
        # change to the tree the second run reads
        self.repo.commit('the ebb')
        self.repo.apps('verify', 'crawl')
        self.repo.apps('verify', 'crawl')
        self.assertEqual(self.repo.verification('docs/apps/crawl/verified.json')['commit'], self.repo.head())

    def test_without_a_slug_it_verifies_each_published_app(self):
        r = self.repo.apps('verify')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.booted(), ['docs/apps/crawl/crawl.app.mtron', 'docs/apps/chat/chat.app.mtron'])
        # crawl's new verification is no change to the tree chat's run reads
        for slug in ('crawl', 'chat'):
            self.assertEqual(self.repo.verification(f'docs/apps/{slug}/verified.json')['commit'], self.repo.head(),
                             slug)

    def test_a_revision_named_with_its_number_boots_its_own_file_and_holds_its_verification(self):
        self.repo.revisions('1', '2')
        self.repo.commit('two revisions')
        r = self.repo.apps('verify', 'crawl@1')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.booted(), ['docs/apps/crawl/revision/1/crawl.app.mtron'])
        self.assertEqual(self.repo.verification('docs/apps/crawl/revision/1/verified.json')['checks'], 5)
        self.assertFalse(self.repo.exists('docs/apps/crawl/revision/2/verified.json'))
        self.assertIn('crawl@1 passed 5 checks', r.stdout)

    def test_the_app_and_a_revision_verified_in_one_call_are_both_clean(self):
        self.repo.revisions('1', '2')
        self.repo.commit('two revisions')
        r = self.repo.apps('verify', 'crawl', 'crawl@1')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        for number in ('1', '2'):
            self.assertEqual(self.repo.verification(f'docs/apps/crawl/revision/{number}/verified.json')['commit'],
                             self.repo.head(), number)

    def test_a_revision_that_is_no_number_or_not_there_fails(self):
        for arg in ('crawl@0', 'crawl@', 'crawl@x'):
            r = self.repo.apps('verify', arg)
            self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
            self.assertIn(f'{arg}: a revision is a number from 1', r.stderr)
        r = self.repo.apps('verify', 'crawl@3')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('needs revision/3/crawl.app.mtron and acceptance.steps', r.stderr)
        self.assertEqual(self.repo.booted(), [])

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

    def test_the_stand_in_prints_the_lines_bin_metatron_console_prints(self):
        # verify reads these lines of a real harness run; when they change there, this suite has to change too
        console = CONSOLE.read_text()
        for line in ('"\\n===== %d checks, %d failed =====" % (len(session.results), failed)',
                     'print("  %6.2f  %s  %s%s" % (time.time() - self.start, "PASS" if ok else "FAIL",',
                     'session.check("elapsed:" + (arg or "t0"), True,',
                     'print("      !! the vm exited early", flush=True)'):
            self.assertIn(line, console)

    # ---------------- revise ----------------

    def test_revise_keeps_the_app_as_it_stands_as_the_next_revision(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        r = self.repo.apps('revise', 'crawl', 'the application as the agent built it')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.read('docs/apps/crawl/revision/1/crawl.app.mtron'), '[== crawl ==]\n')
        first = self.repo.verification('docs/apps/crawl/revision/1/revision.json')
        self.assertRegex(first.pop('at'), r'^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d[+-]\d\d:\d\d$')
        self.assertEqual(first, {'by': 'Apps Keeper', 'why': 'the application as the agent built it', 'gaps': []})
        self.repo.write('docs/apps/crawl/crawl.app.mtron', '[== crawl, the workaround gone ==]\n')
        r = self.repo.apps('revise', 'crawl', 'gap 1 is fixed', '--gaps', '1,2', '--by', 'claude-opus-5-5')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.repo.read('docs/apps/crawl/revision/2/crawl.app.mtron'),
                         '[== crawl, the workaround gone ==]\n')
        self.assertIn('"gaps": [1, 2]\n}\n', self.repo.read('docs/apps/crawl/revision/2/revision.json'))
        self.assertEqual(self.repo.verification('docs/apps/crawl/revision/2/revision.json')['by'], 'claude-opus-5-5')
        self.assertIn('crawl: revision 2, gap 1 is fixed', r.stdout)

    def test_revise_refuses_what_it_cannot_keep_and_keeps_nothing(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.apps('revise', 'crawl', 'as built')
        self.repo.write('docs/apps/crawl/crawl.app.mtron', '[== crawl, changed ==]\n')
        for args, refusal in ((('crawl', 'again'), None),
                              (('crawl', 'uses a fix', '--gaps', '3'), 'docs/apps/crawl/gaps.json holds no gap 3'),
                              (('crawl', 'uses a fix', '--gaps'), '--gaps needs a value'),
                              (('crawl', 'uses a fix', '--gaps', '1,,2'), 'gap ids are numbers from 1'),
                              (('crawl', 'uses a fix', '--gap', '1'), 'revise takes --gaps and --by, not --gap'),
                              (('crawl', 'why', 'and more'), "revise takes one slug and one why, not 'and more'"),
                              (('crawl',), 'revise needs a slug and a why'),
                              (('nowhere', 'why'), 'docs/apps/nowhere/nowhere.app.mtron does not exist')):
            if refusal is None:  # the first: the app changed, so this one is kept, and the next run sees it unchanged
                self.assertEqual(self.repo.apps('revise', *args).returncode, 0)
                args, refusal = ('crawl', 'once more'), 'revision 2 already holds docs/apps/crawl/crawl.app.mtron'
            r = self.repo.apps('revise', *args)
            self.assertEqual(r.returncode, 1, f'{args}: {r.stdout}{r.stderr}')
            self.assertIn(refusal, r.stderr, args)
        self.assertFalse(self.repo.exists('docs/apps/crawl/revision/3'))

    def test_revise_with_nobody_to_name_refuses_before_it_writes_a_revision(self):
        r = self.repo.apps('revise', 'crawl', 'as built', anonymous=True)
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('revise needs --by <who>, since git has no user.name', r.stderr)
        self.assertFalse(self.repo.exists('docs/apps/crawl/revision'))
        r = self.repo.apps('revise', 'crawl', 'as built', '--by', 'claude-opus-5-5', anonymous=True)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    # ---------------- gaps ----------------

    def test_gaps_fills_a_fix_from_its_trailers_on_main_and_from_main_reflog(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.commit('the ledger')
        self.repo.git('checkout', '-qb', 'tide')
        self.repo.write('src/Tide.java', 'class Tide { int ebb; }\n')
        # both rebased at 11:31, which gives them that commit time and keeps their author dates
        self.repo.commit('fix(tide): the ebb\n\nFixes-App-Gap: crawl#1\nCo-Authored-By: @dr-stynx',
                         at='2026-12-21T11:31:00-07:00', authored='2026-12-21T10:00:00-07:00')
        ebb = self.repo.head()
        self.repo.write('src/Tide.java', 'class Tide { int ebb, flood; }\n')
        self.repo.commit('fix(tide): the flood\n\nFixes-App-Gap: crawl#1', at='2026-12-21T11:31:00-07:00',
                         authored='2026-12-21T11:30:00-07:00')
        flood = self.repo.head()
        self.repo.write('src/Moon.java', 'class Moon {}\n')
        self.repo.commit('feat(moon): a moon, never merged\n\nFixes-App-Gap: crawl#2')
        self.repo.git('checkout', '-q', 'main')
        self.repo.git('merge', '-q', '--ff-only', flood, at='2026-12-21T12:00:00-07:00')
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        first, second = json.loads(self.repo.read('docs/apps/crawl/gaps.json'))
        # the fix goes before the status, where the ledger keeps it
        self.assertEqual(list(first), ['id', 'title', 'found', 'workaround', 'fix', 'status'])
        # committed is when the first fix commit was made: its author date, which a rebase keeps
        self.assertEqual(first['fix'], {'commits': [ebb, flood], 'committed': '2026-12-21T10:00:00-07:00',
                                        'merged': '2026-12-21T12:00:00-07:00'})
        self.assertEqual(first['status'], 'fixed')
        # the moon's commit never reached main, so its gap keeps what it had
        self.assertEqual(second, json.loads(LEDGER)[1])
        self.assertIn(f'crawl: gap 1 fixed in {ebb} {flood}, merged 2026-12-21T12:00:00-07:00', r.stdout)

    def test_gaps_reads_a_trailer_in_any_case_and_folded(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.commit('fix(tide): the neap\n\nfixes-app-gap: crawl#1,\n  crawl#2')
        neap = self.repo.head()
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        first, second = json.loads(self.repo.read('docs/apps/crawl/gaps.json'))
        self.assertEqual(first['fix']['commits'], [neap])
        self.assertEqual(second['fix']['commits'], ['0123abc', '4567def', neap])

    def test_gaps_reports_a_trailer_naming_a_gap_the_ledger_does_not_hold(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.commit('fix(tide): a gap nobody found\n\nFixes-App-Gap: crawl#9')
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
        self.assertIn('a commit fixes crawl#9, a gap docs/apps/crawl/gaps.json does not hold', r.stderr)

    def test_gaps_adds_a_later_fix_commit_and_drops_the_merge_time_that_dated_an_earlier_one(self):
        self.repo.write('docs/apps/crawl/gaps.json', LEDGER)
        self.repo.write('docs/apps/chat/gaps.json', LEDGER)
        self.repo.commit('fix(moon): the moon on time\n\nFixes-App-Gap: crawl#2')
        moon = self.repo.head()
        # a clone's reflog: its one entry already holds every commit, so it dates none of them
        self.repo.git('reflog', 'expire', '--expire=all', '--all')
        self.repo.write('src/Tide.java', 'class Tide { int slack; }\n')
        self.repo.commit('chore: slack water')
        r = self.repo.apps('gaps')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        second = json.loads(self.repo.read('docs/apps/crawl/gaps.json'))[1]
        # the recorded commits stay first and the merge time they had no longer dates the last one
        self.assertEqual(second['fix'], {'commits': ['0123abc', '4567def', moon],
                                         'committed': '2026-12-20T10:00:00-07:00'})
        self.assertEqual(second['status'], 'fixed')
        # a ledger no commit names is written back as it was: the en dash and the quotes stay as typed
        self.assertEqual(self.repo.read('docs/apps/chat/gaps.json'), LEDGER)

    def test_gaps_keeps_a_merge_time_the_reflog_cannot_date_while_its_commit_is_still_the_last(self):
        self.repo.write('src/Tide.java', 'class Tide { int ebb; }\n')
        self.repo.commit('fix(tide): the ebb\n\nFixes-App-Gap: crawl#1', at='2026-12-21T10:00:00-07:00')
        ebb = self.repo.head()
        ledger = json.loads(LEDGER)
        ledger[0] = {key: item for key, item in ledger[0].items() if key != 'status'} | {
            'fix': {'commits': [ebb], 'committed': '2026-12-21T10:00:00-07:00', 'merged': '2026-12-21T12:00:00-07:00'},
            'status': 'fixed'}
        self.repo.write('docs/apps/crawl/gaps.json', json.dumps(ledger))
        self.repo.commit('the ledger')
        # the reflog's one entry holds the fix, but main held it before the reflog began
        self.repo.git('reflog', 'expire', '--expire=all', '--all')
        self.repo.write('src/Tide.java', 'class Tide { int slack; }\n')
        self.repo.commit('chore: slack water')
        r = self.repo.apps('gaps', 'crawl')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(json.loads(self.repo.read('docs/apps/crawl/gaps.json'))[0]['fix']['merged'],
                         '2026-12-21T12:00:00-07:00')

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
