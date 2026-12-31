#!/usr/bin/env python3
"""bin/test/metatron-remote.py — the test of bin/metatron-remote's status, sync-back and build
password gate (bin/lib/build_password.sh).

Status checks use stand-ins for ssh, docker and pgrep. The sync-back suite loads sync_back and
runs it between two throwaway trees: the remote checkout a build has written, and the local checkout it syncs back
into. rsync copies between local directories as it does from host:path, so no builder is needed. Needs bash, rsync and
python3; touches nothing outside its temporary directory.

    python3 bin/test/metatron-remote.py
"""
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
SCRIPT = Path(__file__).resolve().parent.parent / 'metatron-remote'
DOCKER = Path(__file__).resolve().parent.parent / 'metatron-docker'
PASSWORD_LIB = Path(__file__).resolve().parent.parent / 'lib' / 'build_password.sh'
LOAD = 'source <(sed -n "/^sync_back() {/,/^}/p" "$0") && sync_back "$1" "$2"'
GATE_ENV = ('METATRON_BUILD_PASSWORD', 'METATRON_BUILD_PASSWORD_SHA256', 'METATRON_BUILD_PASSWORD_FILE',
            'METATRON_REMOTE_ACTIVE')


def clean_env(**overrides):
    """The parent environment without the password/gate variables, plus overrides."""
    env = {k: v for k, v in os.environ.items() if k not in GATE_ENV}
    env.update(overrides)
    return env


class Trees:
    """The remote checkout a build has written, and the local checkout it syncs back into."""

    def __init__(self, tmp: Path):
        self.remote = tmp / 'remote'
        self.local = tmp / 'local'
        self.remote.mkdir()
        self.local.mkdir()

    @staticmethod
    def write(root: Path, *paths: str) -> None:
        """Writes each path under `root`, its text naming the tree (so the two sides differ in size, which rsync's
        quick check compares)."""
        for path in paths:
            (root / path).parent.mkdir(parents=True, exist_ok=True)
            (root / path).write_text(root.name)

    def sync_back(self) -> None:
        subprocess.run(['bash', '-c', LOAD, str(SCRIPT), str(self.remote), str(self.local)],
                       capture_output=True, text=True, timeout=60, check=True)

    def local_files(self) -> dict[str, str]:
        return {str(p.relative_to(self.local)): p.read_text() for p in sorted(self.local.rglob('*')) if p.is_file()}


