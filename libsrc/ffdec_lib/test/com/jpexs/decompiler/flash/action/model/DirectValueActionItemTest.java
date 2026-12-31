/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.action.model;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.Test;

public class DirectValueActionItemTest {

    @Test
    public void testHashingSharedPoolDoesNotRepeatedlyReadItsContents() {
        final int poolSize = 4000;
        final int[] reads = {0};
        List<String> pool = new AbstractList<String>() {
            @Override
            public String get(int index) {
                reads[0]++;
                return "constant" + index;
            }

            @Override
            public int size() {
                return poolSize;
            }
        };
        int literals = 1000;
        for (int i = 0; i < literals; i++) {
            new DirectValueActionItem(null, null, i, 1L, pool).hashCode();
        }
        Assert.assertTrue(reads[0] <= poolSize + literals, "Shared pool was scanned for every literal: " + reads[0]);
    }

    @Test
    public void testEqualValuesWithSeparatePoolsHaveEqualHashes() {
        List<String> firstPool = new ArrayList<>(Arrays.asList("first", "second"));
        List<String> secondPool = new ArrayList<>(firstPool);
        DirectValueActionItem first = new DirectValueActionItem(null, null, 3, 42L, firstPool);
        DirectValueActionItem second = new DirectValueActionItem(null, null, 3, 42L, secondPool);
        Assert.assertEquals(first, second);
        Assert.assertEquals(first.hashCode(), second.hashCode());
        secondPool.set(1, "other");
        Assert.assertNotEquals(first, second);
        firstPool.set(1, "other");
        Assert.assertEquals(first, second);
        Assert.assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    public void testNullAndEmptyPoolsRemainDistinct() {
        DirectValueActionItem withoutPool = new DirectValueActionItem(null, null, 0, 1L, null);
        DirectValueActionItem emptyPool = new DirectValueActionItem(null, null, 0, 1L, new ArrayList<String>());
        Assert.assertNotEquals(withoutPool, emptyPool);
        Assert.assertEquals(withoutPool.hashCode(), new DirectValueActionItem(null, null, 0, 1L, null).hashCode());
    }
}
