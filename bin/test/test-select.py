#!/usr/bin/env python3
"""bin/test/test-select.py — the test of bin/test/test-select.

Two parts. A throwaway repository whose src/test holds every shape of user the selector must find (or must not:
longer identifiers, a file name inside a longer one, a base class or a helper that names the change only in a
comment, a class whose only annotation is no test annotation, a class or interface with tests named after an @ in
a string, a scratch probe under src/test/java/.probe), and a dispatcher whose body, and only its body, hands its
callers a class they never name. And rows on this repository's own tree: the incidents the selector answers
(PeerCluster reaches MariaDBMultiServerSingleSpaceTest through an abstract base; mParser.m_furi is called by
fURITest; fsSpace is mounted by llmInstSetTest, sysInstSetTest and ObjZipSerializerTest; fsBinaryReadTest writes
through ObjHTMLSerializer by naming only MIME), the classes whose tests carry a composed annotation, and the
test-class rule over every class it could misjudge. Needs git and python3.

    python3 bin/test/test-select.py
"""
import os
import re
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path

BIN = Path(__file__).resolve().parent.parent
REPO = BIN.parent
SCRIPT = BIN / 'test' / 'test-select'
NO_USERS = 3  # its exit when no test class uses the change: bin/verify passes on it, and no failure exits it
sys.path.insert(0, str(BIN))
from lib.java_lexer import lex  # noqa: E402
from lib.test_runs import MOST_CLASSES  # noqa: E402

