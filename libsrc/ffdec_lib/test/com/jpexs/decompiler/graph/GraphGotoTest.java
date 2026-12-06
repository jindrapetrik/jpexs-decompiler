/*
 *  Copyright (C) 2010-2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3.0 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.BaseLocalData;
import com.jpexs.decompiler.flash.abc.avm2.model.ReturnVoidAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.ThrowAVM2Item;
import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.ActionGraphSource;
import com.jpexs.decompiler.flash.action.special.ActionEnd;
import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf4.ActionTrace;
import com.jpexs.decompiler.graph.model.GotoItem;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.LabelItem;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.CommentItem;
import com.jpexs.decompiler.graph.model.ScriptEndItem;
import com.jpexs.decompiler.graph.model.TrueItem;
import com.jpexs.decompiler.graph.model.UniversalLoopItem;
import com.jpexs.decompiler.graph.model.NotItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.helpers.utf8.Utf8Helper;
import com.jpexs.helpers.Reference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.Test;
import org.testng.annotations.DataProvider;

/** Regression tests for goto processing. */
public class GraphGotoTest {

    @DataProvider(name = "loopBreakJumpTargets")
    public Object[][] loopBreakJumpTargets() {
        return new Object[][]{{"same", true}, {"direct", true}, {"chain", true}, {"nested", true},
            {"side effect", false}, {"conditional", false}, {"multiple instructions", false},
            {"cycle", false}, {"inactive", false}};
    }

    @Test(dataProvider = "loopBreakJumpTargets", timeOut = 10000)
    public void testLoopExitThroughJumpAliasEmitsBreakWithoutDuplicatingTail(String kind, boolean expectBreak) throws InterruptedException {
        List<Action> actions = new ArrayList<>(Arrays.asList(new ActionJump(0, Utf8Helper.charsetName),
                new ActionJump(0, Utf8Helper.charsetName), new ActionEnd(), new ActionEnd(), new ActionEnd()));
        if (kind.equals("side effect")) {
            actions.set(0, new ActionTrace());
        } else if (kind.equals("conditional")) {
            actions.set(0, new ActionIf(0, Utf8Helper.charsetName));
        }
        Action.setActionsAddresses(actions, 0);
        GraphSource source = new ActionGraphSource("", false, actions, 10,
                new HashMap<>(), new HashMap<>(), new HashMap<>(), Utf8Helper.charsetName, 0);
        Graph graph = new Graph(null, source, Collections.emptyList(), 0);
        GraphPart exit = new GraphPart(0, kind.equals("multiple instructions") ? 1 : 0);
        GraphPart middle = new GraphPart(1, 1);
        GraphPart target = new GraphPart(2, 2);
        GraphPart header = new GraphPart(3, 3);
        GraphPart otherHeader = new GraphPart(4, 4);
        exit.nextParts.add(kind.equals("direct") ? target : middle);
        middle.nextParts.add(kind.equals("cycle") ? exit : target);
        Loop loop = new Loop(42, header, kind.equals("same") ? target : exit);
        loop.phase = kind.equals("inactive") ? 2 : 1;
        List<Loop> loops = new ArrayList<>(Collections.singletonList(loop));
        if (kind.equals("nested")) {
            Loop inner = new Loop(43, otherHeader, header);
            inner.phase = 1;
            loops.add(inner);
        }
        CommentItem after = new CommentItem("shared tail");
        List<GraphTargetItem> shared = commands(after);
        HashMap<GraphPart, List<GraphTargetItem>> partCodes = new HashMap<>();
        partCodes.put(target, shared);
        HashMap<GraphPart, Integer> partPositions = new HashMap<>();
        partPositions.put(target, 0);
        List<GraphTargetItem> result = graph.printGraph(new Reference<>(false), new ArrayList<>(), partCodes,
                partPositions, new HashSet<>(Collections.singletonList(target)), new BaseLocalData() { },
                new TranslateStack("test"), new HashSet<>(Arrays.asList(exit, middle, target, header, otherHeader)),
                null, target, Collections.emptyList(), Collections.emptyList(), loops, Collections.emptyList(), 0, "test");
        Assert.assertEquals(result.size(), 1);
        if (expectBreak) {
            Assert.assertTrue(result.get(0) instanceof BreakItem);
            Assert.assertEquals(((BreakItem) result.get(0)).loopId, 42);
            Assert.assertEquals(shared, Collections.singletonList(after));
        } else {
            Assert.assertTrue(result.get(0) instanceof GotoItem, "A nonempty or unrelated exit must remain a goto");
        }
        Assert.assertEquals(countIdentity(shared, after), 1);
        Assert.assertEquals(countIdentity(result, after), 0);
    }

