/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.LocalDataArea;
import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.model.InitArrayActionItem;
import com.jpexs.decompiler.flash.action.model.InitObjectActionItem;
import com.jpexs.decompiler.flash.action.swf5.ActionInitArray;
import com.jpexs.decompiler.flash.action.swf5.ActionInitObject;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.TranslateException;
import com.jpexs.decompiler.graph.TranslateStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionInitializerTest {

    @DataProvider(name = "initializers")
    public Object[][] initializers() {
        return new Object[][]{{new ActionInitArray(), 1}, {new ActionInitObject(), 2}};
    }

    private GraphTargetItem translate(Action action, long count, int operands) throws InterruptedException {
        TranslateStack stack = new TranslateStack("test");
        for (int i = 0; i < operands; i++) {
            stack.push(new DirectValueActionItem((long) i));
        }
        stack.push(new DirectValueActionItem(count));
        action.translate(new HashSet<>(), new HashMap<>(), null, false, null, stack,
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), 0, "test");
        return stack.pop();
    }

    @Test(dataProvider = "initializers", timeOut = 5000, expectedExceptions = TranslateException.class,
            expectedExceptionsMessageRegExp = "Missing stack operands.*305414622 arguments")
    public void testHugeMissingInitializerStopsBeforeExpandingPops(Action action, int arity) throws InterruptedException {
        translate(action, 305414622L, arity);
    }

    @Test(dataProvider = "initializers", timeOut = 5000)
    public void testSimulationRejectsHugeMissingInitializerEvenAtScriptEntry(Action action, int arity) {
        LocalDataArea local = new LocalDataArea(null);
        local.checkStackSize = false;
        local.push(305414622L);
        Assert.assertFalse(action.execute(local));
    }

    @Test(dataProvider = "initializers", timeOut = 10000)
    public void testLargeCompleteInitializerIsStillSupported(Action action, int arity) throws InterruptedException {
        int count = 65537;
        GraphTargetItem result = translate(action, count, count * arity);
        if (result instanceof InitObjectActionItem) {
            Assert.assertEquals(((InitObjectActionItem) result).names.size(), count);
            Assert.assertEquals(((InitObjectActionItem) result).values.size(), count);
        } else {
            Assert.assertEquals(((InitArrayActionItem) result).values.size(), count);
        }
    }

    @Test(dataProvider = "initializers")
    public void testSmallMissingInitializerKeepsSymbolicPops(Action action, int arity) throws InterruptedException {
        Assert.assertNotNull(translate(action, 2, 0));
    }
}