TEST_JAVA = 'src/test/java/org/harbor/'
HARBOR = {
    'src/main/java/org/harbor/Beacon.java':
        'package org.harbor;\npublic class Beacon { public static int flash(int n) { return n; } }\n',
    'src/main/java/org/harbor/tideSpace.java': 'package org.harbor;\npublic class tideSpace { }\n',
    'src/main/java/org/harbor/Bell.java':
        'package org.harbor;\npublic class Bell { static Bell single() { return null; } }\n',
    # the dispatcher DISPATCHERS names: its callers reach Bell without naming it. Foghorn is in another method, Siren
    # in a literal (whose braces must not end the body) and Horn in a comment: none of them is dispatched
    'src/main/java/org/harbor/MIME.java': textwrap.dedent('''\
        package org.harbor;
        public class MIME {
            public Object serializer() {
                final String brace = "} Siren {";  // a Horn sounds here
                return brace.isEmpty() ? null : Bell.single();
            }

            public Object fallback() { return Foghorn.single(); }
        }
        '''),
    'src/main/mtron/harbor/harbor.mtron': 'sound -> |sound?int<=int(){_.plus(1)};\ninst?int<=int(){_.mult(2)}@chime;\n'
                                          '[knots => |inst?int<=int(){_.mult(3)}];\nfathom?int<=int(){_.mult(6)};\n',
    'src/test/resources/harbor/chart.csv': 'Beacon(1) % 1\n',
    'src/test/resources/scratch/EchoTest.java': 'class EchoTest { Beacon b; @Test void t() {} }',  # data, not a class
    'boot/harbor.boot.mtron':
        '[-- boot/harbor.boot.mtron: the harbor --]\ntidespace::[pattern=>tide:#]@~/memory/space/tide;\n',
    'docs/beacon.md': '# the beacon\n',
    # users the selector must find
    TEST_JAVA + 'RowTest.java':
        'class RowTest { @ParameterizedTest @CsvSource(delimiter = \'%\', value = {"Beacon(3) % 3"}) void t() {} }',
    TEST_JAVA + 'QuoteTest.java': 'class QuoteTest { String row = "x.as(\'Beacon\')"; @Test void t() {} }',
    TEST_JAVA + 'PercentTest.java': 'class PercentTest { String row = "%Beacon%"; @Test void t() {} }',
    TEST_JAVA + 'MemberTest.java': 'class MemberTest { int x = org.harbor.Beacon.flash(1); @Test void t() {} }',
    TEST_JAVA + 'DriftTest.java':
        'class DriftTest {\n    // the drift follows Beacon\'s light\n    @Test void t() {}\n}',
    TEST_JAVA + 'TestLamp.java': 'class TestLamp { Beacon b; @Test void t() {} }',  # surefire's other test names
    TEST_JAVA + 'MastTests.java': 'class MastTests { Beacon b; @RepeatedTest(2) void t() {} }',
    TEST_JAVA + 'RiggingTestCase.java': 'class RiggingTestCase { Beacon b; @TestFactory Object t() { return null; } }',
    # the gate, and a dock: Crane has more users than test-select's AREA_LIMIT, and the dock's own tests name none of it
    TEST_JAVA + 'mInstSetTest.java': 'class mInstSetTest { @Test void t() {} }',
    'src/main/java/org/harbor/dock/Crane.java': 'package org.harbor.dock;\npublic class Crane { int lift() { return 1; } }\n',
    'src/test/java/org/harbor/dock/DockTest.java': 'package org.harbor.dock;\nclass DockTest { @Test void t() {} }\n',
    'src/test/java/org/harbor/dock/QuayTest.java': 'package org.harbor.dock;\nclass QuayTest { @Test void t() {} }\n',
    **{TEST_JAVA + f'Hoist{k:02d}Test.java': f'class Hoist{k:02d}Test {{ Crane crane; @Test void t() {{}} }}'
       for k in range(11)},
    TEST_JAVA + 'CraneTest.java': 'class CraneTest { Crane crane; @Test void t() {} }',  # its own test, outside the dock
    # a package with no test of its own, below the dock: its wide class's area is the dock's
    'src/main/java/org/harbor/dock/rigging/Winch.java':
        'package org.harbor.dock.rigging;\npublic class Winch { int haul() { return 1; } }\n',
    **{TEST_JAVA + f'Haul{k:02d}Test.java': f'class Haul{k:02d}Test {{ Winch winch; @Test void t() {{}} }}'
       for k in range(11)},
    TEST_JAVA + 'KeelTest.java': 'public class KeelTest { Beacon b; @Test void t() {} }',
    TEST_JAVA + 'Squall.java': '@TestTemplate\npublic @interface Squall { }',  # a composed test annotation
    TEST_JAVA + 'Gust.java': '@Squall\npublic @interface Gust { }',  # composed from a composed one
    TEST_JAVA + 'GaleTest.java': 'class GaleTest { Beacon b; @Squall void t() {} }',
    TEST_JAVA + 'GustTest.java': 'class GustTest { Beacon b; @Gust void t() {} }',
    TEST_JAVA + 'DeepKeelTest.java': 'public class DeepKeelTest extends KeelTest { }',
    TEST_JAVA + 'AbstractHarborTest.java': textwrap.dedent('''\
        /** the harbor's base: every test below runs with a beacon */
        public abstract class AbstractHarborTest<T extends Comparable<T>> {
            protected final Beacon beacon = new Beacon();

            @Test
            void moors() {}
        }'''),
    TEST_JAVA + 'PierTest.java': 'public class PierTest extends AbstractHarborTest<String> { }',
    TEST_JAVA + 'AbstractDeepHarborTest.java':
        'public abstract class AbstractDeepHarborTest<T extends Comparable<T>> extends AbstractHarborTest<T> { }',
    TEST_JAVA + 'TrenchTest.java':
        'public final class TrenchTest extends org.harbor.AbstractDeepHarborTest<Integer> { }',
    TEST_JAVA + 'HarborCheck.java': 'public class HarborCheck extends AbstractHarborTest<String> { }',
    TEST_JAVA + 'HarborCheckTest.java': 'public class HarborCheckTest extends HarborCheck { }',
    TEST_JAVA + 'Mooring.java': 'public interface Mooring { @Test default void tie() { Beacon.flash(2); } }',
    TEST_JAVA + 'BollardTest.java': 'public class BollardTest implements java.io.Serializable, Mooring { }',
    TEST_JAVA + 'Lantern.java': 'final class Lantern { int lit() { return Beacon.flash(3); } }',
    TEST_JAVA + 'LanternTest.java': 'class LanternTest { Lantern lantern; @Test void t() {} }',
    TEST_JAVA + 'Wick.java': 'final class Wick { Lantern lantern; }',
    TEST_JAVA + 'WickTest.java': 'class WickTest { Wick wick; @Test void t() {} }',
    TEST_JAVA + 'Logbook.java': 'public @interface Logbook { Class<?> value() default Beacon.class; }',
    TEST_JAVA + 'CaptainTest.java': '@Logbook\nclass CaptainTest { @Test void t() {} }',
    TEST_JAVA + 'ChartTest.java': 'class ChartTest { String data = "harbor/chart.csv"; @Test void t() {} }',
    TEST_JAVA + 'ScratchTest.java': 'class ScratchTest { String data = "scratch/EchoTest.java"; @Test void t() {} }',
    TEST_JAVA + 'HarborBootTest.java':
        'class HarborBootTest { String boot = "boot/harbor.boot.mtron"; @Test void t() {} }',
    TEST_JAVA + 'TideSpaceTest.java': 'class TideSpaceTest { Object space = tideSpace.of(); @Test void t() {} }',
    TEST_JAVA + 'TideStringTest.java':
        'class TideStringTest { String row = "tidespace::[pattern=>tide:#]"; @Test void t() {} }',
    TEST_JAVA + 'SoundTest.java': 'class SoundTest { String row = "3.sound() % 4"; @Test void t() {} }',
    TEST_JAVA + 'ChimeTest.java': 'class ChimeTest { String row = "chime(2) % 4"; @Test void t() {} }',
    TEST_JAVA + 'KnotsTest.java': 'class KnotsTest { String row = "2.knots() % 6"; @Test void t() {} }',
    TEST_JAVA + 'FathomTest.java': 'class FathomTest { String row = "fathom(1) % 6"; @Test void t() {} }',
    TEST_JAVA + 'HarborMtronTest.java':
        'class HarborMtronTest { String file = "harbor/harbor.mtron"; @Test void t() {} }',
    TEST_JAVA + 'KelpTest.java': 'class KelpTest { Kelp kelp; @Test void t() {} }',
    TEST_JAVA + 'SignalTest.java': 'class SignalTest { Object o = new MIME().serializer(); @Test void t() {} }',
    # names the selector must not take for users
    # a scratch probe: gitignored, yet rsynced, compiled and named like a test (observation 0086)
    'src/test/java/.probe/BeaconProbeTest.java': 'class BeaconProbeTest { Beacon b; @Test void probe() {} }',
    TEST_JAVA + 'LongerNameTest.java':
        'class LongerNameTest { BeaconLight a; Object myBeacon, Beacon_2, $Beacon; @Test void t() {} }',
    TEST_JAVA + 'FlagsTest.java': 'class FlagsTest { Beacon b; @TestReport void notATest() {} }',  # no test method
    # a class or an interface named after an @ is no annotation: only an annotation type makes a test annotation
    TEST_JAVA + 'LogTest.java': 'class LogTest { Beacon b; String vids = "1@KeelTest 2@Mooring"; void entry() {} }',
    TEST_JAVA + 'TestReport.java':  # an annotation that carries no test annotation: FlagsTest stays no test
        '@Retention(RetentionPolicy.RUNTIME)\npublic @interface TestReport { }',
    TEST_JAVA + 'AbstractCommentedTest.java': '/** unlike {@link Beacon}, nothing here shines */\n'
                                              'public abstract class AbstractCommentedTest { }',
    TEST_JAVA + 'QuietTest.java': 'public class QuietTest extends AbstractCommentedTest { @Test void t() {} }',
    TEST_JAVA + 'Gangway.java': '/** a gangway, lit like {@link Beacon} */\nfinal class Gangway { }',
    TEST_JAVA + 'GangwayTest.java': 'class GangwayTest { Gangway gangway; @Test void t() {} }',
    TEST_JAVA + 'NauticalTest.java':
        'class NauticalTest { String data = "harbor/nautical.chart.csv"; @Test void t() {} }',
    # two boot files carry one name, each booted by its path, and a test writes a file of that name of its own
    'boot/space/tide/peer.boot.mtron': '[-- the tide peer --]\n',
    'boot/space/reef/peer.boot.mtron': '[-- the reef peer, where Coral grows --]\n',
    'src/main/java/org/harbor/Coral.java': 'package org.harbor;\npublic class Coral { }\n',
    TEST_JAVA + 'TidePeerTest.java':
        'class TidePeerTest { String boot = "<fs:boot/space/tide/peer.boot.mtron?mimeq=text/plain>"; @Test void t() {} }',
    TEST_JAVA + 'ReefPeerTest.java': 'class ReefPeerTest { String boot = "boot/space/reef/peer.boot.mtron"; @Test void t() {} }',
    TEST_JAVA + 'ScratchPeerTest.java':
        'class ScratchPeerTest { Object boot = java.nio.file.Path.of("x").resolve("peer.boot.mtron"); @Test void t() {} }',
}
SELECTED_FOR_BEACON = {'RowTest', 'QuoteTest', 'PercentTest', 'MemberTest', 'DriftTest', 'KeelTest', 'DeepKeelTest',
                       'TestLamp', 'MastTests', 'RiggingTestCase',
                       'PierTest', 'TrenchTest', 'HarborCheckTest', 'BollardTest', 'LanternTest', 'WickTest',
                       'CaptainTest', 'ChartTest', 'ScratchTest', 'GaleTest', 'GustTest'}


