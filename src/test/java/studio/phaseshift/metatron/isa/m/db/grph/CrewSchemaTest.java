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

package studio.phaseshift.metatron.isa.m.db.grph;

import org.apache.tinkerpop.gremlin.structure.Graph;
import org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.db.grph.space.GraphLoader;
import studio.phaseshift.metatron.isa.m.db.grph.space.grphSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static studio.phaseshift.metatron.Tokens.CONFIG;
import static studio.phaseshift.metatron.Tokens.LOCATION;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.Tokens.ROUTE;
import static studio.phaseshift.metatron.Tokens.SCHEMA;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.db.grph.grphInstSet.GRPH_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/**
 * THE CREW GRAPH'S SCHEMA TYPES THE CREW DATASET (boot/space/grph/crew.instset.mtron, at /tp3/crew): a graph that loads
 * the CREW dataset and names the schema has its four persons typed person/prop, each with a name and a location, its
 * two software typed software/prop, and its edges develops, uses and traverses, whose properties are since, skill and
 * none. The schema is imported alone: the modern graph's schema names its types person, software, V and E as well.
 * The rows are {@code code % what it returns}.
 */
public class CrewSchemaTest extends AbstractMetatronTest {

    private static grphSpace crew;

    @BeforeAll
    public static void mountCrew() {
        InstSet.importInstSet(GRPH_ISA_TID);
        // the schema is a module read through fs:, which a test VM lacks
        ObjmtronSerializer.eval("fsspace::[pattern=>fs:#,q=>[mimeq::[=>]],route=>[fs:=><.>]]@::mem/space/fs");
        InstSet.importInstSet(f("fs:boot/space/grph/crew.instset.mtron"));
        crew = grphSpace.of(rec(uri(PATTERN), uri(f("cr:#")),
                uri(CONFIG), rec(uri(grphSpace.DATASET), uri(GraphLoader.CREW), uri(Graph.GRAPH), uri(TinkerGraph.class.getName())),
                uri(SCHEMA), rec(uri(LOCATION), uri(f("/tp3/crew"))),
                uri(ROUTE), rec(uri(f("cr:")), uri(""))), f("/sys/space/grph/crew/cr"));
    }

    @AfterAll
    public static void unmountCrew() {
        Machine.current().memory().removeSpace(crew.vid());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {
            // the graph reads its schema where it names it
            "*cr:schema/person.vid()                                                         % /tp3/crew/person",
            // a vertex is typed by its label's prop type, the schema's
            "*cr:V/1.tid()                                                                   % /tp3/crew/person/prop",
            "*cr:V/10.tid()                                                                  % /tp3/crew/software/prop",
            "*cr:V/+.isa(/tp3/crew/person/prop::T).count()                                   % 4",
            // software/prop asks a name alone, which every vertex's record holds: its label tells a software
            "*cr:V/+.isa(/tp3/crew/software/prop::T).count()                                 % 6",
            "*cr:software/+.count()                                                          % 2",
            // a person's location is required, and the graph keeps the last of the crew's
            "{[name=>'kit'],[name=>'kit',location=>'bremen']}.isa(/tp3/crew/person/prop::T).count()  % 1",
            "*cr:V/1/location                                                                % \"santa fe\"",
            // person's ?typeq declares the schema's person/prop
            "{[name=>'kit'],[name=>'kit',location=>'bremen']}.isa(<cr:person?typeq>::T).count()      % 1",
            // the dataset's edges by label
            "*cr:develops/+.count()                                                          % 5",
            "*cr:uses/+.count()                                                              % 8",
            "*cr:traverses/+.count()                                                         % 1",
            "*cr:V/1.outE(develops).count()                                                  % 2",
            // an edge is typed by its label's relation, whose ends are its labels' vertices, and its properties by
            // its label's prop type
            "*cr:traverses/+.isa(/tp3/crew/traverses::T).count()                             % 1",
            "{/tp3/crew/develops::(/tp3/crew/person::cr:V/1=>/tp3/crew/software::cr:V/10)}.count()    % 1",
            "/tp3/crew/traverses::(/tp3/crew/person::cr:V/1=>/tp3/crew/software::cr:V/10)             % <ERROR>",
            "*cr:develops/+/prop.tid().dedup()                                               % /tp3/crew/develops/prop",
            "*cr:uses/+/prop.tid().dedup()                                                   % /tp3/crew/uses/prop",
            "*cr:traverses/+/prop.tid()                                                      % /tp3/crew/traverses/prop",
            // a record is tagged by its label's prop type whether or not it holds it: each prop type is checked by isa
            "*cr:traverses/+/prop.isa(/tp3/crew/traverses/prop::T).count()                   % 1",
            "*cr:E/+/prop.isa(/tp3/crew/develops/prop::T).count()                            % 5",
            "*cr:E/+/prop.isa(/tp3/crew/uses/prop::T).count()                                % 8",
    })
    void testTheCrewSchemaTypesTheCrewDataset(final String code, final String expected) {
        checkCodeParseApply(LOG, code, expected);
    }
}
