/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.abc.avm2.graph.AVM2GraphTargetDialect;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.model.LocalRegAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.PostDecrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.PostIncrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.SetLocalAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.DeclarationAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.AddAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.EqAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.GeAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.GtAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.LeAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.LtAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.PreDecrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.PreIncrementAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.SubtractAVM2Item;
import com.jpexs.decompiler.flash.action.ActionGraphTargetDialect;
import com.jpexs.decompiler.flash.action.model.DefineLocalActionItem;
import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.model.GetVariableActionItem;
import com.jpexs.decompiler.flash.action.model.PostDecrementActionItem;
import com.jpexs.decompiler.flash.action.model.PostIncrementActionItem;
import com.jpexs.decompiler.flash.action.model.SetTypeActionItem;
import com.jpexs.decompiler.flash.action.model.SetVariableActionItem;
import com.jpexs.decompiler.flash.action.model.StoreRegisterActionItem;
import com.jpexs.decompiler.flash.action.model.TemporaryRegister;
import com.jpexs.decompiler.flash.action.model.operations.AddActionItem;
import com.jpexs.decompiler.flash.action.model.operations.EqActionItem;
import com.jpexs.decompiler.flash.action.model.operations.GeActionItem;
import com.jpexs.decompiler.flash.action.model.operations.GtActionItem;
import com.jpexs.decompiler.flash.action.model.operations.LeActionItem;
import com.jpexs.decompiler.flash.action.model.operations.LtActionItem;
import com.jpexs.decompiler.flash.action.model.operations.PreDecrementActionItem;
import com.jpexs.decompiler.flash.action.model.operations.PreIncrementActionItem;
import com.jpexs.decompiler.flash.action.model.operations.SubtractActionItem;
import com.jpexs.decompiler.flash.action.swf4.RegisterNumber;
import com.jpexs.decompiler.graph.model.BinaryOpItem;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.CommentItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.ForItem;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Counted loops without conclusive debug line information. */
public class GraphForLoopTest {

    private List<GraphTargetItem> commands(GraphTargetItem... items) {
        return new GraphPartMarkedArrayList<>(Arrays.asList(items));
    }

    private GraphSourceItem source(int line) {
        AVM2Instruction instruction = new AVM2Instruction(0, AVM2Instructions.Nop, null);
        instruction.setFileLine("test.as", line);
        return instruction;
    }

    private class Fixture {

        final int kind;
        final GraphTargetDialect dialect;
        final GraphTargetItem initializer;
        final GraphTargetItem body = new CommentItem("body");
        final GraphTargetItem tail = new CommentItem("tail");
        GraphTargetItem update;
        final BinaryOpItem condition;
        final WhileItem loop;
        final List<GraphTargetItem> output;

        Fixture(int kind, String operator, boolean decrement, boolean reversed, int[] lines) {
            this.kind = kind;
            dialect = kind < 2 ? AVM2GraphTargetDialect.INSTANCE : ActionGraphTargetDialect.INSTANCE;
            GraphSourceItem initSource = source(lines[0]);
            GraphTargetItem start = dialect.valToItem(7);
            if (kind < 2) {
                SetLocalAVM2Item assignment = new SetLocalAVM2Item(initSource, initSource, 1, start, TypeItem.UNBOUNDED);
                initializer = kind == 1 ? new DeclarationAVM2Item(assignment, TypeItem.UNBOUNDED) : assignment;
            } else if (kind < 4) {
                GraphTargetItem name = new DirectValueActionItem("a");
                initializer = kind == 2 ? new DefineLocalActionItem(initSource, initSource, name, start)
                        : new SetVariableActionItem(initSource, initSource, name, start);
            } else {
                initializer = new StoreRegisterActionItem(initSource, initSource, new RegisterNumber(1), start, kind == 4);
            }
            GraphSourceItem updateSource = source(lines[2]);
            if (kind < 2) {
                update = decrement ? new PostDecrementAVM2Item(updateSource, updateSource, counter(1), TypeItem.UNBOUNDED)
                        : new PostIncrementAVM2Item(updateSource, updateSource, counter(1), TypeItem.UNBOUNDED);
            } else {
                update = decrement ? new PostDecrementActionItem(updateSource, updateSource, counter(1))
                        : new PostIncrementActionItem(updateSource, updateSource, counter(1));
            }
            GraphTargetItem left = reversed ? dialect.valToItem(10) : counter(1);
            GraphTargetItem right = reversed ? counter(1) : dialect.valToItem(10);
            GraphSourceItem conditionSource = source(lines[1]);
            if (kind < 2) {
                switch (operator) {
                    case "<=": condition = new LeAVM2Item(conditionSource, conditionSource, left, right); break;
                    case ">": condition = new GtAVM2Item(conditionSource, conditionSource, left, right); break;
                    case ">=": condition = new GeAVM2Item(conditionSource, conditionSource, left, right); break;
                    default: condition = new LtAVM2Item(conditionSource, conditionSource, left, right); break;
                }
            } else {
                switch (operator) {
                    case "<=": condition = new LeActionItem(conditionSource, conditionSource, left, right); break;
                    case ">": condition = new GtActionItem(conditionSource, conditionSource, left, right); break;
                    case ">=": condition = new GeActionItem(conditionSource, conditionSource, left, right, false); break;
                    default: condition = new LtActionItem(conditionSource, conditionSource, left, right, false); break;
                }
            }
            loop = new WhileItem(dialect, conditionSource, conditionSource, new Loop(1, null, null),
                    commands(condition), commands(body, update));
            output = commands(initializer, loop, tail);
        }

