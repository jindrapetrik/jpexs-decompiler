/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.ActionGraphTargetDialect;
import com.jpexs.decompiler.flash.action.model.operations.AddActionItem;
import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.model.LocalData;
import org.testng.Assert;
import org.testng.annotations.Test;

public class GraphSideEffectTest {

    private static class Wrapper extends GraphTargetItem {

        Wrapper(GraphTargetItem child) {
            super(ActionGraphTargetDialect.INSTANCE, null, null, PRECEDENCE_PRIMARY, child);
        }

        @Override
        public GraphTextWriter appendTo(GraphTextWriter writer, LocalData localData) throws InterruptedException {
            return value.appendTo(writer, localData);
        }

        @Override
        public boolean hasReturnValue() {
            return true;
        }

        @Override
        public GraphTargetItem returnType() {
            return TypeItem.UNBOUNDED;
        }
    }

    private static class CountingValue extends DirectValueActionItem {

        int checks;
        boolean effect;
        boolean fail;

        CountingValue() {
            super(1L);
        }

        @Override
        public boolean hasSideEffect() {
            checks++;
            if (fail) {
                throw new IllegalStateException("test");
            }
            return effect;
        }
    }

    private GraphTargetItem sharedExpression(CountingValue leaf) {
        GraphTargetItem expression = leaf;
        for (int i = 0; i < 60; i++) {
            expression = new AddActionItem(null, null, expression, expression, true);
        }
        return expression;
    }

    @Test(timeOut = 5000)
    public void testDefaultChecksDoNotRevisitEveryDescendant() {
        CountingValue leaf = new CountingValue();
        GraphTargetItem expression = leaf;
        for (int i = 0; i < 60; i++) {
            expression = new Wrapper(expression);
        }
        Assert.assertFalse(expression.hasSideEffect());
        Assert.assertEquals(leaf.checks, 1);
        leaf.effect = true;
        Assert.assertTrue(expression.hasSideEffect());
    }

    @Test(timeOut = 5000)
    public void testSharedSubexpressionsAreNotCheckedExponentially() {
        CountingValue leaf = new CountingValue();
        Assert.assertFalse(sharedExpression(leaf).hasSideEffect());
        Assert.assertTrue(leaf.checks <= 2, "Repeated leaf checks: " + leaf.checks);
    }

    @Test(timeOut = 5000)
    public void testLaterQuerySeesMutatedExpression() {
        CountingValue leaf = new CountingValue();
        GraphTargetItem expression = sharedExpression(leaf);
        Assert.assertFalse(expression.hasSideEffect());
        leaf.effect = true;
        Assert.assertTrue(expression.hasSideEffect());
    }

    @Test
    public void testEqualValuesKeepTheirIndividualSideEffects() {
        CountingValue left = new CountingValue();
        CountingValue right = new CountingValue();
        right.effect = true;
        Assert.assertTrue(new AddActionItem(null, null, left, right, true).hasSideEffect());
    }

    @Test
    public void testFailedQueryDoesNotLeaveCachedResults() {
        CountingValue leaf = new CountingValue();
        GraphTargetItem expression = sharedExpression(leaf);
        leaf.fail = true;
        try {
            expression.hasSideEffect();
            Assert.fail("Expected failure");
        } catch (IllegalStateException expected) {
            Assert.assertEquals(expected.getMessage(), "test");
        }
        leaf.fail = false;
        leaf.effect = true;
        Assert.assertTrue(expression.hasSideEffect());
    }
}