class StatusTest(unittest.TestCase):
    def test_status_rows_and_text_share_one_format(self):
        with tempfile.TemporaryDirectory() as root:
            base = Path(root)
            (base / 'bin/lib').mkdir(parents=True)
            script = base / 'bin/metatron-remote'
            shutil.copy(SCRIPT, script)
            shutil.copy(SCRIPT.parent / 'lib/build_status.py', base / 'bin/lib')
            for name, body in {
                'ssh': r"""case "$*" in
                    *offline*) exit 1 ;;
                    *"docker logs"*) echo 'Compiling 7 source files' ;;
                    *) case "$(cat)" in
                        *loadavg*) case "$*" in
                            *full*) printf '2\n4\n0\n1\nlocalhost\n1\n0\n' ;;
                            *) printf '1\n8\n1\n1\nlocalhost\n1\n40\n' ;;
                        esac ;;
                        *"docker ps"*) printf 'metatron-build-2\tUp 2 seconds\tdsh\tremote build\n' ;;
                        *free*) printf '3\t25\n' ;;
                    esac ;;
                esac""",
                'docker': """case "$1" in
                    ps) printf 'metatron-build-1\\tUp 1 minute\\tcodex\\tcompile "test"\\n' ;;
                    logs) echo 'Tests run: 1' ;;
                esac""",
                'pgrep': 'echo "42 mvn clean install"',
            }.items():
                tool = base / name
                tool.write_text('#!/bin/sh\n' + body + '\n')
                tool.chmod(0o755)
            log = base / 'builds'
            log.write_text('2026-01-01T12:00:00Z\toffline\tbuild test\t1\t8s\tcodex\tbad "case"\n'
                           '2026-01-01T12:01:00Z\toffline\tbuild docs\t0\t4s\tdsh\tdocs\n')
            with log.open('a') as stream:
                stream.write('2026-01-01T12:01:30Z\tretired\tbuild docs\t0\t3s\t\tmanual docs\n')
                stream.write('2026-01-01T12:02:00Z\toffline\tbuild\ttest\t1\t5s\tdsh\tbad task\n')
                stream.write('2026-01-01T12:03:00Z\toffline\tpartial')
            env = clean_env(HOME=root, METATRON_REMOTE_ENV='', METATRON_MIN_FREE_GB='3',
                            PATH=str(base) + ':' + os.environ['PATH'], XDG_CONFIG_HOME=root,
                            METATRON_BUILD_LOG=str(log), METATRON_BUILD_HOSTS='offline,full,worker',
                            METATRON_LOCAL_LABEL='here', METATRON_MAX_REMOTE_BUILDS='4',
                            METATRON_BUILD_LOCAL='0', CLICOLOR_FORCE='0')
            def status(*args):
                return subprocess.check_output([script, 'status', *args], env=env, text=True)
            data = json.loads(status('--json'))
            self.assertEqual('unavailable', data['full']['machine']['state'])
            self.assertIn('0 GB free', data['full']['machine']['reason'])
            self.assertEqual('compiling', data['worker']['build1']['phase'])
            self.assertEqual('remote build', data['worker']['build1']['desc'])
            self.assertEqual(25, data['worker']['machine']['percent'])
            local = data['here']
            remote = data['offline']
            self.assertEqual('unreachable', remote['machine']['state'])
            self.assertNotIn('building', remote['machine'])
            self.assertEqual(1, local['machine']['building'])
            self.assertEqual(local['machine']['pressure'], int(local['machine']['line'].split()[-1]))
            self.assertEqual('testing', local['build1']['phase'])
            self.assertEqual('compile "test"', local['build1']['desc'])
            self.assertEqual('42 mvn clean install', local['mvn1']['process'])
            self.assertEqual(4, local['cap']['max'])
            self.assertEqual('disabled', local['local']['state'])
            self.assertEqual(0, remote['recent1']['exit'])
            self.assertEqual(1, remote['recent2']['exit'])
            self.assertEqual('bad "case"', remote['recent2']['desc'])
            self.assertEqual(3, local['total']['finished'])
            self.assertNotIn('machine', data['retired'])
            self.assertEqual('-', data['retired']['recent1']['harness'])
            self.assertEqual('manual docs', data['retired']['recent1']['desc'])
            text = status()
            for row in (local['build1'], local['cap'], local['total'], remote['machine']):
                self.assertIn(row['line'], text)

            for command in ('docker', 'pgrep'):
                (base / command).write_text('#!/bin/sh\nexit 0\n')
            env['METATRON_BUILD_HOSTS'] = 'offline'
            log.unlink()
            idle = json.loads(status('--json'))['here']
            self.assertIn('no build running', idle['idle']['line'])
            self.assertNotIn('total', idle)


class SyncBackTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='metatron-remote-test-')
        self.trees = Trees(Path(self.tmp.name))

    def tearDown(self):
        self.tmp.cleanup()

    def test_the_compiler_outputs_mirror_the_remote_build(self):
        # the compiler.process move: the remote compiled the classes' new home, the local tree still holds the old
        t = self.trees
        t.write(t.remote, '.docker-target/classes/compiler/process/Selector.class',
                '.docker-target/test-classes/compiler/CompilerTest.class',
                '.docker-target/maven-status/compile/createdFiles.lst')
        t.write(t.local, '.docker-target/classes/compiler/Selector.class',
                '.docker-target/classes/compiler/process/Selector.class',
                '.docker-target/test-classes/compiler/RetiredTest.class',
                '.docker-target/maven-status/compile/inputFiles.lst')
        t.sync_back()
        self.assertEqual({'.docker-target/classes/compiler/process/Selector.class': 'remote',
                          '.docker-target/maven-status/compile/createdFiles.lst': 'remote',
                          '.docker-target/test-classes/compiler/CompilerTest.class': 'remote'}, t.local_files())

    def test_everything_else_merges(self):
        # an agent's files in .docker-target, and target/ (the host build's: docker builds only copy the jar there)
        t = self.trees
        t.write(t.remote, '.docker-target/surefire-reports/TEST-x.xml', 'target/metatron.jar')
        t.write(t.local, '.docker-target/commit-msg.txt', '.docker-target/doc-probe/out.md', 'target/classes/Ide.class')
        t.sync_back()
        self.assertEqual({'.docker-target/commit-msg.txt': 'local',
                          '.docker-target/doc-probe/out.md': 'local',
                          '.docker-target/surefire-reports/TEST-x.xml': 'remote',
                          'target/classes/Ide.class': 'local',
                          'target/metatron.jar': 'remote'}, t.local_files())

    def test_an_output_the_remote_lacks_is_left_alone(self):
        # a build that stopped before testCompile wrote no test-classes, so the local ones stay
        t = self.trees
        t.write(t.remote, '.docker-target/classes/A.class')
        t.write(t.local, '.docker-target/classes/B.class', '.docker-target/test-classes/ATest.class')
        t.sync_back()
        self.assertEqual({'.docker-target/classes/A.class': 'remote',
                          '.docker-target/test-classes/ATest.class': 'local'}, t.local_files())

    def test_a_missing_output_does_not_stop_the_others_mirroring(self):
        # a missing source is an error to rsync (code 23), and classes is the first output named
        t = self.trees
        t.write(t.remote, '.docker-target/test-classes/BTest.class')
        t.write(t.local, '.docker-target/classes/A.class', '.docker-target/test-classes/RetiredTest.class')
        t.sync_back()
        self.assertEqual({'.docker-target/classes/A.class': 'local',
                          '.docker-target/test-classes/BTest.class': 'remote'}, t.local_files())

    def test_a_remote_without_a_build_target_changes_nothing(self):
        t = self.trees
        t.write(t.local, '.docker-target/classes/A.class', 'target/classes/Ide.class')
        t.sync_back()
        self.assertEqual({'.docker-target/classes/A.class': 'local',
                          'target/classes/Ide.class': 'local'}, t.local_files())

    def test_a_checkout_without_a_build_target_receives_the_remote_one(self):
        t = self.trees
        t.write(t.remote, '.docker-target/classes/A.class', '.docker-target/surefire-reports/TEST-a.xml')
        t.sync_back()
        self.assertEqual({'.docker-target/classes/A.class': 'remote',
                          '.docker-target/surefire-reports/TEST-a.xml': 'remote'}, t.local_files())