        GraphTargetItem counter(int index) {
            if (kind < 2) {
                return new LocalRegAVM2Item(null, null, index, null, TypeItem.UNBOUNDED);
            }
            if (kind < 4) {
                return new GetVariableActionItem(null, null, new DirectValueActionItem(index == 1 ? "a" : "b"));
            }
            return new DirectValueActionItem(new RegisterNumber(index));
        }

        void prefixUpdate(boolean decrement, int index) {
            GraphSourceItem instruction = update.getSrc();
            if (kind < 2) {
                update = decrement ? new PreDecrementAVM2Item(instruction, instruction, counter(index), TypeItem.UNBOUNDED)
                        : new PreIncrementAVM2Item(instruction, instruction, counter(index), TypeItem.UNBOUNDED);
            } else {
                update = decrement ? new PreDecrementActionItem(instruction, instruction, counter(index))
                        : new PreIncrementActionItem(instruction, instruction, counter(index));
            }
            loop.commands.set(loop.commands.size() - 1, update);
        }

        void compoundUpdate(boolean subtract, int index) {
            GraphSourceItem instruction = update.getSrc();
            GraphTargetItem step = counter(2);
            if (kind < 2) {
                GraphTargetItem value = subtract ? new SubtractAVM2Item(null, null, counter(index), step)
                        : new AddAVM2Item(null, null, counter(index), step);
                SetLocalAVM2Item compound = new SetLocalAVM2Item(instruction, instruction, index, value, TypeItem.UNBOUNDED);
                compound.setCompoundOperator(subtract ? "-" : "+");
                compound.setCompoundValue(step);
                update = compound;
            } else {
                GraphTargetItem value = subtract ? new SubtractActionItem(null, null, counter(index), step)
                        : new AddActionItem(null, null, counter(index), step, true);
                SetTypeActionItem compound = kind < 4
                        ? new SetVariableActionItem(instruction, instruction, new DirectValueActionItem(index == 1 ? "a" : "b"), value)
                        : new StoreRegisterActionItem(instruction, instruction, new RegisterNumber(index), value, false);
                compound.setCompoundOperator(subtract ? "-" : "+");
                compound.setCompoundValue(step);
                update = (GraphTargetItem) compound;
            }
            loop.commands.set(loop.commands.size() - 1, update);
        }

        void process() throws InterruptedException {
            new Graph(dialect, null, Collections.emptyList(), 0).finalProcess(null, output, 0, null, "");
        }

        void assertWhile() throws InterruptedException {
            List<GraphTargetItem> originalBody = new ArrayList<>(loop.commands);
            process();
            Assert.assertEquals(output, commands(initializer, loop, tail));
            Assert.assertEquals(loop.commands, originalBody);
        }

