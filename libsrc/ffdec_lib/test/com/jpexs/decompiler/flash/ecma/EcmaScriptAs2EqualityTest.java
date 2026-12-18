/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.ecma;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** AS1/2 push encodings do not introduce a separate float value type. */
public class EcmaScriptAs2EqualityTest {

    @DataProvider(name = "floatComparisons")
    public Object[][] floatComparisons() {
        return new Object[][]{
            {0f, 0f, true, true}, {0f, 0d, true, true}, {0f, 0L, true, true},
            {1f, 1, true, true}, {1.25f, 1.25d, true, true}, {0f, -0f, true, true},
            {0.1f, (double) 0.1f, true, true}, {0.1f, 0.1d, false, false},
            {-0f, 0d, true, true}, {Float.NaN, Float.NaN, false, false},
            {Float.NaN, Double.NaN, false, false},
            {Float.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, true, true},
            {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, true, true},
            {1f, 2f, false, false}, {1f, 2d, false, false},
            {0f, "0", true, false}, {1f, true, true, false},
            {0f, Null.INSTANCE, false, false}, {0f, Undefined.INSTANCE, false, false}
        };
    }

    @Test(dataProvider = "floatComparisons")
    public void testAs2FloatUsesNumericEquality(Object left, Object right, boolean equal, boolean strictEqual) {
        Assert.assertEquals(EcmaScript.equals(true, left, right), equal);
        Assert.assertEquals(EcmaScript.equals(true, right, left), equal);
        Assert.assertEquals(EcmaScript.strictEquals(true, left, right), strictEqual);
        Assert.assertEquals(EcmaScript.strictEquals(true, right, left), strictEqual);
    }

    @Test
    public void testAs3KeepsDistinctFloatType() {
        Assert.assertEquals(EcmaScript.type(0f), EcmaType.FLOAT);
        Assert.assertFalse(EcmaScript.strictEquals(false, 0f, 0d));
    }
}
