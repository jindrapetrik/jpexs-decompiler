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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.abc.avm2.graph.AVM2GraphTargetDialect;
import com.jpexs.decompiler.flash.action.ActionGraphTargetDialect;
import com.jpexs.decompiler.graph.model.CommentItem;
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

/** Regression tests for final graph processing. */
public class GraphFinalProcessTest {

    @DataProvider(name = "loopHeaders")
    public Object[][] loopHeaders() {
        return new Object[][]{{ActionGraphTargetDialect.INSTANCE, false}, {ActionGraphTargetDialect.INSTANCE, true},
            {AVM2GraphTargetDialect.INSTANCE, false}, {AVM2GraphTargetDialect.INSTANCE, true}};
    }

    private List<GraphTargetItem> commands(GraphTargetItem... items) {
        return new GraphPartMarkedArrayList<>(Arrays.asList(items));
    }

    private GraphTargetItem statement(String name, int sourceLine) {
        return new CommentItem(name) {
            @Override
            public int getLine() {
                return sourceLine;
            }
        };
    }

    private WhileItem whileLoop(GraphTargetDialect dialect, int sourceLine, GraphTargetItem body) {
        return new WhileItem(dialect, null, null, new Loop(sourceLine, null, null),
                new ArrayList<>(Collections.singletonList(dialect.valToItem(false))), commands(body)) {
            @Override
            public int getLine() {
                return sourceLine;
            }
        };
    }

    @Test(dataProvider = "loopHeaders")
    public void testConstantBranchExpansionPreservesLoopInitializers(GraphTargetDialect dialect, boolean existingFor) throws InterruptedException {
        GraphTargetItem firstInitializer = statement("first initializer", 10);
        GraphTargetItem firstBody = statement("first body", 11);
        GraphTargetItem secondInitializer = statement("second initializer", 20);
        GraphTargetItem secondBody = statement("second body", 21);
        GraphTargetItem tail = statement("tail", 30);
        GraphTargetItem secondLoop = existingFor
                ? new ForItem(dialect, null, null, new Loop(20, null, null), commands(),
                        dialect.valToItem(false), commands(), commands(secondBody)) {
                    @Override
                    public int getLine() {
                        return 20;
                    }
                } : whileLoop(dialect, 20, secondBody);
        List<GraphTargetItem> expanded = commands(statement("one", 15), statement("two", 15),
                statement("three", 15), statement("four", 15));
        IfItem nested = new IfItem(dialect, null, null, dialect.valToItem(true),
                commands(secondInitializer), commands(statement("unreachable", 20)));
        List<GraphTargetItem> branch = new ArrayList<>(expanded);
        branch.add(nested);
        IfItem constant = new IfItem(dialect, null, null, dialect.valToItem(true), branch, commands());
        List<GraphTargetItem> output = commands(firstInitializer, whileLoop(dialect, 10, firstBody),
                constant, secondLoop, tail);

        new Graph(dialect, null, Collections.emptyList(), 0).finalProcess(null, output, 0, null, "");

        Assert.assertEquals(output.size(), expanded.size() + 3);
        ForItem first = (ForItem) output.get(0);
        ForItem second = (ForItem) output.get(output.size() - 2);
        Assert.assertEquals(first.firstCommands, commands(firstInitializer));
        Assert.assertEquals(first.commands, commands(firstBody));
        Assert.assertEquals(second.firstCommands, commands(secondInitializer));
        Assert.assertEquals(second.commands, commands(secondBody));
        Assert.assertEquals(new ArrayList<>(output.subList(1, output.size() - 2)), expanded);
        Assert.assertSame(output.get(output.size() - 1), tail);
    }
}
