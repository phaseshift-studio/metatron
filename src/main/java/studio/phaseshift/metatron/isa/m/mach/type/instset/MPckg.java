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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.MODULE_TID;
import static studio.phaseshift.metatron.isa.m.mTypes.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.util.List;
import java.util.function.Function;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.util.MTronException;

/** Builds an instruction set module and provides independent test and documentation operations. */
public final class MPckg {

    private static final fURI MPCKG = M_ISA_TID.extend("mpckg");

    private MPckg() {}

    public static Type type() {
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MPCKG, "an instruction set module's build configuration")
                .isaPredicate(rec(uri("module"), URI_TYPE))
                .create();
    }

    public static List<Inst> instructions() {
        return List.of(
                instruction(RUN, INSTSET_TID, "test and document a module, returning its mountable instruction set", MPckg::run),
                instruction(TEST, REC_TID, "run a module's tests", MPckg::test),
                instruction(DOC, ALL_STAR, "generate and publish a module's documentation", MPckg::doc));
    }

    private static Inst instruction(
            final String name, final fURI range, final String description, final Function<Rec, Obj> operation) {
        return InstBuilder.build()
                .tid(M_ISA_INST_TID.extend(name))
                .dom(MPCKG)
                .rng(range)
                .argLst()
                .desc(description)
                .body((lhs, inst) -> MTronException.wrap(() -> operation.apply(lhs.asRec())))
                .create();
    }

    public static Rec test(final Rec config) {
        return MTest.run(config.atDirect(uri("module")).uriValue());
    }

    public static Obj doc(final Rec config) {
        return MDoc.run(config);
    }

    public static Obj run(final Rec config) {
        final fURI root = config.atDirect(uri("module")).uriValue();
        if (ModuleSource.isModule(root)) {
            final ModuleSource module = ModuleSource.read(root);
            final Machine parent = Machine.current();
            return ModuleSource.inFrame(() -> {
                final InstSet isa = module.mount();
                final Rec report = MTest.run(module, isa, parent);
                requirePassing(report);
                final String markdown = MDoc.markdown(module, isa);
                return Machine.Helper.evalAt(parent, () -> {
                    final Obj result = MDoc.publishFile(config, module, markdown);
                    return result.isFail() ? result : isa;
                });
            });
        }
        final Rec declaration = ModuleSource.readInstSet(root);
        final Rec suite = MTest.readSuite(root);
        final Machine parent = Machine.current();
        return ModuleSource.inFrame(() -> {
            final InstSet isa = InstSet.declare(declaration);
            requirePassing(MTest.run(root, isa, suite, parent));
            final Obj documents = MDoc.render(isa);
            if (documents.isFail()) return documents;
            return Machine.Helper.evalAt(parent, () -> {
                final Obj type = Machine.read(MODULE_TID);
                if (!(type instanceof Type moduleType)
                        || !rec(uri(INSTSET), isa, uri(TEST), suite, uri(DOC), documents).test(moduleType))
                    throw MTronException.of("invalid assembled module at %s", root);
                final Obj result = MDoc.publish(root.extend(DOC), documents);
                return result.isFail() ? result : isa;
            });
        });
    }

    private static void requirePassing(final Rec report) {
        if (!report.atDirect(uri("success")).boolValue())
            throw MTronException.of("module tests failed:\n%s", report.<Obj>atDirect(uri(FORMAT)));
    }
}
