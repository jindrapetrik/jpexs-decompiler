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

import com.jpexs.decompiler.flash.BaseLocalData;
import com.jpexs.decompiler.flash.action.ActionGraphSource;
import com.jpexs.decompiler.flash.action.special.ActionEnd;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Tests for bounded reachability searches and independent switch cases. */
public class GraphReachabilityTest {

    private GraphSource source() {
        return new ActionGraphSource("", false, Collections.nCopies(70001, new ActionEnd()), 10,
                new HashMap<>(), new HashMap<>(), new HashMap<>(), "UTF-8", 0);
    }

    private Graph graph() {
        return new Graph(null, source(), Collections.emptyList(), 0);
    }

    private void connect(GraphPart from, GraphPart... next) {
        from.nextParts.addAll(Arrays.asList(next));
        for (GraphPart part : next) {
            part.refs.add(from);
        }
    }

    @DataProvider(name = "visitedParts")
    public Object[][] visitedParts() {
        return new Object[][]{{0, 0}, {255, 255}, {256, 256}, {65535, 65535},
            {65536, 65536}, {-1, -1}, {0, Integer.MAX_VALUE}, {0, -1}};
    }

    @Test(dataProvider = "visitedParts")
    public void testVisitedPartsKeepDistinctEndsAndCycles(int start, int end) throws InterruptedException {
        Graph graph = graph();
        GraphPart first = new GraphPart(start, end);
        GraphPart second = new GraphPart(start, end + 1);
        GraphPart third = new GraphPart(start, end + 2);
        GraphPart target = new GraphPart(70002, 70002);
        GraphPart absent = new GraphPart(70003, 70003);
        connect(first, second);
        connect(second, third);
        connect(third, first, target);
        for (int repeat = 0; repeat < 3; repeat++) {
            Assert.assertTrue(first.leadsTo(null, graph, graph.code, target, Collections.emptyList(), Collections.emptyList(), false));
            Assert.assertFalse(first.leadsTo(null, graph, graph.code, absent, Collections.emptyList(), Collections.emptyList(), false));
        }
    }

    @Test(dataProvider = "visitedParts")
    public void testEquivalentVisitedPartsAreNotTraversedAgain(int start, int end) throws InterruptedException {
        Graph graph = graph();
        GraphPart first = new GraphPart(start, end);
        GraphPart equivalent = new GraphPart(start, end);
        GraphPart hidden = new GraphPart(70002, 70002);
        connect(first, equivalent);
        connect(equivalent, hidden);
        for (int repeat = 0; repeat < 3; repeat++) {
            Assert.assertFalse(first.leadsTo(null, graph, graph.code, hidden, Collections.emptyList(), Collections.emptyList(), false));
        }
    }

    private boolean independent(Graph graph, List<GraphPart> cases, GraphPart tail, List<ThrowState> states) throws ReflectiveOperationException {
        Method method = Graph.class.getDeclaredMethod("haveIndependentSwitchCases", BaseLocalData.class,
                List.class, GraphPart.class, List.class);
        method.setAccessible(true);
        return (boolean) method.invoke(graph, null, cases, tail, states);
    }

    @Test
    public void testIndependentCaseRelationsMatchOriginalTraversal() throws Exception {
        Graph graph = graph();
        GraphPart first = new GraphPart(0, 0);
        GraphPart second = new GraphPart(1, 1);
        GraphPart left = new GraphPart(2, 2);
        GraphPart right = new GraphPart(3, 3);
        GraphPart tail = new GraphPart(4, 4);
        connect(first, left, right);
        connect(left, tail);
        connect(right, tail);
        connect(second, tail);
        List<GraphPart> cases = Arrays.asList(first, tail, second);
        Assert.assertTrue(independent(graph, cases, tail, Collections.emptyList()));
        Set<GraphPart> reachingTail = new HashSet<>(Arrays.asList(first, second));
        Method query = Graph.class.getDeclaredMethod("switchCaseLeadsTo", BaseLocalData.class,
                GraphPart.class, GraphPart.class, GraphPart.class, Set.class, List.class, List.class);
        query.setAccessible(true);
        for (GraphPart from : cases) {
            for (GraphPart to : cases) {
                if (from != to) {
                    boolean expected = from.leadsTo(null, graph, graph.code, to, Collections.emptyList(), Collections.emptyList(), false);
                    Assert.assertEquals(query.invoke(graph, null, from, to, tail, reachingTail,
                            Collections.emptyList(), Collections.emptyList()), expected);
                }
            }
        }
        Assert.assertFalse(independent(graph, cases, new GraphPart(tail.start, tail.end), Collections.emptyList()));
        Assert.assertFalse(independent(graph, cases, tail, Collections.singletonList(new ThrowState())));
        connect(right, second);
        Assert.assertFalse(independent(graph, cases, tail, Collections.emptyList()));
    }

    @Test
    public void testIndependentCasesAreCheckedInOneTraversal() throws ReflectiveOperationException {
        int[] checks = {0};
        Graph graph = new Graph(null, source(), Collections.emptyList(), 0) {
            @Override
            protected GraphPart checkPart(TranslateStack stack, BaseLocalData localData, GraphPart prev,
                    GraphPart part, Set<GraphPart> allParts) {
                checks[0]++;
                return part;
            }
        };
        GraphPart tail = new GraphPart(10000, 10000);
        List<GraphPart> cases = new ArrayList<>();
        for (int i = 0; i < 512; i++) {
            GraphPart entry = new GraphPart(3 * i, 3 * i);
            GraphPart left = new GraphPart(3 * i + 1, 3 * i + 1);
            GraphPart right = new GraphPart(3 * i + 2, 3 * i + 2);
            connect(entry, left, right);
            connect(left, tail);
            connect(right, tail);
            cases.add(entry);
        }
        cases.add(tail);
        Assert.assertTrue(independent(graph, cases, tail, Collections.emptyList()));
        Assert.assertEquals(checks[0], 3 * 512 + 1);
    }
}