class BuildPasswordTest(unittest.TestCase):
    """bin/lib/build_password.sh: the gate opens on the matching METATRON_BUILD_PASSWORD and only on it. Every test
    hashes a password it picks itself, so no real password appears in the tree."""

    TEST_PASSWORD = 'a test password'
    TEST_SHA = hashlib.sha256(TEST_PASSWORD.encode()).hexdigest()

    def check(self, password, env):
        env = dict(env)
        if password is not None:
            env['METATRON_BUILD_PASSWORD'] = password
        r = subprocess.run(['/bin/bash', '-c', '. "$1" && build_password_ok', '_', str(PASSWORD_LIB)],
                           env=env, capture_output=True, text=True, timeout=30)
        return r.returncode

    def test_the_matching_password_unlocks_the_gate(self):
        env = clean_env(METATRON_BUILD_PASSWORD_SHA256=self.TEST_SHA)
        self.assertEqual(self.check(self.TEST_PASSWORD, env), 0)

    def test_another_password_or_none_keeps_it_locked(self):
        env = clean_env(METATRON_BUILD_PASSWORD_SHA256=self.TEST_SHA)
        for password in (None, '', 'a test passwor', 'a test password ', 'wrong'):
            self.assertEqual(self.check(password, env), 1, password)

    def test_the_hash_is_read_from_the_machine_local_file(self):
        with tempfile.TemporaryDirectory(prefix='metatron-password-test-') as d:
            sha_file = Path(d) / 'build-password.sha256'
            sha_file.write_text(self.TEST_SHA + '\n')
            env = clean_env(METATRON_BUILD_PASSWORD_FILE=str(sha_file))
            self.assertEqual(self.check(self.TEST_PASSWORD, env), 0)

    def test_without_a_configured_hash_the_gate_stays_closed(self):
        # HOME points at an empty directory: neither an env hash nor the machine-local file exists
        with tempfile.TemporaryDirectory(prefix='metatron-home-') as home:
            env = clean_env(HOME=home)
            for password in (None, self.TEST_PASSWORD):
                self.assertEqual(self.check(password, env), 1, password)

    def test_every_hash_backend_matches(self):
        # sha256sum, shasum and openssl each get a PATH with only that tool (and awk)
        awk = shutil.which('awk')
        self.assertIsNotNone(awk, 'awk is needed by build_password_ok')
        for tool in ('sha256sum', 'shasum', 'openssl'):
            src = shutil.which(tool)
            self.assertIsNotNone(src, f'{tool} is needed to exercise its hash path')
            with tempfile.TemporaryDirectory(prefix=f'metatron-{tool}-') as d:
                (Path(d) / tool).symlink_to(src)
                (Path(d) / 'awk').symlink_to(awk)
                env = clean_env(METATRON_BUILD_PASSWORD_SHA256=self.TEST_SHA, PATH=d)
                self.assertEqual(self.check(self.TEST_PASSWORD, env), 0, tool)

    def test_the_library_carries_no_hash(self):
        # the expected hash is machine-local: the tracked library holds no SHA-256 literal
        text = PASSWORD_LIB.read_text()
        self.assertNotRegex(text, r'\b[0-9a-f]{64}\b')
        self.assertIn('METATRON_BUILD_PASSWORD_FILE', text)


class BuildGateTest(unittest.TestCase):
    """local_usable (bin/metatron-remote) and the build gate in bin/metatron-docker admit root, or a caller with the
    build password. With a hash the test chooses, the password opens both gates and nothing opens them without it."""

    TEST_PASSWORD = 'a gate password'
    TEST_SHA = hashlib.sha256(TEST_PASSWORD.encode()).hexdigest()

    def local_usable(self, password, root=False):
        env = clean_env(METATRON_BUILD_PASSWORD_SHA256=self.TEST_SHA)
        if password is not None:
            env['METATRON_BUILD_PASSWORD'] = password
        code = '. "$1" && IS_ROOT=$2 && source <(sed -n "/^local_usable() {/,/^}/p" "$3") && local_usable'
        r = subprocess.run(['/bin/bash', '-c', code, '_', str(PASSWORD_LIB), '1' if root else '0', str(SCRIPT)],
                           env=env, capture_output=True, text=True, timeout=30)
        return r.returncode

    def test_the_password_opens_local_usable(self):
        self.assertEqual(self.local_usable(self.TEST_PASSWORD), 0)

    def test_without_the_password_local_usable_stays_closed_for_a_non_root_caller(self):
        for password in (None, 'wrong'):
            self.assertEqual(self.local_usable(password), 1, password)

    def test_root_keeps_local_usable_without_the_password(self):
        self.assertEqual(self.local_usable(None, root=True), 0)

    def docker_gate(self, password):
        env = clean_env(METATRON_BUILD_PASSWORD_SHA256=self.TEST_SHA, METATRON_BUILD_REMOTE='0', DRY_RUN='1')
        if password is not None:
            env['METATRON_BUILD_PASSWORD'] = password
        return subprocess.run([str(DOCKER), '--harness', 'dsh', '--desc', 'gate test', 'build', 'test',
                               '-Dtest=GateTest'], cwd=str(REPO_ROOT), env=env, capture_output=True, text=True,
                              timeout=120)

    def test_the_password_passes_the_build_gate(self):
        r = self.docker_gate(self.TEST_PASSWORD)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertNotIn('locked for builds', r.stderr)

    def test_without_the_password_the_build_gate_refuses(self):
        for password in (None, 'wrong'):
            r = self.docker_gate(password)
            self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
            self.assertIn('locked for builds', r.stderr)


if __name__ == '__main__':
    unittest.main()