        void assertFor() throws InterruptedException {
            List<GraphTargetItem> expectedBody = new ArrayList<>(loop.commands);
            expectedBody.remove(expectedBody.size() - 1);
            process();
            Assert.assertEquals(output.size(), 2);
            Assert.assertTrue(output.get(0) instanceof ForItem);
            ForItem result = (ForItem) output.get(0);
            Assert.assertEquals(result.firstCommands, commands(initializer));
            Assert.assertSame(result.expression, condition);
            Assert.assertEquals(result.finalCommands, commands(update));
            Assert.assertEquals(result.commands, expectedBody);
            Assert.assertSame(result.loop, loop.loop);
            Assert.assertSame(output.get(1), tail);
        }
    }

    @DataProvider(name = "counters")
    public Object[][] counters() {
        return new Object[][]{{0}, {1}, {2}, {3}, {4}, {5}};
    }

    @DataProvider(name = "countedLoops")
    public Object[][] countedLoops() {
        List<Object[]> result = new ArrayList<>();
        for (int kind = 0; kind < 6; kind++) {
            for (String operator : new String[]{"<", "<=", ">", ">="}) {
                for (boolean decrement : new boolean[]{false, true}) {
                    for (boolean reversed : new boolean[]{false, true}) {
                        result.add(new Object[]{kind, operator, decrement, reversed});
                    }
                }
            }
        }
        return result.toArray(new Object[0][]);
    }

    @Test(dataProvider = "countedLoops")
    public void testCountedLoop(int kind, String operator, boolean decrement, boolean reversed) throws InterruptedException {
        new Fixture(kind, operator, decrement, reversed, new int[]{0, 0, 0}).assertFor();
    }

    @Test(dataProvider = "countedLoops")
    public void testPrefixUpdate(int kind, String operator, boolean decrement, boolean reversed) throws InterruptedException {
        Fixture fixture = new Fixture(kind, operator, false, reversed, new int[]{0, 0, 0});
        fixture.prefixUpdate(decrement, 1);
        fixture.assertFor();
        if (kind >= 2) {
            fixture = new Fixture(kind, operator, false, reversed, new int[]{0, 0, 0});
            fixture.prefixUpdate(decrement, 1);
            fixture.update = new TemporaryRegister(3, fixture.update);
            fixture.loop.commands.set(fixture.loop.commands.size() - 1, fixture.update);
            fixture.assertFor();
        }
    }

    @Test(dataProvider = "counters")
    public void testPrefixUpdateGuards(int kind) throws InterruptedException {
        for (boolean decrement : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
            fixture.prefixUpdate(decrement, 2);
            fixture.assertWhile();
            fixture = new Fixture(kind, "<", false, false, new int[]{10, 11, 12});
            fixture.prefixUpdate(decrement, 1);
            fixture.assertWhile();
            fixture = new Fixture(kind, "<", false, false, new int[]{10, 10, 10});
            fixture.prefixUpdate(decrement, 1);
            fixture.loop.commands.add(0, new IfItem(fixture.dialect, null, null, fixture.dialect.valToItem(false),
                    commands(new ContinueItem(fixture.dialect, null, null, 1)), commands()));
            fixture.assertWhile();
            fixture = new Fixture(kind, "<", false, false, new int[]{10, 0, 10});
            fixture.prefixUpdate(decrement, 1);
            fixture.assertFor();
        }
    }

    @Test(dataProvider = "countedLoops")
    public void testCompoundUpdate(int kind, String operator, boolean subtract, boolean reversed) throws InterruptedException {
        Fixture fixture = new Fixture(kind, operator, false, reversed, new int[]{0, 0, 0});
        fixture.compoundUpdate(subtract, 1);
        fixture.assertFor();
    }

    @Test(dataProvider = "counters")
    public void testCompoundUpdateGuards(int kind) throws InterruptedException {
        for (boolean subtract : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
            fixture.compoundUpdate(subtract, 2);
            fixture.assertWhile();
            fixture = new Fixture(kind, "<", false, false, new int[]{10, 11, 12});
            fixture.compoundUpdate(subtract, 1);
            fixture.assertWhile();
            fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
            fixture.compoundUpdate(subtract, 1);
            fixture.loop.commands.add(0, new IfItem(fixture.dialect, null, null, fixture.dialect.valToItem(false),
                    commands(new ContinueItem(fixture.dialect, null, null, 1)), commands()));
            fixture.assertWhile();
        }
    }

