/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.avm2.graph;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.AVM2FinalProcessLocalData;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.model.*;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForEachInAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.clauses.ForInAVM2Item;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.traits.Traits;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.decompiler.graph.GraphPartMarkedArrayList;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.Loop;
import com.jpexs.decompiler.graph.ScopeStack;
import com.jpexs.decompiler.graph.TypeItem;
import com.jpexs.decompiler.graph.model.CommentItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import com.jpexs.helpers.LinkedIdentityHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Enumerations exposed after the initial loop recognition pass. */
public class AVM2GraphEnumerationTest {

    private static class Fixture extends AVM2Graph {

        final AVM2FinalProcessLocalData data = new AVM2FinalProcessLocalData(new ArrayList<>(),
                new HashMap<>(), new HashMap<>(), new LinkedIdentityHashSet<>());
        final GraphTargetItem collection = reg(0, null);
        final LocalRegAVM2Item object;
        final LocalRegAVM2Item index;
        final GraphTargetItem before = new CommentItem("before");
        final GraphTargetItem effect = new CommentItem("effect");
        final GraphTargetItem after = new CommentItem("after");
        final List<GraphTargetItem> commands = new GraphPartMarkedArrayList<>();
        final WhileItem loop;

        Fixture(boolean values, boolean coerced, boolean differentObject, boolean keepCollection) {
            this(new DoABC2Tag(new SWF()).getABC(), values, coerced, differentObject, keepCollection);
        }

        private Fixture(ABC abc, boolean values, boolean coerced, boolean differentObject, boolean keepCollection) {
            this(abc, new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]),
                    values, coerced, differentObject, keepCollection);
        }

        private Fixture(ABC abc, MethodBody body, boolean values, boolean coerced, boolean differentObject, boolean keepCollection) {
            super(SWF.DEFAULT_VERSION, null, body.getCode(), abc, body, false, 0, 0,
                    new HashMap<>(), new ScopeStack(), new ScopeStack(), new HashMap<>(), new ArrayList<>(), new HashMap<>());
            AVM2Code code = getCode();
            for (int i = 0; i < 7; i++) {
                code.code.add(new AVM2Instruction(i, AVM2Instructions.Nop, null));
            }
            object = new LocalRegAVM2Item(code.code.get(2), null, 1, collection, TypeItem.UNBOUNDED);
            index = new LocalRegAVM2Item(code.code.get(3), null, 2, null, TypeItem.INT);
            HasNextAVM2Item hasNext = new HasNextAVM2Item(code.code.get(4), null, index, object);
            GraphTargetItem receiver = differentObject ? reg(6, null) : object;
            GraphTargetItem next = values ? new NextValueAVM2Item(code.code.get(5), null, index, receiver)
                    : new NextNameAVM2Item(code.code.get(5), null, index, receiver);
            if (coerced) {
                next = new CoerceAVM2Item(null, null, next, new TypeItem("Function"));
            }
            List<GraphTargetItem> bodyCommands = new GraphPartMarkedArrayList<>();
            bodyCommands.add(new SetLocalAVM2Item(code.code.get(5), null, 3, next, TypeItem.UNBOUNDED));
            bodyCommands.add(effect);
            loop = new WhileItem(AVM2GraphTargetDialect.INSTANCE, null, null, new Loop(1, null, null),
                    new ArrayList<>(Arrays.asList(hasNext)), bodyCommands);
            commands.add(before);
            commands.add(new SetLocalAVM2Item(code.code.get(1), null, 2,
                    new IntegerValueAVM2Item(null, null, 0), TypeItem.INT));
            commands.add(new SetLocalAVM2Item(code.code.get(0), null, 1, collection, TypeItem.UNBOUNDED));
            commands.add(loop);
            commands.add(after);
            data.setLocalPosToGetLocalPos.put(0, new HashSet<>(Arrays.asList(2, 4)));
            data.setLocalPosToGetLocalPos.put(1, new HashSet<>(Arrays.asList(3, 4)));
            if (keepCollection) {
                data.setLocalPosToGetLocalPos.get(0).add(6);
            }
        }

        private static LocalRegAVM2Item reg(int number, GraphTargetItem value) {
            return new LocalRegAVM2Item(null, null, number, value, TypeItem.UNBOUNDED);
        }

        void process() throws InterruptedException {
            finalProcess(null, commands, 1, data, "test");
        }
    }

    @DataProvider(name = "enumerations")
    public Object[][] enumerations() {
        return new Object[][]{{false, false}, {false, true}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "enumerations")
    public void testLateEnumerationReplacesLoopOnce(boolean values, boolean coerced) throws Exception {
        Fixture f = new Fixture(values, coerced, false, false);
        f.process();
        Assert.assertEquals(f.commands.size(), 3);
        Assert.assertSame(f.commands.get(0), f.before);
        Assert.assertSame(f.commands.get(2), f.after);
        GraphTargetItem result = f.commands.get(1);
        Assert.assertTrue(values ? result instanceof ForEachInAVM2Item : result instanceof ForInAVM2Item);
        InAVM2Item expression = values ? ((ForEachInAVM2Item) result).expression : ((ForInAVM2Item) result).expression;
        List<GraphTargetItem> body = values ? ((ForEachInAVM2Item) result).commands : ((ForInAVM2Item) result).commands;
        Assert.assertSame(expression.collection, f.collection);
        Assert.assertEquals(body.size(), 1);
        Assert.assertSame(body.get(0), f.effect);
    }

    @Test
    public void testCollectionUsedAfterLoopKeepsInitialization() throws Exception {
        Fixture f = new Fixture(true, false, false, true);
        f.process();
        Assert.assertEquals(f.commands.size(), 4);
        Assert.assertTrue(f.commands.get(1) instanceof SetLocalAVM2Item);
        ForEachInAVM2Item loop = (ForEachInAVM2Item) f.commands.get(2);
        Assert.assertSame(loop.expression.collection, f.object);
        Assert.assertSame(f.commands.get(3), f.after);
    }

    @Test
    public void testDifferentEnumerationReceiverIsNotMerged() throws Exception {
        Fixture f = new Fixture(true, false, true, false);
        f.process();
        Assert.assertEquals(f.commands.size(), 5);
        Assert.assertSame(f.commands.get(3), f.loop);
        Assert.assertEquals(f.loop.commands.size(), 2);
    }
}
