/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.isa.m;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.algebra.AlgebraTemplates;
import studio.phaseshift.metatron.algebra.TheoryHelper;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public class mTheoryTest extends AbstractMetatronTest {

    /** A fresh loader exercises the order that the shared test machine has already passed. */
    @ParameterizedTest
    @ValueSource(classes = {AlgebraTemplates.class, mTheory.class, BootLoader.class})
    void theoryAddressesSurviveInitializationOrder(final Class<?> first) throws Exception {
        final List<URL> urls = new ArrayList<>();
        for (final String entry : System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")).split(File.pathSeparator))
            urls.add(Path.of(entry).toUri().toURL());
        try (final URLClassLoader fresh = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            Class.forName(first.getName(), true, fresh);
            Class.forName(BootLoader.class.getName(), true, fresh);
            final Class<?> set = Class.forName(mInstSet.class.getName(), true, fresh);
            final Class<?> theory = Class.forName(mTheory.class.getName(), true, fresh);
            for (final var field : theory.getFields()) {
                final Object address = field.get(null);
                assertNotNull(address, field.getName());
                assertSame(address, set.getField(field.getName()).get(null), field.getName());
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            "commutative_monoid_theory % monoid_theory",
            "commutative_group_theory % group_theory",
            "monoid_action_theory % right_monoid_action_theory",
            "directed_labeled_graph_theory % directed_graph_theory",
            "field_theory % ring_theory"
    })
    void mountedTheoryRefinesItsParent(final String name, final String parent) {
        final fURI address = f("/m/theory").extend(name);
        final Type type = Machine.read(address).asType();
        checkEquality(LOG, uri(address), uri(type.vid()), true);
        checkEquality(LOG, uri(mTheory.THEORY_TID.extend(parent)), uri(type.tid()), true);
    }

    @Test
    void commutativeMonoidInheritsTheMonoidRules() {
        final Rec rules = TheoryHelper.rules(mTheory.COMMUTATIVE_MONOID_THEORY_TID);
        checkEquality(LOG, jnt(2), jnt(rules.atDirect(uri("unit")).lstValue().size()), true);
        checkEquality(LOG, jnt(1), jnt(rules.atDirect(uri("monoidic")).lstValue().size()), true);
        checkEquality(LOG, jnt(1), jnt(rules.atDirect(uri("commutative")).lstValue().size()), true);
    }
}