def selected(stdout: str) -> set[str]:
    lines = stdout.splitlines()
    assert len(lines) == 1 and lines[0].startswith('-Dtest='), stdout  # stdout is the argument and nothing else
    return set(lines[0][len('-Dtest='):].split(','))


class SyntheticHarborTest(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix='test-select-test-')
        self.root = Path(self.tmp.name)
        (self.root / 'gitconfig').write_text('[user]\n\tname = Harbor Keeper\n\temail = keeper@harbor.test\n'
                                             '[init]\n\tdefaultBranch = main\n')
        self.env = dict(os.environ, GIT_CONFIG_GLOBAL=str(self.root / 'gitconfig'), GIT_CONFIG_NOSYSTEM='1')
        self.repo = self.root / 'harbor'
        for path, text in HARBOR.items():
            (self.repo / path).parent.mkdir(parents=True, exist_ok=True)
            (self.repo / path).write_text(text)
        (self.repo / 'src/test/resources/harbor/flag.bin').write_bytes(b'\x89Beacon\x00\x01')  # binary: no user
        self.git('init', '-q')
        self.git('add', '-A')
        self.git('commit', '-qm', 'the harbor')

    def tearDown(self):
        self.tmp.cleanup()

    def git(self, *args: str) -> None:
        subprocess.run(['git', *args], cwd=self.repo, env=self.env, check=True, capture_output=True)

    def select(self, *args: str) -> subprocess.CompletedProcess:
        return subprocess.run([sys.executable, str(SCRIPT), *args], cwd=self.repo, env=self.env, capture_output=True,
                              text=True, timeout=120)

    def test_every_shape_of_user_and_no_lookalike(self):
        r = self.select('--explain', 'Beacon')
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(selected(r.stdout), SELECTED_FOR_BEACON)
        for chain in ('LanternTest <- Lantern <- Beacon', 'WickTest <- Wick <- Lantern <- Beacon',  # helpers followed
                      'CaptainTest <- Logbook <- Beacon',  # an annotation followed
                      'PierTest <- AbstractHarborTest <- Beacon', 'BollardTest <- Mooring <- Beacon',  # subclasses
                      'ChartTest <- chart.csv <- Beacon',  # a resource followed by its file name
                      'ScratchTest <- EchoTest.java <- Beacon'):  # a .java under resources is data, followed too
            self.assertIn(f'  {chain}\n', r.stderr)
        for line in ('  Lantern: LanternTest, Wick (followed)', '  Logbook: CaptainTest', '  chart.csv: ChartTest',
                     '  EchoTest.java: ScratchTest'):  # a followed name's own trail line: a user or two, never cut
            self.assertIn(line + '\n', r.stderr)
        self.assertNotIn('flag.bin', r.stderr)
        unused = next((line for line in r.stderr.splitlines() if line.startswith('  followed, with no users:')), '')
        for helper in ('FlagsTest', 'LogTest'):  # a test's name, but no test method: followed as helpers
            self.assertIn(helper, unused, r.stderr)

    def test_the_trail_labels_each_user(self):  # inputs narrow enough that their trail line is never cut
        for name, line in (('flash', 'Lantern (followed), MemberTest, Mooring (abstract: 1 test subclass)'),
                           ('beacon', 'AbstractHarborTest (abstract: 3 test subclasses)'),
                           ('AbstractHarborTest', 'AbstractDeepHarborTest (abstract: 1 test subclass), '
                                                  'HarborCheck (followed, 1 test subclass), PierTest')):
            self.assertIn(f'  {name}: {line}\n', self.select(name).stderr)

    def test_a_file_a_class_and_a_member_name_the_same_users(self):
        by_file = self.select('src/main/java/org/harbor/Beacon.java')
        by_path = self.select(str(self.repo / 'src/main/java/org/harbor/Beacon.java'))
        by_member = self.select('org.harbor.Beacon')
        self.assertEqual(selected(by_file.stdout), SELECTED_FOR_BEACON)
        self.assertEqual(selected(by_path.stdout), SELECTED_FOR_BEACON)
        self.assertEqual(selected(by_member.stdout), SELECTED_FOR_BEACON)

    def test_a_lowercase_class_is_also_searched_by_its_mtron_spelling(self):
        r = self.select('src/main/java/org/harbor/tideSpace.java')
        self.assertEqual(selected(r.stdout), {'TideSpaceTest', 'TideStringTest', 'HarborBootTest'})
        self.assertIn('boot files that use them: boot/harbor.boot.mtron', r.stderr)
        self.assertIn('  harbor.boot.mtron: HarborBootTest\n', r.stderr)  # the boot file names itself: not a user
        # a file user's label: the other producer of "(followed)", beside a helper class's
        self.assertIn('  tidespace: TideStringTest, boot/harbor.boot.mtron (followed)\n', r.stderr)
        self.assertEqual(selected(self.select('Beacon').stdout) & {'TideStringTest'}, set())  # PascalCase: no spelling

    def test_an_mtron_file_is_searched_by_the_names_it_defines(self):
        r = self.select('src/main/mtron/harbor/harbor.mtron')
        self.assertEqual(selected(r.stdout), {'SoundTest', 'ChimeTest', 'HarborMtronTest', 'KnotsTest', 'FathomTest'})
        self.assertNotIn('  inst:', r.stderr)

    def test_a_file_name_another_file_carries_is_searched_with_its_directory(self):
        # by the bare name, a change to the tide's boot selected the reef's users and a test's own peer.boot.mtron
        r = self.select('--explain', 'boot/space/tide/peer.boot.mtron')
        self.assertEqual(selected(r.stdout), {'TidePeerTest'})
        self.assertIn('  tide/peer.boot.mtron: TidePeerTest\n', r.stderr)
        # a user file is followed as it is searched: the reef's boot names Coral, and only its own users follow it
        self.assertEqual(selected(self.select('Coral').stdout), {'ReefPeerTest'})
        # asked for by the bare name, it answers every file that carries it
        self.assertEqual(selected(self.select('peer.boot.mtron').stdout),
                         {'TidePeerTest', 'ReefPeerTest', 'ScratchPeerTest'})

    def test_a_scratch_probe_is_never_a_user(self):
        r = self.select('Beacon')
        self.assertNotIn('BeaconProbeTest', selected(r.stdout))
        self.assertNotIn('.probe', r.stderr)

    def test_a_dispatcher_hands_its_users_the_classes_its_body_names(self):
        r = self.select('--explain', 'Bell')
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(selected(r.stdout), {'SignalTest'})
        self.assertIn('  Bell: MIME (dispatcher, followed)\n', r.stderr)
        self.assertIn('  SignalTest <- MIME <- Bell\n', r.stderr)
        self.assertEqual(selected(self.select('src/main/java/org/harbor/Bell.java').stdout), {'SignalTest'})

    def test_only_a_dispatchers_body_dispatches(self):
        for name in ('Foghorn', 'Siren', 'Horn'):  # another method, a literal, a comment
            r = self.select(name)
            self.assertEqual(r.returncode, NO_USERS, f'{name}: {r.stderr}')
            self.assertIn(f'  {name}: no users\n', r.stderr)

    def test_a_missing_dispatcher_is_said(self):  # a rename must not stop the hop quietly
        (self.repo / 'src/main/java/org/harbor/MIME.java').unlink()
        r = self.select('Bell')
        self.assertEqual(r.returncode, NO_USERS, r.stderr)
        self.assertIn('no dispatcher MIME.serializer under src/main', r.stderr)

    def test_the_default_gates_the_branch_change_by_the_gate_its_users_and_its_area(self):
        self.git('checkout', '-qb', 'feature')
        beacon = self.repo / 'src/main/java/org/harbor/Beacon.java'
        beacon.write_text(beacon.read_text().replace('public class', '// the light\npublic class'))  # a comment alone
        crane = self.repo / 'src/main/java/org/harbor/dock/Crane.java'
        crane.write_text(crane.read_text().replace('return 1;', 'return 2;'))
        (self.repo / 'docs/beacon.md').write_text('# the beacon, brighter\n')
        self.git('commit', '-qam', 'feat(harbor): a stronger crane')
        harbor = self.repo / 'src/main/mtron/harbor/harbor.mtron'
        harbor.write_text(harbor.read_text() + '\n')  # uncommitted
        (self.repo / 'src/main/java/org/harbor/Kelp.java').write_text('class Kelp { }\n')  # untracked
        r = self.select()
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(selected(r.stdout), {'mInstSetTest', 'DockTest', 'QuayTest', 'CraneTest', 'SoundTest',
                                              'ChimeTest', 'HarborMtronTest', 'KnotsTest', 'FathomTest', 'KelpTest'})
        self.assertIn('names of 3 inputs (1 outside src/, boot/ and docs/website/js/ ignored: docs/beacon.md)', r.stderr)
        self.assertIn('1 file changed in comments, whitespace or imports alone, which bring no class: '
                      'src/main/java/org/harbor/Beacon.java', r.stderr)
        self.assertIn('  src/main/java/org/harbor/dock/Crane.java: 12 test classes, a wide radius (over 10); its area '
                      'instead: CraneTest, DockTest, QuayTest\n', r.stderr)

    def test_a_package_without_tests_takes_the_area_above_it(self):
        self.git('checkout', '-qb', 'feature')
        winch = self.repo / 'src/main/java/org/harbor/dock/rigging/Winch.java'
        winch.write_text(winch.read_text().replace('return 1;', 'return 2;'))
        r = self.select()
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(selected(r.stdout), {'mInstSetTest', 'DockTest', 'QuayTest'})

    def test_a_changed_test_base_brings_its_own_subclasses_however_many(self):
        self.git('checkout', '-qb', 'feature')
        base = self.repo / TEST_JAVA / 'AbstractDockTest.java'
        base.write_text('abstract class AbstractDockTest { @Test void t() {} }')
        for k in range(12):
            (self.repo / TEST_JAVA / f'Berth{k:02d}Test.java').write_text(
                f'class Berth{k:02d}Test extends AbstractDockTest {{ }}')
        self.git('add', '-A')
        self.git('commit', '-qm', 'test(harbor): berths')
        self.git('checkout', '-q', 'main')
        self.git('merge', '-q', 'feature')
        self.git('checkout', '-qb', 'second')
        base.write_text('abstract class AbstractDockTest { @Test void t() { } @Test void u() {} }')
        r = self.select()
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(selected(r.stdout), {'mInstSetTest'} | {f'Berth{k:02d}Test' for k in range(12)})

    def test_given_inputs_it_answers_every_user_without_the_gate_or_an_area(self):
        r = self.select('src/main/java/org/harbor/dock/Crane.java')
        self.assertEqual(selected(r.stdout), {f'Hoist{k:02d}Test' for k in range(11)} | {'CraneTest'})
        self.assertNotIn('wide radius (over', r.stderr)

    def test_help_prints_the_usage(self):
        r = self.select('--help')
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertTrue(r.stdout.startswith('bin/test/test-select — the test classes that use'), r.stdout[:80])
        self.assertIn(f'longer than {MOST_CLASSES}\nclasses is flagged', r.stdout)  # the limit's value, from one place

    def test_no_user_prints_nothing_and_fails(self):
        r = self.select('Lighthouse')
        self.assertEqual(r.returncode, NO_USERS)
        self.assertEqual(r.stdout, '')  # never `-Dtest=` alone: that runs the whole suite
        self.assertIn('no test class uses these names', r.stderr)
        self.assertIn('  Lighthouse: no users', r.stderr)

    def test_a_failure_exits_neither_0_nor_no_users(self):  # bin/verify reads any other exit as a broken selector
        outside = self.root / 'outside'  # no repository here, and git may not look above it: git fails
        outside.mkdir()
        r = subprocess.run([sys.executable, str(SCRIPT)], cwd=outside, capture_output=True, text=True, timeout=120,
                           env=dict(self.env, GIT_CEILING_DIRECTORIES=str(self.root)))
        self.assertEqual((r.returncode, r.stdout), (1, ''), r.stderr)
        self.assertIn('test-select: git rev-parse', r.stderr)
        r = self.select('--harbor')  # no such option
        self.assertEqual((r.returncode, r.stdout), (2, ''), r.stderr)

    def test_explain_names_the_chain_and_a_wide_list_is_flagged(self):
        r = self.select('--explain', 'Beacon')
        self.assertIn('WickTest <- Wick <- Lantern <- Beacon', r.stderr)
        self.assertIn('TrenchTest <- AbstractHarborTest <- Beacon', r.stderr)
        self.assertNotIn('wide radius', r.stderr)
        first = ', '.join(f'Gull{k:02d}Test' for k in range(12))  # a trail line shows a name's first 12 users
        for k in range(MOST_CLASSES + 1):
            (self.repo / TEST_JAVA / f'Gull{k:02d}Test.java').write_text(
                f'class Gull{k:02d}Test {{ Gull gull; @Test void t() {{}} }}')
            if k in (11, 12):  # where the cut starts: 12 users show whole, a 13th is counted
                tail = ' and 1 more' if k == 12 else ''
                self.assertIn(f'  Gull: {first}{tail}\n', self.select('Gull').stderr)
            if k == MOST_CLASSES - 1:  # the limit itself is not wide
                r = self.select('Gull')
                self.assertEqual(len(selected(r.stdout)), MOST_CLASSES)
                self.assertNotIn('wide radius', r.stderr)
        r = self.select('Gull')
        self.assertEqual(len(selected(r.stdout)), MOST_CLASSES + 1)
        self.assertIn(f'{MOST_CLASSES + 1} test classes: a wide radius', r.stderr)
        self.assertIn(f'  Gull: {first} and {MOST_CLASSES + 1 - 12} more\n', r.stderr)