    @DataProvider(name = "stackScopeEnds")
    public Object[][] stackScopeEnds() {
        return new Object[][]{{false, false, false}, {false, false, true}, {true, false, false},
            {true, false, true}, {true, true, false}, {true, true, true}};
    }

    @Test(dataProvider = "stackScopeEnds")
    public void testSharedGraphEndPreservesValuesButReturnStillDiscardsThem(boolean shared, boolean returning, boolean queued) {
        TranslateStack stack = new TranslateStack("test");
        stack.preserveStackOnScriptEnd = shared;
        List<GraphTargetItem> output = commands();
        stack.setConnectedOutput(0, output, null);
        GraphTargetItem first = new TrueItem(null, null, null);
        GraphTargetItem second = new TrueItem(null, null, null);
        GraphTargetItem end = returning ? new ReturnVoidAVM2Item(null, null) : new ScriptEndItem(null);
        stack.push(first);
        stack.push(second);
        Assert.assertEquals(((TranslateStack) stack.clone()).preserveStackOnScriptEnd, shared);
        if (queued) {
            stack.addToOutput(end);
        } else {
            output.add(end);
            stack.finishBlock(output);
        }
        Assert.assertTrue(stack.isEmpty());
        Assert.assertEquals(output.size(), 3);
        Assert.assertSame(output.get(2), end);
        if (shared && !returning) {
            Assert.assertTrue(output.get(0) instanceof PushItem);
            Assert.assertTrue(output.get(1) instanceof PushItem);
            Assert.assertSame(output.get(0).value, first);
            Assert.assertSame(output.get(1).value, second);
        } else {
            Assert.assertSame(output.get(0), first);
            Assert.assertSame(output.get(1), second);
        }
    }

    private List<GraphTargetItem> commands(GraphTargetItem... items) {
        return new GraphPartMarkedArrayList<>(Arrays.asList(items));
    }

    private void removeUnreachable(List<GraphTargetItem> commands) {
        new Graph(null, null, Collections.emptyList(), 0).removeUnreachableCommands(commands);
    }

    private void structureTails(List<GraphTargetItem> root, List<Loop> loops) throws ReflectiveOperationException {
        Method structure = Graph.class.getDeclaredMethod("structureSharedConditionalTails", List.class, List.class, List.class);
        structure.setAccessible(true);
        structure.invoke(new Graph(null, null, Collections.emptyList(), 0), root, root, loops);
    }

