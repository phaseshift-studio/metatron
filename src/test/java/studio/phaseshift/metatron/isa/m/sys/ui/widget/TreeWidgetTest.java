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

package studio.phaseshift.metatron.isa.m.sys.ui.widget;

import org.jline.utils.AttributedString;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.sys.ui.Border;
import studio.phaseshift.metatron.isa.m.sys.ui.Stylable;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Highlighter;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Poly;
import studio.phaseshift.metatron.util.CommonUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.STR_TYPE;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.auto_from_;
import static studio.phaseshift.metatron.isa.m.sys.ui.uiInstSet.UI_TREE_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class TreeWidgetTest extends AbstractMetatronTest {

    private static final GraphittyLogger LOG = Graphitty.log(TreeWidgetTest.class);

    /**
     * The last row a supplied-entries tree answered with. A STATIC field on purpose: the {@code on_select} call
     * must close over nothing — a Java closure in the rec fails the tree type's contract check.
     */
    private static fURI SELECTED;

    @BeforeEach
    void clearSelection() {
        SELECTED = null;
    }

    @BeforeAll
    static void setUp() {
        AbstractMetatronTest.begin();
        final memSpace space = memSpace.of(rec(uri(PATTERN), uri("local:#")), f("::mem/space/local"));
        Machine.current().memory().addSpace(space);
        // Build a deterministic tree in memory
        Machine.write(f("local:docs"), str("docs/"));
        Machine.write(f("local:docs/index.adoc"), str("= docs"));
        Machine.write(f("local:projects"), str("projects/"));
        Machine.write(f("local:projects/metatron"), str("metatron/"));
        Machine.write(f("local:projects/metatron/src"), str("src/"));
        Machine.write(f("local:projects/metatron/src/main"), str("main/"));
        Machine.write(f("local:projects/metatron/src/main/Main.java"), str("// main"));
        Machine.write(f("local:projects/metatron/src/main/Config.java"), str("// config"));
        Machine.write(f("local:projects/metatron/src/test"), str("test/"));
        Machine.write(f("local:projects/metatron/src/test/MainTest.java"), str("// test"));
        Machine.write(f("local:projects/metatron/README.md"), str("# metatron"));
        Machine.write(f("local:projects/other"), str("other/"));
        Machine.write(f("local:projects/other/notes.txt"), str("notes"));
        // A pure folder chain (no file children until the leaf folder) — for flatten tests.
        Machine.write(f("local:chain"), str("chain/"));
        Machine.write(f("local:chain/a"), str("a/"));
        Machine.write(f("local:chain/a/b"), str("b/"));
        Machine.write(f("local:chain/a/b/c"), str("c/"));
        Machine.write(f("local:chain/a/b/c/File.java"), str("// file"));
        Machine.write(f("local:chain/a/b/c/Other.java"), str("// other"));
        // xref fixture: canonical leaves under local:xref/src/* and two alias leaves
        // (mainRef, helpRef) whose raw values are !@ auto pointers to those canonicals.
        Machine.write(f("local:xref/src"), str("src/"));
        Machine.write(f("local:xref/src/a_main"), str("// a"));
        Machine.write(f("local:xref/src/b_help"), str("// b"));
        Machine.write(f("local:xref/mainRef"), auto_from_(f("local:xref/src/a_main")).tryToInst());
        Machine.write(f("local:xref/helpRef"), auto_from_(f("local:xref/src/b_help")).tryToInst());
    }

    @Test
    public void testTreeWidgetFormat() {
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("local:"),
                uri(MAX), jnt(5),
                uri(CODE), instLambda((lhs, inst) -> jnt(lhs.as(STR_TYPE).strValue().length())).tryToInst()), UI_TREE_TID, null);
        final String out = tree.format();
        assertTrue(out.contains("docs"), "the fixture's docs branch is in the tree:\n" + out);
        assertTrue(out.contains("projects"), "and so is its projects branch:\n" + out);
    }

    @Test
    public void testTreeWidgetDefaultNoFlatten() {
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("local:chain"),
                uri(MAX), jnt(5),
                uri(CODE), instLambda((lhs, inst) -> noobj()).tryToInst()), UI_TREE_TID, null);
        final String expected = "chain\n"
                + "└─ a\n"
                + "    └─ b\n"
                + "        └─ c\n"
                + "            ├─ File.java\n"
                + "            └─ Other.java";
        assertEquals(expected, tree.format());
    }

    @Test
    public void testTreeWidgetFlatten() {
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("local:chain"),
                uri(MAX), jnt(5),
                uri(CODE), instLambda((lhs, inst) -> noobj()).tryToInst(),
                uri("flatten"), bool(true)), UI_TREE_TID, null);
        final String expected = "chain\n"
                + "└─ a/b/c\n"
                + "    ├─ File.java\n"
                + "    └─ Other.java";
        assertEquals(expected, tree.format());
    }

    /**
     * Diagnostic: find where box-drawing glyphs (├ ─ │) get downgraded to ASCII
     * (+ - |) on the `.as(str::T)` echo path.  `.display()` writes format()
     * raw; the REPL echo of an as-str passes through ObjmtronUISerializer and
     * then Highlighter (JLine SyntaxHighlighter).
     */
    /**
     * JLine's {@code AttributedString.toAnsi()} downgrades box-drawing glyphs
     * (├ ─ │) to ASCII (+ - |) when the terminal lacks alternate-charset
     * support.  Highlighter must not mangle pre-formatted tree content.
     */
    @Test
    public void testHighlighterPreservesBoxDrawing() {
        final String tree = "chain\n└─ a/b/c\n    ├─ File.java\n    └─ Other.java";
        final String highlighted = Highlighter.format(str(tree));
        assertTrue(highlighted.contains("├"), "Highlighter must preserve ├ (was: " + highlighted + ")");
        assertTrue(highlighted.contains("└─"));
    }

    /**
     * Sanity: the raw JLine toAnsi() conversion really is the mangler, so the
     * fix above is heavily leveraged rather than a no-op.
     */
    @Test
    public void testJLineToAnsiDowngradesBoxDrawing() {
        assertFalse(new AttributedString("├─ │ └").toAnsi().contains("├"));
        assertTrue(new AttributedString("├─ │ └").toAnsi().contains("+"));
    }

    /* ================================================================
     * xref (cross-reference) rendering
     * ================================================================ */

    private static TreeWidget xrefTree(final Integer xrefMax, final Obj xrefCode) {
        final Obj xrefRec;
        if (null == xrefCode)
            xrefRec = rec(uri(MAX), jnt(xrefMax));
        else
            xrefRec = rec(uri(MAX), jnt(xrefMax), uri(CODE), xrefCode);
        return new TreeWidget(mutableMap(
                uri(ROOT), uri("local:xref"),
                uri(MAX), jnt(4),
                uri(XREF), xrefRec), UI_TREE_TID, null);
    }

    @Test
    public void testXrefAbsentNoDecoration() {
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("local:xref"),
                uri(MAX), jnt(4)), UI_TREE_TID, null);
        final String expected = "xref\n"
                + "├─ helpRef\n"
                + "├─ mainRef\n"
                + "└─ src\n"
                + "    ├─ a_main\n"
                + "    └─ b_help";
        assertEquals(expected, tree.format());
    }

    /**
     * Two alias siblings (helpRef, mainRef) both point under local:xref/src, so
     * with xref.max=>2 the parent row folds them into one ──(2)──> rail and the
     * rendered canonical folder reports the inbound count.
     */
    @Test
    public void testXrefFoldAboveThreshold() {
        final TreeWidget tree = xrefTree(2, null);
        final String expected = "xref  ──(2)──> src\n"
                + "├─ helpRef\n"
                + "├─ mainRef\n"
                + "└─ src  ⇇2\n"
                + "    ├─ a_main\n"
                + "    └─ b_help";
        assertEquals(expected, tree.format());
    }

    /**
     * With xref.max=>3 the cluster of 2 is below the fold threshold: alias rows
     * keep per-leaf »target suffixes and each rendered canonical leaf reports ⇇1.
     */
    @Test
    public void testXrefLeafAnnotationsBelowThreshold() {
        final TreeWidget tree = xrefTree(3, null);
        final String expected = "xref\n"
                + "├─ helpRef  »b_help\n"
                + "├─ mainRef  »a_main\n"
                + "└─ src\n"
                + "    ├─ a_main  ⇇1\n"
                + "    └─ b_help  ⇇1";
        assertEquals(expected, tree.format());
    }

    /**
     * A user-supplied xref.code call replaces the default tail-segment label.
     */
    @Test
    public void testXrefCustomCodeLabel() {
        final TreeWidget tree = xrefTree(2, instLambda((lhs, inst) -> str("member-cluster")).tryToInst());
        final String expected = "xref  ──(2)──> member-cluster\n"
                + "├─ helpRef\n"
                + "├─ mainRef\n"
                + "└─ src  ⇇2\n"
                + "    ├─ a_main\n"
                + "    └─ b_help";
        assertEquals(expected, tree.format());
    }

    /**
     * Scratch-style index: an idx/Echo rec (canonical members under a deep code/...
     * path) whose field/method leaves are raw !@ auto pointers.  Rendering with
     * xref must fold the two sibling clusters into ──(2)──> rails on field/method.
     */
    @Test
    public void testXrefScratchStyleIndex() {
        Machine.write(f("local:rx/code/0/classes/Echo/0/members/0/PREFIX"), str("// prefix"));
        Machine.write(f("local:rx/code/0/classes/Echo/0/members/1/name"), str("// name"));
        Machine.write(f("local:rx/code/0/classes/Echo/0/members/4/speak"), str("// speak"));
        Machine.write(f("local:rx/code/0/classes/Echo/0/members/6/name"), str("// name"));
        final Obj idx = rec(uri("field"), rec(
                        uri("PREFIX"), auto_from_(f("local:rx/code/0/classes/Echo/0/members/0/PREFIX")).tryToInst(),
                        uri("name"), auto_from_(f("local:rx/code/0/classes/Echo/0/members/1/name")).tryToInst()),
                uri("method"), rec(
                        uri("speak"), auto_from_(f("local:rx/code/0/classes/Echo/0/members/4/speak")).tryToInst(),
                        uri("name"), auto_from_(f("local:rx/code/0/classes/Echo/0/members/6/name")).tryToInst()));
        Machine.write(f("local:rx/idx/Echo"), idx);
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("local:rx/idx/Echo"),
                uri(MAX), jnt(5),
                uri(XREF), rec(uri(MAX), jnt(2))), UI_TREE_TID, null);
        final String out = tree.format();
        assertTrue(out.contains("field  ──(2)──> members"), "field row should fold its aliases, got:\n" + out);
        assertTrue(out.contains("method  ──(2)──> members"), "method row should fold its aliases, got:\n" + out);
        assertFalse(out.contains("»"), "folded aliases should not carry leaf markers, got:\n" + out);
    }

    /* ================================================================
     * State lives in the rec, not in a Java field
     * ================================================================ */

    /**
     * {@code expand} is rec state: which branches are read past {@code max}.  Written
     * as a runtime uri it is one value; as a coefficient ({@code uri{*}}) it is many.
     * Either way the render is a function of the rec alone, so a second widget built
     * from the same map renders the same tree — the property a Java field cannot have,
     * because the widget object is re-created on every rec update.
     */
    @ParameterizedTest
    @CsvSource(value = {
            "local:chain/a              % max 1 + one expanded branch shows its child",
            "local:chain/a,local:chain  % max 1 + a multiplicity of branches (uri{*})",
    }, delimiter = '%')
    void testExpandIsRecState(final String expandSpec, final String description) {
        final Map<Obj, Obj> jvm = mutableMap(
                uri(ROOT), uri("local:chain"),
                uri(MAX), jnt(1),
                uri(EXPAND), objs(Arrays.stream(expandSpec.split(",")).map(u -> (Obj) uri(u.trim())).toArray(Obj[]::new)));
        final TreeWidget first = new TreeWidget(jvm, UI_TREE_TID, null);
        final String rendered = first.format();
        assertEquals(rendered, new TreeWidget(jvm, UI_TREE_TID, null).format(),
                description + ": two widgets over one rec render the same tree");
        assertTrue(rendered.contains("b"), description + ": the expanded branch reads past max=1, got:\n" + rendered);
        // the same rec without expand is the control: it stops at the max depth
        final Map<Obj, Obj> noExpand = mutableMap(uri(ROOT), uri("local:chain"), uri(MAX), jnt(1));
        assertFalse(new TreeWidget(noExpand, UI_TREE_TID, null).format().contains("b"),
                description + ": without expand the traversal stops at max");
    }

    /**
     * The point of the rec being the only home of state: the render is recomputed
     * from the rec on every pass, so a write to the rec shows up immediately and a
     * second widget built from the same rec renders the same tree.  A row cache or
     * an {@code expand} field would pass the first and fail the second.
     */
    @Test
    public void testTheRenderIsAFunctionOfTheRec() {
        final Map<Obj, Obj> jvm = mutableMap(uri(ROOT), uri("local:chain"), uri(MAX), jnt(1));
        final TreeWidget first = new TreeWidget(jvm, UI_TREE_TID, null);
        assertTrue(Stylable.Style.isStyle(first.at(Stylable.STYLE_KEY)),
                "construction materialises the default style into the rec: " + first);
        assertEquals(first.format(), new TreeWidget(jvm, UI_TREE_TID, null).format(),
                "two widgets over one rec render the same tree");

        final int shallow = first.rowCount();
        first.at(uri(MAX), jnt(4), Poly.MUTABLE);            // a write to the rec, mid-life
        assertTrue(first.rowCount() > shallow,
                "the traversal re-reads the rec rather than a cached row list: " + shallow + " -> " + first.rowCount());
        first.style().foreground("{{b}}").applyStyle();
        assertEquals("{{b}}", first.getStyle().foreground(), "a style write lands in the rec");
        assertTrue(first.format().contains("{{b}}"), "and the render picks it up: " + first.format());
    }

    /**
     * A HOST MAY SUPPLY THE ROWS. A tree whose children are not one space subtree (the machine tree's links hang in
     * each frame's own space) is traversed by its host, which adds the entries itself; the widget draws those rows —
     * rails and all — and a row click answers {@code on_select} with the row's {@code rel::T}, the same contract
     * TreeSelectTool's Enter gives.
     */
    @Test
    void testSuppliedEntriesAreDrawnAndAnswerOnSelect() {
        final List<CommonUtil.TreeEntry> entries = List.of(
                new CommonUtil.TreeEntry(f("/"), ".", uri("/"), 0, true, 1),
                new CommonUtil.TreeEntry(f("/a"), "a", uri("/a"), 1, true, 0));
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("/"),
                uri(MAX), jnt(0),
                uri(ON_SELECT), instLambda((lhs, inst) -> {
                    // guard: the contract check may apply the call to a probe value, so this must be total
                    if (lhs.isRel()) SELECTED = lhs.asRel().first().uriValue();
                    return noobj();
                })), UI_TREE_TID, null, new ArrayList<>(entries));

        assertEquals(List.of(".", "└─ a"), tree.rowStrings(), "supplied entries are the rows, drawn by the tree");
        assertTrue(tree.onClick(1, 0), "a row click is consumed when the rec carries on_select");
        assertEquals(f("/a"), SELECTED, "and it answers with the clicked row's rel");
        assertFalse(tree.onClick(2, 0), "a row past the entries is inert");
    }

    /**
     * A PANEL FRAMES AN ATTACHMENT. A {@code style} attachment is the panel's content: its rows are the body,
     * drawn as the attachment formatted them inside the panel's border (no re-wrap — that would break the row a
     * click maps to), and a click inside the frame is the attachment's click. That is how a popup gets a border and
     * a background without giving up the row clicks of the widget it frames.
     */
    @Test
    void testAPanelFramesItsAttachmentAndPassesTheClick() {
        final TreeWidget tree = new TreeWidget(mutableMap(
                uri(ROOT), uri("/"),
                uri(MAX), jnt(0),
                uri(ON_SELECT), instLambda((lhs, inst) -> {
                    // guard: the contract check may apply the call to a probe value, so this must be total
                    if (lhs.isRel()) SELECTED = lhs.asRel().first().uriValue();
                    return noobj();
                })), UI_TREE_TID, null, new ArrayList<>(List.of(
                new CommonUtil.TreeEntry(f("/"), ".", uri("/"), 0, true, 1),
                new CommonUtil.TreeEntry(f("/a"), "a", uri("/a"), 1, true, 0))));
        final PanelWidget panel = new PanelWidget("machines", "").style()
                .border(Border.continuous).attachment(tree, true).applyStyle();

        final String rendered = Graphitty.strip(Graphitty.string(panel.format()));
        assertTrue(rendered.contains("machines"), "the panel's title frames it: " + rendered);
        assertTrue(rendered.contains("└─ a"), "and the attachment's rows are its body: " + rendered);
        assertTrue(panel.onClick(2, 1), "a click inside the frame is the attachment's (row 2 is its second row)");
        assertEquals(f("/a"), SELECTED, "so the row's on_select fires");
        assertFalse(panel.onClick(0, 1), "the title row is the panel's chrome, not the attachment's");
    }
}
