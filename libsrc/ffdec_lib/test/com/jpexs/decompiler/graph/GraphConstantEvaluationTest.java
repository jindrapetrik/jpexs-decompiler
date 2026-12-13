/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.abc.avm2.graph.AVM2GraphTargetDialect;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.AddAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.operations.MultiplyAVM2Item;
import com.jpexs.decompiler.flash.action.ActionGraphTargetDialect;
import com.jpexs.decompiler.flash.action.model.DirectValueActionItem;
import com.jpexs.decompiler.flash.action.model.operations.AddActionItem;
import com.jpexs.decompiler.flash.action.model.operations.MultiplyActionItem;
import com.jpexs.decompiler.graph.model.DuplicateItem;
import com.jpexs.decompiler.graph.model.DuplicateSourceItem;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Tests for statically evaluating shared stack values. */
public class GraphConstantEvaluationTest {

    private static class CountingValue extends DirectValueActionItem {

        Object raw = 1.0;
        Double number = 1.0;
        int rawChecks;
        int numberChecks;
        boolean fail;

        CountingValue() {
            super(1L);
        }

        @Override
        public Object getResult() {
            rawChecks++;
            if (fail) {
                throw new IllegalStateException("test");
            }
            return raw;
        }

        @Override
        public Double getResultAsNumber() {
            numberChecks++;
            return number;
        }
    }

    private GraphTargetItem binary(GraphTargetDialect dialect, GraphTargetItem left, GraphTargetItem right, boolean numeric) {
        if (dialect == AVM2GraphTargetDialect.INSTANCE) {
            return numeric ? new MultiplyAVM2Item(null, null, left, right) : new AddAVM2Item(null, null, left, right);
        }
        return numeric ? new MultiplyActionItem(null, null, left, right) : new AddActionItem(null, null, left, right, true);
    }

    private GraphTargetItem shared(GraphTargetDialect dialect, GraphTargetItem value, int depth, boolean numeric) {
        for (int i = 1; i <= depth; i++) {
            value = binary(dialect, new DuplicateSourceItem(dialect, null, null, value, i),
                    new DuplicateItem(dialect, null, null, value, i), numeric);
        }
        return new DuplicateSourceItem(dialect, null, null, value, depth + 1);
    }

    @DataProvider(name = "sharedValues")
    public Object[][] sharedValues() {
        return new Object[][]{{ActionGraphTargetDialect.INSTANCE, false}, {ActionGraphTargetDialect.INSTANCE, true},
            {AVM2GraphTargetDialect.INSTANCE, false}, {AVM2GraphTargetDialect.INSTANCE, true}};
    }

    @Test(dataProvider = "sharedValues", timeOut = 5000)
    public void testSharedValuesAreEvaluatedOnce(GraphTargetDialect dialect, boolean numeric) {
        CountingValue leaf = new CountingValue();
        GraphTargetItem expression = shared(dialect, leaf, 12, numeric);
        Assert.assertEquals(expression.getResultAsNumber(), numeric ? 1.0 : Math.scalb(1.0, 12));
        Assert.assertEquals(numeric ? leaf.numberChecks : leaf.rawChecks, 1);
    }

    @Test(dataProvider = "sharedValues", timeOut = 5000)
    public void testDeepSharedExpressionAndLaterMutation(GraphTargetDialect dialect, boolean numeric) {
        CountingValue leaf = new CountingValue();
        GraphTargetItem expression = shared(dialect, leaf, 60, numeric);
        Assert.assertEquals(expression.getResultAsNumber(), numeric ? 1.0 : Math.scalb(1.0, 60));
        leaf.raw = 2.0;
        leaf.number = 0.0;
        Assert.assertEquals(expression.getResultAsNumber(), numeric ? 0.0 : Math.scalb(2.0, 60));
        Assert.assertEquals(numeric ? leaf.numberChecks : leaf.rawChecks, 2);
    }

    @Test
    public void testRawAndOverriddenNumericResultsHaveSeparateCaches() {
        CountingValue leaf = new CountingValue();
        leaf.raw = 3.0;
        leaf.number = 7.0;
        GraphTargetDialect dialect = AVM2GraphTargetDialect.INSTANCE;
        GraphTargetItem expression = binary(dialect, new DuplicateSourceItem(dialect, null, null, leaf, 1),
                binary(dialect, new DuplicateSourceItem(dialect, null, null, leaf, 1),
                        new DuplicateItem(dialect, null, null, leaf, 1), true), false);
        Assert.assertEquals(new DuplicateItem(dialect, null, null, expression, 2).getResult(), 52.0);
        Assert.assertEquals(leaf.rawChecks, 1);
        Assert.assertEquals(leaf.numberChecks, 1);
    }

    @Test
    public void testEqualButDistinctValuesAreNotMerged() {
        CountingValue left = new CountingValue();
        CountingValue right = new CountingValue();
        left.raw = 2.0;
        right.raw = 5.0;
        GraphTargetDialect dialect = AVM2GraphTargetDialect.INSTANCE;
        GraphTargetItem expression = binary(dialect, new DuplicateSourceItem(dialect, null, null, left, 1),
                new DuplicateItem(dialect, null, null, right, 2), false);
        Assert.assertEquals(new DuplicateItem(dialect, null, null, expression, 3).getResult(), 7.0);
        Assert.assertEquals(left.rawChecks, 1);
        Assert.assertEquals(right.rawChecks, 1);
    }

    @Test
    public void testNullResultsAreCached() {
        CountingValue leaf = new CountingValue();
        leaf.raw = null;
        GraphTargetDialect dialect = AVM2GraphTargetDialect.INSTANCE;
        Object expected = binary(dialect, leaf, leaf, false).getResult();
        leaf.rawChecks = 0;
        Assert.assertEquals(shared(dialect, leaf, 1, false).getResult(), expected);
        Assert.assertEquals(leaf.rawChecks, 1);
    }

    @Test
    public void testFailureDoesNotRetainEarlierResults() {
        CountingValue left = new CountingValue();
        CountingValue right = new CountingValue();
        right.fail = true;
        GraphTargetDialect dialect = AVM2GraphTargetDialect.INSTANCE;
        GraphTargetItem expression = new DuplicateItem(dialect, null, null,
                binary(dialect, new DuplicateSourceItem(dialect, null, null, left, 1),
                        new DuplicateItem(dialect, null, null, right, 2), false), 3);
        try {
            expression.getResult();
            Assert.fail("Expected failure");
        } catch (IllegalStateException expected) {
            Assert.assertEquals(expected.getMessage(), "test");
        }
        right.fail = false;
        left.raw = 4.0;
        Assert.assertEquals(expression.getResult(), 5.0);
        Assert.assertEquals(left.rawChecks, 2);
    }
}
