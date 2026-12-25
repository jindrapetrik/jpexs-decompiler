/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.model.CharToAsciiActionItem;
import com.jpexs.decompiler.flash.action.model.DefineLocalActionItem;
import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.model.EvalActionItem;
import com.jpexs.decompiler.flash.action.model.GetVariableActionItem;
import com.jpexs.decompiler.flash.action.model.MBCharToAsciiActionItem;
import com.jpexs.decompiler.flash.action.model.SetVariableActionItem;
import com.jpexs.decompiler.flash.action.model.operations.AddActionItem;
import com.jpexs.decompiler.flash.action.model.operations.RShiftActionItem;
import com.jpexs.decompiler.flash.action.swf4.ActionGetVariable;
import com.jpexs.decompiler.flash.action.swf4.ActionSetVariable;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineLocal;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.TranslateStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionVariableNameTest {

    @DataProvider(name = "variableNames")
    public Object[][] variableNames() {
        GraphTargetItem letter = new GetVariableActionItem(null, null, new DirectValueActionItem("letter"));
        GraphTargetItem code = new MBCharToAsciiActionItem(null, null, letter);
        return new Object[][]{
            {new DirectValueActionItem("known"), "known"},
            {new AddActionItem(null, null, new DirectValueActionItem("pre"), new DirectValueActionItem("fix"), true), "prefix"},
            {letter, null}, {code, null}, {new CharToAsciiActionItem(null, null, letter), null},
            {new AddActionItem(null, null, new DirectValueActionItem("prefix"),
                new RShiftActionItem(null, null, code, new DirectValueActionItem(2L)), true), null}
        };
    }

    @Test(dataProvider = "variableNames")
    public void testOnlyKnownNamesAreUsedForComputedVariableTracking(GraphTargetItem name, String knownName) throws InterruptedException {
        for (Action action : new Action[]{new ActionGetVariable(), new ActionSetVariable(), new ActionDefineLocal()}) {
            List<GraphTargetItem> output = new ArrayList<>();
            TranslateStack stack = new TranslateStack("test");
            stack.setConnectedOutput(0, output, null);
            HashMap<String, GraphTargetItem> variables = new HashMap<>();
            DirectValueActionItem value = new DirectValueActionItem(7L);
            stack.push(name);
            boolean read = action instanceof ActionGetVariable;
            if (!read) {
                stack.push(value);
            }
            action.translate(new HashSet<>(), new HashMap<>(), null, false, null, stack,
                    output, new HashMap<>(), variables, new HashMap<>(), 0, "test");
            if (read) {
                GraphTargetItem result = stack.pop();
                Assert.assertSame(result instanceof EvalActionItem ? result.value : ((GetVariableActionItem) result).name, name);
                Assert.assertTrue(variables.isEmpty());
            } else {
                Assert.assertEquals(output.size(), 1);
                GraphTargetItem result = output.get(0);
                Assert.assertSame(result instanceof SetVariableActionItem
                        ? ((SetVariableActionItem) result).name : ((DefineLocalActionItem) result).name, name);
                if (knownName == null) {
                    Assert.assertTrue(variables.isEmpty(), variables.toString());
                } else {
                    Assert.assertEquals(variables.size(), 1);
                    Assert.assertSame(variables.get(knownName), value);
                }
            }
        }
    }
}
