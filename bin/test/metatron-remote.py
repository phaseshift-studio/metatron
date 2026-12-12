#!/usr/bin/env python3
"""bin/test/metatron-remote.py — the test of bin/metatron-remote's sync-back.

Loads the script's sync_back function, and nothing else of the script (which would pick a builder and dial it), and
runs it between two throwaway trees: the remote checkout a build has written, and the local checkout it syncs back
into. rsync copies between local directories as it does from host:path, so no builder is needed. Needs bash, rsync and
python3; touches nothing outside its temporary directory.

    python3 bin/test/metatron-remote.py
"""
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / 'metatron-remote'
LOAD = 'source <(sed -n "/^sync_back() {/,/^}/p" "$0") && sync_back "$1" "$2"'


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


if __name__ == '__main__':
    unittest.main(verbosity=2)