    private int countIdentity(List<GraphTargetItem> commands, GraphTargetItem target) {
        int count = 0;
        for (GraphTargetItem item : commands) {
            if (item == target) {
                count++;
            }
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    count += countIdentity(sub, target);
                }
            }
        }
        return count;
    }

    @DataProvider(name = "sharedTailSides")
    public Object[][] sharedTailSides() {
        List<Object[]> result = new ArrayList<>();
        for (boolean targetTrue : new boolean[]{false, true}) {
            for (boolean jumpTrue : new boolean[]{false, true}) {
                for (boolean prefix : new boolean[]{false, true}) {
                    result.add(new Object[]{targetTrue, jumpTrue, prefix});
                }
            }
        }
        return result.toArray(new Object[0][]);
    }

    @Test(dataProvider = "sharedTailSides")
    public void testConditionalSharedTailPreservesJumpPrefixOnce(boolean targetTrue, boolean jumpTrue, boolean prefix) throws ReflectiveOperationException {
        GraphTargetItem before = new CommentItem("before");
        GraphTargetItem after = new CommentItem("after");
        GraphTargetItem first = new CommentItem("first branch");
        GraphTargetItem second = new CommentItem("second branch");
        GraphTargetItem shared = new CommentItem("shared");
        IfItem nested = new IfItem(null, null, null, new TrueItem(null, null, null), commands(new CommentItem("nested")), commands());
        LabelItem label = new LabelItem(null, null, null, "shared");
        GotoItem jump = new GotoItem(null, null, null, "shared");
        TrueItem condition = new TrueItem(null, null, null);
        List<GraphTargetItem> jumping = prefix ? commands(second, nested, jump) : commands(jump);
        IfItem gate = new IfItem(null, null, null, condition,
                jumpTrue ? jumping : commands(), jumpTrue ? commands() : jumping);
        List<GraphTargetItem> target = commands(first, label, shared);
        IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null),
                targetTrue ? target : commands(gate), targetTrue ? commands(gate) : target);
        List<GraphTargetItem> root = commands(before, branch, after);
        List<Loop> loops = new ArrayList<>();
        structureTails(root, loops);
        Assert.assertSame(root.get(0), before);
        Assert.assertSame(root.get(2), after);
        Assert.assertTrue(root.get(1) instanceof UniversalLoopItem);
        UniversalLoopItem loop = (UniversalLoopItem) root.get(1);
        Assert.assertEquals(loops.size(), 1);
        Assert.assertSame(loop.commands.get(0), branch);
        Assert.assertSame(loop.commands.get(1), shared);
        Assert.assertTrue(loop.commands.get(2) instanceof BreakItem);
        Assert.assertEquals(target, Collections.singletonList(first));
        Assert.assertEquals(countIdentity(root, shared), 1);
        Assert.assertEquals(countIdentity(root, first), 1);
        Assert.assertEquals(countIdentity(root, jump), 0);
        Assert.assertEquals(countIdentity(root, label), 0);
        if (prefix) {
            Assert.assertSame(gate.expression, condition);
            Assert.assertEquals(jumping, Arrays.asList(second, nested));
            Assert.assertEquals(countIdentity(root, second), 1);
            Assert.assertEquals(countIdentity(root, nested), 1);
        } else if (jumpTrue) {
            Assert.assertTrue(gate.expression instanceof NotItem);
            Assert.assertSame(gate.expression.value, condition);
        }
        List<GraphTargetItem> skipping = prefix && jumpTrue ? gate.onFalse : gate.onTrue;
        Assert.assertEquals(skipping.size(), 1);
        Assert.assertTrue(skipping.get(0) instanceof BreakItem);
        Assert.assertEquals(((BreakItem) skipping.get(0)).loopId, loop.loop.id);
    }

    @DataProvider(name = "sharedTailPrefixTransfers")
    public Object[][] sharedTailPrefixTransfers() {
        return new Object[][]{{new BreakItem(null, null, null, 0)}, {new ContinueItem(null, null, null, 0)},
            {new ReturnVoidAVM2Item(null, null)}, {new ThrowAVM2Item(null, null, new TrueItem(null, null, null))},
            {new GotoItem(null, null, null, "elsewhere")}};
    }

    @Test(dataProvider = "sharedTailPrefixTransfers")
    public void testConditionalSharedTailRejectsTransferringPrefix(GraphTargetItem transfer) throws ReflectiveOperationException {
        LabelItem label = new LabelItem(null, null, null, "shared");
        GotoItem jump = new GotoItem(null, null, null, "shared");
        List<GraphTargetItem> jumping = commands(transfer, jump);
        IfItem gate = new IfItem(null, null, null, new TrueItem(null, null, null), jumping, commands());
        List<GraphTargetItem> target = commands(new CommentItem("first"), label, new CommentItem("shared"));
        IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null), target, commands(gate));
        List<GraphTargetItem> root = commands(branch);
        structureTails(root, new ArrayList<>());
        Assert.assertSame(root.get(0), branch);
        Assert.assertSame(target.get(1), label);
        Assert.assertEquals(jumping, Arrays.asList(transfer, jump));
    }

    @DataProvider(name = "conditionalTailGuards")
    public Object[][] conditionalTailGuards() {
        return new Object[][]{{"external jump"}, {"duplicate label"}, {"break"}, {"other jump"}, {"nested loop"}};
    }

    @Test(dataProvider = "conditionalTailGuards")
    public void testConditionalSharedTailKeepsOtherEntriesAndControlScopes(String guard) throws ReflectiveOperationException {
        GraphTargetItem prefix = new CommentItem("prefix");
        if (guard.equals("break")) {
            prefix = new BreakItem(null, null, null, 1);
        } else if (guard.equals("other jump")) {
            prefix = new GotoItem(null, null, null, "other");
        } else if (guard.equals("nested loop")) {
            prefix = new UniversalLoopItem(null, null, null, new Loop(1, null, null),
                    commands(new BreakItem(null, null, null, 1)));
        }
        LabelItem label = new LabelItem(null, null, null, "shared");
        GotoItem jump = new GotoItem(null, null, null, "shared");
        IfItem gate = new IfItem(null, null, null, new TrueItem(null, null, null), commands(jump), commands());
        List<GraphTargetItem> target = commands(prefix, label, new CommentItem("shared"));
        List<GraphTargetItem> originalTarget = new ArrayList<>(target);
        IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null), target, commands(gate));
        List<GraphTargetItem> root = commands(branch);
        if (guard.equals("external jump")) {
            root.add(new GotoItem(null, null, null, "shared"));
        } else if (guard.equals("duplicate label")) {
            root.add(new LabelItem(null, null, null, "shared"));
        }
        Method structure = Graph.class.getDeclaredMethod("structureSharedConditionalTails", List.class, List.class, List.class);
        structure.setAccessible(true);
        structure.invoke(new Graph(null, null, Collections.emptyList(), 0), root, root, new ArrayList<Loop>());
        Assert.assertSame(root.get(0), branch);
        Assert.assertEquals(target, originalTarget);
        Assert.assertSame(gate.onTrue.get(0), jump);
    }

    @Test
    public void testNestedConditionalTailMovesMultipleEntriesOnlyOnce() throws ReflectiveOperationException {
        for (boolean targetTrue : new boolean[]{false, true}) {
            LabelItem label = new LabelItem(null, null, null, "shared");
            GotoItem firstJump = new GotoItem(null, null, null, "shared");
            GotoItem secondJump = new GotoItem(null, null, null, "shared");
            CommentItem first = new CommentItem("first");
            CommentItem second = new CommentItem("second");
            CommentItem shared = new CommentItem("shared");
            IfItem gate = new IfItem(null, null, null, new TrueItem(null, null, null),
                    commands(first, firstJump), commands(second, secondJump));
            List<GraphTargetItem> target = commands(new CommentItem("prefix"), label, shared);
            List<GraphTargetItem> other = commands(new CommentItem("other prefix"), gate);
            IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null),
                    targetTrue ? target : other, targetTrue ? other : target);
            List<GraphTargetItem> root = commands(branch);
            List<Loop> loops = new ArrayList<>();
            structureTails(root, loops);
            Assert.assertEquals(loops.size(), 2);
            Assert.assertTrue(root.get(0) instanceof UniversalLoopItem);
            UniversalLoopItem skip = (UniversalLoopItem) root.get(0);
            UniversalLoopItem join = (UniversalLoopItem) skip.commands.get(0);
            Assert.assertSame(join.commands.get(0), branch);
            Assert.assertSame(skip.commands.get(1), shared);
            Assert.assertEquals(countIdentity(root, label), 0);
            Assert.assertEquals(countIdentity(root, firstJump), 0);
            Assert.assertEquals(countIdentity(root, secondJump), 0);
            for (GraphTargetItem once : Arrays.asList(first, second, shared, gate, branch)) {
                Assert.assertEquals(countIdentity(root, once), 1);
            }
            Assert.assertEquals(((BreakItem) gate.onTrue.get(1)).loopId, join.loop.id);
            Assert.assertEquals(((BreakItem) gate.onFalse.get(1)).loopId, join.loop.id);
        }
    }

    @DataProvider(name = "nestedTailGuards")
    public Object[][] nestedTailGuards() {
        return new Object[][]{{"external jump"}, {"duplicate label"}, {"break"}, {"continue"}, {"return"}, {"expanded jump"}};
    }

    @Test(dataProvider = "nestedTailGuards")
    public void testNestedConditionalTailKeepsForeignEntriesAndTransfers(String guard) throws ReflectiveOperationException {
        LabelItem label = new LabelItem(null, null, null, "shared");
        GotoItem jump = new GotoItem(null, null, null, "shared");
        GraphTargetItem prefix = new CommentItem("prefix");
        if (guard.equals("break")) {
            prefix = new BreakItem(null, null, null, 7);
        } else if (guard.equals("continue")) {
            prefix = new ContinueItem(null, null, null, 7);
        } else if (guard.equals("return")) {
            prefix = new ReturnVoidAVM2Item(null, null);
        } else if (guard.equals("expanded jump")) {
            GotoItem expanded = new GotoItem(null, null, null, "other");
            expanded.targetCommands = commands(new CommentItem("expanded"));
            prefix = expanded;
        }
        List<GraphTargetItem> target = commands(prefix, label, new CommentItem("shared"));
        List<GraphTargetItem> originalTarget = new ArrayList<>(target);
        IfItem gate = new IfItem(null, null, null, new TrueItem(null, null, null), commands(jump), commands(new CommentItem("skip")));
        IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null), target, commands(new CommentItem("other prefix"), gate));
        List<GraphTargetItem> root = commands(branch);
        if (guard.equals("external jump")) {
            root.add(new GotoItem(null, null, null, "shared"));
        } else if (guard.equals("duplicate label")) {
            root.add(new LabelItem(null, null, null, "shared"));
        }
        structureTails(root, new ArrayList<>());
        Assert.assertSame(root.get(0), branch);
        Assert.assertEquals(target, originalTarget);
        Assert.assertSame(gate.onTrue.get(0), jump);
    }

    @DataProvider(name = "unconditionalTransfers")
    public Object[][] unconditionalTransfers() {
        return new Object[][]{{new BreakItem(null, null, null, 14)}, {new ContinueItem(null, null, null, 0)},
            {new ReturnVoidAVM2Item(null, null)}, {new ThrowAVM2Item(null, null, new TrueItem(null, null, null))},
            {new GotoItem(null, null, null, "target")}, {new ScriptEndItem(null)}};
    }

    @Test(dataProvider = "unconditionalTransfers")
    public void testTransferRemovesDeadTailButKeepsLabelEntry(GraphTargetItem exit) {
        LabelItem label = new LabelItem(null, null, null, "target");
        CommentItem live = new CommentItem("reachable");
        List<GraphTargetItem> root = commands(exit, new BreakItem(null, null, null, 1),
                new GotoItem(null, null, null, "wrong"), new CommentItem("dead"), label, live);
        removeUnreachable(root);
        Assert.assertEquals(root, Arrays.asList(exit, label, live));
    }

    @Test
    public void testExpandedGotoExitAlsoTerminatesItsParentList() {
        GotoItem expanded = new GotoItem(null, null, null, null);
        ReturnVoidAVM2Item exit = new ReturnVoidAVM2Item(null, null);
        expanded.targetCommands = commands(exit, new CommentItem("dead in target"));
        List<GraphTargetItem> root = commands(expanded, new BreakItem(null, null, null, 0));
        removeUnreachable(root);
        Assert.assertEquals(root, Collections.singletonList(expanded));
        Assert.assertEquals(expanded.targetCommands, Collections.singletonList(exit));
    }

    @Test
    public void testUnreachableTailKeepsNestedIncomingLabel() {
        IfItem incoming = new IfItem(null, null, null, new TrueItem(null, null, null),
                commands(new LabelItem(null, null, null, "entry"), new CommentItem("live")), commands());
        CommentItem after = new CommentItem("after entry");
        List<GraphTargetItem> root = commands(new ReturnVoidAVM2Item(null, null), new CommentItem("dead"), incoming, after);
        removeUnreachable(root);
        Assert.assertEquals(root, Arrays.asList(root.get(0), incoming, after));
    }

    @Test
    public void testExpandedGotoLabelKeepsItsIncomingEntry() {
        GotoItem target = new GotoItem(null, null, null, "entry");
        CommentItem live = new CommentItem("live");
        target.targetCommands = commands(live);
        GotoItem jump = new GotoItem(null, null, null, "entry");
        CommentItem after = new CommentItem("after entry");
        List<GraphTargetItem> root = commands(jump, new CommentItem("dead"), target, after);
        removeUnreachable(root);
        Assert.assertEquals(root, Arrays.asList(jump, target, after));
        Assert.assertEquals(target.targetCommands, Collections.singletonList(live));
    }

    @Test
    public void testBothExitingBranchesTerminateTheirParentList() {
        ReturnVoidAVM2Item exit = new ReturnVoidAVM2Item(null, null);
        BreakItem jump = new BreakItem(null, null, null, 14);
        IfItem branch = new IfItem(null, null, null, new TrueItem(null, null, null),
                commands(exit, new CommentItem("dead true")), commands(jump, new BreakItem(null, null, null, 0)));
        List<GraphTargetItem> root = commands(branch, new CommentItem("dead after if"));
        removeUnreachable(root);
        Assert.assertEquals(root, Collections.singletonList(branch));
        Assert.assertEquals(branch.onTrue, Collections.singletonList(exit));
        Assert.assertEquals(branch.onFalse, Collections.singletonList(jump));
    }

    @Test
    public void testSharedSwitchTailPreferredOverTiedFallthroughCase() throws InterruptedException {
        GraphPart firstCase = new GraphPart(0, 0);
        GraphPart secondCase = new GraphPart(1, 1);
        GraphPart thirdCase = new GraphPart(2, 2);
        GraphPart fallthroughCase = new GraphPart(3, 3);
        GraphPart nextFallthroughCase = new GraphPart(4, 4);
        GraphPart defaultReturn = new GraphPart(5, 5);
        GraphPart shared = new GraphPart(6, 6);
        GraphPart earlyReturn = new GraphPart(7, 7);
        GraphPart continuation = new GraphPart(8, 8);
        firstCase.nextParts.add(shared);
        secondCase.nextParts.add(shared);
        thirdCase.nextParts.add(shared);
        fallthroughCase.nextParts.add(nextFallthroughCase);
        nextFallthroughCase.nextParts.add(defaultReturn);
        shared.nextParts.addAll(Arrays.asList(earlyReturn, continuation));
        // Both defaultReturn and shared are reachable from three case entries.
        // With equal closing times, the earlier default used to win the tie.
        GraphSource source = new ActionGraphSource("", false, Collections.<Action>nCopies(9, new ActionEnd()),
                10, new HashMap<>(), new HashMap<>(), new HashMap<>(), Utf8Helper.charsetName, 0);
        Graph graph = new Graph(null, source, Collections.emptyList(), 0);
        Assert.assertSame(graph.getMostCommonPart(new BaseLocalData() { },
                Arrays.asList(firstCase, secondCase, thirdCase, fallthroughCase, nextFallthroughCase, defaultReturn),
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>()), shared);
    }

    @Test
    public void testSharedSwitchTailStartsBeforeItsConditionalExit() throws InterruptedException {
        GraphPart firstCase = new GraphPart(0, 0);
        GraphPart secondCase = new GraphPart(1, 1);
        GraphPart defaultReturn = new GraphPart(2, 2);
        GraphPart shared = new GraphPart(3, 3);
        GraphPart earlyReturn = new GraphPart(4, 4);
        GraphPart continuation = new GraphPart(5, 5);
        GraphPart done = new GraphPart(6, 6);
        firstCase.nextParts.add(shared);
        secondCase.nextParts.add(shared);
        shared.nextParts.addAll(Arrays.asList(earlyReturn, continuation));
        continuation.nextParts.add(done);
        // Descendants are closed before their predecessors in the graph walk.
        shared.closedTime = 4;
        earlyReturn.closedTime = 3;
        continuation.closedTime = 2;
        done.closedTime = 1;
        GraphSource source = new ActionGraphSource("", false, Collections.<Action>nCopies(7, new ActionEnd()),
                10, new HashMap<>(), new HashMap<>(), new HashMap<>(), Utf8Helper.charsetName, 0);
        Graph graph = new Graph(null, source, Collections.emptyList(), 0);

        Assert.assertSame(graph.getMostCommonPart(new BaseLocalData() { },
                Arrays.asList(firstCase, secondCase, defaultReturn), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()), shared);
    }

    @Test
    public void testKeepGotoWhenItsTargetContainsTheJump() throws ReflectiveOperationException {
        GotoItem jump = new GotoItem(null, null, null, "target");
        List<GraphTargetItem> branch = new ArrayList<>(Collections.singletonList(jump));
        IfItem inner = new IfItem(null, null, null, null, branch, Collections.emptyList());
        IfItem outer = new IfItem(null, null, null, null, Collections.singletonList(inner), Collections.emptyList());
        LabelItem label = new LabelItem(null, null, null, "target");
        ReturnVoidAVM2Item exit = new ReturnVoidAVM2Item(null, null);
        List<GraphTargetItem> target = new ArrayList<>(Arrays.asList(label, outer, exit));
        List<List<GraphTargetItem>> processed = new ArrayList<>(Collections.singletonList(target));

        Method processIfGotos = Graph.class.getDeclaredMethod("processIfGotos2", List.class, List.class, List.class, List.class);
        processIfGotos.setAccessible(true);
        Graph graph = new Graph(null, null, Collections.emptyList(), 0);
        processIfGotos.invoke(graph, processed, Collections.singletonList(jump), branch, target);

        Assert.assertEquals(branch.size(), 1);
        Assert.assertSame(branch.get(0), jump);
        Assert.assertEquals(target.size(), 3);
        Assert.assertSame(target.get(0), label);
        Assert.assertSame(target.get(1), outer);
        Assert.assertSame(target.get(2), exit);
    }
}