class RecordedIncidentsTest(unittest.TestCase):
    """On this repository's tree: the incidents of observations 0020, 0033 and 0091, the classes whose tests carry a
    composed annotation, and the test-class rule over every class it could misjudge."""

    def select(self, *args: str) -> set[str]:
        r = subprocess.run([sys.executable, str(SCRIPT), *args], cwd=REPO, capture_output=True, text=True,
                           timeout=300)
        self.assertEqual(r.returncode, 0, r.stderr)
        return selected(r.stdout)

    def premise(self, *names: str) -> None:
        """What a row names must still be on this tree: a path, a class, or Class.member. A row whose names are gone is
        stale, and fails saying so rather than as the selector missing a user."""
        files: dict[str, list[Path]] = {}
        for p in (REPO / 'src').rglob('*.java'):
            files.setdefault(p.stem, []).append(p)

        def present(name: str) -> bool:
            if '/' in name:
                return (REPO / name).is_file()
            cls, _, member = name.partition('.')
            return any(not member or re.search(rf'\b{re.escape(member)}\b', p.read_text(encoding='utf-8'))
                       for p in files.get(cls, ()))

        if gone := [name for name in names if not present(name)]:
            self.fail(f'stale row: {", ".join(gone)} no longer on this tree; follow the incident to its new names')

    def test_a_row_whose_names_are_gone_says_it_is_stale(self):  # PeerSpawn became RemotePeerNode in 9281cfbe0
        mime = 'src/main/java/studio/phaseshift/metatron/isa/m/web/type/MIME.java'
        self.premise('PeerCluster', 'MIME.serializer', mime)
        with self.assertRaisesRegex(AssertionError, r'stale row: PeerSpawn, MIME\.nosuchmember, src/nowhere\.java no'):
            self.premise('PeerCluster', 'PeerSpawn', 'MIME.nosuchmember', 'src/nowhere.java')

    def test_peer_cluster_reaches_the_mariadb_multi_server_test(self):
        # the incident was PeerNode's, a test helper then; since 9281cfbe0 PeerNode is an interface no test names,
        # and the cluster the tests build is PeerCluster, in main code
        cluster = 'src/main/java/studio/phaseshift/metatron/isa/m/mach/type/network/PeerCluster.java'
        self.premise('PeerCluster', cluster, 'AbstractMultiServerSingleSpaceTest', 'MariaDBMultiServerSingleSpaceTest')
        self.assertIn('MariaDBMultiServerSingleSpaceTest', self.select('PeerCluster'))
        self.assertIn('MariaDBMultiServerSingleSpaceTest', self.select(cluster))

    def test_the_grph_peer_boot_reaches_the_classes_that_boot_it_and_no_other(self):
        # five boot files are named peer.boot.mtron: by that name, a change to the grph test boot also selected the
        # weather and tble boots' users, and the tests that write a peer.boot.mtron of their own
        grph = 'src/test/resources/boot/space/grph/peer.boot.mtron'
        self.premise(grph, 'AbstractDistributedComputingTest', 'AbstractDistributedStructuresTest',
                     'AbstractMultiServerSingleSpaceTest', 'RemotePeerNodeTest')
        picked = self.select(grph)
        self.assertIn('DistributedComputingWSTest', picked)
        self.assertFalse(picked & {'DistributedStructuresWSTest', 'MariaDBMultiServerSingleSpaceTest',
                                   'RemotePeerNodeTest'}, picked)

    def test_module_edits_select_the_library_suite(self):
        for path in ('lib/vendor/example/example.instset.mtron', 'lib/vendor/example/doc/example.doc.md',
                     'lib/vendor/example/test/extra.test.mtron'):
            self.assertIn('ModulesTest', self.select(path))

    def test_a_composed_test_annotation_makes_a_test_class(self):  # @StatefulParametrizedTest is a @TestTemplate
        scripted = {'MachineComponentScriptTest', 'MachineIsolationScriptTest', 'InstSetIsolationScriptTest',
                    'NetworkComponentScriptTest', 'SysIsolationScriptTest', 'MemoryScriptTest', 'ProcessorScriptTest'}
        self.premise('StatefulParametrizedTest', *sorted(scripted))
        self.assertEqual(self.select('StatefulParametrizedTest') & scripted, scripted)

    def test_every_runnable_test_class_on_this_tree_is_a_test(self):
        # the classes the rule can misjudge: test-named, with no JUnit test annotation in their own code, read as the
        # rule reads it (comments out). Each one judged a test selects itself (its file names it), so a name missing
        # from the list is one the rule rejects
        self.premise('MachineIsolationScriptTest', 'MariaDBTbleSpaceTest')
        sources = REPO / 'src' / 'test' / 'java'
        named = {p.stem: p for p in sources.rglob('*.java')
                 if re.fullmatch(r'Test\w*|\w*(Test|Tests|TestCase)', p.stem)}
        at_risk = {name: p for name, p in named.items() if not re.search(
            r'@(Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b',
            '\n'.join(line.text for line in lex(p.read_text())))}
        self.assertGreater(len(named), 300)  # the population was read, not an empty tree
        self.assertIn('MachineIsolationScriptTest', at_risk)  # a composed annotation's users are among them
        self.assertIn('MariaDBTbleSpaceTest', at_risk)  # its tests are inherited from AbstractTbleSpaceTest
        rejected = set(at_risk) - self.select(*sorted(at_risk))
        cannot_run = {name for name in rejected if re.search(
            r'\b(abstract\s+class|interface|@interface)\s+' + name + r'\b', at_risk[name].read_text())}
        # TestCategory holds @Tag names; DcmntSpaceLLMMemoryIntegrationTest's extends clause is commented out
        self.assertLessEqual(rejected - cannot_run, {'TestCategory', 'DcmntSpaceLLMMemoryIntegrationTest'})

    def test_the_bare_uri_parser_reaches_furi_test(self):
        self.premise('mParser.m_furi', 'fURITest')
        self.assertIn('fURITest', self.select('mParser.m_furi'))

    def test_fs_space_reaches_the_classes_that_mount_it(self):
        mounts = {'llmInstSetTest', 'sysInstSetTest', 'ObjZipSerializerTest'}
        space = 'src/main/java/studio/phaseshift/metatron/isa/m/sys/space/fsSpace.java'
        self.premise('fsSpace', space, *sorted(mounts))
        self.assertEqual(self.select('fsSpace') & mounts, mounts)
        self.assertEqual(self.select(space) & mounts, mounts)

    def test_the_portal_javascript_reaches_the_classes_that_run_it(self):
        # the portal's JS was outside the searched trees, so a change to it selected only the gate: the panel library
        # is routed by the portal wsRouteLadderTest mounts, and the session code is imported by the node peer that
        # test drives, so a change to either now selects it
        panels = 'docs/website/js/ui/mtron-obj-panels.js'
        session = 'docs/website/js/app/portal-session.js'
        self.premise(panels, session, 'src/test/js/portal_session_peer.mjs', 'wsRouteLadderTest')
        self.assertIn('wsRouteLadderTest', self.select(panels))
        self.assertIn('wsRouteLadderTest', self.select(session))

    def test_a_serializer_reaches_the_tests_that_write_through_mime(self):
        # observation 0091: fsBinaryReadTest wrote text/html through MIME.serializer without naming ObjHTMLSerializer,
        # so the serializer's explicit-root rule landed with it red
        serializer = 'src/main/java/studio/phaseshift/metatron/isa/m/web/parser/ObjHTMLSerializer.java'
        self.premise('ObjHTMLSerializer', serializer, 'MIME.serializer', 'fsBinaryReadTest')
        self.assertIn('fsBinaryReadTest', self.select('ObjHTMLSerializer'))
        self.assertIn('fsBinaryReadTest', self.select(serializer))


if __name__ == '__main__':
    unittest.main(verbosity=2)
