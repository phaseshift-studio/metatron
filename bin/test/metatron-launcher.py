#!/usr/bin/env python3
"""bin/test/metatron-launcher.py — the test of bin/metatron's dev-classpath launch loop.

Runs bin/metatron itself in a throwaway checkout with a stub `java` (no maven is reached):
target/classes exists, the classpath cache is fresh and the compile stamp is newer than the
sources, so the launcher reaches its launch step without compiling. The stub java records its
argv and prints a marker; the tests assert the launcher launched the dev classpath and did not
exit silently on its classpath-cache read.

    python3 bin/test/metatron-launcher.py
"""
import hashlib
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
CANARY = 'target/classes/studio/phaseshift/metatron/isa/m/type/Uri$Helper.class'


class LauncherTest(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix='metatron-launcher-test-'))
        self.addCleanup(shutil.rmtree, self.tmp, True)
        # the launcher's own files
        (self.tmp / 'bin' / 'lib').mkdir(parents=True)
        (self.tmp / 'bin' / 'metatron').write_text((REPO_ROOT / 'bin' / 'metatron').read_text())
        (self.tmp / 'bin' / 'lib' / 'utility.sh').write_text((REPO_ROOT / 'bin' / 'lib' / 'utility.sh').read_text())
        # a repo layout the launcher accepts: pom hash, fresh classpath cache, compiled classes
        (self.tmp / 'pom.xml').write_text('<project/>\n')
        pom_hash = hashlib.sha256((self.tmp / 'pom.xml').read_bytes()).hexdigest()
        (self.tmp / '.mtron-classpath.sha256').write_text(pom_hash)
        (self.tmp / 'lib').mkdir()
        # the cache is longer than a pipe buffer: read through an early-exit pipe reader under
        # pipefail, the writer gets SIGPIPE and the launcher exits 141 with no output
        # relative entries, so the whole classpath stays short enough for an exec argument
        # (128 KiB) while the cache is longer than a pipe buffer (64 KiB)
        entries = ['lib'] + [f'dep-{i:05d}.jar' for i in range(6000)]
        (self.tmp / '.mtron-classpath').write_text(':'.join(entries))
        (self.tmp / CANARY).parent.mkdir(parents=True)
        (self.tmp / CANARY).write_text('canary')
        source = self.tmp / 'src' / 'main' / 'java' / 'A.java'
        source.parent.mkdir(parents=True)
        source.write_text('class A {}')
        os.utime(source, (1000, 1000))
        stamp = self.tmp / 'target' / '.metatron-compiled'
        stamp.write_text('')
        os.utime(stamp, (2000, 2000))
        # stub java: answers -version and records the launch arguments
        self.javalog = self.tmp / 'java.log'
        fakebin = self.tmp / 'fakebin'
        fakebin.mkdir()
        java = fakebin / 'java'
        java.write_text('#!/bin/sh\n'
                        'if [ "${1-}" = "-version" ]; then echo \'openjdk version "25.0.1" 2025-01-21\' >&2; exit 0; fi\n'
                        f'printf \'%s\\n\' "$@" > "{self.javalog}"\n'
                        'echo FAKE-BOOTLOADER\n'
                        'exit 0\n')
        java.chmod(0o755)
        self.env = {'PATH': f'{fakebin}:/usr/bin:/bin', 'HOME': str(self.tmp)}
        self.script = str(self.tmp / 'bin' / 'metatron')

    def launch(self):
        return subprocess.run(['bash', self.script, '-b', 'boot/x.mtron'], cwd=self.tmp, env=self.env,
                              capture_output=True, text=True, timeout=60)

    def launch_args(self):
        return self.javalog.read_text().splitlines()

    def test_a_fresh_classpath_cache_launches_the_dev_classpath(self):
        # the cache is 6000 entries long: reading it through an early-exit pipe reader under
        # pipefail exits the launcher 141 with no output; the reader must read the file itself
        r = self.launch()
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn('FAKE-BOOTLOADER', r.stdout)
        argv = self.launch_args()
        self.assertIn('-cp', argv)
        self.assertNotIn('-jar', argv)

    def test_a_file_under_src_newer_than_the_uber_jar_runs_the_dev_classpath(self):
        # the jar holds the resources and the .mtron instruction sets too: a src file newer than
        # the jar makes the jar stale even when every .java is older
        jar = self.tmp / 'target' / 'metatron-0.1-SNAPSHOT-jar-with-dependencies.jar'
        jar.write_text('jar')
        os.utime(jar, (3000, 3000))
        resource = self.tmp / 'src' / 'main' / 'resources' / 'x.txt'
        resource.parent.mkdir(parents=True)
        resource.write_text('x')
        os.utime(resource, (4000, 4000))
        r = self.launch()
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        argv = self.launch_args()
        self.assertIn('-cp', argv)
        self.assertNotIn('-jar', argv)

    def test_a_jar_newer_than_all_of_src_launches_the_uber_jar(self):
        jar = self.tmp / 'target' / 'metatron-0.1-SNAPSHOT-jar-with-dependencies.jar'
        jar.parent.mkdir(parents=True, exist_ok=True)
        jar.write_text('jar')
        os.utime(jar, (6000, 6000))
        r = self.launch()
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        argv = self.launch_args()
        self.assertIn('-jar', argv)
        self.assertNotIn('-cp', argv)

    def test_a_stale_classpath_cache_is_not_launched(self):
        # the first cache entry is gone: the launcher must re-resolve (mvnw) instead of
        # launching a classpath that resolves to nothing. There is no mvnw here, so it must
        # fail loudly rather than exit silently
        (self.tmp / '.mtron-classpath').write_text(':'.join(str(self.tmp / f'dep-{i:05d}.jar') for i in range(5)))
        r = self.launch()
        self.assertNotEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertNotIn('FAKE-BOOTLOADER', r.stdout)


if __name__ == '__main__':
    unittest.main(verbosity=2)