    @Test(dataProvider = "counters")
    public void testDebugLines(int kind) throws InterruptedException {
        for (int[] lines : new int[][]{{10, 11, 12}, {10, 0, 12}, {10, 11, 0}, {0, 11, 12}}) {
            new Fixture(kind, "<", false, false, lines).assertWhile();
        }
        for (int[] lines : new int[][]{{0, 10, 0}, {10, 0, 10}, {0, 0, 10}, {10, 0, 0},
            {10, 10, 0}, {0, 10, 10}, {10, 10, 10}}) {
            new Fixture(kind, "<", false, false, lines).assertFor();
        }
    }

    @Test(dataProvider = "counters")
    public void testDifferentCounter(int kind) throws InterruptedException {
        Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.condition.leftSide = fixture.counter(2);
        fixture.assertWhile();
        fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        if (kind < 2) {
            ((PostIncrementAVM2Item) fixture.update).object = fixture.counter(2);
        } else {
            ((PostIncrementActionItem) fixture.update).object = fixture.counter(2);
        }
        fixture.assertWhile();
    }

    @Test(dataProvider = "counters")
    public void testOtherConditionsStayWhile(int kind) throws InterruptedException {
        Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        GraphTargetItem equality = kind < 2
                ? new EqAVM2Item(null, null, fixture.counter(1), fixture.dialect.valToItem(10))
                : new EqActionItem(null, null, fixture.counter(1), fixture.dialect.valToItem(10), true);
        fixture.loop.expression.set(0, equality);
        fixture.assertWhile();
        fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.loop.expression.add(0, fixture.body);
        fixture.assertWhile();
    }

    @Test
    public void testDynamicVariableNameStaysWhile() throws InterruptedException {
        Fixture fixture = new Fixture(3, "<", false, false, new int[]{0, 0, 0});
        GraphTargetItem dynamicName = fixture.counter(2);
        ((SetVariableActionItem) fixture.initializer).name = dynamicName;
        fixture.condition.leftSide = new GetVariableActionItem(null, null, dynamicName);
        ((PostIncrementActionItem) fixture.update).object = new GetVariableActionItem(null, null, dynamicName);
        fixture.assertWhile();
    }

    @Test(dataProvider = "counters")
    public void testContinue(int kind) throws InterruptedException {
        for (int[] lines : new int[][]{{0, 0, 0}, {10, 10, 10}}) {
            Fixture fixture = new Fixture(kind, "<", false, false, lines);
            fixture.loop.commands.add(0, new IfItem(fixture.dialect, null, null, fixture.dialect.valToItem(false),
                    commands(new ContinueItem(fixture.dialect, null, null, 1)), commands()));
            fixture.assertWhile();
        }
    }

    @Test(dataProvider = "counters")
    public void testContinueInNestedLoop(int kind) throws InterruptedException {
        for (long target : new long[]{1, 2}) {
            Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
            fixture.loop.commands.add(0, new WhileItem(fixture.dialect, null, null, new Loop(2, null, null),
                    commands(fixture.dialect.valToItem(true)), commands(new ContinueItem(fixture.dialect, null, null, target))));
            if (target == 1) {
                fixture.assertWhile();
            } else {
                fixture.assertFor();
            }
        }
    }

    @Test(dataProvider = "counters")
    public void testBreakAndEmptyBody(int kind) throws InterruptedException {
        Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.loop.commands.add(0, new IfItem(fixture.dialect, null, null, fixture.dialect.valToItem(false),
                commands(new BreakItem(fixture.dialect, null, null, 1)), commands()));
        fixture.assertFor();
        fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.loop.commands.remove(fixture.body);
        fixture.assertFor();
    }

    @Test(dataProvider = "counters")
    public void testOnlyFinalIncrementAndImmediateInitializer(int kind) throws InterruptedException {
        Fixture fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.loop.commands.add(fixture.tail);
        fixture.assertWhile();
        fixture = new Fixture(kind, "<", false, false, new int[]{0, 0, 0});
        fixture.output.set(0, fixture.body);
        fixture.process();
        Assert.assertSame(fixture.output.get(1), fixture.loop);
        Assert.assertEquals(fixture.loop.commands, commands(fixture.body, fixture.update));
    }
}
