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

package studio.phaseshift.metatron.isa.m.sys.ui;

import studio.phaseshift.metatron.BootLoader;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread;
import studio.phaseshift.metatron.isa.m.sys.ui.console.CommandPalette;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Console;
import studio.phaseshift.metatron.isa.m.sys.ui.console.Editor;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.ModalTool;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.NetworkPanelTool;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.SwipePanelWidgetTool;
import studio.phaseshift.metatron.isa.m.sys.ui.tool.TreeSelectTool;
import studio.phaseshift.metatron.isa.m.sys.ui.widget.*;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.q.QCollection.docWrap;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.mach.type.thread.VirtualThread.virtual;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;
import static studio.phaseshift.metatron.isa.m.sys.sysInstSet.SYS_ISA_TID;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
@InstSet.JREService(vid = "/m/sys/ui")
public class uiInstSet extends AbstractInstSet {

    public static final fURI UI_ISA_TID = SYS_ISA_TID.extend("ui");
    public static final fURI UI_INST_TID = UI_ISA_TID.extend("inst");

    public static final fURI UI_WIDGET_TID = UI_ISA_TID.extend("widget");
    public static Type UI_WIDGET_TYPE;
    public static final fURI UI_STYLE_TID = UI_ISA_TID.extend("style");
    public static Type UI_STYLE_TYPE;
    public static final fURI UI_ACCORDION_TID = UI_WIDGET_TID.extend("accordion_widget");
    public static Type UI_ACCORDION_TYPE;
    public static final fURI UI_PROGRESS_TID = UI_WIDGET_TID.extend("progress_widget");
    public static Type UI_PROGRESS_TYPE;
    public static final fURI UI_PROGRESS_TABLE_TID = UI_WIDGET_TID.extend("progress_table_widget");
    public static Type UI_PROGRESS_TABLE_TYPE;
    public static final fURI UI_TABLE_TID = UI_WIDGET_TID.extend("table_widget");
    public static Type UI_TABLE_TYPE;
    public static final fURI UI_TREE_TID = UI_WIDGET_TID.extend("tree_widget");
    public static Type UI_TREE_TYPE;
    public static final fURI UI_SELECTOR_TID = UI_WIDGET_TID.extend("selector_widget");
    public static Type UI_SELECTOR_TYPE;
    public static final fURI UI_PANEL_TID = UI_WIDGET_TID.extend("panel_widget");
    public static Type UI_PANEL_TYPE;
    public static final fURI UI_GRID_TID = UI_WIDGET_TID.extend("grid_widget");
    public static Type UI_GRID_TYPE;
    public static final fURI UI_MATRIX_TID = UI_WIDGET_TID.extend("matrix_widget");
    public static Type UI_MATRIX_TYPE;
    public static final fURI UI_LABEL_LINE_TID = UI_WIDGET_TID.extend("label_line_widget");
    public static Type UI_LABEL_LINE_TYPE;
    public static final fURI UI_MENU_BAR_TID = UI_WIDGET_TID.extend("menu_bar_widget");
    public static Type UI_MENU_BAR_TYPE;
    public static final fURI UI_TREE_SELECT_TOOL_TID = UI_WIDGET_TID.extend("tree_select_widget");
    public static Type UI_TREE_SELECT_TOOL_TYPE;
    public static final fURI UI_NETWORK_PANEL_TID = UI_WIDGET_TID.extend("network_panel_tool");
    public static Type UI_NETWORK_PANEL_TYPE;
    public static final fURI UI_SWIPE_PANEL_TID = UI_WIDGET_TID.extend("swipe_panel_widget");
    public static Type UI_SWIPE_PANEL_TYPE;
    public static final fURI UI_MODAL_TID = UI_WIDGET_TID.extend("modal_widget");
    public static Type UI_MODAL_TYPE;
    public static final fURI UI_STACK_BAR_TID = UI_WIDGET_TID.extend("stack_bar_widget");
    public static Type UI_STACK_BAR_TYPE;
    public static final fURI UI_ANCHOR_TID = UI_ISA_TID.extend("anchor");
    public static Type UI_ANCHOR_TYPE;
    public static final fURI UI_CONSOLE_TID = UI_ISA_TID.extend("console");
    public static Type UI_CONSOLE_TYPE;


    public uiInstSet() {
        super(mutableMap(uri(PATTERN), uri(UI_ISA_TID.extend(ALL))), INSTSET_TID, UI_ISA_TID);
    }

    @Override
    public void setup() {
        this.jvm().putAll(new LinkedHashMap<>(Map.of(
                uri(TYPE), lst(
                        UI_CONSOLE_TYPE = TypeBuilder.build()
                                .tid(REC_TID)
                                .vid(UI_CONSOLE_TID, "a terminal user interface")
                                .constructor(arg -> {
                                    // a compile (-c) is never interactive: the console a boot opens is not built
                                    if (BootLoader.COMPILING)
                                        return arg;
                                    final Console console = new Console(arg.as(), arg.vid());
                                    final CommandPalette palette = new CommandPalette(console);
                                    palette.attach(rec());
                                    palette.bindKeys(console.getWidgets());
                                    final VirtualThread repl = virtual(instLambda((_lhs, inst2) -> {
                                        console.run();
                                        return noobj();
                                    }));
                                    Console.CONSOLE_THREAD_VID = repl.vid();
                                    docWrap(repl, "console repl").applyAsync();
                                    return docWrap(console, "a user terminal repl", ":help");
                                }).create(),
                        UI_ANCHOR_TYPE = TypeBuilder.build()
                                .tid(URI_TID)
                                .vid(UI_ANCHOR_TID, "a float anchor position")
                                .isaPredicate(union_(Arrays.stream(FloatingSurface.Anchor.values())
                                        .map(a -> uri(a.name().toLowerCase()))
                                        .toArray(Obj[]::new)))
                                .create(),
                        UI_STYLE_TYPE = TypeBuilder.build()
                                        .tid(REC_TID)
                                        .vid(UI_STYLE_TID)
                                        .isaPredicate(rec(
                                                uri("border").maybe().asUri(), STR_TYPE,
                                                uri("background").maybe(), STR_TYPE,
                                                uri("foreground").maybe(), STR_TYPE,
                                                uri("divider").maybe(), STR_TYPE,
                                                uri("headerDivider").maybe(), STR_TYPE,
                                                uri("pointer").maybe(), STR_TYPE,
                                                uri("leftMargin").maybe(), INT_TYPE,
                                                uri("rightMargin").maybe(), INT_TYPE,
                                                uri("topMargin").maybe(), INT_TYPE,
                                                uri("bottomMargin").maybe(), INT_TYPE,
                                                uri("anchor").maybe(), UI_ANCHOR_TYPE,
                                                uri("width").maybe(), INT_TYPE,
                                                uri("height").maybe(), INT_TYPE,
                                                uri("top").maybe(), INT_TYPE,
                                                uri("left").maybe(), INT_TYPE,
                                                uri("zIndex").maybe(), INT_TYPE,
                                                uri("scroll").maybe(), ALL_TYPE.orElse(id_().tryToInst()),
                                                uri("scrollX").maybe(), INT_TYPE,
                                                uri("scrollY").maybe(), INT_TYPE,
                                                uri("wordWrap").maybe(), BOOL_TYPE))
                                        .constructor(arg -> Stylable.Style.from(arg.asRec()))
                                        .refinement("maybe an obj", "a style obj", mutableMap(
                                        uri("border").maybe().asUri(), "the border style of the widget (e.g. border::none, border::simple, etc.)",
                                        uri("background").maybe(), "the background color of the widget",
                                        uri("foreground").maybe(), "the foreground color of the widget",
                                        uri("divider").maybe(), "the divider character used in the widget",
                                        uri("headerDivider").maybe(), "the header divider character used in the widget",
                                        uri("pointer").maybe(), "the pointer character used in the widget",
                                        uri("leftMargin").maybe(), "the left margin of the widget",
                                        uri("rightMargin").maybe(), "the right margin of the widget",
                                        uri("topMargin").maybe(), "the top margin of the widget",
                                        uri("bottomMargin").maybe(), "the bottom margin of the widget",
                                        uri("anchor").maybe(), "float anchor: top_left, top_middle, top_right, middle, bottom_left, bottom_middle, bottom_right",
                                        uri("width").maybe(), "display width override in columns (0 = natural)",
                                        uri("height").maybe(), "viewport height in rows (0 = natural); content taller than this scrolls rather than being dropped",
                                        uri("top").maybe(), "row offset from anchor edge (CSS top)",
                                        uri("left").maybe(), "col offset from anchor edge (CSS left)",
                                        uri("zIndex").maybe(), "render order among floating widgets: higher = drawn later (on top); default 0",
                                        uri("scroll").maybe(), "scroll axes: scroll=>union(x,y) (both, the default), union(y) (vertical only), none (off)",
                                        uri("scrollX").maybe(), "initial horizontal scroll offset (column shown at the left edge)",
                                        uri("scrollY").maybe(), "initial vertical scroll offset (body row shown at the top); 0 = newest content",
                                        uri("wordWrap").maybe(), "wrap long body lines (default true); false keeps one line per entry and elides the overflow with …"))
                                        .desc("a widget style specification")
                                        .create(),
                        UI_WIDGET_TYPE = TypeBuilder.build()
                                        .tid(REC_TID)
                                        .vid(UI_WIDGET_TID, "the base widget type")
                                        .isaPredicate(rec(uri(STYLE).maybe().asUri(), T(UI_STYLE_TID)), Map.of(uri(STYLE).maybe(), "the style specification for the widget"))
                                        .create(),
                        UI_ACCORDION_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_ACCORDION_TID)
                                        .isaPredicate(rec(
                                                uri(TITLE).maybe().asUri(), STR_TYPE,
                                                uri(BODY).maybe(), T(STR_TID.maybeSome())))
                                        .constructor(arg -> new AccordionWidget(arg.jvm(), UI_ACCORDION_TID, arg.vid()))
                                        .refinement("maybe an obj", "an accordion obj", Map.of(
                                        uri(TITLE).maybe().asUri(), "the title of the accordion",
                                        uri(BODY).maybe(), "the body content of the accordion"))
                                        .desc("an expandable/collapsible accordion widget")
                                        .create(),
                        UI_PROGRESS_TABLE_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_PROGRESS_TABLE_TID, "a table of progress bars")
                                        .isaPredicate(rec(
                                                uri(HEADER).maybe().asUri(), LST_TYPE,
                                                uri(ROW).maybe(), LST_TYPE))
                                        .constructor(arg -> new ProgressTableWidget(arg.recValue(), UI_PROGRESS_TABLE_TID, arg.vid()))
                                        .example("progress_table::[row=>[[text=>'layer1',percent=>58.0],[text=>'layer2',percent=>23.0]]].run()")
                                        .create(),
                        UI_TABLE_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_TABLE_TID)
                                        .isaPredicate(rec(
                                                uri(HEADER).maybe().asUri(), LST_TYPE,
                                                uri(ROW).maybe(), T(LST_TID.maybeSome()),
                                                // the data behind each displayed row, never drawn
                                                uri(METADATA).maybe(), T(LST_TID.maybeSome())))
                                        .constructor(arg -> new TableWidget(arg.asRec().jvm(), UI_TABLE_TID, arg.vid()))
                                        .refinement("maybe an obj", "a table widget", Map.of(uri(HEADER).maybe().asUri(), "a lst of obj table headers",
                                        uri(ROW).maybe(), "a lst of poly table rows",
                                        uri(METADATA).maybe(), "a lst of rows of data behind the display"))
                                        .desc("a tabular data widget")
                                        .create(),
                        UI_TREE_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_TREE_TID)
                                        .isaPredicate(rec(
                                                uri(ROOT), URI_TYPE,
                                                uri(MAX), INT_TYPE,
                                                uri(CODE).maybe(), ALL_TYPE.orElse(id_().tryToInst()),
                                                uri(ON_SELECT).maybe(), ALL_TYPE.orElse(id_().tryToInst()),
                                                // keys the widget reads: declaring them makes the
                                                // contract explicit and their value types checked
                                                uri(FLATTEN).maybe(), BOOL_TYPE,
                                                uri(XREF).maybe(), REC_TYPE,
                                                uri(EXPAND).maybe(), T(URI_TID.maybeSome())))
                                        .constructor(arg -> new TreeWidget(arg.as().jvm(), UI_TREE_TID, arg.vid()))
                                        .refinement("maybe an obj", "a tree widget", Map.of(uri(ROOT), "the root uri to traverse from",
                                        uri(MAX), "the max depth to traverse",
                                        uri(CODE).maybe(), "transform obj prior to insertion into tree (default _)",
                                        uri(ON_SELECT).maybe(), "instruction called on a row click with the row's rel::T (default: no click affordance)",
                                        uri(FLATTEN).maybe(), "fold single-folder chains into one path row (default false)",
                                        uri(XREF).maybe(), "xref=>[max=>N, code=><call>] cross-reference decoration",
                                        uri(EXPAND).maybe(), "branch uris whose children are read regardless of max"))
                                        .desc("the root uri space is traversed to specified depth generating a tree data structure")
                                        .create(),
                        UI_SELECTOR_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_SELECTOR_TID)
                                        .isaPredicate(rec())
                                        .constructor(arg -> new Selector(arg.asRec().jvm(), UI_SELECTOR_TID, arg.vid()))
                                        .refinement("maybe an obj", "a selector widget", Map.of())
                                        .desc("an interactive item selector widget")
                                        .create(),
                        UI_PANEL_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_PANEL_TID)
                                        .isaPredicate(rec(
                                                uri(TITLE).maybe().asUri(), STR_TYPE,
                                                uri(BODY).maybe(), T(STR_TID.maybeSome())))
                                        .constructor(arg -> new PanelWidget(arg.asRec().jvm(), UI_PANEL_TID, arg.vid()))
                                        .refinement("rec", "panel", Map.of(
                                        uri(TITLE).maybe(), "the title of the panel",
                                        uri(BODY).maybe(), "the body content of the panel"))
                                        .desc("a simple bordered UI panel widget")
                                        .create(),
                        UI_GRID_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_GRID_TID)
                                        .isaPredicate(rec(
                                                (Obj) uri("grid").maybe(), LST_TYPE))
                                        .constructor(arg -> new GridWidget(arg.asRec().jvm(), UI_GRID_TID, arg.vid()))
                                        .refinement("maybe an obj", "a grid of widgets", Map.of(
                                        uri("grid").maybe(), "a lst of rows, each row a lst of cell widgets"))
                                        .desc("a grid of rows x cols of embedded, runnable widgets")
                                        .create(),
                        UI_MATRIX_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_MATRIX_TID)
                                        .isaPredicate(rec(
                                                (Obj) uri("grid").maybe(), LST_TYPE,
                                                uri(TITLE).maybe().asUri(), STR_TYPE))
                                        .constructor(arg -> new MatrixWidget(arg.asRec().jvm(), UI_MATRIX_TID, arg.vid()))
                                        .refinement("maybe an obj", "a matrix of glyphs", Map.of(
                                        uri("grid").maybe(), "a lst of rows, each row a lst of glyph strs — cell (row,col) draws in the col-th column of row-th line",
                                        uri(TITLE).maybe(), "the title drawn in the top border"))
                                        .desc("a matrix of glyphs: a lst of lsts of characters drawn as a rectangular face (cell (row,col) is one-to-one with the drawn grid), styled like every other widget, plus a latched update(row,col,glyph) member that repaints one cell without a whole pass")
                                        .create(),
                        UI_LABEL_LINE_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_LABEL_LINE_TID)
                                        .isaPredicate(rec(
                                                uri(BODY).maybe().asUri(), STR_TYPE,
                                                uri(KEY).maybe(), URI_TYPE,
                                                uri(ON_KEY).maybe(), ALL_TYPE))
                                        .constructor(arg -> new LabelLineWidget(arg.asRec().jvm(), UI_LABEL_LINE_TID, arg.vid()))
                                        .refinement("maybe an obj", "a label line widget", Map.of(
                                        uri(BODY).maybe(), "the text body displayed on the label",
                                        uri(KEY).maybe(), "the keyboard combo that triggers the line (alt_m)",
                                        uri(ON_KEY).maybe(), "the instruction applied when its key is pressed"))
                                        .desc("a single-line text label widget")
                                        .create(),
                        UI_MENU_BAR_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_MENU_BAR_TID)
                                        .isaPredicate(rec(
                                                (Obj) uri("height").maybe(), INT_TYPE,
                                                uri("lines").maybe(), LST_TYPE))
                                        .constructor(arg -> new MenuBarWidget(arg.asRec().jvm(), UI_MENU_BAR_TID, arg.vid()))
                                        .refinement("maybe an obj", "a menu bar widget", Map.of(
                                        uri("height").maybe(), "the interior height of the menu bar in rows",
                                        uri("lines").maybe(), "a lst of line widgets laid out across the bar"))
                                        .desc("a menu bar pinned to the top of the terminal")
                                        .create(),
                        UI_TREE_SELECT_TOOL_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_TREE_SELECT_TOOL_TID)
                                        .isaPredicate(rec(
                                                uri(ROOT), URI_TYPE,
                                                uri(MAX), INT_TYPE,
                                                uri(ON_SELECT).maybe(), ALL_TYPE.orElse(id_().tryToInst()),
                                                uri(LABEL).maybe(), ALL_TYPE.orElse(id_().tryToInst())))
                                        .constructor(arg -> new TreeSelectTool(arg.jvm(), UI_TREE_SELECT_TOOL_TID, arg.vid()))
                                        .refinement("maybe an obj", "a tree select tool", Map.of(uri(ROOT), "the root uri to traverse from",
                                        uri(MAX), "the max depth to traverse",
                                        uri(ON_SELECT).maybe(), "instruction called on Enter with the selected node's rel::T (default: identity)",
                                        uri(LABEL).maybe(), "instruction called on each tree node's obj to produce a suffix label (default: identity)"))
                                        .desc("an interactive tree browser: arrow keys navigate, Enter fires on_select on selected node, right/left expand/contract, label suffixes each node")
                                        .create(),
                        UI_SWIPE_PANEL_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_SWIPE_PANEL_TID)
                                        .isaPredicate(rec(uri(OBJ).maybe().asUri(), LST_TYPE))
                                        .constructor(arg -> new SwipePanelWidgetTool(arg.jvm(), UI_SWIPE_PANEL_TID, arg.vid()))
                                        .refinement("lst of objs", "a swipe panel widget tool", Map.of(uri(OBJ).maybe(), "the list of objs to swipe through"))
                                        .desc("a left-right swipe panel: arrow keys navigate, pgup/pgdn jump ±5, ctrl-d quits; displays each obj in a PanelWidget with docq+Highlighter formatting")
                                        .create(),
                        UI_MODAL_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_MODAL_TID)
                                        .isaPredicate(rec(
                                                uri(TITLE).maybe().asUri(), STR_TYPE,
                                                uri(BODY).maybe(), T(STR_TID.maybeSome())))
                                        .constructor(arg -> new ModalTool(arg.jvm(), UI_MODAL_TID, arg.vid()))
                                        .refinement("rec", "modal", Map.of(
                                        uri(TITLE).maybe(), "the title of the modal",
                                        uri(BODY).maybe(), "the body content of the modal"))
                                        .desc("a modal popup panel: space/enter/ctrl-d dismisses")
                                        .create(),
                        UI_NETWORK_PANEL_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_NETWORK_PANEL_TID)
                                        .isaPredicate(rec(
                                                uri(MAX).maybe().asUri(), INT_TYPE,
                                                uri(PAUSE).maybe(), BOOL_TYPE,
                                                uri(PEER).maybe(), URI_TYPE,
                                                uri(TITLE).maybe().asUri(), STR_TYPE,
                                                uri(STYLE).maybe().asUri(), T(UI_STYLE_TID)))
                                        .constructor(arg -> new NetworkPanelTool(arg.jvm(), UI_NETWORK_PANEL_TID, arg.vid()))
                                        .refinement("maybe an obj", "a network panel tool", Map.of(
                                        uri(MAX).maybe(), "body rows drawn (default 12)",
                                        uri(PAUSE).maybe(), "freeze what the panel draws, without stopping the capture",
                                        uri(PEER).maybe(), "draw only the lanes whose name contains this",
                                        uri(TITLE).maybe(), "the accordion header's title (default \"net\")",
                                        uri(STYLE).maybe(), "the panel's style: anchor places it, width/height size it"))
                                        .desc("a live, foldable accordion view of the exchanges between this machine and its peers; `.display()` it to watch, `@<panel> >>= [paused=>true]` to hold it still, `@<panel> >>= [expanded=>false]` to fold it")
                                        .create(),
                        UI_STACK_BAR_TYPE = TypeBuilder.build()
                                        .tid(UI_WIDGET_TID)
                                        .vid(UI_STACK_BAR_TID)
                                        .isaPredicate(rec(
                                                uri(DATA).maybe().asUri(), REC_TYPE,
                                                uri(CONTEXT).maybe(), INT_TYPE,
                                                uri(TOTAL).maybe(), INT_TYPE))
                                        .constructor(arg -> new StackBarWidget(arg.asRec().jvm(), UI_STACK_BAR_TID, arg.vid()))
                                        .refinement("maybe an obj", "a stack bar widget", Map.of(
                                        uri(DATA).maybe(), "the sections: [key => int], each labelled by its key and drawn smallest first, largest last; the reserved key <> (the empty uri) is the what-is-left section — drawn last, wearing the unused section's style (dark by default)",
                                        uri(CONTEXT).maybe(), "the denominator: the bar spans it, the rest is the unused tail, and total/context is the percent; absent = a composition (the data fills the bar, no percent, no tail)",
                                        uri(TOTAL).maybe(), "the numerator of the percent (default: the sum of the data)"))
                                        .desc("a general single-line stacked bar; only the data is specified — the rec is open world: pre=/post= framing content (a str, or a dereference such as post=>!*/usr/dr/context_window), style.width the width of the bar, and style.section the per-section styles: [name => style::T] (body => the label painted, else the key name; foreground/background the fragments around it; width its own width) — the reserved key unused styles the unused / what-is-left section")
                                        .create()),

                uri(INST), lst(
                        docWrap(instC(AS_INST_TID.dom(UI_WIDGET_TID).rng(STR_TID), lst(STR_TYPE), (lhs, inst) -> {
                            final String widgetString = ((Widget<?>) lhs).format();
                            return str("\n" + widgetString + "\n");
                        }), "map a widget to a str::T representation not anchored to a canvas. useful for embedding widget text into other objs."),
                        docWrap(instC(UI_INST_TID.extend("display").dom(UI_WIDGET_TID).rng(NOOBJ_TID), lst(), (lhs, inst) -> {
                            final Widget<?> widget = (Widget<?>) lhs;
                            widget.run();
                            widget.close();
                            return noobj();
                        }), "run the widget (display-only render once; interactive enter modal loop; floats if the style has a float anchor set)"),
                        docWrap(instC(UI_INST_TID.extend("nano").dom(ALL.maybe()).rng(ALL.maybe()), lst(), (lhs, inst) -> {
                            try {
                                final File file = Editor.createObjFile(lhs);
                                Editor.of(Console.LOCAL_INSTANCE, file);
                                return ObjmtronSerializer.parse(Files.readString(file.toPath()).trim());
                            } catch (final IOException e) {
                                throw MTronException.of(e);
                            }
                        }), "open a nano-like editor for the obj"),
                        docWrap(instC(UI_INST_TID.extend("less").dom(STR_TID).rng(NOOBJ_TID), lst(isa_(T(INT_TID)).else_(jnt(10))), (lhs, inst) -> {
                            Scanner scanner = new Scanner(System.in);
                            final int pageSize = inst.arg(0).orElse(jnt(100)).intValue().intValue();
                            final AtomicInteger page = new AtomicInteger(0);
                            final AtomicInteger counter = new AtomicInteger(0);
                            Arrays.stream(lhs.strValue().split("\n")).forEach(line -> {
                                if (counter.getAndIncrement() < pageSize) {
                                    LOG.none(line + "\n");
                                } else {
                                    LOG.none("{{g}}<{{m}}page %s{{g}}>{{X}}\n", page.incrementAndGet());
                                    scanner.nextLine();
                                    LOG.none("{{^2&-X-&v1}}");
                                    counter.set(0);
                                }
                            });
                            return noobj();
                        }), "an str to page", "noobj terminal", Map.of(jnt(0), "number of lines per page"), "a \\(f(x) \\mapsto \\emptyset\\) terminal page through the lines of an str"))
        )));
        docWrap(this, "terminal widgets to spruce up the metatron");
        super.setup();
    }
}
