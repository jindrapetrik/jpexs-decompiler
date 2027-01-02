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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.
 */
package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.flash.BaseLocalData;
import com.jpexs.decompiler.flash.FinalProcessLocalData;
import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineFunction;
import com.jpexs.decompiler.flash.action.swf7.ActionDefineFunction2;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.helpers.GraphTextWriter;
import com.jpexs.decompiler.graph.model.AndItem;
import com.jpexs.decompiler.graph.model.BinaryOpItem;
import com.jpexs.decompiler.graph.model.BranchStackResistant;
import com.jpexs.decompiler.graph.model.BreakItem;
import com.jpexs.decompiler.graph.model.CommaExpressionItem;
import com.jpexs.decompiler.graph.model.ContinueItem;
import com.jpexs.decompiler.graph.model.DefaultItem;
import com.jpexs.decompiler.graph.model.DoWhileItem;
import com.jpexs.decompiler.graph.model.DuplicateItem;
import com.jpexs.decompiler.graph.model.DuplicateSourceItem;
import com.jpexs.decompiler.graph.model.ExitItem;
import com.jpexs.decompiler.graph.model.FalseItem;
import com.jpexs.decompiler.graph.model.ForItem;
import com.jpexs.decompiler.graph.model.GotoItem;
import com.jpexs.decompiler.graph.model.HasTempIndex;
import com.jpexs.decompiler.graph.model.IfItem;
import com.jpexs.decompiler.graph.model.IntegerValueItem;
import com.jpexs.decompiler.graph.model.IntegerValueTypeItem;
import com.jpexs.decompiler.graph.model.LabelItem;
import com.jpexs.decompiler.graph.model.LocalData;
import com.jpexs.decompiler.graph.model.LogicalOpItem;
import com.jpexs.decompiler.graph.model.LoopItem;
import com.jpexs.decompiler.graph.model.NotItem;
import com.jpexs.decompiler.graph.model.OrItem;
import com.jpexs.decompiler.graph.model.PopItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.decompiler.graph.model.ScriptEndItem;
import com.jpexs.decompiler.graph.model.SetTemporaryItem;
import com.jpexs.decompiler.graph.model.SwitchItem;
import com.jpexs.decompiler.graph.model.TernarOpItem;
import com.jpexs.decompiler.graph.model.TrueItem;
import com.jpexs.decompiler.graph.model.UniversalLoopItem;
import com.jpexs.decompiler.graph.model.WhileItem;
import com.jpexs.helpers.CancellableWorker;
import com.jpexs.helpers.Helper;
import com.jpexs.helpers.Reference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.Stack;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Graph class. This is the main class where decompilation process is done. It
 * translates GraphSourceItems to GraphTargetItems.
 * <p>
 * Subclasses of Graph are used for different types of decompilation.
 *
 * @author JPEXS
 */
public class Graph {

    /**
     * Loops of the graph which is currently translated
     */
    protected List<Loop> activeLoops = new ArrayList<>();

    /**
     * Graph entry points
     */
    public List<GraphPart> heads;

    /**
     * Graph target dialect
     */
    protected GraphTargetDialect dialect;

    /**
     * Graph source code
     */
    protected GraphSource code;

    /**
     * Exceptions in the graph
     */
    private final List<GraphException> exceptions;

    /**
     * Graph startIp
     */
    protected int startIp = 0;

    private static final int MAX_REACHABILITY_CACHE_ROWS = 1 << 12;

    private static final int MAX_REACHABILITY_CONTEXTS = 1 << 10;

    private final Map<ReachabilityContext, ReachabilityCache> reachabilityCaches = new HashMap<>();

    private ReachabilityCache reachabilityCache;

    private final IdentityHashMap<GraphPart, Integer> reachabilityPartIndices = new IdentityHashMap<>();

    private ReachabilityContext reachabilityContext;

    private boolean reachabilityCacheFull;

    private int reachabilityCacheRows;

    private final Set<Integer> gotoTargetIps = new HashSet<>();

    /**
     * Debug flag to print all parts
     */
    private final boolean debugPrintAllParts = false;
    /**
     * Debug flag to print loop list
     */
    private final boolean debugPrintLoopList = false;
    /**
     * Debug flag to print getLoops
     */
    private final boolean debugGetLoops = false;
    /**
     * Debug flag to print decompilation progress (printGraph method)
     */
    private final boolean debugPrintGraph = false;
    /**
     * Not process Ifs
     */
    protected boolean doNotProcessIfs = false;

    /**
     * Logger
     */
    private static final Logger logger = Logger.getLogger(Graph.class.getName());

    /**
     * Gets the graphSource
     *
     * @return GraphSource
     */
    public GraphSource getGraphCode() {
        return code;
    }

    BitSet getCachedReachability(BaseLocalData localData, GraphPart from,
            List<Loop> loops, List<ThrowState> throwStates, boolean firstCanBeLoopContinue) {
        prepareReachabilityCache(localData, loops, throwStates);
        BitSet result = reachabilityCache == null ? null
                : reachabilityCache.reachableBySource.get(new ReachabilitySourceKey(from, firstCanBeLoopContinue));
        return result;
    }

    boolean shouldCacheReachability(BaseLocalData localData, GraphPart from,
            List<Loop> loops, List<ThrowState> throwStates, boolean firstCanBeLoopContinue) {
        prepareReachabilityCache(localData, loops, throwStates);
        if (reachabilityCacheFull || reachabilityCache == null) {
            return false;
        }
        ReachabilitySourceKey key = new ReachabilitySourceKey(from, firstCanBeLoopContinue);
        return !reachabilityCache.queriedSources.add(key);
    }

    void cacheReachability(BaseLocalData localData, GraphPart from,
            List<Loop> loops, List<ThrowState> throwStates, boolean firstCanBeLoopContinue, BitSet reachableParts) {
        prepareReachabilityCache(localData, loops, throwStates);
        if (reachabilityCacheFull || reachabilityCache == null) {
            return;
        }
        BitSet oldResult = reachabilityCache.reachableBySource.put(
                new ReachabilitySourceKey(from, firstCanBeLoopContinue), reachableParts);
        if (oldResult == null) {
            reachabilityCacheRows++;
        }
        if (reachabilityCacheRows >= MAX_REACHABILITY_CACHE_ROWS) {
            reachabilityCacheFull = true;
        }
    }

    int getReachabilityPartIndex(GraphPart part) {
        Integer index = reachabilityPartIndices.get(part);
        if (index == null) {
            index = reachabilityPartIndices.size();
            reachabilityPartIndices.put(part, index);
        }
        return index;
    }

    protected final void invalidateReachabilityCache() {
        reachabilityContext = null;
        reachabilityCache = null;
        reachabilityCaches.clear();
        reachabilityPartIndices.clear();
        reachabilityCacheFull = false;
        reachabilityCacheRows = 0;
    }

    private void prepareReachabilityCache(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates) {
        if (reachabilityContext == null || !reachabilityContext.matches(localData, loops, throwStates)) {
            reachabilityContext = new ReachabilityContext(localData, loops, throwStates);
            reachabilityCache = reachabilityCaches.get(reachabilityContext);
            if (reachabilityCache == null && !reachabilityCacheFull
                    && reachabilityCaches.size() < MAX_REACHABILITY_CONTEXTS) {
                reachabilityCache = new ReachabilityCache();
                reachabilityCaches.put(reachabilityContext, reachabilityCache);
            }
        }
    }

    private static final class ReachabilityCache {

        private final Map<ReachabilitySourceKey, BitSet> reachableBySource = new HashMap<>();
        private final Set<ReachabilitySourceKey> queriedSources = new HashSet<>();
    }

    private static final class ReachabilitySourceKey {

        private final GraphPart from;
        private final boolean firstCanBeLoopContinue;

        ReachabilitySourceKey(GraphPart from, boolean firstCanBeLoopContinue) {
            this.from = from;
            this.firstCanBeLoopContinue = firstCanBeLoopContinue;
        }

        @Override
        public int hashCode() {
            int hash = 5;
            hash = 59 * hash + System.identityHashCode(from);
            hash = 59 * hash + (firstCanBeLoopContinue ? 1 : 0);
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof ReachabilitySourceKey)) {
                return false;
            }
            ReachabilitySourceKey other = (ReachabilitySourceKey) obj;
            return from == other.from && firstCanBeLoopContinue == other.firstCanBeLoopContinue;
        }
    }

    private static final class ReachabilityContext {

        private final BaseLocalData localData;
        private final List<Loop> loopObjects;
        private final int[] loopPhases;
        private final GraphPart[] loopContinues;
        private final GraphPart[] loopPreContinues;
        private final List<ThrowState> throwStateObjects;
        private final int[] throwStateValues;
        private final GraphPart[] throwTargets;
        private final List<Set<GraphPart>> throwingParts;

        ReachabilityContext(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates) {
            this.localData = localData;
            loopObjects = new ArrayList<>(loops);
            loopPhases = new int[loops.size()];
            loopContinues = new GraphPart[loops.size()];
            loopPreContinues = new GraphPart[loops.size()];
            for (int i = 0; i < loops.size(); i++) {
                Loop loop = loops.get(i);
                loopPhases[i] = loop.phase;
                loopContinues[i] = loop.loopContinue;
                loopPreContinues[i] = loop.loopPreContinue;
            }

            throwStateObjects = new ArrayList<>(throwStates);
            throwStateValues = new int[throwStates.size()];
            throwTargets = new GraphPart[throwStates.size()];
            throwingParts = new ArrayList<>(throwStates.size());
            for (int i = 0; i < throwStates.size(); i++) {
                ThrowState throwState = throwStates.get(i);
                throwStateValues[i] = throwState.state;
                throwTargets[i] = throwState.targetPart;
                throwingParts.add(new HashSet<>(throwState.throwingParts));
            }
        }

        boolean matches(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates) {
            if (this.localData != localData || loops.size() != loopObjects.size()
                    || throwStates.size() != throwStateObjects.size()) {
                return false;
            }
            for (int i = 0; i < loops.size(); i++) {
                Loop loop = loops.get(i);
                if (loop != loopObjects.get(i) || loop.phase != loopPhases[i]
                        || loop.loopContinue != loopContinues[i]
                        || loop.loopPreContinue != loopPreContinues[i]) {
                    return false;
                }
            }
            for (int i = 0; i < throwStates.size(); i++) {
                ThrowState throwState = throwStates.get(i);
                if (throwState != throwStateObjects.get(i) || throwState.state != throwStateValues[i]
                        || throwState.targetPart != throwTargets[i]
                        || !throwState.throwingParts.equals(throwingParts.get(i))) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = System.identityHashCode(localData);
            for (int i = 0; i < loopObjects.size(); i++) {
                hash = 31 * hash + System.identityHashCode(loopObjects.get(i));
                hash = 31 * hash + loopPhases[i];
                hash = 31 * hash + System.identityHashCode(loopContinues[i]);
                hash = 31 * hash + System.identityHashCode(loopPreContinues[i]);
            }
            for (int i = 0; i < throwStateObjects.size(); i++) {
                hash = 31 * hash + System.identityHashCode(throwStateObjects.get(i));
                hash = 31 * hash + throwStateValues[i];
                hash = 31 * hash + System.identityHashCode(throwTargets[i]);
                hash = 31 * hash + throwingParts.get(i).hashCode();
            }
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof ReachabilityContext)) {
                return false;
            }
            ReachabilityContext other = (ReachabilityContext) obj;
            if (localData != other.localData || loopObjects.size() != other.loopObjects.size()
                    || throwStateObjects.size() != other.throwStateObjects.size()) {
                return false;
            }
            for (int i = 0; i < loopObjects.size(); i++) {
                if (loopObjects.get(i) != other.loopObjects.get(i) || loopPhases[i] != other.loopPhases[i]
                        || loopContinues[i] != other.loopContinues[i]
                        || loopPreContinues[i] != other.loopPreContinues[i]) {
                    return false;
                }
            }
            for (int i = 0; i < throwStateObjects.size(); i++) {
                if (throwStateObjects.get(i) != other.throwStateObjects.get(i)
                        || throwStateValues[i] != other.throwStateValues[i]
                        || throwTargets[i] != other.throwTargets[i]
                        || !throwingParts.get(i).equals(other.throwingParts.get(i))) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Gets sub-graphs
     *
     * @return Sub-graphs
     */
    public LinkedHashMap<String, Graph> getSubGraphs() {
        return new LinkedHashMap<>();
    }

    /**
     * Constructs a new Graph.
     *
     * @param dialect Dialect
     * @param code Graph source
     * @param exceptions Exceptions in the graph
     * @param startIp Start ip
     */
    public Graph(GraphTargetDialect dialect, GraphSource code, List<GraphException> exceptions, int startIp) {
        this.dialect = dialect;
        this.code = code;
        this.exceptions = exceptions;
        this.startIp = startIp;
    }

    /**
     * Initializes the graph.
     *
     * @param localData Local data
     * @throws InterruptedException On interrupt
     */
    public void init(BaseLocalData localData) throws InterruptedException {
        if (heads != null) {
            return;
        }
        heads = makeGraph(code, new ArrayList<>(), exceptions);
        invalidateReachabilityCache();
    }

    /**
     * Edge for calculating closed time.
     */
    private class LevelMapEdge {

        /**
         * Source part
         */
        public GraphPart from;

        /**
         * Target part
         */
        public GraphPart to;

        /**
         * Constructs a new LevelMapEdge
         *
         * @param from Source part
         * @param to Target part
         */
        public LevelMapEdge(GraphPart from, GraphPart to) {
            this.from = from;
            this.to = to;
        }

        /**
         * Hash code
         *
         * @return Hash code
         */
        @Override
        public int hashCode() {
            int hash = 7;
            hash = 31 * hash + Objects.hashCode(this.from);
            hash = 31 * hash + Objects.hashCode(this.to);
            return hash;
        }

        /**
         * Equals
         *
         * @param obj Object
         * @return True if equals
         */
        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null) {
                return false;
            }
            if (getClass() != obj.getClass()) {
                return false;
            }
            final LevelMapEdge other = (LevelMapEdge) obj;
            //use == comparison, not equals, as some parts may be equal
            // (the refs to throw targets have -1,-1 as start/end)
            if (this.from != other.from) {
                return false;
            }
            return this.to == other.to;
        }
    }

    /**
     * Gets graph exceptions.
     *
     * @return List of exceptions
     */
    public List<GraphException> getExceptions() {
        return exceptions;
    }

    /**
     * Populates all parts available from the part.
     *
     * @param part Source part
     * @param allParts Result
     */
    protected static void populateParts(GraphPart part, Set<GraphPart> allParts) {
        if (allParts.contains(part)) {
            return;
        }
        allParts.add(part);

        Queue<GraphPart> q = new ArrayDeque<>();
        q.offer(part);
        while (!q.isEmpty()) {
            part = q.poll();
            for (GraphPart p : part.nextParts) {
                if (!allParts.contains(p)) {
                    allParts.add(p);
                    q.offer(p);
                }
            }
        }
    }

    /**
     * Deep copies GraphPart.
     *
     * @param part Source part
     * @return Deep copy of the part
     */
    public GraphPart deepCopy(GraphPart part) {
        return deepCopy(part, new HashMap<>());
    }

    /**
     * Deep copies GraphPart.
     *
     * @param part Source part
     * @param copies Already copied parts
     * @return Deep copy of the part
     */
    private GraphPart deepCopy(GraphPart part, Map<GraphPart, GraphPart> copies) {
        GraphPart copy = copies.get(part);
        if (copy != null) {
            return copy;
        }

        copy = new GraphPart(part.start, part.end);
        copy.path = part.path;
        copies.put(part, copy);
        copy.nextParts = new ArrayList<>();
        for (int i = 0; i < part.nextParts.size(); i++) {
            copy.nextParts.add(deepCopy(part.nextParts.get(i), copies));
        }

        for (int i = 0; i < part.refs.size(); i++) {
            copy.refs.add(deepCopy(part.refs.get(i), copies));
        }

        return copy;
    }

    /**
     * Resets the graph.
     *
     * @param part Part to reset
     * @param visited Visited parts
     */
    public void resetGraph(GraphPart part, Set<GraphPart> visited) {
        if (visited.contains(part)) {
            return;
        }

        visited.add(part);
        int pos = 0;
        for (GraphPart p : part.nextParts) {
            if (!visited.contains(p)) {
                p.path = part.path.sub(pos, p.end);
            }

            resetGraph(p, visited);
            pos++;
        }
    }

    /**
     * Gets reachable parts from the part.
     *
     * @param localData Local data
     * @param part Source part
     * @param ret Result
     * @param loops Loops
     * @param throwStates Throw states
     */
    protected void getReachableParts(BaseLocalData localData, GraphPart part, LinkedHashSet<GraphPart> ret, List<Loop> loops, List<ThrowState> throwStates) {
        // use LinkedHashSet to preserve order
        getReachableParts(localData, part, ret, loops, throwStates, Collections.emptySet(), false);
    }

    /**
     * Gets reachable parts from the part.
     *
     * @param localData Local data
     * @param part Source part
     * @param ret Result
     * @param loops Loops
     * @param throwStates Throw states
     * @param stopParts Parts whose successors must not be traversed
     * @param includeEnd Whether to include the end of AS1/2 function, which has
     * no instruction
     */
    private void getReachableParts(BaseLocalData localData, GraphPart part, LinkedHashSet<GraphPart> ret, List<Loop> loops, List<ThrowState> throwStates, Set<GraphPart> stopParts, boolean includeEnd) {
        GraphPart startPart = part;
        Stack<GraphPartQueue> stack = new Stack<>();
        GraphPartQueue queue = new GraphPartQueue();
        queue.add(part);
        stack.add(queue);
        stacknext:
        while (!stack.isEmpty()) {

            queue = stack.peek();
            if (!queue.isEmpty()) {
                part = queue.remove();
            } else if (queue.currentLoop != null) {
                Loop cLoop = queue.currentLoop;
                part = cLoop.loopBreak;
                queue.currentLoop = null;
                if (ret.contains(part)) {
                    continue;
                }

                ret.add(part);
                cLoop.reachableMark = 2;
            } else {
                stack.pop();
                continue;
            }

            if (part != startPart && stopParts.contains(part)) {
                continue;
            }
            for (Loop l : loops) {
                l.reachableMark = 0;
            }

            Loop currentLoop = null;
            for (Loop l : loops) {
                if ((l.phase == 1) || (l.reachableMark == 1)) {
                    if (l.loopContinue == part) {
                        continue stacknext;
                    }
                    if (l.loopBreak == part) {
                        continue stacknext;
                    }
                    if (l.loopPreContinue == part) {
                        continue stacknext;
                    }
                }
                if (l.reachableMark == 0) {
                    if (l.loopContinue == part) {
                        l.reachableMark = 1;
                        currentLoop = l;
                    }
                }
            }

            GraphPartQueue newParts = new GraphPartQueue();
            List<GraphPart> nextParts = new ArrayList<>(getNextParts(localData, part));

            for (ThrowState ts : throwStates) {
                if (ts.state != 1) {
                    if (ts.throwingParts.contains(part)) {
                        newParts.add(ts.targetPart);
                    }
                }
            }
            loopnext:
            for (GraphPart nextRaw : nextParts) {

                GraphPart next = checkPart(null, localData, part, nextRaw, null);
                if (next == null) {
                    continue;
                }
                if (!includeEnd && next.start >= code.size()) {
                    continue;
                }

                for (Loop l : loops) {
                    if ((l.phase == 1) || (l.reachableMark == 1)) {
                        if (l.loopContinue == next) {
                            continue loopnext;
                        }
                        if (l.loopBreak == next) {
                            continue loopnext;
                        }
                        if (l.loopPreContinue == next) {
                            continue loopnext;
                        }
                    }

                }
                if (!ret.contains(next)) {
                    newParts.add(next);
                }
            }

            ret.addAll(newParts);
            if (currentLoop != null && currentLoop.loopBreak != null) {
                newParts.currentLoop = currentLoop;
            }

            if (!newParts.isEmpty() || newParts.currentLoop != null) {
                stack.add(newParts);
            }
        }
    }

    /**
     * Gets common successor of the next parts of the part.
     *
     * @param localData Local data
     * @param part Part
     * @param loops Loops
     * @param throwStates Throw states
     * @return Common successor
     * @throws InterruptedException On interrupt
     */
    public GraphPart getNextCommonPart(BaseLocalData localData, GraphPart part, List<Loop> loops, List<ThrowState> throwStates) throws InterruptedException {
        return getCommonPart(localData, part, getNextParts(localData, part), loops, throwStates);
    }

    /**
     * Gets common successor of the parts.
     * <p>
     * TODO: Make this faster!
     *
     * @param localData Local data
     * @param prev Previous part
     * @param parts Parts
     * @param loops Loops
     * @param throwStates Throw states
     * @return Common successor
     * @throws InterruptedException On interrupt
     */
    public GraphPart getCommonPart(BaseLocalData localData, GraphPart prev, List<GraphPart> parts, List<Loop> loops, List<ThrowState> throwStates) throws InterruptedException {
        if (parts.isEmpty()) {
            return null;
        }

        List<GraphPart> loopContinues = new ArrayList<>();
        List<GraphPart> loopBreaks = new ArrayList<>();
        for (Loop l : loops) {
            if (l.phase == 1) {
                loopContinues.add(l.loopContinue);
                if (l.loopPreContinue != null) {
                    loopContinues.add(l.loopPreContinue);
                }
                if (l.loopBreak != null) {
                    loopBreaks.add(l.loopBreak);
                }
            }
        }

        for (GraphPart p : parts) {
            if (loopContinues.contains(p)) {
                break;
            }
            if (loopBreaks.contains(p)) {
                break;
            }
            boolean common = true;
            for (GraphPart q : parts) {
                if (q == p) {
                    continue;
                }
                if (!q.leadsTo(localData, this, code, p, loops, throwStates, false)) {
                    common = false;
                    break;
                }
            }
            if (common) {
                return p;
            }
        }
        List<Set<GraphPart>> reachable = new ArrayList<>();
        for (GraphPart p : parts) {
            LinkedHashSet<GraphPart> r1 = new LinkedHashSet<>();
            getReachableParts(localData, p, r1, loops, throwStates);
            r1.add(p);
            reachable.add(r1);
        }
        Set<GraphPart> first = reachable.get(0);
        for (GraphPart p : first) {
            boolean common = true;
            for (Set<GraphPart> r : reachable) {
                if (!r.contains(p)) {
                    common = false;
                    break;
                }
            }
            if (common) {
                if (loopContinues.contains(p)) {
                    return null;
                }
                if (loopBreaks.contains(p)) {
                    return null;
                }
                return p;
            }
        }
        return null;
    }

    /**
     * Gets common successor of most of the nextparts of the part.
     * <p>
     * This is used mostly in switch detection.
     *
     * @param localData Local data
     * @param parts Parts
     * @param loops Loops
     * @param throwStates Throw states
     * @param stopPart Stop part
     * @return Most common successor
     * @throws InterruptedException On interrupt
     */
    public GraphPart getMostCommonPart(BaseLocalData localData, List<GraphPart> parts, List<Loop> loops, List<ThrowState> throwStates, List<GraphPart> stopPart) throws InterruptedException {
        return getMostCommonPart(localData, parts, loops, throwStates, stopPart, Collections.emptySet());
    }

    private GraphPart getMostCommonPart(BaseLocalData localData, List<GraphPart> parts, List<Loop> loops, List<ThrowState> throwStates, List<GraphPart> stopPart, Set<GraphPart> caseEntries) throws InterruptedException {
        if (parts.isEmpty()) {
            return null;
        }

        Set<GraphPart> s = new HashSet<>(parts); //unique
        parts = new ArrayList<>(s); //make local copy

        List<GraphPart> loopContinues = new ArrayList<>();
        for (Loop l : loops) {
            if (l.phase == 1) {
                loopContinues.add(l.loopContinue);
                loopContinues.add(l.loopPreContinue);
            }
        }

        // Only the number of sources reaching each part is needed below.
        // Retaining a full set per source costs quadratic memory for switches
        // whose cases share a large continuation.
        Map<GraphPart, PartCommon> reachCounts = new LinkedHashMap<>();
        // Keep transitive counts for ranking shared case entries, but do not
        // treat a path through another case as an independent entry to its body.
        Map<GraphPart, Integer> independentReachCounts = new HashMap<>();
        for (GraphPart p : parts) {
            LinkedHashSet<GraphPart> r1 = new LinkedHashSet<>();
            getReachableParts(localData, p, r1, loops, throwStates, Collections.emptySet(), true);
            if (!caseEntries.isEmpty()) {
                LinkedHashSet<GraphPart> independent = new LinkedHashSet<>();
                getReachableParts(localData, p, independent, loops, throwStates, caseEntries, true);
                independent.add(p);
                for (GraphPart reached : independent) {
                    independentReachCounts.merge(reached, 1, Integer::sum);
                }
            }
            reachCounts.computeIfAbsent(p, key -> new PartCommon(key, 0)).level++;
            for (GraphPart reached : r1) {
                if (!Objects.equals(reached, p)) {
                    reachCounts.computeIfAbsent(reached, key -> new PartCommon(key, 0)).level++;
                }
            }
        }
        Comparator<PartCommon> comparator = new Comparator<PartCommon>() {
            @Override
            public int compare(PartCommon o1, PartCommon o2) {
                int levelCompare = o2.level - o1.level;
                if (levelCompare == 0) {
                    try {
                        if (o1.part.leadsTo(localData, Graph.this, code, o2.part, loops, throwStates, false)) {
                            return -1;
                        }
                        if (o2.part.leadsTo(localData, Graph.this, code, o1.part, loops, throwStates, false)) {
                            return 1;
                        }
                        return 0;
                    } catch (InterruptedException ex) {
                        //ignore
                        return 0;
                    }
                    //return o1.part.discoveredTime - o2.part.discoveredTime;
                } else {
                    return levelCompare;
                }
            }
        };
        Set<PartCommon> commonSet = new TreeSet<>();

        for (PartCommon candidate : reachCounts.values()) {
            GraphPart r = candidate.part;
            if (loopContinues.contains(r)) {
                continue;
            }
            if (!caseEntries.isEmpty() && !caseEntries.contains(r)
                    && independentReachCounts.getOrDefault(r, 0) < 2) {
                continue;
            }
            int commonLevel = candidate.level;
            boolean common = commonLevel == parts.size();
            if (common) {
                Stack<GraphPart> toProcess = new Stack<>();
                Set<GraphPart> visited = new HashSet<>();
                toProcess.addAll(parts);

                loopprocess:
                while (!toProcess.isEmpty()) {
                    GraphPart p = toProcess.pop();
                    if (p == r) {
                        continue;
                    }

                    if (loopContinues.contains(p)) {
                        continue;
                    }
                    if (visited.contains(p)) {
                        continue;
                    }
                    visited.add(p);
                    for (GraphPart n : p.nextParts) {
                        if (n == r) {
                            continue;
                        }

                        if (loopContinues.contains(n)) {
                            continue;
                        }
                        if (visited.contains(n)) {
                            continue;
                        }
                        if (!n.leadsTo(localData, this, code, r, loops, throwStates, false)) {
                            common = false;
                            break loopprocess;
                        }
                    }
                    toProcess.addAll(p.nextParts);
                }

                if (common) {
                    if (debugPrintLoopList) {
                        System.err.println("all time common: " + r);
                    }
                    return r;
                }
            }
            /*if (commonLevel > maxCommonLevel) {                
                maxCommonPart = r;
                maxCommonLevel = commonLevel;
                commonSet.add(e)
            }*/
            commonSet.add(candidate);
        }

        /*Set<GraphPart> partsLeadingToStopPart = new LinkedHashSet<>();
        if (stopPart != null) {
            for (GraphPart p : parts) {
                for (GraphPart sp : stopPart) {
                    if (sp == p || p.leadsTo(localData, this, code, sp, new ArrayList<Loop>(), throwStates, false)) {
                        partsLeadingToStopPart.add(p);
                    }
                }
            }
        }
 
        if (debugPrintLoopList) {
            System.err.println("commonset:");
            for (PartCommon pc : commonSet) {
                System.err.println("- " + pc);
            }

            System.err.println("parts:");
            for (GraphPart p : parts) {
                System.err.println("- " + p);
            }

            if (stopPart != null) {
                System.err.println("stopparts:");
                for (GraphPart p : stopPart) {
                    System.err.println("- " + p);
                }
            }

            System.err.println("partsLeadingToStopPart:");
            for (GraphPart p : partsLeadingToStopPart) {
                System.err.println("- " + p);
            }           
        }*/
        PartCommon firstCommon = null;
        for (PartCommon pc : commonSet) {
            /*for (GraphPart p : partsLeadingToStopPart) {
                if (p != pc.part && !p.leadsTo(localData, this, code, pc.part, loops, throwStates, false)) {
                    if (debugPrintLoopList) {
                        System.err.println("ignoring " + pc.part + ", " + p + " does not lead to it");
                    }
                    continue loopc;
                }
            }*/
            if (pc.level <= 1) {
                break;
            }
            if (firstCommon == null) {
                firstCommon = pc;
            } else if (pc.level < firstCommon.level) {
                break;
            } else if (pc.part.leadsTo(localData, this, code, firstCommon.part, loops, throwStates, false)
                    && !firstCommon.part.leadsTo(localData, this, code, pc.part, loops, throwStates, false)) {
                // Prefer the start of a shared tail over its later blocks.
                // A conditional return/throw can prevent a common postdominator,
                // even though several cases all enter this same tail.
                firstCommon = pc;
            } else if (parts.contains(firstCommon.part) && !parts.contains(pc.part)
                    && !firstCommon.part.leadsTo(localData, this, code, pc.part, loops, throwStates, false)) {
                // Several falling-through cases can make one of their own
                // entries tie with an independent shared tail of other cases.
                // Keep that case body in the switch and prefer the shared tail.
                firstCommon = pc;
            }
        }
        if (firstCommon != null) {
            if (debugPrintLoopList) {
                StringBuilder sb = new StringBuilder();
                for (GraphPart p : parts) {
                    sb.append(" ");
                    sb.append(p.toString());
                }
                System.err.println("most common part of" + sb.toString() + " is " + firstCommon.part);
            }
            return firstCommon.part;
        }

        return null;
    }

    /**
     * Common part
     */
    private class PartCommon implements Comparable<PartCommon> {

        /**
         * Part
         */
        public GraphPart part;
        /**
         * Level - how many parts are common
         */
        public int level;

        /**
         * Constructs a new PartCommon
         *
         * @param part Part
         * @param level Level
         */
        public PartCommon(GraphPart part, int level) {
            this.part = part;
            this.level = level;
        }

        /**
         * Compares to another PartCommon
         *
         * @param o Other PartCommon
         * @return Comparison result
         */
        @Override
        public int compareTo(PartCommon o) {
            int ret = o.level - level;
            if (ret == 0) {
                ret = part.closedTime - o.part.closedTime;

                if (ret == 0) { //some nodes may be split in half and thus have same closedTime - like in try..catch
                    return part.start - o.part.start;
                }
            }
            return ret;
        }

        /**
         * To string
         *
         * @return String representation
         */
        @Override
        public String toString() {
            return "" + part.toString() + " (level=" + level + ")";
        }

        /**
         * Hash code
         *
         * @return Hash code
         */
        @Override
        public int hashCode() {
            int hash = 5;
            hash = 71 * hash + Objects.hashCode(this.part);
            hash = 71 * hash + this.level;
            return hash;
        }

        /**
         * Equals
         *
         * @param obj Object
         * @return True if equals
         */
        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (obj == null) {
                return false;
            }
            if (getClass() != obj.getClass()) {
                return false;
            }
            final PartCommon other = (PartCommon) obj;
            if (this.level != other.level) {
                return false;
            }
            return Objects.equals(this.part, other.part);
        }

    }

    /**
     * Method called after detecting loops. Override this method to adjust them.
     *
     * @param loops Loops
     * @param allParts All parts
     */
    protected void afterDetectLoops(List<Loop> loops, Set<GraphPart> allParts) {

    }

    /**
     * Method called after populating all parts.
     *
     * @param allParts All parts
     */
    protected void afterPopulateAllParts(Set<GraphPart> allParts) {

    }

    /**
     * Gets throw states. Override this method to get throw states.
     *
     * @param localData Local data
     * @param allParts All parts
     * @return List of ThrowStates
     */
    protected List<ThrowState> getThrowStates(BaseLocalData localData, Set<GraphPart> allParts) {
        return new ArrayList<>();
    }

    /**
     * Translates the graph - decompiles.
     *
     * @param localData Local data
     * @param staticOperation Unused
     * @param path Path
     * @return List of GraphTargetItems
     * @throws InterruptedException On interrupt
     */
    public List<GraphTargetItem> translate(BaseLocalData localData, int staticOperation, String path) throws InterruptedException {
        gotoTargetIps.clear();

        Set<GraphPart> allParts = new HashSet<>();
        for (GraphPart head : heads) {
            populateParts(head, allParts);
        }
        afterPopulateAllParts(allParts);
        if (debugPrintAllParts) {
            System.err.println("parts:");
            for (GraphPart p : allParts) {
                System.err.print(p);
                if (!getNextParts(localData, p).isEmpty()) {
                    System.err.print(", next: ");
                }
                boolean first = true;
                for (GraphPart n : getNextParts(localData, p)) {
                    if (!first) {
                        System.err.print(",");
                    }
                    System.err.print(n);
                    first = false;
                }
                System.err.println("");
            }
            System.err.println("/parts");
        }
        TranslateStack stack = createTranslateStack(path);
        List<ThrowState> throwStates = getThrowStates(localData, allParts);
        beforeGetLoops(localData, path, allParts, throwStates);
        List<Loop> loops = new ArrayList<>();

        if (debugPrintLoopList) {
            getLoops(localData, heads.get(0), loops, throwStates, null);
            afterGetLoops(localData, path, allParts);
            //TODO: Make getPrecontinues faster
            getBackEdges(localData, loops, throwStates);
        }
        LoopDetector detector = new LoopDetector(code.size());

        if (debugPrintLoopList) {
            detector.calculateClosedTime(heads, loops);
            loops.sort(new LoopDetector.LoopComparator());
        }
        List<Loop> loops2 = new ArrayList<>();
        detector.detectLoops(heads, loops2, throwStates, allParts, localData.secondPassData == null ? new ArrayList<>() : localData.secondPassData.switchCases, localData.secondPassData == null ? new ArrayList<>() : localData.secondPassData.switchBreaks, localData.secondPassData != null);

        afterGetLoops(localData, path, allParts);
        doNotProcessIfs = localData.secondPassData == null;

        //new GraphPrecontinueDetector().detectPrecontinues(heads, allParts, loops, throwStates);
        //new GraphPrecontinueDetector().detectPrecontinues(heads, allParts, loops2, throwStates);
        if (debugPrintLoopList) {
            System.err.println("<loops>");
            for (Loop el : loops) {
                System.err.println(el);
            }
            System.err.println("</loops>");

            System.err.println("<loops2>");
            for (Loop el : loops2) {
                System.err.println(el);
            }
            System.err.println("</loops2>");

        }

        loops = loops2;
        afterDetectLoops(loops, allParts);
        activeLoops = loops;
        /*System.err.println("<loopspre>");
         for (Loop el : loops) {
         System.err.println(el);
         }
         System.err.println("</loopspre>");//*/
        List<GotoItem> gotos = new ArrayList<>();

        Reference<Boolean> hasEmptyStackPops = new Reference<>(false);
        List<GraphTargetItem> ret = printGraph(hasEmptyStackPops, gotos, new HashMap<>(), new HashMap<>(), new HashSet<>(), localData, stack, allParts, null, heads.get(0), null, null, loops, throwStates, staticOperation, path);

        if (localData.secondPassData == null) {
            SecondPassData secondPassData = prepareSecondPass(localData, loops, throwStates, ret);
            if (secondPassData != null) {
                secondPassData.gotoTargetIps.addAll(gotoTargetIps);
                throw new SecondPassException(secondPassData, ret);
            }
        }

        processIfGotos2(new ArrayList<>(), gotos, ret, ret);
        processIfGotos(gotos, ret, ret);
        processScriptEnd(ret);

        Map<String, Integer> usages = new HashMap<>();
        Map<String, GotoItem> lastUsage = new HashMap<>();
        for (GotoItem gi : gotos) {
            if (!usages.containsKey(gi.labelName)) {
                usages.put(gi.labelName, 0);
            }
            usages.put(gi.labelName, usages.get(gi.labelName) + 1);
            lastUsage.put(gi.labelName, gi);
        }
        for (String labelName : usages.keySet()) {
            logger.log(Level.FINE, "usage - {0}: {1}", new Object[]{labelName, usages.get(labelName)});
            if (usages.get(labelName) == 1) {
                lastUsage.get(labelName).labelName = null;
            }
        }
        expandGotos(ret);
        mergeDuplicatedConditionals(ret, ret);
        processIfs(ret);
        propagateBreaks(ret);
        finalProcessStack(stack, ret, path);
        makeAllCommands(ret, stack);
        if (canResolvePopsAfterExitIfs()) {
            resolvePopsAfterExitIfs(ret);
        }

        //Note: hasEmptyStack does not work as && / || operator uses pushduplicate+pop
        //if (!hasEmptyStackPops.getVal() && 
        
        
        promoteUnpoppedPushItemsToCommands(ret);

        finalProcessAll(null, ret, 0, getFinalData(localData, loops, throwStates), path);
        structureSharedConditionalTails(ret, ret, loops);
        removeUnreachableCommands(ret);
        //fixSwitchEnds(ret);
        removeUnreadSetTemporaries(ret);
        handleSetTemporaryDeclarations(ret);
        return ret;
    }

    /** Moves a shared if suffix once, with a single-pass block for its skip path. */
    private void structureSharedConditionalTails(List<GraphTargetItem> commands, List<GraphTargetItem> root, List<Loop> loops) {
        for (int i = 0; i < commands.size(); i++) {
            GraphTargetItem item = commands.get(i);
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    structureSharedConditionalTails(sub, root, loops);
                }
            }
            if (!(item instanceof IfItem)) {
                continue;
            }
            IfItem branch = (IfItem) item;
            if (structureNestedConditionalTail(commands, i, root, branch, loops)) {
                continue;
            }
            for (int side = 0; side < 2; side++) {
                List<GraphTargetItem> target = side == 0 ? branch.onTrue : branch.onFalse;
                List<GraphTargetItem> other = side == 0 ? branch.onFalse : branch.onTrue;
                if (other.size() != 1 || !(other.get(0) instanceof IfItem)) {
                    continue;
                }
                IfItem gate = (IfItem) other.get(0);
                boolean jumpOnTrue = gate.onFalse.isEmpty() && !gate.onTrue.isEmpty();
                boolean jumpOnFalse = gate.onTrue.isEmpty() && !gate.onFalse.isEmpty();
                if (!jumpOnTrue && !jumpOnFalse) {
                    continue;
                }
                List<GraphTargetItem> jumpingBranch = jumpOnTrue ? gate.onTrue : gate.onFalse;
                GraphTargetItem last = jumpingBranch.get(jumpingBranch.size() - 1);
                if (!(last instanceof GotoItem) || ((GotoItem) last).targetCommands != null) {
                    continue;
                }
                GotoItem jump = (GotoItem) last;
                for (int j = 0; j + 1 < target.size(); j++) {
                    if (!(target.get(j) instanceof LabelItem)) {
                        continue;
                    }
                    LabelItem label = (LabelItem) target.get(j);
                    if (label.labelName == null || !Objects.equals(label.labelName, jump.labelName)
                            || !canMoveConditionalTail(root, branch, label, jump)) {
                        continue;
                    }
                    Loop loop = new Loop(loops.size(), null, null);
                    loop.phase = 2;
                    loops.add(loop);
                    List<GraphTargetItem> suffix = new ArrayList<>(target.subList(j + 1, target.size()));
                    // GraphPartMarkedArrayList.subList() is a copy, not a view.
                    for (int k = target.size() - 1; k >= j; k--) {
                        target.remove(k);
                    }
                    jumpingBranch.remove(jumpingBranch.size() - 1);
                    BreakItem skip = new BreakItem(dialect, jump.getSrc(), jump.getLineStartItem(), loop.id);
                    if (jumpingBranch.isEmpty()) {
                        if (jumpOnTrue) {
                            gate.expression = new NotItem(dialect, null, gate.getLineStartItem(), gate.expression);
                        }
                        gate.onTrue = new ArrayList<>();
                        gate.onFalse = new ArrayList<>();
                        gate.onTrue.add(skip);
                    } else {
                        // Preserve the statements before the jump on their
                        // original side, and skip the shared suffix otherwise.
                        (jumpOnTrue ? gate.onFalse : gate.onTrue).add(skip);
                    }
                    List<GraphTargetItem> body = new ArrayList<>();
                    body.add(branch);
                    body.addAll(suffix);
                    if (!isUnconditionalTransfer(body.get(body.size() - 1))) {
                        body.add(new BreakItem(dialect, null, null, loop.id));
                    }
                    commands.set(i, new UniversalLoopItem(dialect, item.getSrc(), item.getLineStartItem(), loop, body));
                    break;
                }
            }
        }
    }

    /** Moves a nested conditional join out of its branch without copying its tail. */
    private boolean structureNestedConditionalTail(List<GraphTargetItem> commands, int index,
            List<GraphTargetItem> root, IfItem branch, List<Loop> loops) {
        for (int side = 0; side < 2; side++) {
            List<GraphTargetItem> target = side == 0 ? branch.onTrue : branch.onFalse;
            List<GraphTargetItem> other = side == 0 ? branch.onFalse : branch.onTrue;
            if (other.size() == 1 && other.get(0) instanceof IfItem) {
                IfItem gate = (IfItem) other.get(0);
                if (gate.onTrue.isEmpty() || gate.onFalse.isEmpty()) {
                    continue; // Keep the simpler one-loop form when applicable.
                }
            }
            for (int j = 0; j + 1 < target.size(); j++) {
                if (!(target.get(j) instanceof LabelItem)) {
                    continue;
                }
                LabelItem label = (LabelItem) target.get(j);
                List<GraphTargetItem> prefix = new ArrayList<>(target.subList(0, j));
                prefix.addAll(other);
                Set<GotoItem> jumps = new HashSet<>();
                if (!canStructureNestedTail(root, label, prefix, jumps)) {
                    continue;
                }
                Loop skip = new Loop(loops.size(), null, null);
                skip.phase = 2;
                loops.add(skip);
                Loop join = new Loop(loops.size(), null, null);
                join.phase = 2;
                loops.add(join);
                List<GraphTargetItem> suffix = new ArrayList<>(target.subList(j + 1, target.size()));
                for (int k = target.size() - 1; k >= j; k--) {
                    target.remove(k);
                }
                replaceTailJumps(branch.onTrue, jumps, join.id);
                replaceTailJumps(branch.onFalse, jumps, join.id);
                if (other.isEmpty() || !isUnconditionalTransfer(other.get(other.size() - 1))) {
                    other.add(new BreakItem(dialect, null, null, skip.id));
                }
                List<GraphTargetItem> prefixCommands = new ArrayList<>();
                prefixCommands.add(branch);
                prefixCommands.add(new BreakItem(dialect, null, null, join.id));
                List<GraphTargetItem> body = new ArrayList<>();
                body.add(new UniversalLoopItem(dialect, branch.getSrc(), branch.getLineStartItem(), join, prefixCommands));
                body.addAll(suffix);
                if (!isUnconditionalTransfer(body.get(body.size() - 1))) {
                    body.add(new BreakItem(dialect, null, null, skip.id));
                }
                commands.set(index, new UniversalLoopItem(dialect, branch.getSrc(), branch.getLineStartItem(), skip, body));
                return true;
            }
        }
        return false;
    }

    private boolean canStructureNestedTail(List<GraphTargetItem> root, LabelItem label,
            List<GraphTargetItem> prefix, Set<GotoItem> jumps) {
        if (label.labelName == null) {
            return false;
        }
        Deque<GraphTargetItem> pending = new ArrayDeque<>(prefix);
        Set<Long> innerLoops = new HashSet<>();
        Set<GraphTargetItem> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!pending.isEmpty()) {
            GraphTargetItem item = pending.removeFirst();
            if (!visited.add(item)) {
                return false;
            }
            if (item instanceof GotoItem) {
                GotoItem jump = (GotoItem) item;
                if (jump.targetCommands != null) {
                    return false;
                }
                if (Objects.equals(jump.labelName, label.labelName)) {
                    jumps.add(jump);
                }
            } else if (item instanceof LabelItem || item instanceof ContinueItem || item instanceof ExitItem
                    || item instanceof BreakItem && !innerLoops.contains(((BreakItem) item).loopId)) {
                return false;
            } else if (item instanceof Block) {
                if (item instanceof UniversalLoopItem) {
                    innerLoops.add(((UniversalLoopItem) item).loop.id);
                } else if (!(item instanceof IfItem)) {
                    return false;
                }
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    pending.addAll(sub);
                }
            }
        }
        if (jumps.isEmpty()) {
            return false;
        }
        pending.addAll(root);
        visited.clear();
        int definitions = 0;
        while (!pending.isEmpty()) {
            GraphTargetItem item = pending.removeFirst();
            if (!visited.add(item)) {
                if (item instanceof Block || item == label || jumps.contains(item)) {
                    return false;
                }
                continue;
            }
            if (item instanceof LabelItem && Objects.equals(((LabelItem) item).labelName, label.labelName)) {
                definitions++;
            }
            if (item instanceof GotoItem && Objects.equals(((GotoItem) item).labelName, label.labelName)
                    && !jumps.contains(item)) {
                return false;
            }
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    pending.addAll(sub);
                }
            }
        }
        return definitions == 1;
    }

    private void replaceTailJumps(List<GraphTargetItem> commands, Set<GotoItem> jumps, long loopId) {
        for (int i = 0; i < commands.size(); i++) {
            GraphTargetItem item = commands.get(i);
            if (jumps.contains(item)) {
                commands.set(i, new BreakItem(dialect, item.getSrc(), item.getLineStartItem(), loopId));
            } else if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    replaceTailJumps(sub, jumps, loopId);
                }
            }
        }
    }

    private boolean canMoveConditionalTail(List<GraphTargetItem> root, IfItem branch, LabelItem label, GotoItem jump) {
        int definitions = 0;
        int references = 0;
        Deque<GraphTargetItem> pending = new ArrayDeque<>(root);
        Set<GraphTargetItem> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!pending.isEmpty()) {
            GraphTargetItem item = pending.removeFirst();
            if (!visited.add(item)) {
                if (item instanceof Block || item == label || item == jump) {
                    return false;
                }
                continue;
            }
            if (item instanceof LabelItem && Objects.equals(((LabelItem) item).labelName, label.labelName)) {
                definitions++;
            }
            if (item instanceof GotoItem && Objects.equals(((GotoItem) item).labelName, label.labelName)) {
                if (item != jump || ((GotoItem) item).targetCommands != null) {
                    return false;
                }
                references++;
            }
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    pending.addAll(sub);
                }
            }
        }
        if (definitions != 1 || references != 1) {
            return false;
        }
        pending.add(branch);
        visited.clear();
        while (!pending.isEmpty()) {
            GraphTargetItem item = pending.removeFirst();
            if (!visited.add(item)) {
                continue;
            }
            if (item instanceof BreakItem || item instanceof ContinueItem || item instanceof ExitItem
                    || item instanceof LabelItem && item != label || item instanceof GotoItem && item != jump
                    || item instanceof Block && !(item instanceof IfItem) && item != jump) {
                return false;
            }
            if (item instanceof IfItem) {
                pending.addAll(((IfItem) item).onTrue);
                pending.addAll(((IfItem) item).onFalse);
            }
        }
        return true;
    }

    private boolean hasLabelEntry(GraphTargetItem item) {
        if (item instanceof LabelItem || item instanceof GotoItem
                && ((GotoItem) item).targetCommands != null && ((GotoItem) item).labelName != null) {
            return true;
        }
        if (item instanceof Block) {
            for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                for (GraphTargetItem child : sub) {
                    if (hasLabelEntry(child)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isUnconditionalTransfer(GraphTargetItem item) {
        if (item instanceof BreakItem || item instanceof ContinueItem || item instanceof ExitItem) {
            return true;
        }
        if (item instanceof GotoItem) {
            List<GraphTargetItem> target = ((GotoItem) item).targetCommands;
            return target == null || !target.isEmpty() && isUnconditionalTransfer(target.get(target.size() - 1));
        }
        if (item instanceof IfItem) {
            IfItem condition = (IfItem) item;
            return !condition.onTrue.isEmpty() && !condition.onFalse.isEmpty()
                    && isUnconditionalTransfer(condition.onTrue.get(condition.onTrue.size() - 1))
                    && isUnconditionalTransfer(condition.onFalse.get(condition.onFalse.size() - 1));
        }
        return false;
    }

    /** Removes commands after unconditional transfers, retaining label entries. */
    protected void removeUnreachableCommands(List<GraphTargetItem> commands) {
        boolean terminated = false;
        for (int i = 0; i < commands.size(); i++) {
            GraphTargetItem item = commands.get(i);
            if (terminated && !hasLabelEntry(item)) {
                commands.remove(i--);
                continue;
            }
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    removeUnreachableCommands(sub);
                }
            }
            terminated = isUnconditionalTransfer(item);
        }
    }

    /**
     * Whether resolvePopsAfterExitIfs applies. AS1/2 builds a typed catch from
     * the pushes and pops around its rethrowing if.
     *
     * @return True to resolve them
     */
    protected boolean canResolvePopsAfterExitIfs() {
        return false;
    }

    /**
     * Gives the pops of a command the values pushed before ifs that exit.
     * Haxe checks a cast inside an expression: in return "a" + f(cast(o,
     * String)), "a" and f's object are pushed, then if (!(o is String)) throw
     * runs with them on the stack, which printed §§push and §§pop. When only
     * temporaries and such ifs (with side effect free conditions) follow the
     * pushes, and the pushed values have no side effect and read no
     * temporary set after them, the next command reads them in place of its
     * pops.
     *
     * @param list List
     */
    private void resolvePopsAfterExitIfs(List<GraphTargetItem> list) {
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    resolvePopsAfterExitIfs(sub);
                }
                continue;
            }
            if (item instanceof PushItem) {
                continue;
            }
            List<PopItem> pops = getUnresolvedPops(item);
            if (pops.isEmpty()) {
                continue;
            }
            List<Integer> pushIndices = new ArrayList<>();
            int start = i - 1;
            for (; start >= 0; start--) {
                GraphTargetItem prev = list.get(start);
                if (prev instanceof PushItem) {
                    pushIndices.add(0, start);
                    if (pushIndices.size() == pops.size()) {
                        break;
                    }
                } else if (!(prev instanceof SetTemporaryItem) && !isExitIf(prev)) {
                    break;
                }
            }
            if (pushIndices.size() != pops.size() || !canMovePushedValues(list, pushIndices, i)) {
                continue;
            }
            pops.sort((a, b) -> Long.compare(a.order, b.order));
            for (int p = 0; p < pops.size(); p++) {
                int pushIndex = pushIndices.get(pushIndices.size() - 1 - p);
                pops.get(p).resolvedValue = ((PushItem) list.get(pushIndex)).value;
            }
            for (int p = pushIndices.size() - 1; p >= 0; p--) {
                list.remove((int) pushIndices.get(p));
            }
            i -= pushIndices.size();
        }
    }

    private static List<PopItem> getUnresolvedPops(GraphTargetItem item) {
        List<PopItem> pops = new ArrayList<>();
        Set<GraphTargetItem> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (item instanceof PopItem) {
            pops.add((PopItem) item);
            return pops;
        }
        item.visitRecursively(new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem sub) {
                if (sub instanceof PopItem && ((PopItem) sub).resolvedValue == null && seen.add(sub)) {
                    pops.add((PopItem) sub);
                }
                return true;
            }
        });
        return pops;
    }

    private static boolean isExitIf(GraphTargetItem item) {
        if (!(item instanceof IfItem)) {
            return false;
        }
        IfItem ifItem = (IfItem) item;
        if (ifItem.expression == null || ifItem.expression.hasSideEffect()) {
            return false;
        }
        List<GraphTargetItem> exit = ifItem.onFalse.isEmpty() ? ifItem.onTrue : ifItem.onTrue.isEmpty() ? ifItem.onFalse : null;
        return exit != null && !exit.isEmpty() && (exit.get(exit.size() - 1) instanceof ExitItem);
    }

    private static boolean canMovePushedValues(List<GraphTargetItem> list, List<Integer> pushIndices, int commandIndex) {
        for (int pushIndex : pushIndices) {
            GraphTargetItem value = ((PushItem) list.get(pushIndex)).value;
            if (value == null || value.hasSideEffect()) {
                return false;
            }
            Set<Integer> readTemps = new HashSet<>();
            if (value instanceof HasTempIndex) {
                readTemps.add(((HasTempIndex) value).getTempIndex());
            }
            value.visitRecursively(new AbstractGraphTargetVisitor() {
                @Override
                public boolean visit(GraphTargetItem sub) {
                    if (sub instanceof HasTempIndex) {
                        readTemps.add(((HasTempIndex) sub).getTempIndex());
                    }
                    return true;
                }
            });
            for (int j = pushIndex + 1; j < commandIndex; j++) {
                GraphTargetItem between = list.get(j);
                if ((between instanceof SetTemporaryItem) && readTemps.contains(((SetTemporaryItem) between).tempIndex)) {
                    return false;
                }
            }
        }
        return true;
    }
    
    /*
     * Removes side effect free temporaries that nothing prints anymore. A
     * compound assign whose value branches (_s += (c ? a : b) + d) folds its
     * dup back after the dup temp was output, which then printed as a stray
     * var _temp_1:* = §§findproperty(_s).
     *
     * @param list List
     */
    private void removeUnreadSetTemporaries(List<GraphTargetItem> list) {
        Set<Integer> read = new HashSet<>();
        Set<GraphTargetItem> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (GraphTargetItem item : list) {
            collectTempReads(item, read, visited);
        }
        removeUnreadSetTemporaries(list, read);
    }

    private void removeUnreadSetTemporaries(List<GraphTargetItem> list, Set<Integer> read) {
        for (int i = list.size() - 1; i >= 0; i--) {
            GraphTargetItem item = list.get(i);
            if (item instanceof SetTemporaryItem) {
                SetTemporaryItem st = (SetTemporaryItem) item;
                if (!read.contains(st.tempIndex) && st.value != null && !st.value.hasSideEffect()) {
                    list.remove(i);
                    continue;
                }
            }
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    removeUnreadSetTemporaries(sub, read);
                }
            }
        }
    }

    private void collectTempReads(GraphTargetItem item, Set<Integer> read, Set<GraphTargetItem> visited) {
        if (item == null || !visited.add(item)) {
            return;
        }
        if ((item instanceof HasTempIndex) && !(item instanceof SetTemporaryItem)) {
            read.add(((HasTempIndex) item).getTempIndex());
        }
        List<GraphTargetItem> printed = getPrintedChildren(item);
        if (printed != null) {
            for (GraphTargetItem child : printed) {
                collectTempReads(child, read, visited);
            }
            return;
        }
        item.visit(new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem child) {
                collectTempReads(child, read, visited);
                return true;
            }
        });
    }

    /**
     * Gets the children an item prints, when they differ from the ones it
     * visits.
     *
     * @param item Item
     * @return Printed children or null to use the visited ones
     */
    protected List<GraphTargetItem> getPrintedChildren(GraphTargetItem item) {
        return null;
    }

    private boolean containsPopItems(List<GraphTargetItem> list) {
        Reference<Boolean> containsPopItem = new Reference<>(false);
        for (GraphTargetItem item : list) {
            if (item instanceof PopItem && ((PopItem) item).resolvedValue == null) {
                return true;
            }
            item.visitRecursively(new AbstractGraphTargetVisitor() {
                @Override
                public boolean visit(GraphTargetItem item) {
                    if (item instanceof PopItem && ((PopItem) item).resolvedValue == null) {
                        containsPopItem.setVal(true);
                        return false;
                    }
                    return true;
                }
            });
            if (containsPopItem.getVal()) {
                return true;
            }
        }
        return false;
    }

    private boolean containsStackOperations(GraphTargetItem expression) {
        Reference<Boolean> found = new Reference<>(false);
        GraphTargetVisitorInterface visitor = new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem item) {
                if (item instanceof PushItem || item instanceof BranchStackResistant
                        || (item instanceof PopItem && ((PopItem) item).resolvedValue == null)) {
                    found.setVal(true);
                    return false;
                }
                return true;
            }
        };
        if (visitor.visit(expression)) {
            expression.visitRecursively(visitor);
        }
        return found.getVal();
    }

    /**
     * Displays unused stack values as expressions after stack-consuming
     * structures have been resolved. May be repeated after dialect-specific
     * processing removes additional pops.
     *
     * @param list Commands to process
     */
    protected final void promoteUnpoppedPushItemsToCommands(List<GraphTargetItem> list) {
        if (hasSharedOperandStack() || containsPopItems(list)) {
            return;
        }
        GraphTargetVisitorInterface visitor = new AbstractGraphTargetVisitor() {
            @Override
            public boolean visit(GraphTargetItem item) {
                if (item instanceof PushItem) {
                    PushItem pi = (PushItem) item;
                    pi.asComment = true;
                    pi.comment = "unpopped";
                }
                return true;
            }
        };
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem ti = list.get(i);    
            visitor.visit(ti);
            ti.visitRecursively(visitor);
        }
    }

    /** Whether the enclosing graph may consume values left by this graph. */
    protected boolean hasSharedOperandStack() {
        return false;
    }

    /** Whether an empty operand stack supplies undefined to a pop. */
    protected boolean useUndefinedOnStackUnderflow() {
        return false;
    }

    /** Whether a lookup always resolves to the same receiver without running user code. */
    protected boolean isStablePropertyLookup(GraphTargetItem lookup) {
        return false;
    }

    /** Resolves stack operations after the dialect has finished structuring its commands. */
    protected final void resolveStackTemporaries(List<GraphTargetItem> commands, BaseLocalData localData, Predicate<String> nameInUse) {
        if (!hasSharedOperandStack()) {
            StackTemporaryResolver.resolve(this, commands, localData.maxTempIndex, nameInUse);
        }
    }

    private TranslateStack createTranslateStack(String path) {
        TranslateStack stack = new TranslateStack(path);
        stack.preserveStackOnScriptEnd = hasSharedOperandStack();
        return stack;
    }

    private void handleSetTemporaryDeclarations(List<GraphTargetItem> items) {
        for (int i = 0; i < items.size(); i++) {
            GraphTargetItem item = items.get(i);
            if (item instanceof SetTemporaryItem) {
                SetTemporaryItem s = (SetTemporaryItem) item;
                s.declaration = true;
            }
            /*if (item instanceof DuplicateSourceItem) {
                DuplicateSourceItem s = (DuplicateSourceItem) item;
                s.declaration = true;
            }*/

            Reference<Integer> iRef = new Reference<>(i);
            item.visitRecursivelyNoBlock(new AbstractGraphTargetRecursiveVisitor() {
                @Override
                public void visit(GraphTargetItem item, Stack<GraphTargetItem> parentStack) {
                    if (item instanceof SetTemporaryItem) {
                        SetTemporaryItem st = (SetTemporaryItem) item;
                        SetTemporaryItem dec = new SetTemporaryItem(dialect, null, null, null, st.tempIndex, st.getSuffix(), st.refCount);
                        dec.declaration = true;
                        items.add(iRef.getVal(), dec);
                        iRef.setVal(iRef.getVal() + 1);
                    }
                    /*if (item instanceof DuplicateSourceItem) {
                        DuplicateSourceItem st = (DuplicateSourceItem) item;
                        SetTemporaryItem dec = new SetTemporaryItem(dialect, null, null, null, st.tempIndex, "");
                        dec.declaration = true;
                        items.add(iRef.getVal(), dec);
                        iRef.setVal(iRef.getVal() + 1);
                    }*/
                }
            });
            i = iRef.getVal();
            if (item instanceof Block) {
                Block blk = (Block) item;
                for (List<GraphTargetItem> sub : blk.getSubs()) {
                    handleSetTemporaryDeclarations(sub);
                }
            }
        }
    }

    /*
    private void fixSwitchEnds(List<GraphTargetItem> items) {
        for (GraphTargetItem item : items) {
            if (item instanceof SwitchItem) {
                fixSwitchEnd((SwitchItem) item);
            }
            if (item instanceof Block) {
                Block blk = (Block) item;
                for (List<GraphTargetItem> sub : blk.getSubs()) {
                    fixSwitchEnds(sub);
                }
            }
        }
    }
     */
    /**
     * This is needed to avoid loop/switch identifiers in AS1/2. AS3 supports
     * them, but AS1/2 not.
     *
     * <pre>
     * loop1: switch(a) { //has loop identifier
     *          case 1:
     *              trace("1");
     *              break;
     *          case 2: //last case
     *              trace("2");
     *              switch(b) { //last command is switch case 3:
     *                  case 4:
     *                      trace("4");
     *                      break loop1; //breaks parent loop
     *                  case 5:
     *                      trace("5");
     *                      break loop1;
     *                  case 6:
     *                      trace("6");
     *              }
     *          }
     *
     * ==>
     *
     * switch(a) {
     *      case 1:
     *          trace("1");
     *          break;
     *      case 2:
     *          trace("2");
     *          switch(b) {
     *              case 3:
     *              case 4:
     *                  trace("4");
     *                  break;
     *              case 5:
     *                  trace("5");
     *                  break;
     *              case 6:
     *                  trace("6");
     *          }
     * }
     *
     * </pre> It also does similar thing to loops and continues.
     *
     *
     *
     *
     * @param list Items
     */
    protected void propagateBreaks(List<GraphTargetItem> list) {
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (item instanceof Block) {
                Block bl = (Block) item;
                for (List<GraphTargetItem> subList : bl.getSubs()) {
                    propagateBreaks(subList);
                }
            }
            if (item instanceof SwitchItem) {
                SwitchItem sw = (SwitchItem) item;
                if (sw.caseCommands.isEmpty()) {
                    continue;
                }
                List<GraphTargetItem> lastCase = sw.caseCommands.get(sw.caseCommands.size() - 1);
                if (lastCase.isEmpty()) {
                    continue;
                }

                //Replace breaks in lastCommands loops
                for (int h = 0; h < sw.caseCommands.size(); h++) {
                    List<GraphTargetItem> com = sw.caseCommands.get(h);
                    List<GraphTargetItem> com2 = com;
                    if (com.isEmpty()) {
                        continue;
                    }
                    boolean isLastCase = h == sw.caseCommands.size() - 1;
                    int last = com.size() - 1;
                    boolean hasBreak = ((com.get(last) instanceof BreakItem) && (((BreakItem) com.get(last)).loopId == sw.loop.id));

                    if (!isLastCase && !hasBreak) {
                        continue;
                    }
                    com2 = new ArrayList<>(com);
                    if (hasBreak) {
                        com2.remove(com2.size() - 1);
                    }

                    List<List<GraphTargetItem>> todos = new ArrayList<>();
                    todos.add(com2);

                    for (int j = 0; j < todos.size(); j++) {
                        List<GraphTargetItem> currentList = todos.get(j);
                        if (currentList.isEmpty()) {
                            continue;
                        }
                        GraphTargetItem lastCommand = currentList.get(currentList.size() - 1);
                        if (lastCommand instanceof LoopItem) {
                            if (lastCommand instanceof SwitchItem) {
                                SwitchItem innerSwitch = (SwitchItem) lastCommand;
                                List<List<GraphTargetItem>> subs = innerSwitch.getSubs();
                                for (int k = 0; k < subs.size(); k++) {
                                    List<GraphTargetItem> caseCommands = subs.get(k);
                                    if (caseCommands.isEmpty()) {
                                        continue;
                                    }
                                    lastCommand = caseCommands.get(caseCommands.size() - 1);
                                    if ((lastCommand instanceof BreakItem) || (lastCommand instanceof ContinueItem) || (lastCommand instanceof ExitItem)) {
                                        changeBreakToBreak(caseCommands, sw.loop.id, innerSwitch.loop.id);
                                    } else if (k == subs.size() - 1) {
                                        changeBreakToBreak(caseCommands, sw.loop.id, innerSwitch.loop.id);
                                    }
                                }
                                fixSwitchEnd(innerSwitch);
                            } else {
                                LoopItem innerLoop = (LoopItem) lastCommand;
                                changeBreakToBreak(innerLoop.getBaseBodyCommands(), sw.loop.id, innerLoop.loop.id);
                                //Detect While
                                if (innerLoop instanceof UniversalLoopItem) {
                                    List<GraphTargetItem> body = innerLoop.getBaseBodyCommands();
                                    if (!body.isEmpty()) {
                                        if (body.get(0) instanceof IfItem) {
                                            IfItem ifi = (IfItem) body.get(0);
                                            if (ifi.onFalse.isEmpty() && ifi.onTrue.size() == 1) {
                                                if (ifi.onTrue.get(0) instanceof BreakItem) {
                                                    BreakItem br = (BreakItem) ifi.onTrue.get(0);
                                                    if (br.loopId == innerLoop.loop.id) {
                                                        List<GraphTargetItem> expr = new ArrayList<>();
                                                        expr.add(ifi.expression.invert(null));
                                                        body.remove(0);
                                                        WhileItem wh = new WhileItem(dialect, innerLoop.getSrc(), innerLoop.getLineStartItem(), innerLoop.loop, expr, body);
                                                        if (currentList == com2) {
                                                            com.set(com.size() - 1 - (hasBreak ? 1 : 0), wh);
                                                        } else {
                                                            currentList.set(currentList.size() - 1, wh);
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (lastCommand instanceof Block) {
                            Block blk = (Block) lastCommand;
                            List<List<GraphTargetItem>> newTodos = new ArrayList<>(blk.getSubs());
                            if (!newTodos.isEmpty() && lastCommand instanceof SwitchItem) {
                                List<List<GraphTargetItem>> newTodos2 = new ArrayList<>();
                                newTodos2.add(newTodos.get(newTodos.size() - 1));
                                newTodos = newTodos2;
                            }
                            todos.addAll(newTodos);
                        }
                    }
                }

                // Remove breaks of switch in last commands of last case:
                List<List<GraphTargetItem>> todos = new ArrayList<>();
                todos.add(lastCase);

                for (int j = 0; j < todos.size(); j++) {
                    List<GraphTargetItem> currentList = todos.get(j);
                    if (currentList.isEmpty()) {
                        continue;
                    }
                    GraphTargetItem lastCommand = currentList.get(currentList.size() - 1);
                    if (lastCommand instanceof BreakItem) {
                        BreakItem bi = (BreakItem) lastCommand;
                        if (bi.loopId == sw.loop.id) {
                            currentList.remove(currentList.size() - 1);
                        }
                    } else if (lastCommand instanceof LoopItem) {
                        //ignore
                    } else if (lastCommand instanceof Block) {
                        Block blk = (Block) lastCommand;
                        List<List<GraphTargetItem>> newTodos = new ArrayList<>(blk.getSubs());
                        if (!newTodos.isEmpty() && lastCommand instanceof SwitchItem) {
                            //empty
                        } else {
                            todos.addAll(newTodos);
                        }
                    }
                }
                //-----------------------

                if (lastCase.isEmpty() || !(lastCase.get(lastCase.size() - 1) instanceof SwitchItem)) {
                    continue;
                }
                SwitchItem swInner = (SwitchItem) lastCase.get(lastCase.size() - 1);

                List<BreakItem> breaks = swInner.getBreaks();
                for (BreakItem br : breaks) {
                    if (br.loopId == sw.loop.id) {
                        br.loopId = swInner.loop.id;
                    }
                }
            }
            if (item instanceof LoopItem) {
                LoopItem li = (LoopItem) item;
                if (li.hasBaseBody()) {
                    List<GraphTargetItem> body = li.getBaseBodyCommands();
                    if (!body.isEmpty()) {

                        List<List<GraphTargetItem>> todos = new ArrayList<>();
                        todos.add(body);

                        for (int j = 0; j < todos.size(); j++) {
                            List<GraphTargetItem> currentList = todos.get(j);
                            if (currentList.isEmpty()) {
                                continue;
                            }
                            GraphTargetItem lastCommand = currentList.get(currentList.size() - 1);
                            if (lastCommand instanceof LoopItem) {
                                LoopItem innerLoop = (LoopItem) lastCommand;
                                Block blk = (Block) lastCommand;
                                changeContinueToBreak(blk, li.loop.id, innerLoop.loop.id);

                                if (innerLoop instanceof UniversalLoopItem) {
                                    UniversalLoopItem loopItem = (UniversalLoopItem) innerLoop;
                                    if (!loopItem.commands.isEmpty() && loopItem.commands.get(loopItem.commands.size() - 1) instanceof IfItem) {
                                        IfItem ifi = (IfItem) loopItem.commands.get(loopItem.commands.size() - 1);
                                        boolean inverted = false;
                                        boolean found = false;
                                        if (ifi.onFalse.isEmpty() && (ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof BreakItem)) {
                                            BreakItem bi = (BreakItem) ifi.onTrue.get(0);
                                            if (bi.loopId == loopItem.loop.id) {
                                                found = true;
                                                inverted = true;
                                            }
                                        } else if (ifi.onTrue.isEmpty() && (ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof BreakItem)) {
                                            BreakItem bi = (BreakItem) ifi.onFalse.get(0);
                                            if (bi.loopId == loopItem.loop.id) {
                                                found = true;
                                            }
                                        }

                                        if (found && !hasContinue(loopItem.commands, loopItem.loop.id)) {
                                            loopItem.commands.remove(loopItem.commands.size() - 1);
                                            GraphTargetItem expressionSingle = ifi.expression;
                                            if (inverted) {
                                                expressionSingle = expressionSingle.invert(null);
                                            }
                                            List<GraphTargetItem> expression = new ArrayList<>();
                                            expression.add(expressionSingle);
                                            DoWhileItem doWhile = new DoWhileItem(dialect, loopItem.getSrc(), loopItem.getLineStartItem(), loopItem.loop, loopItem.commands, expression);
                                            currentList.set(currentList.size() - 1, doWhile);
                                        }
                                    }
                                }

                            } else if (lastCommand instanceof Block) {
                                Block blk = (Block) lastCommand;
                                List<List<GraphTargetItem>> newTodos = new ArrayList<>(blk.getSubs());
                                if (!newTodos.isEmpty() && lastCommand instanceof SwitchItem) {
                                    List<List<GraphTargetItem>> newTodos2 = new ArrayList<>();
                                    newTodos2.add(newTodos.get(newTodos.size() - 1));
                                    newTodos = newTodos2;
                                }
                                todos.addAll(newTodos);
                            }
                        }
                    }
                    if (li instanceof ForItem) {
                        ForItem fi = (ForItem) li;
                        List<ContinueItem> continues = fi.getContinues();
                        boolean hasContinue = false;
                        for (ContinueItem ci : continues) {
                            if (ci.loopId == fi.loop.id) {
                                hasContinue = true;
                                break;
                            }
                        }

                        //No continue, change for back to while
                        if (!hasContinue) {
                            List<GraphTargetItem> expr = new ArrayList<>();
                            expr.add(fi.expression);
                            WhileItem wh = new WhileItem(dialect, fi.getSrc(), fi.getLineStartItem(), fi.loop, expr, fi.commands);
                            wh.commands.addAll(fi.finalCommands);
                            list.set(i, wh);
                            for (int j = 0; j < fi.firstCommands.size(); j++) {
                                list.add(i, fi.firstCommands.get(j));
                                i++;
                            }
                        }
                    }
                }
            }
        }
    }

    private void changeContinueToBreak(Block blk, long continueLoopId, long breakLoopId) {
        for (List<GraphTargetItem> subItems : blk.getSubs()) {
            changeContinueToBreak(subItems, continueLoopId, breakLoopId);
        }
        if (blk instanceof SwitchItem) {
            fixSwitchEnd((SwitchItem) blk);
        }
    }

    private void changeContinueToBreak(List<GraphTargetItem> items, long continueLoopId, long breakLoopId) {
        for (int i = 0; i < items.size(); i++) {
            GraphTargetItem item = items.get(i);
            if (item instanceof Block) {
                Block blk = (Block) item;
                changeContinueToBreak(blk, continueLoopId, breakLoopId);
            }
            if (item instanceof ContinueItem) {
                ContinueItem ci = (ContinueItem) item;
                if (ci.loopId == continueLoopId) {
                    items.set(i, new BreakItem(dialect, ci.getSrc(), ci.getLineStartItem(), breakLoopId));
                }
            }
        }
    }

    private void changeBreakToBreak(List<GraphTargetItem> items, long breakLoopIdFrom, long breakLoopIdTo) {
        for (int i = 0; i < items.size(); i++) {
            GraphTargetItem item = items.get(i);
            if (item instanceof Block) {
                Block blk = (Block) item;
                for (List<GraphTargetItem> subItems : blk.getSubs()) {
                    changeBreakToBreak(subItems, breakLoopIdFrom, breakLoopIdTo);
                }
            }
            if (item instanceof BreakItem) {
                BreakItem ci = (BreakItem) item;
                if (ci.loopId == breakLoopIdFrom) {
                    ci.loopId = breakLoopIdTo;
                }
            }
        }
    }

    /**
     * Prepares second pass data. Can return null when no second pass will
     * happen. Override this method to prepare second pass data.
     *
     * @param localData Local data
     * @param loops Loops
     * @param throwStates Throw states
     * @param list List of GraphTargetItems
     * @return Second pass data or null
     */
    public SecondPassData prepareSecondPass(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates, List<GraphTargetItem> list) {
        /*if (!localData.gotosUsed.getVal() && localData.switchCases.isEmpty()) {
            return null;
        }*/

        //always second pass
        SecondPassData spd = new SecondPassData();
        spd.switchCases = localData.switchCases;
        spd.switchBreaks = localData.switchBreaks;

        return spd;
    }

    /**
     * Process various items. Override this method to process items.
     *
     * @param list List of GraphTargetItems
     * @param lastLoopId Last loop id
     */
    protected void processOther(List<GraphTargetItem> list, long lastLoopId) {

    }

    /**
     * Process switches.
     *
     * @param list List of GraphTargetItems
     */
    protected final void processSwitches(List<GraphTargetItem> list) {
        processSwitches(list, -1);
    }

    /*
    
    while(something){
        switch(xx){
            case 1:
                trace("1");
                continue;
            case 2:
                trace("2");
                continue;
            case 3:
                break;
            default:
                continue;
        }
        item
    }
    
    =>
    
    while(something){
        switch(xx){
            case 1:
                trace("1");
                break;
            case 2:
                trace("2");
                break;
            case 3:
                item
                break;
            default:
                break;
        }        
    }
    
    This will fix precontinue handler which detects multiple continues
     */
    /**
     * Process switches.
     *
     * @param list List of GraphTargetItems
     * @param lastLoopId Last loop id
     */
    protected void processSwitches(List<GraphTargetItem> list, long lastLoopId) {
        processSwitches(list, lastLoopId, true);
    }

    private void processSwitches(List<GraphTargetItem> list, long lastLoopId, boolean endsLoopBody) {
        loopi:
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            GraphTargetItem lastItem = list.get(list.size() - 1);
            boolean continueOnEnd = lastItem instanceof ContinueItem && ((ContinueItem) lastItem).loopId == lastLoopId;
            boolean lastInList = i == list.size() - (continueOnEnd ? 2 : 1);
            if (item instanceof SwitchItem) {
                SwitchItem swi = (SwitchItem) item;

                Set<GraphTargetItem> allItems = swi.getAllSubItemsRecursively();
                int breakCount = 0;
                for (GraphTargetItem it : allItems) {
                    if (it instanceof BreakItem) {
                        BreakItem br = (BreakItem) it;
                        if (br.loopId == swi.loop.id) {
                            breakCount++;
                            if (breakCount > 2) {
                                continue loopi;
                            }
                        }
                    }
                }
                if (!swi.caseCommands.isEmpty()) {
                    List<GraphTargetItem> lastCommands = swi.caseCommands.get(swi.caseCommands.size() - 1);
                    if (lastCommands.isEmpty() && breakCount > 0) {
                        continue loopi;
                    }

                    if (breakCount > 0 && !(lastCommands.get(lastCommands.size() - 1) instanceof ContinueItem)
                            && !(lastCommands.get(lastCommands.size() - 1) instanceof ExitItem)) {
                        continue loopi;
                    }
                }

                int breakCaseIndex = -1;
                for (int c = 0; c < swi.caseCommands.size(); c++) {
                    List<GraphTargetItem> commands = swi.caseCommands.get(c);
                    if (!commands.isEmpty()) {
                        if (commands.get(commands.size() - 1) instanceof BreakItem) {
                            if (commands.size() == 1) {
                                BreakItem br = (BreakItem) commands.get(commands.size() - 1);
                                if (br.loopId == swi.loop.id) {
                                    breakCaseIndex = c;
                                    break;
                                }
                            }
                        }
                    }
                    if (c == swi.caseCommands.size() - 1) {
                        if (commands.isEmpty()) {
                            breakCaseIndex = c;
                            break;
                        }
                        if (!(commands.get(commands.size() - 1) instanceof ContinueItem)
                                && !(commands.get(commands.size() - 1) instanceof ExitItem)) {
                            breakCaseIndex = c;
                            break;
                        }
                    }
                }

                if (breakCount == 2) {
                    if (breakCaseIndex <= 0) {
                        continue loopi;
                    }
                    if (swi.caseCommands.get(breakCaseIndex - 1).isEmpty()) {
                        continue loopi;
                    }
                    GraphTargetItem ti = swi.caseCommands.get(breakCaseIndex - 1).get(swi.caseCommands.get(breakCaseIndex - 1).size() - 1);
                    if (!(ti instanceof BreakItem)) {
                        continue loopi;
                    }
                    BreakItem br = (BreakItem) ti;
                    if (br.loopId != swi.loop.id) {
                        continue loopi;
                    }
                    swi.caseCommands.get(breakCaseIndex - 1).remove(swi.caseCommands.get(breakCaseIndex - 1).size() - 1);
                }

                boolean hasContinues = false;
                for (int c = 0; c < swi.caseCommands.size(); c++) {
                    List<GraphTargetItem> commands = swi.caseCommands.get(c);
                    if (!commands.isEmpty()) {
                        if (commands.get(commands.size() - 1) instanceof ContinueItem) {
                            ContinueItem cnt = (ContinueItem) commands.get(commands.size() - 1);
                            if (cnt.loopId == lastLoopId) {
                                hasContinues = true;
                            }
                        }
                    }
                }
                if (hasContinues && !supportsLabeledBreaksAndContinues()) {
                    boolean loopControlMoved = false;
                    if (breakCaseIndex > -1 && isDefaultOnlyCase(swi, breakCaseIndex)) {
                        List<GraphTargetItem> defaultCommands = swi.caseCommands.get(breakCaseIndex);
                        if (!defaultCommands.isEmpty()) {
                            GraphTargetItem lastCommand = defaultCommands.get(defaultCommands.size() - 1);
                            if (isLoopControl(lastCommand, lastLoopId)) {
                                defaultCommands.remove(defaultCommands.size() - 1);
                                fixSwitchEnd(swi);
                                list.add(i + 1, lastCommand);
                                loopControlMoved = true;
                            }
                        }
                    }
                    if (loopControlMoved) {
                        continue loopi;
                    }
                }
                // A break may replace a continue only when no commands follow it in the loop body.
                boolean canReplaceContinues = hasContinues && (endsLoopBody || continueOnEnd)
                        && (lastInList || breakCaseIndex > -1);
                if (canReplaceContinues) {
                    for (int c = 0; c < swi.caseCommands.size(); c++) {
                        List<GraphTargetItem> commands = swi.caseCommands.get(c);
                        if (!commands.isEmpty()) {
                            GraphTargetItem lastCommand = commands.get(commands.size() - 1);
                            if (lastCommand instanceof ContinueItem
                                    && ((ContinueItem) lastCommand).loopId == lastLoopId) {
                                commands.set(commands.size() - 1, new BreakItem(dialect, null, null, swi.loop.id));
                            }
                        }
                    }
                }
                if (canReplaceContinues && !lastInList) {
                    List<GraphTargetItem> toAdd = new ArrayList<>();
                    int size = list.size();
                    for (int j = i + 1; j < size - (continueOnEnd ? 1 : 0); j++) {
                        toAdd.add(list.remove(i + 1));
                    }
                    List<GraphTargetItem> targetCommands = swi.caseCommands.get(breakCaseIndex);
                    if (!targetCommands.isEmpty() && (targetCommands.get(targetCommands.size() - 1) instanceof BreakItem)) {
                        targetCommands.remove(targetCommands.size() - 1);
                    }
                    if (swi.caseValues.stream().noneMatch(value -> value instanceof DefaultItem)) {
                        // Values which match no case also reach the commands after the switch.
                        int defaultIndex = swi.valuesMapping.lastIndexOf(breakCaseIndex) + 1;
                        if (!targetCommands.isEmpty()) {
                            // The last case has its own commands, so it falls through to the moved ones.
                            targetCommands = new ArrayList<>();
                            swi.caseCommands.add(targetCommands);
                            breakCaseIndex++;
                        }
                        swi.caseValues.add(defaultIndex, new DefaultItem(dialect));
                        swi.valuesMapping.add(defaultIndex, breakCaseIndex);
                    }
                    targetCommands.addAll(toAdd);
                    if (toAdd.isEmpty() || (!((toAdd.get(toAdd.size() - 1) instanceof ExitItem) || (toAdd.get(toAdd.size() - 1) instanceof BreakItem)))) {
                        targetCommands.add(new BreakItem(dialect, null, null, swi.loop.id));
                    }
                }
                fixSwitchEnd(swi);
            } else if (item instanceof IfItem) {
                boolean branchEndsLoopBody = lastInList && (endsLoopBody || continueOnEnd);
                processSwitches(((IfItem) item).onTrue, lastLoopId, branchEndsLoopBody);
                processSwitches(((IfItem) item).onFalse, lastLoopId, branchEndsLoopBody);
            }
        }
    }

    /**
     * Checks whether the target language supports labeled break and continue
     * statements.
     *
     * @return True when labeled loop control is supported
     */
    protected boolean supportsLabeledBreaksAndContinues() {
        return true;
    }

    private boolean isDefaultOnlyCase(SwitchItem switchItem, int commandsIndex) {
        boolean hasDefault = false;
        for (int i = 0; i < switchItem.valuesMapping.size(); i++) {
            if (switchItem.valuesMapping.get(i) == commandsIndex) {
                if (switchItem.caseValues.get(i) instanceof DefaultItem) {
                    hasDefault = true;
                } else {
                    return false;
                }
            }
        }
        return hasDefault;
    }

    private boolean isLoopControl(GraphTargetItem item, long loopId) {
        return (item instanceof BreakItem && ((BreakItem) item).loopId == loopId)
                || (item instanceof ContinueItem && ((ContinueItem) item).loopId == loopId);
    }

    /**
     * Gets data for final process. Override this method to provide data for
     * final process.
     *
     * @param localData Local data
     * @param loops Loops
     * @param throwStates Throw states
     * @return Final process local data
     */
    protected FinalProcessLocalData getFinalData(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates) {
        return new FinalProcessLocalData(loops);
    }

    /**
     * Method called before getting loops. Override this method to provide
     * custom behavior.
     *
     * @param localData Local data
     * @param path Path
     * @param allParts All parts
     * @param throwStates Throw states
     * @throws InterruptedException On interrupt
     */
    protected void beforeGetLoops(BaseLocalData localData, String path, Set<GraphPart> allParts, List<ThrowState> throwStates) throws InterruptedException {

    }

    /**
     * Method called after getting loops. Override this method to provide custom
     * behavior.
     *
     * @param localData Local data
     * @param path Path
     * @param allParts All parts
     * @throws InterruptedException On interrupt
     */
    protected void afterGetLoops(BaseLocalData localData, String path, Set<GraphPart> allParts) throws InterruptedException {

    }

    /**
     * Checks whether part is empty. Override this method to provide custom
     * behavior.
     *
     * @param part Part
     * @return True if part is empty
     */
    protected boolean isPartEmpty(GraphPart part) {
        return false;
    }

    /**
     * Converts path to string
     *
     * @param list Collection of objects
     * @return String representation of the path
     */
    private String pathToString(Collection<? extends Object> list) {
        List<String> strs = new ArrayList<>();
        for (Object p : list) {
            strs.add(p.toString());
        }
        return "[" + String.join(", ", strs) + "]";
    }

    /**
     * Gets unique part list.
     *
     * @param list List of parts
     * @return Unique list of parts
     */
    private List<GraphPart> getUniquePartList(List<GraphPart> list) {
        List<GraphPart> result = new ArrayList<>();
        for (GraphPart p : list) {
            if (!result.contains(p)) {
                result.add(p);
            }
        }
        return result;
    }

    /**
     * Gets list of unique references of part without going through throw edges.
     *
     * @param part Part
     * @param throwEdges Throw edges
     * @return List of unique references
     */
    private List<GraphPart> getUniqueRefsNoThrow(GraphPart part, Set<GraphPartEdge> throwEdges) {
        List<GraphPart> result = new ArrayList<>();
        for (GraphPart r : part.refs) {
            GraphPartEdge edge = new GraphPartEdge(r, part);
            if (!throwEdges.contains(edge)) {
                result.add(r);
            }
        }

        return getUniquePartList(result);
    }

    /**
     * Gets of loop backedges
     *
     * @param localData Local data
     * @param loops Loops
     * @param throwStates Throw states
     * @throws InterruptedException On interrupt
     */
    private void getBackEdges(BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates) throws InterruptedException {
        clearLoops(loops);
        for (Loop el : loops) {
            el.backEdges.clear();
            Set<GraphPart> uniqueRefs = new HashSet<>(el.loopContinue.refs);
            loopR:
            for (GraphPart r : uniqueRefs) {
                for (Loop el2 : loops) {
                    if (el2.phase == 1) {
                        if (el2.loopContinue == r) {
                            continue loopR;
                        }
                    }
                }
                if (el.loopContinue.leadsTo(localData, this, code, r, loops, throwStates, false)) {
                    el.backEdges.add(r);
                }
            }
            el.phase = 1;
        }
        clearLoops(loops);
    }

    /**
     * Final process stack. Override this method to provide custom behavior.
     *
     * @param stack Translate stack
     * @param output Output
     * @param path Path
     */
    public void finalProcessStack(TranslateStack stack, List<GraphTargetItem> output, String path) {
    }

    /**
     * Final process all.
     *
     * @param parent Parent item
     * @param list List of GraphTargetItems
     * @param level Level
     * @param localData Local data
     * @param path Path
     * @throws InterruptedException On interrupt
     */
    private void finalProcessAll(GraphTargetItem parent, List<GraphTargetItem> list, int level, FinalProcessLocalData localData, String path) throws InterruptedException {
        if (doNotProcessIfs) {
            return;
        }
        finalProcess(parent, list, level, localData, path);
        for (GraphTargetItem item : list) {
            if (item instanceof Block) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    finalProcessAll(item, sub, level + 1, localData, path);
                }
            }
        }
        finalProcessAfter(list, level, localData, path);
    }

    /**
     * Processes sub blocks. TODO: make this clearer what it does
     *
     * @param b Block
     * @param replacement If not null, then if last item of block is PushItem,
     * then it will be replaced with this item
     * @return If all blocks ends with PushItem
     */
    private boolean processSubBlk(Block b, GraphTargetItem replacement) {
        boolean allSubPush = true;
        boolean atleastOne = false;
        for (List<GraphTargetItem> sub : b.getSubs()) {
            if (!sub.isEmpty()) {
                int lastPos = sub.size() - 1;

                GraphTargetItem last = sub.get(sub.size() - 1);
                GraphTargetItem br = null;

                if ((last instanceof BreakItem) && (sub.size() >= 2)) {
                    br = last;
                    lastPos--;
                    last = sub.get(lastPos);
                }
                if (last instanceof Block) {
                    if (!processSubBlk((Block) last, replacement)) {
                        allSubPush = false;
                    } else {
                        atleastOne = true;
                    }
                } else if (last instanceof PushItem) {
                    if (replacement != null) {
                        GraphTargetItem e2 = (((GraphTargetItem) replacement).clone());
                        e2.value = last.value;
                        sub.set(lastPos, e2);
                        if (br != null) {
                            sub.remove(sub.size() - 1);
                        }
                    }
                    atleastOne = true;
                } else if (!(last instanceof ExitItem)) {
                    allSubPush = false;
                }
            }
        }
        return allSubPush && atleastOne;
    }

    /**
     * Final process after. Override this method to provide custom behavior.
     *
     * @param list List of GraphTargetItems
     * @param level Level
     * @param localData Local data
     * @param path Path
     */
    protected void finalProcessAfter(List<GraphTargetItem> list, int level, FinalProcessLocalData localData, String path) {
        if (list.size() >= 2) {
            if (list.get(list.size() - 1) instanceof ExitItem) {
                ExitItem e = (ExitItem) list.get(list.size() - 1);
                if (list.get(list.size() - 1).value instanceof PopItem) {
                    if (list.get(list.size() - 2) instanceof Block) {
                        Block b = (Block) list.get(list.size() - 2);
                        if (processSubBlk(b, (GraphTargetItem) e)) {
                            list.remove(list.size() - 1);
                        }
                    }
                }
            }
        }
        // Compilers often merge "break" from an inner search loop with the
        // outer loop's continue target. That yields either:
        //   while (true) { if (fail) continue outer; ... if (match) break; }
        // or:
        //   while (true) { if (cond) { ... } increment; continue outer; }
        //   after; // only reached via break
        // Recover while (cond) and move "after" back before breaks so labels
        // are not required.
        restructureWhileTrueContinueOuter(list);
        if (level == 0) {
            eliminateRedundantLabeledBreaks(list, new HashSet<>(), null, new HashSet<>());
            removeTrailingContinues(list);
        }
    }

    /**
     * Removes redundant continues after loop bodies and their continuation
     * commands have been reconstructed. Only the base body ends at the loop's
     * continue target; conditions, for headers and switch cases do not.
     *
     * @param commands Commands
     */
    private void removeTrailingContinues(List<GraphTargetItem> commands) {
        for (GraphTargetItem item : commands) {
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    removeTrailingContinues(sub);
                }
            }
            if (item instanceof LoopItem) {
                LoopItem loopItem = (LoopItem) item;
                if (loopItem.hasBaseBody()) {
                    List<GraphTargetItem> body = loopItem.getBaseBodyCommands();
                    if (!body.isEmpty() && body.get(body.size() - 1) instanceof ContinueItem
                            && ((ContinueItem) body.get(body.size() - 1)).loopId == loopItem.loop.id) {
                        body.remove(body.size() - 1);
                    }
                }
            }
        }
    }

    /**
     * Replaces breaks to an outer loop with breaks to the nearest switch when
     * leaving that switch reaches the same destination without executing code.
     * A case that can fall through does not inherit the switch's exit targets.
     * Real loop bodies and other blocks are conservatively treated as barriers.
     *
     * @param commands Commands in the current block
     * @param endTargets Break destinations equivalent to reaching the block's end
     * @param loopId Nearest enclosing loop or switch id, or null
     * @param exitTargets Break destinations equivalent to leaving that loop or switch
     */
    private void eliminateRedundantLabeledBreaks(List<GraphTargetItem> commands,
            Set<Long> endTargets, Long loopId, Set<Long> exitTargets) {
        Set<Long> continuationTargets = new HashSet<>(endTargets);
        for (int i = commands.size() - 1; i >= 0; i--) {
            GraphTargetItem item = commands.get(i);
            if (item instanceof BreakItem) {
                BreakItem breakItem = (BreakItem) item;
                if (loopId != null && exitTargets.contains(breakItem.loopId)) {
                    breakItem.loopId = loopId;
                }
                continuationTargets = new HashSet<>();
                continuationTargets.add(breakItem.loopId);
                if (loopId != null && breakItem.loopId == loopId.longValue()) {
                    continuationTargets.addAll(exitTargets);
                }
                continue;
            }
            if (item instanceof SwitchItem) {
                SwitchItem switchItem = (SwitchItem) item;
                Set<Long> switchExitTargets = new HashSet<>(continuationTargets);
                for (int c = 0; c < switchItem.caseCommands.size(); c++) {
                    Set<Long> caseEndTargets = new HashSet<>();
                    if (c == switchItem.caseCommands.size() - 1) {
                        caseEndTargets.add(switchItem.loop.id);
                        caseEndTargets.addAll(switchExitTargets);
                    }
                    eliminateRedundantLabeledBreaks(switchItem.caseCommands.get(c),
                            caseEndTargets, switchItem.loop.id, switchExitTargets);
                }
                fixSwitchEnd(switchItem);
            } else if (item instanceof IfItem) {
                IfItem ifItem = (IfItem) item;
                eliminateRedundantLabeledBreaks(ifItem.onTrue, continuationTargets, loopId, exitTargets);
                eliminateRedundantLabeledBreaks(ifItem.onFalse, continuationTargets, loopId, exitTargets);
            } else if (item instanceof Block) {
                Long nestedLoopId = item instanceof LoopItem ? ((LoopItem) item).loop.id : null;
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    eliminateRedundantLabeledBreaks(sub, new HashSet<>(), nestedLoopId, new HashSet<>());
                }
            }
            // Any statement may have effects or fall through to another case.
            continuationTargets = new HashSet<>();
        }
    }

    /**
     * Restructures an inner {@code while (true)} whose condition is expressed
     * by a continue of an outer loop. Break-only trailing statements are moved
     * before the inner break and the outer-loop continuation stays after the
     * recovered conditional while, so no multilevel continue is needed.
     *
     * @param list Commands in the current block
     */
    private void restructureWhileTrueContinueOuter(List<GraphTargetItem> list) {
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (!(item instanceof WhileItem)) {
                continue;
            }
            WhileItem whi = (WhileItem) item;
            if (whi.expression.isEmpty() || !(whi.expression.get(whi.expression.size() - 1) instanceof TrueItem)) {
                continue;
            }
            if (whi.commands.isEmpty() || !(whi.commands.get(0) instanceof IfItem)) {
                continue;
            }
            IfItem ifi = (IfItem) whi.commands.get(0);
            ContinueItem outerContinue = null;
            boolean invertCond = false;
            List<GraphTargetItem> bodyFromIf = null;
            List<GraphTargetItem> outerContinuation = null;

            if (ifi.onFalse.isEmpty()
                    && ifi.onTrue.size() == 1
                    && ifi.onTrue.get(0) instanceof ContinueItem) {
                outerContinue = (ContinueItem) ifi.onTrue.get(0);
                invertCond = true;
            } else if (ifi.onTrue.isEmpty()
                    && ifi.onFalse.size() == 1
                    && ifi.onFalse.get(0) instanceof ContinueItem) {
                outerContinue = (ContinueItem) ifi.onFalse.get(0);
                invertCond = false;
            } else if (ifi.onTrue.size() == 1
                    && ifi.onTrue.get(0) instanceof ContinueItem
                    && !ifi.onFalse.isEmpty()) {
                outerContinue = (ContinueItem) ifi.onTrue.get(0);
                invertCond = true;
                bodyFromIf = ifi.onFalse;
            } else if (ifi.onFalse.size() == 1
                    && ifi.onFalse.get(0) instanceof ContinueItem
                    && !ifi.onTrue.isEmpty()) {
                outerContinue = (ContinueItem) ifi.onFalse.get(0);
                invertCond = false;
                bodyFromIf = ifi.onTrue;
            } else if (whi.commands.size() > 1
                    && whi.commands.get(whi.commands.size() - 1) instanceof ContinueItem) {
                ContinueItem trailingContinue = (ContinueItem) whi.commands.get(whi.commands.size() - 1);
                if (trailingContinue.loopId != whi.loop.id) {
                    if (ifi.onFalse.isEmpty() && !ifi.onTrue.isEmpty()) {
                        outerContinue = trailingContinue;
                        invertCond = false;
                        bodyFromIf = ifi.onTrue;
                    } else if (ifi.onTrue.isEmpty() && !ifi.onFalse.isEmpty()) {
                        outerContinue = trailingContinue;
                        invertCond = true;
                        bodyFromIf = ifi.onFalse;
                    }
                    if (outerContinue != null) {
                        outerContinuation = new ArrayList<>(whi.commands.subList(1, whi.commands.size() - 1));
                    }
                }
            }

            if (outerContinue == null || outerContinue.loopId == whi.loop.id) {
                continue;
            }

            List<GraphTargetItem> after = new ArrayList<>();
            for (int j = i + 1; j < list.size(); j++) {
                after.add(list.get(j));
            }
            while (!after.isEmpty()
                    && after.get(after.size() - 1) instanceof ContinueItem
                    && ((ContinueItem) after.get(after.size() - 1)).loopId == outerContinue.loopId) {
                after.remove(after.size() - 1);
            }

            if (outerContinuation == null) {
                whi.commands.remove(0);
                if (bodyFromIf != null) {
                    whi.commands.addAll(0, bodyFromIf);
                }
            } else {
                whi.commands.clear();
                whi.commands.addAll(bodyFromIf);
            }

            // Continues to the same outer target are equivalent to breaking
            // this while once trailing "after" is only on the break path.
            changeContinueToBreak(whi.commands, outerContinue.loopId, whi.loop.id);

            int breakCount = countBreaksOfLoop(whi.commands, whi.loop.id);
            if (!after.isEmpty()) {
                if (breakCount == 0) {
                    // Unreachable after the while in this pattern.
                    after.clear();
                } else if (breakCount == 1) {
                    insertBeforeBreaksOfLoop(whi.commands, whi.loop.id, after, false);
                } else {
                    insertBeforeBreaksOfLoop(whi.commands, whi.loop.id, after, true);
                }
            }

            GraphTargetItem expr = ifi.expression;
            if (invertCond) {
                if (expr instanceof LogicalOpItem) {
                    expr = ((LogicalOpItem) expr).invert(null);
                } else {
                    expr = expr.invert(null);
                }
            }
            List<GraphTargetItem> newExpr = new ArrayList<>();
            newExpr.add(expr);
            whi.expression = newExpr;

            while (list.size() > i + 1) {
                list.remove(list.size() - 1);
            }
            if (outerContinuation != null) {
                list.addAll(outerContinuation);
            }
        }
    }

    /**
     * Counts {@link BreakItem}s that target {@code loopId} in {@code commands}.
     *
     * @param commands Commands
     * @param loopId Loop id
     * @return Number of matching breaks
     */
    private int countBreaksOfLoop(List<GraphTargetItem> commands, long loopId) {
        int count = 0;
        for (GraphTargetItem ti : commands) {
            if (ti instanceof BreakItem && ((BreakItem) ti).loopId == loopId) {
                count++;
            }
            if (ti instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) ti).getSubs()) {
                    count += countBreaksOfLoop(sub, loopId);
                }
            }
        }
        return count;
    }

    /**
     * Inserts {@code toInsert} immediately before each break of {@code loopId}.
     *
     * @param commands Commands
     * @param loopId Loop id
     * @param toInsert Statements to insert
     * @param cloneItems When true, clone items for each break; otherwise move once
     */
    private void insertBeforeBreaksOfLoop(List<GraphTargetItem> commands, long loopId, List<GraphTargetItem> toInsert, boolean cloneItems) {
        boolean insertedCodeExits = !toInsert.isEmpty()
                && toInsert.get(toInsert.size() - 1) instanceof ExitItem;
        for (int i = 0; i < commands.size(); i++) {
            GraphTargetItem ti = commands.get(i);
            if (ti instanceof BreakItem && ((BreakItem) ti).loopId == loopId) {
                for (int j = 0; j < toInsert.size(); j++) {
                    GraphTargetItem ins = toInsert.get(j);
                    commands.add(i + j, cloneItems ? ins.clone() : ins);
                }
                if (insertedCodeExits) {
                    commands.remove(i + toInsert.size());
                    i += toInsert.size() - 1;
                } else {
                    i += toInsert.size();
                }
                if (!cloneItems) {
                    return;
                }
            } else if (ti instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) ti).getSubs()) {
                    insertBeforeBreaksOfLoop(sub, loopId, toInsert, cloneItems);
                    if (!cloneItems && countBreaksOfLoop(sub, loopId) > 0) {
                        // Moved into this sublist already.
                        return;
                    }
                }
            }
        }
    }

    /**
     * Final process. Override this method to provide custom behavior.
     *
     * @param parent Parent item
     * @param list List of GraphTargetItems
     * @param level Level
     * @param localData Local data
     * @param path Path
     * @throws InterruptedException On interrupt
     */
    protected void finalProcess(GraphTargetItem parent, List<GraphTargetItem> list, int level, FinalProcessLocalData localData, String path) throws InterruptedException {
        // Flatten constant branches before recording positions for loop headers.
        // Expanding a branch changes the size and indices of this command list.
        for (int i = 0; i < list.size(); i++) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }

            GraphTargetItem itemI = list.get(i);

            /*
             * Fix if(true) caused by while(true) {... break;}
             */
            if (itemI instanceof IfItem) {
                IfItem ifi = (IfItem) itemI;
                if (ifi.expression instanceof TrueItem) {
                    list.remove(i);
                    list.addAll(i, ifi.onTrue);
                    i--;
                }
            }
        }

        detectCountedForLoops(list);

        //For detection based on debug line information
        boolean[] toDelete = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            GraphTargetItem itemI = list.get(i);

            if (itemI instanceof ForItem) {
                ForItem fori = (ForItem) itemI;
                int exprLine = fori.getLine();
                if (exprLine > 0 && fori.firstCommands.isEmpty()) {
                    List<GraphTargetItem> forFirstCommands = new ArrayList<>();
                    for (int j = i - 1; j >= 0; j--) {
                        if (list.get(j).getLine() == exprLine && !(list.get(j) instanceof LoopItem /*to avoid recursion and StackOverflow*/)) {
                            forFirstCommands.add(0, list.get(j));
                            toDelete[j] = true;
                            break; //do not allow more than 1
                        } else {
                            break;
                        }
                    }
                    fori.firstCommands.addAll(0, forFirstCommands);
                }
            }

            if (itemI instanceof WhileItem) {
                WhileItem whi = (WhileItem) itemI;
                List<List<GraphTargetItem>> continues = new ArrayList<>();
                getContinuesCommands(whi.commands, continues, whi.loop.id);
                if (!continues.isEmpty()) {
                    continue;
                }
                int whileExprLine = whi.getLine();
                if (whileExprLine > 0) {
                    List<GraphTargetItem> forFirstCommands = new ArrayList<>();
                    List<GraphTargetItem> forFinalCommands = new ArrayList<>();

                    for (int j = i - 1; j >= 0; j--) {
                        GraphTargetItem itemJ = list.get(j);
                        if (itemJ.getLine() == whileExprLine && !(itemJ instanceof LoopItem /*to avoid recursion and StackOverflow*/)) {
                            forFirstCommands.add(0, itemJ);
                            toDelete[j] = true;
                        } else {
                            break;
                        }
                    }
                    for (int j = whi.commands.size() - 1; j >= 0; j--) {
                        if (whi.commands.get(j).getLine() == whileExprLine && !(whi.commands.get(j) instanceof LoopItem /*to avoid recursion and StackOverflow*/)) {
                            forFinalCommands.add(0, whi.commands.remove(j));
                        } else {
                            break;
                        }
                    }
                    if (!forFirstCommands.isEmpty() || !forFinalCommands.isEmpty()) {
                        //Do not allow more than 1 first/final command, since it can be obfuscated
                        if (forFirstCommands.size() > 1 || forFinalCommands.size() > 1) {
                            //put it back
                            for (int k = 0; k < forFirstCommands.size(); k++) {
                                toDelete[i - 1 - k] = false;
                            }
                            whi.commands.addAll(forFinalCommands); //put it back
                        } else if (whi.commands.isEmpty() && forFirstCommands.isEmpty()) {
                            //it would be for(;expr;commands) {}  which looks better as while(expr){commands}
                            whi.commands.addAll(forFinalCommands); //put it back
                        } else {
                            GraphTargetItem lastExpr = whi.expression.remove(whi.expression.size() - 1);
                            forFirstCommands.addAll(whi.expression);
                            list.set(i, new ForItem(dialect, whi.getSrc(), whi.getLineStartItem(), whi.loop, forFirstCommands, lastExpr, forFinalCommands, whi.commands));
                        }
                    }
                }
            }
        }

        for (int i = toDelete.length - 1; i >= 0; i--) {
            if (toDelete[i]) {
                list.remove(i);
            }
        }
    }

    /**
     * Recognizes counted loops when debug lines do not rule out a for header.
     *
     * @param list Commands to process
     */
    private void detectCountedForLoops(List<GraphTargetItem> list) {
        for (int i = 1; i < list.size(); i++) {
            if (!(list.get(i) instanceof WhileItem)) {
                continue;
            }
            WhileItem loop = (WhileItem) list.get(i);
            if (loop.expression.size() != 1 || loop.commands.isEmpty()
                    || !(loop.expression.get(0) instanceof BinaryOpItem)) {
                continue;
            }
            BinaryOpItem condition = (BinaryOpItem) loop.expression.get(0);
            String operator = condition.getOperator();
            if (!"<".equals(operator) && !"<=".equals(operator)
                    && !">".equals(operator) && !">=".equals(operator)) {
                continue;
            }
            GraphTargetItem initializer = list.get(i - 1);
            GraphTargetItem update = loop.commands.get(loop.commands.size() - 1);
            int initializerLine = initializer.getLine();
            int conditionLine = loop.getLine();
            int updateLine = update.getLine();
            if ((initializerLine > 0 && conditionLine > 0 && initializerLine != conditionLine)
                    || (updateLine > 0 && conditionLine > 0 && updateLine != conditionLine)
                    || (initializerLine > 0 && updateLine > 0 && initializerLine != updateLine)) {
                continue;
            }
            if (!dialect.isForLoopCounter(initializer, condition.leftSide, update)
                    && !dialect.isForLoopCounter(initializer, condition.rightSide, update)) {
                continue;
            }
            List<List<GraphTargetItem>> continues = new ArrayList<>();
            getContinuesCommands(loop.commands, continues, loop.loop.id);
            if (!continues.isEmpty()) {
                // A while continue skips the update; a for continue executes it.
                continue;
            }
            loop.commands.remove(loop.commands.size() - 1);
            list.set(i, new ForItem(dialect, loop.getSrc(), loop.getLineStartItem(), loop.loop,
                    new ArrayList<>(Collections.singletonList(initializer)), condition,
                    new ArrayList<>(Collections.singletonList(update)), loop.commands));
            list.remove(i - 1);
            i--;
        }
    }

    /**
     * Expands gotos.
     *
     * @param list List of GraphTargetItems
     */
    private void expandGotos(List<GraphTargetItem> list) {
        if (!list.isEmpty() && (list.get(list.size() - 1) instanceof GotoItem)) {
            GotoItem gi = (GotoItem) list.get(list.size() - 1);
            if (gi.targetCommands != null) {
                list.remove(gi);
                if (gi.labelName != null) {
                    list.add(new LabelItem(dialect, null, gi.lineStartItem, gi.labelName));
                }
                list.addAll(gi.targetCommands);
            }
        }
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (item instanceof Block) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    expandGotos(sub);
                }
            }
        }
    }

    /**
     * Processes if gotos.
     *
     * @param alreadyProcessedBlocks Already processed blocks
     * @param allGotos All gotos
     * @param list List of GraphTargetItems
     * @param rootList Root list
     */
    private void processIfGotos2(List<List<GraphTargetItem>> alreadyProcessedBlocks, List<GotoItem> allGotos, List<GraphTargetItem> list, List<GraphTargetItem> rootList) {
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (item instanceof Block) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    processIfGotos2(alreadyProcessedBlocks, allGotos, sub, rootList);
                }
            }
            if (item instanceof GotoItem) {
                GotoItem gi = (GotoItem) item;
                loopblk:
                for (List<GraphTargetItem> blk : alreadyProcessedBlocks) {
                    for (int j = 0; j < blk.size(); j++) {
                        GraphTargetItem ti = blk.get(j);
                        if (ti instanceof LabelItem) {
                            LabelItem label = (LabelItem) ti;
                            if (label.labelName.equals(gi.labelName)) {
                                int size = blk.size();
                                // Keep the goto if moving its target would put a block inside itself.
                                if (blk.get(size - 1) instanceof ExitItem && !containsCommandList(blk, j, list)) {
                                    for (int k = 0; k < size - j; k++) {
                                        list.add(i + 1 + k, blk.remove(j));
                                    }
                                    blk.add(j, list.remove(i));
                                }
                                break loopblk;
                            }
                        }
                    }
                }
            }
        }
        alreadyProcessedBlocks.add(list);
    }

    private static boolean containsCommandList(List<GraphTargetItem> commands, int startIndex, List<GraphTargetItem> target) {
        Set<List<GraphTargetItem>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<List<GraphTargetItem>> pending = new ArrayDeque<>();
        pending.add(commands);
        while (!pending.isEmpty()) {
            List<GraphTargetItem> current = pending.removeLast();
            if (current == target) {
                return true;
            }
            if (!visited.add(current)) {
                continue;
            }
            for (int i = current == commands ? startIndex : 0; i < current.size(); i++) {
                GraphTargetItem item = current.get(i);
                if (item instanceof Block) {
                    pending.addAll(((Block) item).getSubs());
                }
            }
        }
        return false;
    }

    /**
     * Processes if gotos.
     * <p>
     * if (xxx) { y ; goto a } else { z ; goto a }
     * <p>
     * =>
     * <p>
     * if (xxx) { y } else { z } goto a
     *
     * @param allGotos All gotos
     * @param list List of GraphTargetItems
     * @param rootList Root list
     */
    private void processIfGotos(List<GotoItem> allGotos, List<GraphTargetItem> list, List<GraphTargetItem> rootList) {
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if (item instanceof Block) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    processIfGotos(allGotos, sub, rootList);
                }
            }
            if (item instanceof IfItem) {
                IfItem ii = (IfItem) item;
                if (!ii.onTrue.isEmpty() && !ii.onFalse.isEmpty()) {
                    if (ii.onTrue.get(ii.onTrue.size() - 1) instanceof GotoItem) {
                        if (ii.onFalse.get(ii.onFalse.size() - 1) instanceof GotoItem) {
                            for (int j = i + 1; j < list.size(); j++) {
                                list.remove(i + 1);
                            }
                        }
                    }
                }
                if (!ii.onTrue.isEmpty() && !ii.onFalse.isEmpty()) {
                    if (ii.onTrue.get(ii.onTrue.size() - 1) instanceof GotoItem) {
                        if (ii.onFalse.get(ii.onFalse.size() - 1) instanceof GotoItem) {
                            GotoItem gotoOnTrue = (GotoItem) ii.onTrue.get(ii.onTrue.size() - 1);
                            GotoItem gotoOnFalse = (GotoItem) ii.onFalse.get(ii.onFalse.size() - 1);
                            if (gotoOnTrue.labelName.equals(gotoOnFalse.labelName)) {
                                String labelOnTrue = gotoOnTrue.labelName;
                                String labelOnFalse = gotoOnFalse.labelName;
                                if (labelOnTrue != null && labelOnFalse != null) {
                                    if (labelOnTrue.equals(labelOnFalse)) {
                                        GotoItem gotoMerged;
                                        GotoItem gotoRemoved;
                                        if (gotoOnTrue.targetCommands != null) {
                                            gotoMerged = gotoOnTrue;
                                            gotoRemoved = gotoOnFalse;
                                        } else {
                                            gotoMerged = gotoOnFalse;
                                            gotoRemoved = gotoOnTrue;
                                        }
                                        ii.onTrue.remove(ii.onTrue.size() - 1);
                                        ii.onFalse.remove(ii.onFalse.size() - 1);
                                        list.add(i + 1, gotoMerged);
                                        allGotos.remove(gotoRemoved);
                                    }
                                }
                            }
                        }
                    }
                }
                if (!ii.onTrue.isEmpty() && ii.onFalse.isEmpty()) {
                    if (ii.onTrue.get(ii.onTrue.size() - 1) instanceof GotoItem) {
                        GotoItem g1 = (GotoItem) ii.onTrue.get(ii.onTrue.size() - 1);
                        if (i + 1 < list.size()) {
                            if (list.get(i + 1) instanceof GotoItem) {

                                GotoItem g2 = (GotoItem) list.get(i + 1);
                                if (g1.labelName.equals(g2.labelName)) {
                                    ii.onTrue.remove(ii.onTrue.size() - 1);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private void processScriptEnd(List<GraphTargetItem> ret) {
        if (!ret.isEmpty()) {
            if (ret.get(ret.size() - 1) instanceof ScriptEndItem) {
                ret.remove(ret.size() - 1);
                processScriptEnd(ret);
                return;
            }
            if (ret.get(ret.size() - 1) instanceof Block) {
                Block blk = (Block) ret.get(ret.size() - 1);
                if (blk instanceof SwitchItem) {
                    return;
                }

                if (blk instanceof LoopItem) {
                    return;
                }

                for (List<GraphTargetItem> sub : blk.getSubs()) {
                    processScriptEnd(sub);
                }
            }
        }
    }

    private void mergeDuplicatedConditionals(List<GraphTargetItem> list, List<GraphTargetItem> root) {
        for (GraphTargetItem item : list) {
            if (item instanceof Block) {
                for (List<GraphTargetItem> sub : ((Block) item).getSubs()) {
                    mergeDuplicatedConditionals(sub, root);
                }
            }
        }
        for (int i = 0; i + 3 < list.size(); i++) {
            if (!(list.get(i) instanceof SetTemporaryItem)
                    || !(list.get(i + 1) instanceof PushItem)
                    || !(list.get(i + 1).value instanceof DuplicateSourceItem)
                    || !(list.get(i + 2) instanceof IfItem) || !(list.get(i + 3) instanceof IfItem)) {
                continue;
            }
            SetTemporaryItem saved = (SetTemporaryItem) list.get(i);
            DuplicateSourceItem pushed = (DuplicateSourceItem) list.get(i + 1).value;
            IfItem first = (IfItem) list.get(i + 2);
            IfItem second = (IfItem) list.get(i + 3);
            GraphTargetItem firstCondition = first.expression;
            GraphTargetItem secondCondition = second.expression;
            boolean firstNegated = false;
            boolean secondNegated = false;
            while (firstCondition instanceof NotItem) {
                firstCondition = firstCondition.value;
                firstNegated = !firstNegated;
            }
            while (secondCondition instanceof NotItem) {
                secondCondition = secondCondition.value;
                secondNegated = !secondNegated;
            }
            if (!(firstCondition instanceof DuplicateItem) || !(secondCondition instanceof PopItem)
                    || ((PopItem) secondCondition).resolvedValue != null || firstNegated == secondNegated
                    || !first.onFalse.isEmpty() || !second.onFalse.isEmpty() || containsPopItems(first.onTrue)) {
                continue;
            }
            DuplicateItem duplicate = (DuplicateItem) firstCondition;
            if (saved.value == null || saved.tempIndex != pushed.tempIndex || saved.tempIndex != duplicate.tempIndex
                    || saved.value.getThroughDuplicate() != pushed.getThroughDuplicate()
                    || saved.value.getThroughDuplicate() != duplicate.getThroughDuplicate()) {
                continue;
            }
            boolean pushesValue = false;
            for (GraphTargetItem command : first.onTrue) {
                pushesValue |= command instanceof PushItem;
                pushesValue |= command.getAllSubItemsRecursively().stream().anyMatch(PushItem.class::isInstance);
            }
            if (pushesValue) {
                continue;
            }

            // Both tests consume copies of one condition. The saved stack value
            // survives the first branch and selects its complementary branch.
            GraphTargetItem originalCondition = first.expression;
            first.expression = firstNegated ? saved.value.invert(first.expression.getSrc()) : saved.value;
            first.onFalse = second.onTrue;
            first.onFalsePart = second.onTruePart;
            list.remove(i + 3);
            list.remove(i + 1);

            Set<Integer> readTemps = new HashSet<>();
            Set<GraphTargetItem> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (GraphTargetItem item : root) {
                collectTempReads(item, readTemps, visited);
            }
            if (readTemps.contains(saved.tempIndex)) {
                first.expression = originalCondition;
            } else {
                list.remove(i);
                i--;
            }
        }
    }

    /**
     * Processes ifs.
     *
     * @param list List of GraphTargetItems
     */
    protected final void processIfs(List<GraphTargetItem> list) {
        if (doNotProcessIfs) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            GraphTargetItem item = list.get(i);
            if ((item instanceof LoopItem) && (item instanceof Block)) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    processIfs(sub);
                    checkContinueAtTheEnd(sub, ((LoopItem) item).loop);
                }
            } else if (item instanceof Block) {
                List<List<GraphTargetItem>> subs = ((Block) item).getSubs();
                for (List<GraphTargetItem> sub : subs) {
                    processIfs(sub);
                }
            }
            if (item instanceof IfItem) {
                IfItem ifi = (IfItem) item;
                List<GraphTargetItem> onTrue = ifi.onTrue;
                List<GraphTargetItem> onFalse = ifi.onFalse;
                if ((!onTrue.isEmpty()) && (!onFalse.isEmpty())) {
                    if (onTrue.get(onTrue.size() - 1) instanceof ContinueItem) {
                        if (onFalse.get(onFalse.size() - 1) instanceof ContinueItem) {
                            if (((ContinueItem) onTrue.get(onTrue.size() - 1)).loopId == ((ContinueItem) onFalse.get(onFalse.size() - 1)).loopId) {
                                onTrue.remove(onTrue.size() - 1);
                                list.add(i + 1, onFalse.remove(onFalse.size() - 1));
                            }
                        }
                    }
                }

                if (i < list.size() - 1) {
                    if (list.get(i + 1) instanceof ContinueItem) {
                        if ((!onTrue.isEmpty()) && (onFalse.isEmpty())) {
                            if (onTrue.get(onTrue.size() - 1) instanceof ContinueItem) {
                                if (((ContinueItem) onTrue.get(onTrue.size() - 1)).loopId == ((ContinueItem) list.get(i + 1)).loopId) {
                                    onTrue.remove(onTrue.size() - 1);
                                }
                            }
                        }
                    }

                }

                /*
                if (xx) {
                    A;
                    continue
                } else {
                    B;
                    break/exit/continue;
                }
                
                =>
                
                if (xx) {
                    A;
                } else {
                    B;
                    break/exit/continue;
                }
                continue;
                
                 */
                if ((!onTrue.isEmpty()) && (!onFalse.isEmpty())) {
                    if ((onFalse.get(onFalse.size() - 1) instanceof ExitItem) || (onFalse.get(onFalse.size() - 1) instanceof BreakItem)) {
                        if (onTrue.get(onTrue.size() - 1) instanceof ContinueItem) {
                            list.add(i + 1, onTrue.remove(onTrue.size() - 1));
                        }
                    }
                }

                /*
                if (xx) {
                    A;
                    break/exit/continue;
                } else {
                    B;                    
                }
                
                =>
                
                if (xx) {
                    A;
                    break/exit/continue;
                }
                B;
                
                 */
                if ((!onTrue.isEmpty()) && (!onFalse.isEmpty())) {
                    GraphTargetItem last = onTrue.get(onTrue.size() - 1);
                    if ((last instanceof ExitItem) || (last instanceof ContinueItem) || (last instanceof BreakItem)) {
                        list.addAll(i + 1, onFalse);
                        onFalse.clear();
                    }
                }

                //Prefer continue/return/throw/break in onTrue rather than onFalse
                if (!onFalse.isEmpty()
                        && ((onFalse.get(onFalse.size() - 1) instanceof BreakItem)
                        || (onFalse.get(onFalse.size() - 1) instanceof ExitItem)
                        || (onFalse.get(onFalse.size() - 1) instanceof ContinueItem))
                        && !(onFalse.get(onFalse.size() - 1) instanceof ScriptEndItem)
                        && (onTrue.isEmpty() || !((onTrue.get(onTrue.size() - 1) instanceof BreakItem)
                        || (onTrue.get(onTrue.size() - 1) instanceof ExitItem)
                        || (onTrue.get(onTrue.size() - 1) instanceof ContinueItem)))) {
                    ifi.expression = ifi.expression.invert(null);
                    ifi.onTrue = onFalse;
                    ifi.onFalse = new ArrayList<>();
                    list.addAll(i + 1, onTrue);
                    onFalse = ifi.onFalse;
                    onTrue = ifi.onTrue;
                }

                if (i < list.size() - 1) {
                    if ((list.get(i + 1) instanceof BreakItem) && onFalse.isEmpty()) {
                        if (!onTrue.isEmpty() && (onTrue.get(onTrue.size() - 1) instanceof ContinueItem)) {
                            ifi.expression = ifi.expression.invert(null);
                            list.addAll(i + 2, ifi.onTrue);
                            ifi.onTrue.clear();
                            ifi.onTrue.add(list.remove(i + 1));
                        }
                    }
                }

                //Switch break onFalse and continue onTrue
                if (i < list.size() - 1) {
                    if ((list.get(list.size() - 1) instanceof ExitItem) || (list.get(list.size() - 1) instanceof BreakItem)) {
                        if (onFalse.isEmpty() && !onTrue.isEmpty() && (onTrue.get(onTrue.size() - 1) instanceof ContinueItem)) {
                            ifi.expression = ifi.expression.invert(null);
                            List<GraphTargetItem> onTrueItems = new ArrayList<>();
                            for (int j = i; j < list.size(); j++) {
                                onTrueItems.add(list.remove(i + 1));
                            }
                            list.addAll(i + 1, ifi.onTrue);
                            ifi.onTrue.clear();
                            ifi.onTrue.addAll(onTrueItems);
                        }
                    }
                }

                /*
                if (xx) {
                    A;
                    break/continue x;
                }
                break/continue x;
                
                =>
                
                if (xx) {
                    A;
                }
                break/continue x;
                
                 */
                if (i + 1 < list.size()) {
                    GraphTargetItem nextItem = list.get(i + 1);
                    if (onFalse.isEmpty() && !onTrue.isEmpty()) {
                        if ((onTrue.get(onTrue.size() - 1) instanceof ContinueItem) && (nextItem instanceof ContinueItem)) {
                            ContinueItem cntOnTrue = (ContinueItem) onTrue.get(onTrue.size() - 1);
                            ContinueItem cntNext = (ContinueItem) nextItem;
                            if (cntOnTrue.loopId == cntNext.loopId) {
                                onTrue.remove(onTrue.size() - 1);
                            }
                        }
                        if ((onTrue.get(onTrue.size() - 1) instanceof BreakItem) && (nextItem instanceof BreakItem)) {
                            BreakItem brkOnTrue = (BreakItem) onTrue.get(onTrue.size() - 1);
                            BreakItem brkNext = (BreakItem) nextItem;
                            if (brkOnTrue.loopId == brkNext.loopId) {
                                onTrue.remove(onTrue.size() - 1);
                            }
                        }
                    }
                }
            }
        }

        //Same continues in onTrue and onFalse gets continue on parent level
    }

    /**
     * Checks continue at the end of block and remove it when its from nearest
     * loop.
     *
     * @param commands List of GraphTargetItems
     * @param loop Loop
     */
    private void checkContinueAtTheEnd(List<GraphTargetItem> commands, Loop loop) {
        if (!commands.isEmpty()) {
            int i = commands.size() - 1;
            for (; i >= 0; i--) {
                if (commands.get(i) instanceof ContinueItem) {
                    continue;
                }
                if (commands.get(i) instanceof BreakItem) {
                    continue;
                }
                break;
            }
            if (i < commands.size() - 1) {
                for (int k = i + 2; k < commands.size(); k++) {
                    commands.remove(k);
                }
            }
            if (commands.get(commands.size() - 1) instanceof ContinueItem) {
                if (((ContinueItem) commands.get(commands.size() - 1)).loopId == loop.id) {
                    commands.remove(commands.size() - 1);
                }
            }
        }
    }

    /**
     * Checks whether list of items is empty.
     *
     * @param output List of GraphTargetItems
     * @return True if list of items is empty
     */
    protected final boolean isEmpty(List<GraphTargetItem> output) {
        if (output.isEmpty()) {
            return true;
        }
        if (output.size() == 1) {
            if (output.get(0) instanceof MarkItem) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check before decompiling next section. Override this method to provide
     * custom behavior.
     *
     * @param hasEmptyStackPops Has empty stack pops
     * @param currentRet Current return
     * @param foundGotos Found gotos
     * @param partCodes Part codes
     * @param partCodePos Part code position
     * @param visited Visited
     * @param code Code
     * @param localData Local data
     * @param allParts All parts
     * @param stack Stack
     * @param parent Parent part
     * @param part Part
     * @param stopPart Stop part
     * @param stopPartKind Stop part kind
     * @param loops Loops
     * @param throwStates Throw states
     * @param output Output
     * @param currentLoop Current loop
     * @param staticOperation Unused
     * @param path Path
     * @return List of GraphTargetItems to replace current output and stop
     * further processing. Null to continue.
     * @throws InterruptedException On interrupt
     */
    protected List<GraphTargetItem> check(Reference<Boolean> hasEmptyStackPops, List<GraphTargetItem> currentRet, List<GotoItem> foundGotos, Map<GraphPart, List<GraphTargetItem>> partCodes, Map<GraphPart, Integer> partCodePos, Set<GraphPart> visited, GraphSource code, BaseLocalData localData, Set<GraphPart> allParts, TranslateStack stack, GraphPart parent, GraphPart part, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<Loop> loops, List<ThrowState> throwStates, List<GraphTargetItem> output, Loop currentLoop, int staticOperation, String path) throws InterruptedException {
        return null;
    }

    /**
     * Check of Part passing output. Allows you to switch part for another. If
     * not overridden, then it calls checkPart.
     *
     * @param output List of GraphTargetItems
     * @param stack Translate stack
     * @param localData Local data
     * @param prev Previous part
     * @param part Part
     * @param allParts All parts
     * @return Return same part to continue processing or return another part to
     * continue to other part. Or return null to stop.
     */
    protected GraphPart checkPartWithOutput(List<GraphTargetItem> output, TranslateStack stack, BaseLocalData localData, GraphPart prev, GraphPart part, Set<GraphPart> allParts) {
        return checkPart(stack, localData, prev, part, allParts);
    }

    /**
     * Check of part. Allows you to switch part for another.
     *
     * @param stack Translate stack
     * @param localData Local data
     * @param prev Previous part
     * @param part Part
     * @param allParts All parts
     * @return Return same part to continue processing or return another part to
     * continue to other part. Or return null to stop.
     */
    protected GraphPart checkPart(TranslateStack stack, BaseLocalData localData, GraphPart prev, GraphPart part, Set<GraphPart> allParts) {
        return part;
    }

    /**
     * Translates part and get its stack.
     *
     * @param localData Local data
     * @param part Part
     * @param stack Translate stack
     * @param staticOperation Unused
     * @return Top of the stack
     * @throws InterruptedException On interrupt
     * @throws GraphPartChangeException On graph part change
     */
    //@SuppressWarnings("unchecked")
    protected final GraphTargetItem translatePartGetStack(BaseLocalData localData, GraphPart part, TranslateStack stack, int staticOperation) throws InterruptedException, GraphPartChangeException {
        stack = (TranslateStack) stack.clone();
        translatePart(new ArrayList<>(), localData, part, stack, staticOperation, null);
        return stack.pop();
    }

    /**
     * Translates part and get its stack with output. Continues to next part
     * when there is only 1 next/prev.
     *
     * @param localData Local data
     * @param part Part
     * @param stack Translate stack
     * @param staticOperation Unused
     * @return Top of the stack
     * @throws InterruptedException On interrupt
     * @throws GraphPartChangeException On graph part change
     */
    //@SuppressWarnings("unchecked")
    protected final GraphTargetItem translatePartGetStack(BaseLocalData localData, GraphPart part, TranslateStack stack, int staticOperation, List<GraphTargetItem> output) throws InterruptedException, GraphPartChangeException {
        stack = (TranslateStack) stack.clone();
        output.clear();
        translatePart(output, localData, part, stack, staticOperation, null);
        while (part.nextParts.size() == 1 && part.nextParts.get(0).refs.size() == 1) {
            part = part.nextParts.get(0);
            translatePart(output, localData, part, stack, staticOperation, null);
        }
        return stack.pop();
    }

    /**
     * Translates part.
     *
     * @param output Output
     * @param localData Local data
     * @param part Part
     * @param stack Translate stack
     * @param staticOperation Unused
     * @param path Path
     * @return List of GraphTargetItems
     * @throws InterruptedException On interrupt
     * @throws GraphPartChangeException On graph part change
     */
    protected final void translatePart(List<GraphTargetItem> output, BaseLocalData localData, GraphPart part, TranslateStack stack, int staticOperation, String path) throws InterruptedException, GraphPartChangeException {
        List<GraphPart> sub = part.getSubParts();
        stack.setConnectedOutput(0, output, localData);
        int end;
        for (GraphPart p : sub) {
            if (p.end == -1) {
                p.end = code.size() - 1;
            }
            if (p.start == code.size()) {
                continue;
            } else if (p.end == code.size()) {
                p.end--;
            }
            end = p.end;
            int start = p.start;
            code.translatePart(output, this, part, localData, stack, start, end, staticOperation, path);
        }
    }

    /**
     * Gets source item at the end of part. While part has only single next
     * part, then continues to next part.
     *
     * @param part Part
     * @return Source item
     */
    protected GraphSourceItem getLastPartSourceItem(GraphPart part) {
        while (part.nextParts.size() == 1 && part.nextParts.get(0).refs.size() == 1) {
            part = part.nextParts.get(0);
        }
        int end = part.end;
        if (end >= code.size()) {
            end = code.size() - 1;
        }
        return code.get(end);
    }

    /**
     * Checks for Continue and Break items at current part.
     *
     * @param output List of GraphTargetItems
     * @param part Part
     * @param stopPart Stop part
     * @param loops Loops
     * @param throwStates Throw states
     * @return Continue or Break item or null
     */
    protected final GraphTargetItem checkLoop(List<GraphTargetItem> output, GraphPart part, List<GraphPart> stopPart, List<Loop> loops, List<ThrowState> throwStates) {
        if (stopPart.contains(part)) {
            return null;
        }

        GraphSourceItem firstIns = null;
        if (part != null) {
            if (part.start >= 0 && part.start < code.size()) {
                firstIns = code.get(part.start);
            }
        }

        for (Loop l : loops) {
            if (l.phase != 1) {
                continue;
            }
            if (l.loopContinue == part) {
                return (new ContinueItem(dialect, null, firstIns, l.id));
            }
            if (l.loopBreak == part) {
                return (new BreakItem(dialect, null, firstIns, l.id));
            }
        }
        return null;
    }

    /**
     * Check loop. Can be overridden to provide custom behavior.
     *
     * @param output List of GraphTargetItems
     * @param loopItem Loop item
     * @param localData Local data
     * @param loops Loops
     * @param throwStates Throw states
     * @param stack Translate stack
     * @return Return loopItem to replace current loop. Return null to continue.
     */
    protected GraphTargetItem checkLoop(List<GraphTargetItem> output, LoopItem loopItem, BaseLocalData localData, List<Loop> loops, List<ThrowState> throwStates, TranslateStack stack) {
        return loopItem;
    }

    /**
     * Sets loop phase to 0 on loops.
     *
     * @param loops List of loops
     */
    private void clearLoops(List<Loop> loops) {
        for (Loop l : loops) {
            l.phase = 0;
        }
    }

    /**
     * Sets state to 0 on throw states.
     *
     * @param throwStates List of throw states
     */
    private void clearThrowStates(List<ThrowState> throwStates) {
        for (ThrowState ts : throwStates) {
            ts.state = 0;
        }
    }

    /**
     * Loop detection.
     *
     * @param localData Local data
     * @param firstPart Part
     * @param loops List of loops
     * @param throwStates List of throw states
     * @param stopPart Stop part
     * @throws InterruptedException On interrupt
     */
    private void getLoops(BaseLocalData localData, GraphPart firstPart, List<Loop> loops, List<ThrowState> throwStates, List<GraphPart> stopPart) throws InterruptedException {
        clearLoops(loops);
        clearThrowStates(throwStates);
        getLoopsWalk(localData, firstPart, loops, throwStates, stopPart, true, new ArrayList<>(), 0);
        clearLoops(loops);
        clearThrowStates(throwStates);
    }

    /**
     * Checks whether a part can be a break candidate. Can be overridden to
     * provide custom behavior.
     *
     * @param localData Local data
     * @param part Part
     * @param throwStates List of throw states
     * @return True if part can be a break candidate
     */
    protected boolean canBeBreakCandidate(BaseLocalData localData, GraphPart part, List<ThrowState> throwStates) {
        return true;
    }

    /**
     * Check part in get loops walk. Can be overridden to provide custom
     * behavior.
     *
     * @param part Graph part
     */
    protected void checkGetLoopsPart(GraphPart part) {

    }

    /**
     * Finds parts outside try statement
     *
     * @param ts Throw state
     * @param part Graph part
     * @param ret List of Graph parts
     * @param visited Set of Graph parts
     */
    private void findPartsOutsideTry(ThrowState ts, GraphPart part, List<GraphPart> ret, Set<GraphPart> visited) {
        if (visited.contains(part)) {
            return;
        }
        visited.add(part);
        if (!ts.throwingParts.contains(part)) {
            ret.add(part);
            return;
        }
        for (GraphPart n : part.nextParts) {
            findPartsOutsideTry(ts, n, ret, visited);
        }
    }

    /**
     * Walks parts to detect loops.
     *
     * @param localData Local data
     * @param part Graph part
     * @param loops List of loops
     * @param throwStates List of throw states
     * @param stopPart Stop part
     * @param first First
     * @param visited Set of Graph parts
     * @param level Level
     * @throws InterruptedException On interrupt
     */
    private void getLoopsWalk(BaseLocalData localData, GraphPart part, List<Loop> loops, List<ThrowState> throwStates, List<GraphPart> stopPart, boolean first, List<GraphPart> visited, int level) throws InterruptedException {

        loopwalk:
        while (true) {
            if (part == null) {
                return;
            }

            part = checkPart(null, localData, null, part, null);
            if (part == null) {
                return;
            }
            if (!visited.contains(part)) {
                visited.add(part);
            }
            checkGetLoopsPart(part);

            if (debugGetLoops) {
                System.err.println("getloops: " + part);
            }
            //List<GraphPart> loopContinues = getLoopsContinues(loops);
            Loop lastP1 = null;
            for (Loop el : loops) {
                if ((el.phase == 1) && el.loopBreak == null) { //break not found yet
                    if (el.loopContinue != part) {
                        lastP1 = el;

                    } else {
                        lastP1 = null;
                    }

                }
            }

            boolean canBeCandidate = true;
            if (lastP1 != null) {
                for (ThrowState ts : throwStates) {
                    if (!ts.catchParts.contains(lastP1.loopContinue) && ts.catchParts.contains(part)) {
                        canBeCandidate = false;
                        break;
                    }
                }
            }

            boolean isLoop = false;
            Loop currentLoop = null;
            try {
                if (lastP1 != null && canBeCandidate && canBeBreakCandidate(localData, part, throwStates)) {
                    if (lastP1.breakCandidates.contains(part)) {
                        lastP1.breakCandidates.add(part);
                        lastP1.breakCandidatesLevels.add(level);
                        return;
                    } else {
                        List<Loop> loops2 = new ArrayList<>(loops);
                        loops2.remove(lastP1);

                        for (ThrowState ts : throwStates) {
                            if (ts.throwingParts.contains(part)) {
                                ts.state *= -1;
                            }
                        }

                        try {
                            if (!part.leadsTo(localData, this, code, lastP1.loopContinue, loops2, throwStates, false)) {
                                if (lastP1.breakCandidatesLocked == 0) {
                                    if (debugGetLoops) {
                                        System.err.println("added breakCandidate " + part + " to " + lastP1);
                                    }

                                    lastP1.breakCandidates.add(part);
                                    lastP1.breakCandidatesLevels.add(level);
                                    return;
                                }
                            }
                        } finally {
                            for (ThrowState ts : throwStates) {
                                if (ts.throwingParts.contains(part)) {
                                    ts.state *= -1;
                                }
                            }

                        }
                    }
                }

                for (Loop el : loops) {
                    if (el.loopContinue == part) {
                        return;
                    }
                }

                if (stopPart != null && stopPart.contains(part)) {
                    return;
                }
                part.level = level;

                isLoop = part.leadsTo(localData, this, code, part, loops, throwStates, false);
                currentLoop = null;
                if (isLoop) {
                    currentLoop = new Loop(loops.size(), part, null);
                    currentLoop.stopParts = stopPart == null ? new ArrayList<>() : stopPart;
                    currentLoop.phase = 1;
                    loops.add(currentLoop);
                }

            } finally {
                for (ThrowState ts : throwStates) {
                    if (ts.throwingParts.contains(part)) {
                        ts.state = 1;
                    }
                }
            }

            for (ThrowState ts : throwStates) {
                if (ts.throwingParts.contains(part)) {
                    GraphPart t = ts.targetPart;
                    if (!visited.contains(t)) {
                        getLoopsWalk(localData, t, loops, throwStates, stopPart, false, visited, level);
                    }
                }
            }

            if (part.nextParts.size() == 2 && !partIsSwitch(part)) {

                List<GraphPart> nps;

                nps = part.nextParts;
                GraphPart next = getCommonPart(localData, part, nps, loops, throwStates);
                List<GraphPart> stopPart2 = stopPart == null ? new ArrayList<>() : new ArrayList<>(stopPart);
                if (next != null) {
                    stopPart2.add(next);
                }
                if (next != nps.get(0)) {
                    getLoopsWalk(localData, nps.get(0), loops, throwStates, stopPart2, false, visited, level + 1);
                }
                if (next != nps.get(1)) {
                    getLoopsWalk(localData, nps.get(1), loops, throwStates, stopPart2, false, visited, level + 1);
                }
                if (next != null) {
                    getLoopsWalk(localData, next, loops, throwStates, stopPart, false, visited, level);
                }
            } else if (part.nextParts.size() > 2 || partIsSwitch(part)) {
                GraphPart next = getMostCommonPart(localData, part.nextParts, loops, throwStates, stopPart);

                for (GraphPart p : part.nextParts) {
                    List<GraphPart> stopPart2 = stopPart == null ? new ArrayList<>() : new ArrayList<>(stopPart);
                    if (next != null) {
                        stopPart2.add(next);
                    }
                    for (GraphPart p2 : part.nextParts) {
                        if (p2 == p) {
                            continue;
                        }
                        if (!stopPart2.contains(p2)) {
                            stopPart2.add(p2);
                        }
                    }
                    if (next != p) {
                        getLoopsWalk(localData, p, loops, throwStates, stopPart2, false, visited, level + 1);
                    }
                }
                if (next != null) {
                    getLoopsWalk(localData, next, loops, throwStates, stopPart, false, visited, level);
                }
            } else if (part.nextParts.size() == 1) {

                if (!isLoop || currentLoop == null) {
                    part = part.nextParts.get(0);
                    first = false;
                    continue loopwalk; //to avoid recursion
                } else {
                    getLoopsWalk(localData, part.nextParts.get(0), loops, throwStates, stopPart, false, visited, level);
                }
            }

            if (isLoop && currentLoop != null) {
                GraphPart found;

                for (int i = 0; i < currentLoop.breakCandidates.size(); i++) {
                    GraphPart ch = checkPart(null, localData, null, currentLoop.breakCandidates.get(i), null);
                    if (ch == null) {
                        currentLoop.breakCandidates.remove(i);
                        currentLoop.breakCandidatesLevels.remove(i);
                        i--;
                    }
                }
                if (debugGetLoops) {
                    System.err.println("loop " + currentLoop + " break candidates:");
                    for (GraphPart cand : currentLoop.breakCandidates) {
                        System.err.println("- " + cand);
                    }
                }

                List<Integer> contThrowStates = new ArrayList<>();

                for (ThrowState ts : throwStates) {
                    if (ts.throwingParts.contains(currentLoop.loopContinue)) {
                        contThrowStates.add(ts.exceptionId);
                    }
                }

                Map<GraphPart, Integer> removed = new HashMap<>();

                loopcand:
                for (int c = 0; c < currentLoop.breakCandidates.size(); c++) {
                    GraphPart cand = currentLoop.breakCandidates.get(c);
                    List<Integer> candThrowStates = new ArrayList<>();
                    for (ThrowState ts : throwStates) {
                        if (ts.throwingParts.contains(cand) && ts.startPart != cand) {
                            if (contThrowStates.equals(candThrowStates)) {
                                //adding new ts
                                //this means breakcandidate is in nested try
                                if (debugGetLoops) {
                                    System.err.println("candidate " + cand + " is in inner try, getting outside parts");
                                }
                                List<GraphPart> outsideTry = new ArrayList<>();
                                findPartsOutsideTry(ts, cand, outsideTry, new HashSet<>());

                                for (int j = outsideTry.size() - 1; j >= 0; j--) {
                                    if (!canBeBreakCandidate(localData, outsideTry.get(j), throwStates)) {
                                        outsideTry.remove(j);
                                    }
                                }
                                if (debugGetLoops) {
                                    for (GraphPart op : outsideTry) {
                                        System.err.println("- outsidepart " + op);
                                    }
                                }
                                int bcLevel = currentLoop.breakCandidatesLevels.get(c);
                                currentLoop.breakCandidates.remove(c);

                                currentLoop.breakCandidates.addAll(c, outsideTry);
                                currentLoop.breakCandidatesLevels.remove(c);

                                removed.put(cand, bcLevel);
                                for (int j = 0; j < outsideTry.size(); j++) {
                                    currentLoop.breakCandidatesLevels.add(c, bcLevel);
                                }

                                c--;
                                continue loopcand;
                            }
                            candThrowStates.add(ts.exceptionId);
                        }
                    }

                }

                //When some of breakcandidates pass through current stopPart,
                //Remove other candidates.                                
                Set<GraphPart> removedX = new LinkedHashSet<>();
                if (!currentLoop.stopParts.isEmpty()) {
                    List<Integer> breakCandidatesLeft = new ArrayList<>();
                    for (int c = 0; c < currentLoop.breakCandidates.size(); c++) {
                        GraphPart cand = currentLoop.breakCandidates.get(c);
                        GraphPart sp = currentLoop.stopParts.get(currentLoop.stopParts.size() - 1);
                        if (cand == sp || cand.leadsTo(localData, this, code, sp, new ArrayList<>() /*ignore existing loop states*/, throwStates, false)) {
                            breakCandidatesLeft.add(c);
                        }
                    }

                    if (!breakCandidatesLeft.isEmpty()) {
                        for (int c = currentLoop.breakCandidates.size() - 1; c >= 0; c--) {
                            if (!breakCandidatesLeft.contains(c)) {
                                GraphPart cand = currentLoop.breakCandidates.get(c);
                                removedX.add(cand);
                            }
                        }
                    }
                }

                do {
                    found = null;

                    loopcand:
                    for (int c1 = 0; c1 < currentLoop.breakCandidates.size(); c1++) {
                        GraphPart cand = currentLoop.breakCandidates.get(c1);
                        for (int c2 = 0; c2 < currentLoop.breakCandidates.size(); c2++) {
                            GraphPart cand2 = currentLoop.breakCandidates.get(c2);
                            if (cand == cand2) {
                                continue;
                            }
                            if (cand.leadsTo(localData, this, code, cand2, loops, throwStates, false)) {

                                int curLevl = currentLoop.breakCandidatesLevels.get(c1);
                                int curLev2 = currentLoop.breakCandidatesLevels.get(c2);
                                /*
                            found = cand;
                            int lev2 = currentLoop.breakCandidatesLevels.get(c2);
                            currentLoop.breakCandidates.set(c1, cand2);
                            currentLoop.breakCandidatesLevels.set(c1, lev2);*/
                                int lev1 = Integer.MAX_VALUE;
                                int lev2 = Integer.MAX_VALUE;
                                for (int i = 0; i < currentLoop.breakCandidates.size(); i++) {
                                    if (currentLoop.breakCandidates.get(i) == cand) {
                                        if (currentLoop.breakCandidatesLevels.get(i) < lev1) {
                                            lev1 = currentLoop.breakCandidatesLevels.get(i);
                                        }
                                    }
                                    if (currentLoop.breakCandidates.get(i) == cand2) {
                                        if (currentLoop.breakCandidatesLevels.get(i) < lev2) {
                                            lev2 = currentLoop.breakCandidatesLevels.get(i);
                                        }
                                    }
                                }
                                //
                                GraphPart other;
                                int curLev;
                                if (lev1 <= lev2) {
                                    found = cand2;
                                    other = cand;
                                    curLev = curLevl;
                                } else {
                                    found = cand;
                                    other = cand2;
                                    curLev = curLev2;
                                }

                                currentLoop.breakCandidates.add(other);
                                currentLoop.breakCandidatesLevels.add(curLev);

                                break loopcand;
                            }
                        }
                    }
                    if (found != null) {
                        int maxlevel = 0;
                        while (currentLoop.breakCandidates.contains(found)) {
                            int ind = currentLoop.breakCandidates.indexOf(found);
                            currentLoop.breakCandidates.remove(ind);
                            int lev = currentLoop.breakCandidatesLevels.remove(ind);
                            if (lev > maxlevel) {
                                maxlevel = lev;
                            }
                        }
                        if (removed.containsKey(found)) {
                            if (removed.get(found) > maxlevel) {
                                maxlevel = removed.get(found);
                            }
                        }
                        removed.put(found, maxlevel);
                    }
                } while ((found != null) && (currentLoop.breakCandidates.size() > 1));

                Map<GraphPart, Integer> count = new HashMap<>();
                GraphPart winner = null;
                int winnerCount = 0;
                int winnerNumBlock = Integer.MAX_VALUE;

                for (GraphPart cand : currentLoop.breakCandidates) {
                    if (removedX.contains(cand)) {
                        if (debugPrintLoopList) {
                            System.err.println("cand " + cand + " is removed");
                        }
                        continue;
                    }
                    if (!count.containsKey(cand)) {
                        count.put(cand, 0);
                    }
                    count.put(cand, count.get(cand) + 1);
                    boolean otherBreakCandidate = false;
                    for (Loop el : loops) {
                        if (el == currentLoop) {
                            continue;
                        }
                        if (el.breakCandidates.contains(cand)) {
                            otherBreakCandidate = true;
                            break;
                        }
                    }
                    if (otherBreakCandidate) {
                        //empty
                    } else if (count.get(cand) > winnerCount) {
                        winnerCount = count.get(cand);
                        winner = cand;
                    } else if (count.get(cand) == winnerCount && winner != null) {
                        if (cand.path.length() < winner.path.length()) {
                            winner = cand;
                        }
                    }
                }
                for (int i = 0; i < currentLoop.breakCandidates.size(); i++) {
                    GraphPart cand = currentLoop.breakCandidates.get(i);
                    if (cand != winner) {
                        int lev = currentLoop.breakCandidatesLevels.get(i);
                        if (removed.containsKey(cand)) {
                            if (removed.get(cand) > lev) {
                                lev = removed.get(cand);
                            }
                        }
                        removed.put(cand, lev);
                    }
                }
                currentLoop.loopBreak = winner;
                currentLoop.breakCandidates.clear();
                currentLoop.phase = 2;
                boolean start = false;
                for (int l = 0; l < loops.size(); l++) {
                    Loop el = loops.get(l);
                    if (start) {
                        el.phase = 1;
                    }
                    if (el == currentLoop) {
                        start = true;
                    }
                }
                List<GraphPart> removedVisited = new ArrayList<>();
                for (GraphPart r : removed.keySet()) {
                    if (removedVisited.contains(r)) {
                        continue;
                    }
                    getLoopsWalk(localData, r, loops, throwStates, stopPart, false, visited, removed.get(r));
                    removedVisited.add(r);
                }
                start = false;
                for (int l = 0; l < loops.size(); l++) {
                    Loop el = loops.get(l);
                    if (el == currentLoop) {
                        start = true;
                    }
                    if (start) {
                        el.phase = 2;
                    }
                }
                getLoopsWalk(localData, currentLoop.loopBreak, loops, throwStates, stopPart, false, visited, level);
            }
            break;
        }
    }

    /**
     * Gets all Continue commands in sub blocks.
     *
     * @param commands List of GraphTargetItems
     * @param result Result
     * @param loopId Loop id
     */
    private void getContinuesCommands(List<GraphTargetItem> commands, List<List<GraphTargetItem>> result, long loopId) {
        for (GraphTargetItem ti : commands) {
            if (ti instanceof ContinueItem) {
                ContinueItem ci = (ContinueItem) ti;
                if (ci.loopId == loopId) {
                    result.add(commands);
                }
            }
            if (ti instanceof Block) {
                Block bl = (Block) ti;
                for (List<GraphTargetItem> subCommands : bl.getSubs()) {
                    getContinuesCommands(subCommands, result, loopId);
                }
            }
        }
    }

    /**
     * Checks whether commands contain a continue of the loop.
     *
     * @param commands List of GraphTargetItems
     * @param loopId Loop id
     * @return True if there is a continue of the loop
     */
    private boolean hasContinue(List<GraphTargetItem> commands, long loopId) {
        List<List<GraphTargetItem>> continueCommands = new ArrayList<>();
        getContinuesCommands(commands, continueCommands, loopId);
        return !continueCommands.isEmpty();
    }

    /**
     * Get next parts of a part. Can be overridden to provide custom behavior.
     *
     * @param localData Local data
     * @param part Part
     * @return List of GraphParts
     */
    protected List<GraphPart> getNextParts(BaseLocalData localData, GraphPart part) {
        return part.nextParts;
    }

    /**
     * Check before processing with output.
     *
     * @param hasEmptyStackPops Has empty stack pops
     * @param currentRet Current return
     * @param foundGotos Found gotos
     * @param partCodes Part codes
     * @param partCodePos Part code position
     * @param visited Visited
     * @param code Code
     * @param localData Local data
     * @param allParts All parts
     * @param stack Stack
     * @param parent Parent part
     * @param part Part
     * @param stopPart Stop part
     * @param stopPartKind Stop part kind
     * @param loops Loops
     * @param throwStates Throw states
     * @param currentLoop Current loop
     * @param staticOperation Unused
     * @param path Path
     * @param recursionLevel Recursion level
     * @return True to stop processing. False to continue.
     * @throws InterruptedException On interrupt
     */
    protected boolean checkPartOutput(Reference<Boolean> hasEmptyStackPops, List<GraphTargetItem> currentRet, List<GotoItem> foundGotos, Map<GraphPart, List<GraphTargetItem>> partCodes, Map<GraphPart, Integer> partCodePos, Set<GraphPart> visited, GraphSource code, BaseLocalData localData, Set<GraphPart> allParts, TranslateStack stack, GraphPart parent, GraphPart part, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<Loop> loops, List<ThrowState> throwStates, Loop currentLoop, int staticOperation, String path, int recursionLevel) throws InterruptedException {
        return false;
    }

    /**
     * Checks whether part is loop continue, break or precontinue.
     *
     * @param part Graph part
     * @param loops List of loops
     * @param throwStates List of throw states
     * @return True if part is loop continue, break or precontinue
     */
    protected boolean partIsLoopContBrePre(GraphPart part, List<Loop> loops, List<ThrowState> throwStates) {
        for (Loop el : loops) {
            if (el.phase == 1) {
                if (el.loopBreak == part) {
                    return true;
                }
                if (el.loopContinue == part) {
                    return true;
                }
                if (el.loopPreContinue == part) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A break may reach the destination of an empty jump exit directly. */
    private boolean isLoopBreakTarget(GraphPart boundary, GraphPart part) {
        if (boundary == part) {
            return true;
        }
        if (boundary == null || boundary.start != boundary.end || boundary.start < 0
                || boundary.start >= code.size() || !code.get(boundary.start).isJump()) {
            return false;
        }
        Set<GraphPart> visited = new HashSet<>();
        while (boundary != null && visited.add(boundary) && boundary.start == boundary.end
                && boundary.start >= 0 && boundary.start < code.size()
                && code.get(boundary.start).isJump() && boundary.nextParts.size() == 1) {
            boundary = boundary.nextParts.get(0);
            if (boundary == part) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether part can be continue of a loop. Defaults to true. Override
     * this method to provide custom behavior.
     *
     * @param localData Local data
     * @param part Graph part
     * @param loops List of loops
     * @param throwStates List of throw states
     * @return True if part can be continue of a loop
     */
    protected boolean canHandleLoop(BaseLocalData localData, GraphPart part, List<Loop> loops, List<ThrowState> throwStates) {
        return true;
    }

    /**
     * Whether the loop's shared tail can be moved into a for increment clause.
     *
     * @param localData Local data
     * @param loop Loop
     * @return True to use the detected precontinue
     */
    protected boolean canUsePrecontinue(BaseLocalData localData, Loop loop) {
        return true;
    }

    /**
     * Checks whether part can be checked over visited parts list. Defaults to
     * true. Can be overridden to provide custom behavior.
     *
     * @param localData Local data
     * @param part Graph part
     * @return True if part can be checked over visited parts list
     */
    protected boolean canHandleVisited(BaseLocalData localData, GraphPart part) {
        return true;
    }

    /**
     * Whether a part leads through only metadata and jumps to a return
     * without a value.
     * Such an exit can be emitted on each incoming path without duplicating
     * any expression or side effect.
     *
     * @param part Graph part
     * @return True for a plain return
     */
    protected boolean isPartReturnOnly(GraphPart part) {
        return false;
    }

    /**
     * Checks whether the list of items can be converted to comma separated
     * list.
     *
     * @param list List of GraphTargetItems
     * @return True if the list of items can be converted to comma separated
     * list
     */
    protected final boolean canBeCommaised(List<GraphTargetItem> list) {
        for (GraphTargetItem item : list) {
            if (item instanceof Block) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets if expression from stack. Can be overridden for custom handling
     *
     * @param localData Local data
     * @param stack Stack
     * @param output Output
     * @return Expression
     */
    protected GraphTargetItem getIfExpression(BaseLocalData localData, TranslateStack stack, List<GraphTargetItem> output) {
        return stack.pop();
    }

    private boolean isTerminalExitPart(BaseLocalData localData, GraphPart part, List<ThrowState> throwStates) {
        if (part.end < 0 || part.end >= code.size() || !getNextParts(localData, part).isEmpty() || !code.get(part.end).isExit()) {
            return false;
        }
        for (ThrowState state : throwStates) {
            if (state.state != 1 && state.throwingParts.contains(part)) {
                return false;
            }
        }
        return true;
    }

    private GraphTargetItem getShortCircuitLeftSide(GraphTargetItem previous, GraphTargetItem condition, List<GraphTargetItem> output, TranslateStack stack) {
        if (condition instanceof DuplicateItem && !output.isEmpty() && output.get(output.size() - 1) instanceof SetTemporaryItem) {
            DuplicateItem duplicate = (DuplicateItem) condition;
            SetTemporaryItem assignment = (SetTemporaryItem) output.get(output.size() - 1);
            if (assignment.tempIndex == duplicate.tempIndex) {
                output.remove(output.size() - 1);
                stack.moveToStack(output);
                return previous.getThroughDuplicate();
            }
        }
        // A saved value can have statements between its evaluation and this use.
        // Keep the read when its assignment cannot be inlined at this position.
        return previous instanceof HasTempIndex ? previous : previous.getThroughDuplicate();
    }

    /**
     * Whether a command can precede the final value in a short-circuit comma expression.
     *
     * @param item Command
     * @return True for an expression whose value may be discarded
     */
    private boolean isShortCircuitExpression(GraphTargetItem item) {
        return !(item instanceof Block);
    }

    /**
     * Checks whether the item always evaluates to true or false. Operators
     * {@code &&} and {@code ||} return one of their operands, so both operands
     * need to be boolean.
     *
     * @param item Item
     * @return True when the value of the item is always boolean
     */
    private boolean isBooleanValue(GraphTargetItem item) {
        GraphTargetItem value = item.getNotCoercedNoDup();
        if (value instanceof AndItem || value instanceof OrItem) {
            BinaryOpItem op = (BinaryOpItem) value;
            return isBooleanValue(op.getLeftSide()) && isBooleanValue(op.getRightSide());
        }
        return TypeItem.BOOLEAN.equals(item.returnType());
    }

    /**
     * Gets the right operand of a short-circuit branch which discards the left
     * operand and leaves a replacement value on the stack.
     *
     * @param commands Branch commands
     * @return Right operand, or null when the branch cannot be an expression
     */
    protected GraphTargetItem getShortCircuitRightSide(List<GraphTargetItem> commands) {
        int last = commands.size() - 1;
        if (last < 1 || !(commands.get(0) instanceof PopItem)
                || !(commands.get(last) instanceof PushItem)
                || !commands.subList(1, last).stream().allMatch(this::isShortCircuitExpression)) {
            return null;
        }
        GraphTargetItem rightSide = commands.get(last).value;
        if (last > 1) {
            // Evaluate these expressions only when the right operand is reached.
            List<GraphTargetItem> rightCommands = new ArrayList<>(commands.subList(1, last));
            rightCommands.add(rightSide);
            rightSide = new CommaExpressionItem(dialect, null, rightSide.getLineStartItem(), rightCommands);
        }
        return rightSide;
    }

    /**
     * Restores a dialect-specific cached operand for short-circuit matching.
     *
     * @param condition Branch condition
     * @param output Commands preceding the branch, which may be moved to the stack
     * @param stack Operand stack
     * @return Condition referring to the restored operand, or the original condition
     */
    protected GraphTargetItem prepareShortCircuitCondition(GraphTargetItem condition, List<GraphTargetItem> output, TranslateStack stack) {
        return condition;
    }

    /**
     * Walks graph parts and converts them to target items.
     *
     * @param hasEmptyStackPops Has empty stack pops
     * @param foundGotos Found gotos
     * @param partCodes Part codes
     * @param partCodePos Part code position
     * @param visited Visited
     * @param localData Local data
     * @param stack Translate stack
     * @param allParts All parts
     * @param parent Parent part
     * @param part Part
     * @param stopPart Stop part
     * @param stopPartKind Stop part kind
     * @param loops Loops
     * @param throwStates Throw states
     * @param staticOperation Unused
     * @param path Path
     * @return List of GraphTargetItems
     * @throws InterruptedException On interrupt
     */
    protected final List<GraphTargetItem> printGraph(Reference<Boolean> hasEmptyStackPops, List<GotoItem> foundGotos, Map<GraphPart, List<GraphTargetItem>> partCodes, Map<GraphPart, Integer> partCodePos, Set<GraphPart> visited, BaseLocalData localData, TranslateStack stack, Set<GraphPart> allParts, GraphPart parent, GraphPart part, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<Loop> loops, List<ThrowState> throwStates, int staticOperation, String path) throws InterruptedException {
        return printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, localData, stack, allParts, parent, part, stopPart, stopPartKind, loops, throwStates, null, staticOperation, path, 0);
    }

    /**
     * Walks graph parts and converts them to target items.
     *
     * @param hasEmptyStackPops Has empty stack pops
     * @param foundGotos Found gotos
     * @param partCodes Part codes
     * @param partCodePos Part code position
     * @param visited Visited
     * @param localData Local data
     * @param stack Translate stack
     * @param allParts All parts
     * @param parent Parent part
     * @param part Part
     * @param stopPart Stop part
     * @param stopPartKind Stop part kind
     * @param loops Loops
     * @param throwStates Throw states
     * @param ret Return
     * @param staticOperation Unused
     * @param path Path
     * @param recursionLevel Recursion level
     * @return List of GraphTargetItems
     * @throws InterruptedException On interrupt
     */
    protected final List<GraphTargetItem> printGraph(Reference<Boolean> hasEmptyStackPops, List<GotoItem> foundGotos, Map<GraphPart, List<GraphTargetItem>> partCodes, Map<GraphPart, Integer> partCodePos, Set<GraphPart> visited, BaseLocalData localData, TranslateStack stack, Set<GraphPart> allParts, GraphPart parent, GraphPart part, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<Loop> loops, List<ThrowState> throwStates, List<GraphTargetItem> ret, int staticOperation, String path, int recursionLevel) throws InterruptedException {

        if (ret == null) {
            ret = new GraphPartMarkedArrayList<>();
        }
        List<GraphTargetItem> originalRet = ret;

        Stack<LoopLocalData> loopStack = new Stack<>();
        GraphPart nextOnePart = null;
        GraphPart lastTranslatedPart = null;
        GraphPart expressionStackJoin = null;
        int linearOutputStart = 0;

        boolean isLoop = false;
        Loop currentLoop = null;

        List<GraphTargetItem> currentRet = null;
        UniversalLoopItem loopItem = null;
        TranslateStack sPreLoop = null;
        LoopItem li = null;
        boolean loopTypeFound = false;
        boolean doWhileCandidate = false;

        loopPrintGraph:
        while (true) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            if (stopPart == null) {
                stopPart = new ArrayList<>();
            }
            if (stopPartKind == null) {
                stopPartKind = new ArrayList<>();
            }
            if (recursionLevel > allParts.size() + 1) {
                throw new TranslateException("printGraph max recursion level reached.");
            }

            //try {
            if (debugPrintGraph) {
                System.err.println("PART " + part + " nextsize:" + getNextParts(localData, part).size());
            }
            if (part == null) {
                return originalRet;
            }
            part = checkPartWithOutput(ret, stack, localData, parent, part, allParts);
            if (part == null) {
                return originalRet;
            }

            //List<GraphPart> loopContinues = getLoopsContinues(loops);
            List<GraphTargetItem> precontinueCommands = new ArrayList<>();

            boolean vCanHandleLoop = canHandleLoop(localData, part, loops, throwStates);
            Loop ignoredLoop = null;
            for (Loop el : loops) {
                if ((el.loopContinue == part) && (el.phase == 0)) {
                    if (vCanHandleLoop) {
                        currentLoop = el;
                        currentLoop.phase = 1;
                        isLoop = true;
                    } else {
                        ignoredLoop = el;
                    }

                    break;
                }
            }

            if (isLoop) {
                makeAllCommands(ret, stack);
            }
            if (debugPrintGraph) {
                System.err.println("loopsize:" + loops.size());
            }
            for (int l = loops.size() - 1; l >= 0; l--) {
                Loop el = loops.get(l);
                if (el == ignoredLoop) {
                    if (debugPrintGraph) {
                        System.err.println("ignoring to be loop " + el);
                    }
                    continue;
                }
                if (el == currentLoop) {
                    if (debugPrintGraph) {
                        System.err.println("ignoring current loop " + el);
                    }
                    continue;
                }
                //Special case: for example in AS3 - try in while loop.
                if (el.phase == 4) {
                    el.phase = 1;
                    continue;
                }
                if (el.phase != 1) {
                    if (debugPrintGraph) {
                        System.err.println("ignoring loop " + el);
                    }
                    continue;
                }
                if (isLoopBreakTarget(el.loopBreak, part)) {
                    if (currentLoop != null) {
                        currentLoop.phase = 0;
                    }
                    if (debugPrintGraph) {
                        System.err.println("Adding break");
                    }
                    makeAllCommands(ret, stack);

                    BreakItem br = new BreakItem(dialect, null, localData.lineStartInstruction, el.id);
                    if (part.start >= code.size() - 1) {
                        br.isScriptEnd = true;
                    }
                    ret.add(br);

                    break loopPrintGraph;
                }
                if (el.loopPreContinue == part) {
                    if (currentLoop != null) {
                        currentLoop.phase = 0;
                    }
                    if (debugPrintGraph) {
                        System.err.println("Adding precontinue");
                    }
                    makeAllCommands(ret, stack);
                    ret.add(new ContinueItem(dialect, null, localData.lineStartInstruction, el.id));
                    break loopPrintGraph;
                }
                if (el.loopContinue == part) {
                    if (currentLoop != null) {
                        currentLoop.phase = 0;
                    }
                    if (debugPrintGraph) {
                        System.err.println("Adding continue");
                    }
                    makeAllCommands(ret, stack);
                    ret.add(new ContinueItem(dialect, null, localData.lineStartInstruction, el.id));
                    break loopPrintGraph;
                }
            }

            if (debugPrintGraph) {
                System.err.println("stopParts: " + pathToString(stopPart));
            }

            if (stopPart.contains(part)) {

                boolean isRealStopPart = false;
                //this weird stuff handles some goto problems:
                /*loopi:
                for (int i = 0; i < stopPartKind.size(); i++) {
                    if (stopPart.get(i) == part) {
                        for (int j = i + 1; j < stopPartKind.size(); j++) {
                            if (stopPart.get(j) != part) {
                                if (stopPartKind.get(j) == StopPartKind.BLOCK_CLOSE) {
                                    hasBlockClosesAfter = true;
                                    break loopi;
                                }
                            }
                        }
                    }
                }*/

                //This weird stuff also tries to handle some goto problems
                for (int i = stopPartKind.size() - 1; i >= 0; i--) {
                    if (stopPartKind.get(i) == StopPartKind.OTHER && stopPart.get(i) == part) {
                        isRealStopPart = true;
                        break;
                    }
                    if (stopPartKind.get(i) == StopPartKind.BLOCK_CLOSE) {
                        if (stopPart.get(i) == part) {
                            isRealStopPart = true;
                        }
                        break;
                    }
                }

                if (isRealStopPart) {
                    if (currentLoop != null) {
                        currentLoop.phase = 0;
                    }
                    if (debugPrintGraph) {
                        System.err.println("Stopped on part " + part);
                    }
                    break loopPrintGraph;
                }
            }

            if (code.size() <= part.start) {
                if (!(!ret.isEmpty() && ret.get(ret.size() - 1) instanceof ExitItem)) {
                    stack.setConnectedOutput(0, ret, localData);
                    stack.addToOutput(new ScriptEndItem(dialect));
                }
                break loopPrintGraph;
            }

            boolean vCanHandleVisited = canHandleVisited(localData, part);

            if (vCanHandleVisited) {
                if (visited.contains(part)) {
                    String labelName = "addr" + Helper.formatAddress(code.pos2adr(part.start, true)); // + "_ip" + part.start;
                    List<GraphTargetItem> firstCode = partCodes.get(part);
                    int firstCodePos = partCodePos.get(part);
                    if (firstCodePos > firstCode.size()) {
                        firstCodePos = firstCode.size();
                    }
                    if (firstCode instanceof GraphPartMarkedArrayList) {
                        GraphPartMarkedArrayList<GraphTargetItem> markedFirstCode = (GraphPartMarkedArrayList<GraphTargetItem>) firstCode;
                        firstCodePos = markedFirstCode.indexOfPart(part);
                        if (firstCodePos == -1) {
                            firstCodePos = firstCode.size();
                        }
                        ((GraphPartMarkedArrayList<GraphTargetItem>) firstCode).clearCurrentParts();
                        ((GraphPartMarkedArrayList<GraphTargetItem>) firstCode).startPart(part);
                    }

                    if (firstCode.size() > firstCodePos && (firstCode.get(firstCodePos) instanceof LabelItem)) {
                        labelName = ((LabelItem) firstCode.get(firstCodePos)).labelName;
                    } else {
                        firstCode.add(firstCodePos, new LabelItem(dialect, null, localData.lineStartInstruction, labelName));
                    }
                    ret.add(new GotoItem(dialect, null, localData.lineStartInstruction, labelName));
                    gotoTargetIps.add(part.start);
                    localData.gotosUsed.setVal(true);
                    break loopPrintGraph;
                } else {
                    visited.add(part);
                    partCodes.put(part, ret);
                    partCodePos.put(part, ret.size());
                }
            }
            currentRet = ret;
            sPreLoop = stack;
            if (isLoop) {
                //makeAllCommands(currentRet, stack);
                stack = (TranslateStack) stack.clone();

                //hack for as1/2 for..in to get enumeration through
                GraphTargetItem topBsr = !stack.isEmpty() && (stack.peek() instanceof BranchStackResistant) ? stack.peek() : null;
                stack.clear();
                if (topBsr != null) {
                    stack.push(topBsr);
                }
                loopItem = new UniversalLoopItem(dialect, null, localData.lineStartInstruction, currentLoop, new ArrayList<>());
                //loopItem.commands=printGraph(visited, localData, stack, allParts, parent, part, stopPart, loops);
                currentRet.add(loopItem);
                currentRet = loopItem.commands;
                li = loopItem;

                if (currentLoop.loopPreContinue != null && !canUsePrecontinue(localData, currentLoop)) {
                    currentLoop.loopPreContinue = null;
                }
                if (currentLoop.loopPreContinue != null) {
                    GraphPart backup = currentLoop.loopPreContinue;
                    currentLoop.loopPreContinue = null;
                    List<GraphPart> stopPart2 = new ArrayList<>(stopPart);
                    stopPart2.add(currentLoop.loopContinue);
                    List<StopPartKind> stopPartKind2 = new ArrayList<>(stopPartKind);
                    stopPartKind2.add(StopPartKind.OTHER);
                    Set<GraphPart> subVisited = new HashSet<>();

                    /*
                     * Save loop phases to be able to walk precontinue block again.
                     */
                    List<Integer> loopPhases = new ArrayList<>();
                    for (Loop el : loops) {
                        loopPhases.add(el.phase);
                    }
                    List<Integer> throwStatesBackup = new ArrayList<>();
                    for (ThrowState ts : throwStates) {
                        throwStatesBackup.add(ts.state);
                    }
                    Object localDataBackup = backupWalkedLocalData(localData);
                    precontinueCommands = printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, subVisited, localData, createTranslateStack(path), allParts, null, backup, stopPart2, stopPartKind2, loops, throwStates, null, staticOperation, path, recursionLevel + 1);
                    currentLoop.loopPreContinue = backup;
                    checkContinueAtTheEnd(precontinueCommands, currentLoop);

                    if (!precontinueCommands.isEmpty() && precontinueCommands.get(precontinueCommands.size() - 1) instanceof IfItem) {
                        IfItem ifi = (IfItem) precontinueCommands.get(precontinueCommands.size() - 1);
                        boolean ok = false;
                        boolean invert = false;
                        if (((ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof BreakItem) && (((BreakItem) ifi.onTrue.get(0)).loopId == currentLoop.id))
                                && ((ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof ContinueItem) && (((ContinueItem) ifi.onFalse.get(0)).loopId == currentLoop.id))) {
                            ok = true;
                            invert = true;
                        }
                        if (((ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof ContinueItem) && (((ContinueItem) ifi.onTrue.get(0)).loopId == currentLoop.id))
                                && ((ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof BreakItem) && (((BreakItem) ifi.onFalse.get(0)).loopId == currentLoop.id))) {
                            ok = true;
                        }
                        // A condition which consumes a value from the loop body
                        // cannot be translated separately with an empty stack.
                        if (ok && !containsPopItems(precontinueCommands)) {
                            doWhileCandidate = true;
                        }
                    }

                    if (!doWhileCandidate) {
                        for (GraphTargetItem item : precontinueCommands) {
                            if (item instanceof Block) {
                                currentLoop.loopPreContinue = null;
                                break;
                            }
                        }
                        if (currentLoop.loopPreContinue == null) {
                            precontinueCommands.clear();

                            /*
                             * Restore loop phases, throw states and the local
                             * data the discarded walk changed
                             */
                            for (int i = 0; i < loopPhases.size(); i++) {
                                loops.get(i).phase = loopPhases.get(i);
                            }
                            for (int i = 0; i < throwStatesBackup.size(); i++) {
                                throwStates.get(i).state = throwStatesBackup.get(i);
                            }
                            restoreWalkedLocalData(localData, localDataBackup);
                        }
                    }
                }
                //return ret;
            }

            boolean parseNext = true;

            //****************************DECOMPILING PART*************
            // Recover saved stack values along unbranched paths or through complete folded expressions.
            boolean continuesExpression = !isLoop && part == expressionStackJoin;
            if (!continuesExpression && (isLoop || parent == null || parent != lastTranslatedPart
                    || parent.nextParts.size() != 1 || parent.nextParts.get(0) != part
                    || part.refs.size() != 1 || part.refs.get(0) != parent)) {
                linearOutputStart = currentRet.size();
            }
            lastTranslatedPart = null;
            expressionStackJoin = null;
            if (stack.isEmpty() && (currentRet instanceof GraphPartMarkedArrayList)) {
                ((GraphPartMarkedArrayList) currentRet).clearCurrentParts();
            }

            GraphPartMarkedArrayList<GraphTargetItem> output = new GraphPartMarkedArrayList<>();
            if (currentRet instanceof GraphPartMarkedArrayList) {
                ((GraphPartMarkedArrayList) currentRet).startPart(part);
                output.startParts((GraphPartMarkedArrayList<?>) currentRet);
            } else {
                output.startPart(part);
            }
            stack.setConnectedOutput(0, currentRet, localData);
            if (checkPartOutput(hasEmptyStackPops, currentRet, foundGotos, partCodes, partCodePos, visited, code, localData, allParts, stack, parent, part, stopPart, stopPartKind, loops, throwStates, currentLoop, staticOperation, path, recursionLevel)) {
                parseNext = false;
            } else {
                boolean exHappened = false;
                int ipStart = part.start;
                do {
                    exHappened = false;
                    try {
                        stack.setConnectedOutput(currentRet.size(), output, localData);
                        stack.setPrecedingOutput(currentRet, linearOutputStart);
                        code.translatePart(output, this, part, localData, stack, ipStart, part.end, staticOperation, path);
                        if (stack.emptyPopCount > 0) {
                            hasEmptyStackPops.setVal(true);
                        }
                    } catch (GraphPartChangeException ex) { //Special case for ifFrameLoaded when it's over multiple parts
                        //output.addAll(ex.getOutput());
                        for (GraphPart p : allParts) {
                            if (p.containsIP(ex.getIp())) {
                                if (ex.getIp() == p.start) {
                                    currentRet.addAll(output);
                                    //to check for stopparts,etc. we need to call printGraph again
                                    part = p;
                                    //return printGraph(foundGotos, partCodes, partCodePos, visited, localData, stack, allParts, parent, part, stopPart, stopPartKind, loops, throwStates, ret, staticOperation, path, recursionLevel);
                                    continue loopPrintGraph;
                                }
                                exHappened = true;
                                ipStart = ex.getIp();
                                part = p;
                                break;
                            }
                        }
                    } finally {
                        stack.setPrecedingOutput(null, 0);
                    }
                } while (exHappened);
                if ((part.end >= code.size() - 1) && getNextParts(localData, part).isEmpty()) {
                    if (!(!output.isEmpty() && output.get(output.size() - 1) instanceof ExitItem)) {
                        stack.addToOutput(new ScriptEndItem(dialect));
                    }
                }
            }

            if (parseNext) {
                List<GraphTargetItem> retCheck = check(hasEmptyStackPops, currentRet, foundGotos, partCodes, partCodePos, visited, code, localData, allParts, stack, parent, part, stopPart, stopPartKind, loops, throwStates, output, currentLoop, staticOperation, path);
                if (retCheck != null) {
                    if (!retCheck.isEmpty()) {
                        currentRet.addAll(retCheck);
                    }
                    parseNext = false;
                    //return ret;
                } else {
                    currentRet.addAll(output);
                    lastTranslatedPart = part;
                }
            }

            //********************************END PART DECOMPILING
            if (parseNext) {
                // Recovering a saved stack value can replace a PushItem with
                // a temporary assignment. Update the merged output, not the
                // part's output which has already been copied into it.
                stack.setConnectedOutput(0, currentRet, localData);

                if (getNextParts(localData, part).size() > 2 || partIsSwitch(part)) {
                    GraphTargetItem originalSwitchedItem = stack.pop();
                    makeAllCommands(currentRet, stack);
                    GraphTargetItem switchedItem = originalSwitchedItem;
                    if ((switchedItem instanceof PopItem) && !currentRet.isEmpty() && (currentRet.get(currentRet.size() - 1) instanceof IfItem)) {
                        switchedItem = currentRet.get(currentRet.size() - 1);
                    }

                    List<GraphTargetItem> caseValues = new ArrayList<>();
                    List<List<GraphTargetItem>> caseCommands = new ArrayList<>();
                    List<Integer> valueMappings = new ArrayList<>();
                    boolean first = false;
                    int pos;

                    Map<Integer, GraphTargetItem> caseExpressions = new HashMap<>();
                    Map<Integer, GraphTargetItem> caseExpressionLeftSides = new HashMap<>();
                    Map<Integer, GraphTargetItem> caseExpressionRightSides = new HashMap<>();

                    GraphTargetItem it = switchedItem;
                    int defaultBranch = 0;
                    boolean hasDefaultBranch = false;
                    boolean hasExpr = false;
                    List<GraphTargetItem> commaCommands = new ArrayList<>();
                    Map<Integer, List<GraphTargetItem>> caseCommaCommands = new HashMap<>();

                    while ((it instanceof TernarOpItem) || (it instanceof IfItem)) {

                        if (it instanceof IfItem) {
                            IfItem ii = (IfItem) it;
                            List<GraphTargetItem> iiOnTrue = ii.onTrue;
                            List<GraphTargetItem> iiOnFalse = ii.onFalse;
                            if ((ii.expression instanceof EqualsTypeItem) || (ii.expression instanceof NotEqualsTypeItem)) {

                                if (ii.expression instanceof NotEqualsTypeItem) {
                                    iiOnTrue = ii.onFalse;
                                    iiOnFalse = ii.onTrue;
                                }

                                if (!iiOnFalse.isEmpty() && !iiOnTrue.isEmpty()
                                        && iiOnTrue.get(iiOnTrue.size() - 1) instanceof PushItem
                                        && iiOnTrue.get(iiOnTrue.size() - 1).value instanceof IntegerValueTypeItem) {
                                    int cpos = ((IntegerValueTypeItem) iiOnTrue.get(iiOnTrue.size() - 1).value).intValue();
                                    caseCommaCommands.put(cpos, commaCommands);
                                    caseExpressionLeftSides.put(cpos, ((BinaryOpItem) ii.expression).getLeftSide());
                                    caseExpressionRightSides.put(cpos, ((BinaryOpItem) ii.expression).getRightSide());
                                    commaCommands = new ArrayList<>();
                                    for (int f = 0; f < iiOnFalse.size() - 1; f++) {
                                        commaCommands.add(iiOnFalse.get(f));
                                    }
                                    it = iiOnFalse.get(iiOnFalse.size() - 1);
                                    if (it instanceof PushItem) {
                                        it = it.value;
                                    }
                                } else {
                                    break;
                                }
                            } else if (ii.expression instanceof FalseItem && !ii.onFalse.isEmpty()) {
                                it = ii.onFalse.get(ii.onFalse.size() - 1);
                            } else if (ii.expression instanceof TrueItem && !ii.onTrue.isEmpty()) {
                                it = ii.onTrue.get(ii.onTrue.size() - 1);
                            } else {
                                break;
                            }
                        } else if (it instanceof TernarOpItem) {
                            TernarOpItem to = (TernarOpItem) it;
                            GraphTargetItem toOnTrue = to.onTrue;
                            GraphTargetItem toOnFalse = to.onFalse;
                            if ((to.expression instanceof EqualsTypeItem) || (to.expression instanceof NotEqualsTypeItem)) {
                                if (to.expression instanceof NotEqualsTypeItem) {
                                    toOnTrue = to.onFalse;
                                    toOnFalse = to.onTrue;
                                }

                                if (toOnTrue instanceof IntegerValueTypeItem) {
                                    int cpos = ((IntegerValueTypeItem) toOnTrue).intValue();
                                    caseExpressionLeftSides.put(cpos, ((BinaryOpItem) to.expression).getLeftSide());
                                    caseExpressionRightSides.put(cpos, ((BinaryOpItem) to.expression).getRightSide());
                                    caseCommaCommands.put(cpos, commaCommands);
                                    commaCommands = new ArrayList<>();
                                    it = toOnFalse;
                                    if (it instanceof CommaExpressionItem) {
                                        commaCommands = new ArrayList<>();
                                        CommaExpressionItem ce = (CommaExpressionItem) it;
                                        for (int f = 0; f < ce.commands.size() - 1; f++) {
                                            commaCommands.add(ce.commands.get(f));
                                        }
                                        it = ce.commands.get(ce.commands.size() - 1);
                                    }
                                } else {
                                    break;
                                }
                            } else if (to.expression instanceof FalseItem) {
                                it = to.onFalse;
                            } else if (to.expression instanceof TrueItem) {
                                it = to.onTrue;
                            } else {
                                break;
                            }
                        }
                    }

                    if (switchedItem != originalSwitchedItem && !caseExpressionRightSides.isEmpty()) {
                        currentRet.remove(currentRet.size() - 1);
                    } else {
                        switchedItem = originalSwitchedItem;
                    }

                    //int ignoredBranch = -1;
                    if ((it instanceof IntegerValueTypeItem) && !(switchedItem instanceof IntegerValueTypeItem)) {
                        defaultBranch = ((IntegerValueTypeItem) it).intValue();
                        hasDefaultBranch = true;
                    }

                    Map<Integer, GraphTargetItem> caseExpressionOtherSides = caseExpressions;
                    if (!caseExpressionRightSides.isEmpty()) {
                        GraphTargetItem firstItem;
                        firstItem = (GraphTargetItem) caseExpressionRightSides.values().toArray()[0];
                        boolean sameRight = true;
                        for (GraphTargetItem cit : caseExpressionRightSides.values()) {
                            if (!cit.equals(firstItem)) {
                                sameRight = false;
                                break;
                            }
                        }

                        if (sameRight) {
                            caseExpressions = caseExpressionLeftSides;
                            caseExpressionOtherSides = caseExpressionRightSides;
                            switchedItem = firstItem;
                            hasExpr = true;
                        } else {
                            firstItem = (GraphTargetItem) caseExpressionLeftSides.values().toArray()[0];

                            boolean sameLeft = true;
                            for (GraphTargetItem cit : caseExpressionLeftSides.values()) {
                                if (!cit.equals(firstItem)) {
                                    sameLeft = false;
                                    break;
                                }
                            }
                            if (sameLeft) {
                                caseExpressions = caseExpressionRightSides;
                                caseExpressionOtherSides = caseExpressionLeftSides;
                                switchedItem = firstItem;
                                hasExpr = true;
                            }
                        }
                    }

                    first = true;
                    pos = 0;
                    //This is tied to AS3 switch implementation which has nextparts switched from index 1. TODO: Make more universal

                    GraphPart defaultPart = hasExpr ? getNextParts(localData, part).get(1 + defaultBranch) : getNextParts(localData, part).get(0);
                    List<GraphPart> caseBodyParts = new ArrayList<>();
                    List<GraphTargetItem> additionalDefaultValues = new ArrayList<>();
                    int additionalDefaultPosition = -1;
                    for (int i = 1; i < getNextParts(localData, part).size(); i++) {
                        if (!hasExpr) {
                            if (getNextParts(localData, part).get(i) == defaultPart) {
                                additionalDefaultPosition = caseValues.size();
                                additionalDefaultValues.add(new IntegerValueItem(dialect, null, localData.lineStartInstruction, pos));
                                pos++;
                                continue;
                            }
                            caseValues.add(new IntegerValueItem(dialect, null, localData.lineStartInstruction, pos));
                        } else if (caseExpressions.containsKey(pos)) {
                            GraphTargetItem expr = caseExpressions.get(pos);
                            if (caseCommaCommands.get(pos).size() > 0) {
                                List<GraphTargetItem> exprCommaCommands = new ArrayList<>(caseCommaCommands.get(pos));
                                exprCommaCommands.add(expr);
                                expr = new CommaExpressionItem(dialect, null, expr.lineStartItem, exprCommaCommands);
                            }
                            caseValues.add(expr);
                        } else if (hasDefaultBranch && pos == defaultBranch) {
                            // The index selector retains the original default
                            // position even when it shares a body with cases.
                            caseValues.add(new DefaultItem(dialect));
                        } else {
                            pos++;
                            continue;
                        }
                        caseBodyParts.add(getNextParts(localData, part).get(i));
                        pos++;
                    }
                    Reference<GraphPart> nextRef = new Reference<>(null);
                    Reference<GraphTargetItem> tiRef = new Reference<>(null);
                    makeAllCommands(currentRet, stack);
                    SwitchItem sw = handleSwitch(switchedItem, originalSwitchedItem.getSrc(), foundGotos, partCodes, partCodePos, visited, allParts, stack, stopPart, stopPartKind, loops, throwStates, localData, staticOperation, path,
                            caseValues, defaultPart, caseBodyParts, nextRef, tiRef, hasEmptyStackPops);
                    sw.additionalDefaultPosition = additionalDefaultPosition;
                    sw.additionalDefaultValues = additionalDefaultValues;
                    GraphPart next = nextRef.getVal();
                    checkSwitch(localData, sw, caseExpressionOtherSides.values(), currentRet);
                    currentRet.add(sw);
                    if (next != null) {
                        if (tiRef.getVal() != null) {
                            ret.add(tiRef.getVal());
                        } else {
                            nextOnePart = next;
                            //printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, localData, stack, allParts, part, next, stopPart, stopPartKind, loops, throwStates, currentRet, staticOperation, path, recursionLevel + 1);
                        }
                    }
                    pos++;
                } //else

                if (nextOnePart == null && getNextParts(localData, part).size() == 2 && !partIsSwitch(part)) {
                    GraphTargetItem expr = getIfExpression(localData, stack, currentRet);

                    if (nextOnePart == null) {

                        List<GraphPart> nps;
                        nps = getNextParts(localData, part);
                        boolean isEmpty = nps.get(0) == nps.get(1);

                        GraphPart next = getCommonPart(localData, part, nps, loops, throwStates);
                        GraphPart sharedExit = null;
                        if (next != null && localData.secondPassData != null
                                && !localData.secondPassData.gotoTargetIps.isEmpty()
                                && !localData.secondPassData.gotoTargetIps.contains(next.start)
                                && isTerminalExitPart(localData, next, throwStates)) {
                            for (GraphPart candidate : allParts) {
                                if (!localData.secondPassData.gotoTargetIps.contains(candidate.start)
                                        || !isTerminalExitPart(localData, candidate, throwStates)) {
                                    continue;
                                }
                                boolean common = true;
                                for (GraphPart branch : nps) {
                                    if (branch != candidate && !branch.leadsTo(localData, this, code, candidate, loops, throwStates, false)) {
                                        common = false;
                                        break;
                                    }
                                }
                                if (common) {
                                    if (sharedExit != null) {
                                        sharedExit = null;
                                        break;
                                    }
                                    sharedExit = candidate;
                                }
                            }
                        }

                        /*
                        Detect forward jumps (breaks) in always-break loops.                                                
                         */
                        if (localData.secondPassData != null) {
                            if (next != null) {
                                Set<GraphPart> ig = new HashSet<>();
                                Set<GraphPartEdge> backEdges = new HashSet<>();
                                for (Loop el : loops) {
                                    for (GraphPart be : el.backEdges) {
                                        backEdges.add(new GraphPartEdge(be, el.loopContinue));
                                    }
                                    if (el.phase == 1) {
                                        if (el.loopContinue != null) {
                                            ig.add(el.loopContinue);
                                        }
                                        if (el.loopBreak != null) {
                                            ig.add(el.loopBreak);
                                        }
                                    }
                                }

                                Deque<GraphPart> s = new ArrayDeque<>();
                                s.push(next);
                                Set<GraphPart> v = new HashSet<>();
                                //Reachability from part, valid until loops change
                                BitSet partReachable = null;
                                loops:
                                while (!s.isEmpty()) {
                                    GraphPart p = s.poll();
                                    v.add(p);
                                    if (p == part) {
                                        continue;
                                    }
                                    for (GraphPart r : p.refs) {
                                        // #2636
                                        GraphPartEdge edge = new GraphPartEdge(r, p);
                                        if (backEdges.contains(edge)) {
                                            continue;
                                        }
                                        // also #2636
                                        if (partReachable == null) {
                                            partReachable = part.getReachableParts(localData, this, code, loops, throwStates, true /*IMPORTANT*/);
                                        }
                                        if (!partReachable.get(getReachabilityPartIndex(r))) {
                                            continue;
                                        }

                                        if (r == part) {
                                            continue;
                                        }
                                        if (ig.contains(r)) {
                                            continue;
                                        }
                                        if (v.contains(r)) {
                                            continue;
                                        }

                                        List<GraphPart> pn = getNextParts(localData, r);
                                        for (GraphPart n : pn) {
                                            if (v.contains(n)) {
                                                continue;
                                            }
                                            if (!n.leadsTo(localData, this, code, next, loops, throwStates, true /*IMPORTANT*/)) {
                                                GraphPart n2 = getCommonPart(localData, r, Arrays.asList(next, n), loops, throwStates);
                                                if (n2 == null && !ig.contains(next) && !ig.contains(n)
                                                        && localData.secondPassData.gotoTargetIps.contains(next.start)
                                                        && isTerminalExitPart(localData, n, throwStates)) {
                                                    // A return/uncaught throw has no common continuation.
                                                    // Keep that exit inside the block and break to the shared tail.
                                                    n2 = next;
                                                }
                                                if (n2 == null && sharedExit != null && !ig.contains(sharedExit)
                                                        && n.leadsTo(localData, this, code, sharedExit, loops, throwStates, true)) {
                                                    // Leave the other terminal exit inside the block,
                                                    // and break to the return shared by these branches.
                                                    n2 = sharedExit;
                                                }
                                                if (n2 != null && n2.start < code.size()) {
                                                    //System.err.println("Found block: start = " + part + ", break = " + n2 + ", exit = " + r);
                                                    //System.err.println("next = " + next);
                                                    //System.err.println("n = " + n + " does not lead to next");

                                                    Loop el = new Loop(loops.size(), part, n2);
                                                    el.phase = 1;
                                                    loops.add(el);
                                                    partReachable = null;

                                                    ig.add(n2);
                                                    List<GraphTargetItem> commands = new GraphPartMarkedArrayList<>();
                                                    UniversalLoopItem newLoopItem = new UniversalLoopItem(dialect, null, null, el, commands);
                                                    currentRet.add(newLoopItem);

                                                    if (currentLoop != null) {
                                                        //System.err.println("handling parent loop");
                                                        //handleLoop(hasEmptyStackPops, loopItem, li, currentLoop, loopTypeFound, doWhileCandidate, precontinueCommands, foundGotos, partCodes, partCodePos, visited, localData, allParts, null /*??*/, stopPart, stopPartKind, loops, throwStates, ret, staticOperation, path, recursionLevel, sPreLoop);
                                                        handleLoop(hasEmptyStackPops, new LoopLocalData(null, isLoop, loopItem, li, currentLoop, loopTypeFound, doWhileCandidate, precontinueCommands, stopPart, stopPartKind, ret, sPreLoop), foundGotos, partCodes, partCodePos, visited, localData, allParts, loops, throwStates, staticOperation, path, recursionLevel);
                                                        currentLoop.phase = 1;
                                                    }
                                                    loopItem = newLoopItem;
                                                    li = loopItem;
                                                    loopTypeFound = true;
                                                    doWhileCandidate = false;
                                                    precontinueCommands = new GraphPartMarkedArrayList<>();
                                                    sPreLoop = createTranslateStack(path);
                                                    currentLoop = el;
                                                    ret = currentRet;
                                                    currentRet = commands;
                                                    isLoop = true;
                                                    if (!ig.contains(next)) {
                                                        s.clear();
                                                        s.push(next);
                                                        v.clear();
                                                        continue loops;
                                                    }
                                                }
                                            }
                                        }
                                        s.push(r);
                                    }
                                }
                            }
                        }

                        TranslateStack trueStack = (TranslateStack) stack.clone();
                        TranslateStack falseStack = (TranslateStack) stack.clone();

                        //hack for as1/2 for..in to get enumeration through
                        GraphTargetItem topBsr = !stack.isEmpty() && (stack.peek() instanceof BranchStackResistant) ? stack.peek() : null;
                        trueStack.clear();
                        falseStack.clear();
                        if (topBsr != null) {
                            trueStack.add(topBsr);
                            falseStack.add(topBsr);
                        }
                        if (isEmpty) {
                            next = nps.get(0);
                        }
                        boolean hasOnTrue = nps.get(1) != next;
                        boolean hasOnFalse = nps.get(0) != next;

                        if (nps.get(1).start >= code.size()) {
                            next = null;
                            hasOnTrue = true;
                            hasOnFalse = true;
                        } else if (nps.get(0).start >= code.size()) {
                            next = null;
                            hasOnTrue = true;
                            hasOnFalse = true;
                        }

                        List<GraphPart> stopPart2 = new ArrayList<>(stopPart);
                        List<StopPartKind> stopPartKind2 = new ArrayList<>(stopPartKind);

                        if ((!isEmpty) && (next != null)) {
                            stopPart2.add(next);
                            stopPartKind2.add(StopPartKind.BLOCK_CLOSE);
                        }

                        List<GraphTargetItem> onTrue = new ArrayList<>();
                        if (!isEmpty && hasOnTrue) {
                            onTrue = printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, prepareBranchLocalData(localData), trueStack, allParts, part, nps.get(1), stopPart2, stopPartKind2, loops, throwStates, null, staticOperation, path, recursionLevel + 1);
                        }
                        List<GraphTargetItem> onFalse = new ArrayList<>();

                        if (!isEmpty && hasOnFalse) {
                            onFalse = printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, prepareBranchLocalData(localData), falseStack, allParts, part, nps.get(0), stopPart2, stopPartKind2, loops, throwStates, null, staticOperation, path, recursionLevel + 1);
                        }
                        //List<GraphTargetItem> out2 = new ArrayList<>();
                        //makeAllCommands(out2, stack);
                        //When both branches leave the same number of values on stack, it is a ternar
                        //operator candidate and these values must not be filtered out
                        int bsrCount = topBsr != null ? 1 : 0;
                        boolean branchesLeaveValues = trueStack.size() > bsrCount && trueStack.size() == falseStack.size();
                        makeAllBranchCommands(onTrue, trueStack, branchesLeaveValues);
                        makeAllBranchCommands(onFalse, falseStack, branchesLeaveValues);
                        GraphTargetItem addAfterIf = null;
                        if (!onTrue.isEmpty() && !onFalse.isEmpty()
                                && (onTrue.get(onTrue.size() - 1) instanceof ContinueItem)
                                && (onFalse.get(onFalse.size() - 1) instanceof ContinueItem)) {
                            ContinueItem contTrue = (ContinueItem) onTrue.get(onTrue.size() - 1);
                            ContinueItem contFalse = (ContinueItem) onFalse.get(onFalse.size() - 1);
                            if (contTrue.loopId == contFalse.loopId) {
                                onTrue.remove(onTrue.size() - 1);
                                onFalse.remove(onFalse.size() - 1);
                                addAfterIf = contTrue;
                            }
                        }

                        List<GraphTargetItem> filteredOnTrue = onTrue;
                        List<GraphTargetItem> filteredOnFalse = onFalse;

                        if (!isEmpty(filteredOnTrue) && !isEmpty(filteredOnFalse)
                                && (filteredOnTrue.get(filteredOnTrue.size() - 1) instanceof PushItem)
                                && (filteredOnFalse.get(filteredOnFalse.size() - 1) instanceof PushItem)
                                && canBeCommaised(filteredOnTrue) && canBeCommaised(filteredOnFalse)) {
                            GraphTargetItem ternarOnTrue;
                            if (filteredOnTrue.size() > 1) {
                                filteredOnTrue.set(filteredOnTrue.size() - 1, filteredOnTrue.get(filteredOnTrue.size() - 1).value); // replace Pushitem with its value
                                ternarOnTrue = new CommaExpressionItem(dialect, null, null, filteredOnTrue);
                            } else {
                                ternarOnTrue = filteredOnTrue.get(0).value;
                            }
                            GraphTargetItem ternarOnFalse;
                            if (filteredOnFalse.size() > 1) {
                                filteredOnFalse.set(filteredOnFalse.size() - 1, filteredOnFalse.get(filteredOnFalse.size() - 1).value); // replace Pushitem with its value                            
                                ternarOnFalse = new CommaExpressionItem(dialect, null, null, filteredOnFalse);
                            } else {
                                ternarOnFalse = filteredOnFalse.get(0).value;
                            }
                            TernarOpItem top = new TernarOpItem(dialect, null, localData.lineStartInstruction, expr.invert(null), ternarOnTrue, ternarOnFalse);
                            stack.push(handleTernar(top, localData));
                            // Both branches produce their own value without consuming earlier stack values.
                            // Keep those values reachable at this join, before any intervening assignments.
                            if (next != null && next.refs.size() == 2 && topBsr == null
                                    && filteredOnTrue.size() == 1 && filteredOnFalse.size() == 1
                                    && !containsStackOperations(top)) {
                                expressionStackJoin = next;
                            }
                        } else {
                            boolean isIf = true;
                            //If the ontrue is empty, switch ontrue and onfalse
                            if (filteredOnTrue.isEmpty() && !filteredOnFalse.isEmpty()) {
                                expr = expr.invert(null);
                                List<GraphTargetItem> tmp = onTrue;
                                onTrue = onFalse;
                                onFalse = tmp;
                                //tmp = filteredOnTrue;
                                filteredOnTrue = filteredOnFalse;
                                //filteredOnFalse = tmp;
                            }
                            int last = filteredOnTrue.size() - 1;
                            GraphTargetItem shortCircuitRightSide = getShortCircuitRightSide(filteredOnTrue);
                            GraphTargetItem shortCircuitCondition = expr;
                            if (shortCircuitRightSide != null) {
                                shortCircuitCondition = prepareShortCircuitCondition(expr, currentRet, stack);
                            }
                            if (!stack.isEmpty() && last >= 0 && filteredOnTrue.get(0) instanceof PopItem
                                    && (last == 0 || shortCircuitRightSide != null)) {
                                if (last > 0) {
                                    GraphTargetItem rightSide = shortCircuitRightSide;
                                    GraphTargetItem originalPrevExpr = stack.pop();
                                    GraphTargetItem prevExpr = originalPrevExpr;
                                    GraphTargetItem leftSide = shortCircuitCondition.getNotCoercedNoDup();
                                    GraphTargetItem invertedLeftSide = leftSide;
                                    if (invertedLeftSide instanceof NotItem) {
                                        invertedLeftSide = ((NotItem) invertedLeftSide).value;
                                    } else {
                                        invertedLeftSide = invertedLeftSide.invert(null);
                                    }

                                    // Some AVM1 compilers evaluate the same condition twice
                                    // instead of duplicating its value. No intervening output
                                    // or side effects may change the second evaluation.
                                    boolean canMatchRepeatedCondition = !(prevExpr instanceof HasTempIndex)
                                            && !(leftSide instanceof HasTempIndex)
                                            && prevExpr.outputPos >= 0 && prevExpr.outputPos == leftSide.outputPos
                                            && !prevExpr.hasSideEffect() && !leftSide.hasSideEffect();
                                    prevExpr = prevExpr.getThroughDuplicate();

                                    boolean hideEmptyTrueFalse = true;

                                    if (leftSide instanceof DuplicateItem
                                            || leftSide.getNotCoerced() == prevExpr
                                            || (canMatchRepeatedCondition && leftSide.getNotCoerced().valueEquals(prevExpr))) {
                                        prevExpr = getShortCircuitLeftSide(originalPrevExpr, leftSide, currentRet, stack);
                                        isIf = false;
                                        if (hideEmptyTrueFalse && prevExpr.getNotCoercedNoDup() instanceof FalseItem) {
                                            stack.push(rightSide);
                                        } else if (hideEmptyTrueFalse && rightSide.getNotCoercedNoDup() instanceof FalseItem
                                                && isBooleanValue(prevExpr)) {
                                            stack.push(prevExpr);
                                        } else {
                                            stack.push(new OrItem(dialect, null, localData.lineStartInstruction, prevExpr, rightSide));
                                        }
                                    } else if (invertedLeftSide.getNotCoercedNoDup() instanceof DuplicateItem
                                            || invertedLeftSide.getNotCoerced() == prevExpr
                                            || (canMatchRepeatedCondition && invertedLeftSide.getNotCoerced().valueEquals(prevExpr))) {
                                        prevExpr = getShortCircuitLeftSide(originalPrevExpr, invertedLeftSide.getNotCoercedNoDup(), currentRet, stack);
                                        isIf = false;
                                        if (hideEmptyTrueFalse && prevExpr.getNotCoercedNoDup() instanceof TrueItem) {
                                            stack.push(rightSide);
                                        } else if (hideEmptyTrueFalse && rightSide.getNotCoercedNoDup() instanceof TrueItem
                                                && isBooleanValue(prevExpr)) {
                                            stack.push(prevExpr);
                                        } else {
                                            stack.push(new AndItem(dialect, null, localData.lineStartInstruction, prevExpr, rightSide));
                                        }
                                    } else if (prevExpr instanceof FalseItem) {
                                        isIf = false;
                                        leftSide = leftSide.invert(null);

                                        if (hideEmptyTrueFalse && leftSide.getNotCoercedNoDup() instanceof TrueItem) {
                                            stack.push(rightSide);
                                        } else if (hideEmptyTrueFalse && rightSide.getNotCoercedNoDup() instanceof TrueItem) {
                                            stack.push(leftSide);
                                        } else {
                                            stack.push(new AndItem(dialect, null, localData.lineStartInstruction, leftSide, rightSide));
                                        }
                                    } else if (prevExpr instanceof TrueItem) {
                                        isIf = false;
                                        if (hideEmptyTrueFalse && leftSide.getNotCoercedNoDup() instanceof FalseItem) {
                                            stack.push(rightSide);
                                        } else if (hideEmptyTrueFalse && rightSide.getNotCoercedNoDup() instanceof FalseItem) {
                                            stack.push(leftSide);
                                        } else {
                                            stack.push(new OrItem(dialect, null, localData.lineStartInstruction, leftSide, rightSide));
                                        }
                                    } else {
                                        stack.push(originalPrevExpr); //push it back
                                        //Still unstructured
                                    }
                                } else {
                                    isIf = false;
                                }
                            }

                            if (isIf) {
                                makeAllCommands(currentRet, stack);
                                IfItem b = new IfItem(dialect, null, localData.lineStartInstruction, expr.invert(null), onTrue, onFalse);
                                b.decisionPart = part;
                                b.onTruePart = nps.get(0);
                                b.onFalsePart = nps.get(1);
                                currentRet.add(b);
                                if (processSubBlk(b, null)) {
                                    stack.push(new PopItem(dialect, null, localData.lineStartInstruction));
                                }
                            }
                        }
                        if (addAfterIf != null) {
                            currentRet.add(addAfterIf);
                        }
                        //currentRet.addAll(out2);
                        if (next != null) {
                            nextOnePart = next; //printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, localData, stack, allParts, part, next, stopPart, stopPartKind, loops, throwStates, currentRet, staticOperation, path, recursionLevel + 1);
                            //currentRet.addAll();
                        }
                    }
                }  //else
                if (nextOnePart == null && getNextParts(localData, part).size() == 1) {
                    nextOnePart = getNextParts(localData, part).get(0);
                }

                if (getNextParts(localData, part).isEmpty()) {
                    makeAllCommands(currentRet, stack);
                }

                if (nextOnePart != null) {
                    //printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, localData, stack, allParts, part, nextOnePart, stopPart, stopPartKind, loops, throwStates, currentRet, staticOperation, path, recursionLevel + 1);
                    //nextOnePart = null;
                }

            }

            if (nextOnePart != null) {
                if (isLoop) {
                    loopStack.push(new LoopLocalData(part, isLoop, loopItem, li, currentLoop, loopTypeFound, doWhileCandidate, precontinueCommands, stopPart, stopPartKind, ret, sPreLoop));
                }
                parent = part;
                part = nextOnePart;
                nextOnePart = null;
                isLoop = false;
                li = null;
                currentLoop = null;
                loopTypeFound = false;
                doWhileCandidate = false;
                precontinueCommands = null;
                ret = currentRet;
                sPreLoop = null;
                continue;
            }

            if (isLoop) {
                loopStack.push(new LoopLocalData(part, isLoop, loopItem, li, currentLoop, loopTypeFound, doWhileCandidate, precontinueCommands, stopPart, stopPartKind, ret, sPreLoop));
            }
            break;
        }

        while (!loopStack.isEmpty()) {
            LoopLocalData loopLocalData = loopStack.pop();
            if (loopLocalData.isLoop && loopLocalData.loopItem != null && loopLocalData.currentLoop != null) {
                handleLoop(hasEmptyStackPops, loopLocalData, foundGotos, partCodes, partCodePos, visited, localData, allParts, loops, throwStates, staticOperation, path, recursionLevel);
            }
        }

        return originalRet;
    }

    private class LoopLocalData {

        UniversalLoopItem loopItem;
        boolean isLoop;
        LoopItem li;
        Loop currentLoop;
        boolean loopTypeFound;
        boolean doWhileCandidate;
        List<GraphTargetItem> precontinueCommands;
        GraphPart part;
        List<GraphPart> stopPart;
        List<StopPartKind> stopPartKind;
        List<GraphTargetItem> ret;
        TranslateStack sPreLoop;

        public LoopLocalData(GraphPart part, boolean isLoop, UniversalLoopItem loopItem, LoopItem li, Loop currentLoop, boolean loopTypeFound, boolean doWhileCandidate, List<GraphTargetItem> precontinueCommands, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<GraphTargetItem> ret, TranslateStack sPreLoop) {
            this.isLoop = isLoop;
            this.loopItem = loopItem;
            this.li = li;
            this.currentLoop = currentLoop;
            this.loopTypeFound = loopTypeFound;
            this.doWhileCandidate = doWhileCandidate;
            this.precontinueCommands = precontinueCommands;
            this.part = part;
            this.stopPart = stopPart;
            this.stopPartKind = stopPartKind;
            this.ret = ret;
            this.sPreLoop = sPreLoop;
        }
    }

    private void handleLoop(Reference<Boolean> hasEmptyStackPops,
            LoopLocalData loopLocalData,
            List<GotoItem> foundGotos,
            Map<GraphPart, List<GraphTargetItem>> partCodes,
            Map<GraphPart, Integer> partCodePos,
            Set<GraphPart> visited,
            BaseLocalData localData,
            Set<GraphPart> allParts,
            List<Loop> loops, List<ThrowState> throwStates,
            int staticOperation, String path, int recursionLevel
    ) throws InterruptedException {
        processIfs(loopLocalData.loopItem.commands);
        processSwitches(loopLocalData.loopItem.commands, loopLocalData.currentLoop.id);
        processOther(loopLocalData.loopItem.commands, loopLocalData.currentLoop.id);

        checkContinueAtTheEnd(loopLocalData.loopItem.commands, loopLocalData.currentLoop);

        //DoWhile based on precontinue
        if (!loopLocalData.loopTypeFound && (!loopLocalData.loopItem.commands.isEmpty())) {
            List<List<GraphTargetItem>> continueCommands1 = new ArrayList<>();
            getContinuesCommands(loopLocalData.loopItem.commands, continueCommands1, loopLocalData.currentLoop.id);
            if (!continueCommands1.isEmpty() && loopLocalData.doWhileCandidate) {
                int index = loopLocalData.ret.indexOf(loopLocalData.loopItem);
                loopLocalData.ret.remove(index);
                IfItem ifi = (IfItem) loopLocalData.precontinueCommands.remove(loopLocalData.precontinueCommands.size() - 1);
                List<GraphTargetItem> exprList = new ArrayList<>(loopLocalData.precontinueCommands);
                boolean invert = false;
                if (((ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof BreakItem) && (((BreakItem) ifi.onTrue.get(0)).loopId == loopLocalData.currentLoop.id))
                        && ((ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof ContinueItem) && (((ContinueItem) ifi.onFalse.get(0)).loopId == loopLocalData.currentLoop.id))) {
                    invert = true;
                }

                GraphTargetItem expr = ifi.expression;
                if (invert) {
                    expr = expr.invert(null);
                }
                exprList.add(expr);
                loopLocalData.ret.add(index, loopLocalData.li = new DoWhileItem(dialect, null, expr.getLineStartItem(), loopLocalData.currentLoop, loopLocalData.loopItem.commands, exprList));
                loopLocalData.loopTypeFound = true;
            }
        }

        //Loop with condition at the beginning (While)
        if (!loopLocalData.loopTypeFound && (!loopLocalData.loopItem.commands.isEmpty())) {
            if (loopLocalData.loopItem.commands.get(0) instanceof IfItem) {
                IfItem ifi = (IfItem) loopLocalData.loopItem.commands.get(0);

                List<GraphTargetItem> bodyBranch = null;
                boolean inverted = false;
                boolean breakpos2 = false;
                BreakItem addBreakItem = null;
                ContinueItem addContinueItem = null;
                if ((ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof BreakItem)) {
                    BreakItem bi = (BreakItem) ifi.onTrue.get(0);
                    if (bi.loopId == loopLocalData.currentLoop.id) {
                        bodyBranch = ifi.onFalse;
                        inverted = true;
                    }
                } else if ((ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof BreakItem)) {
                    BreakItem bi = (BreakItem) ifi.onFalse.get(0);
                    if (bi.loopId == loopLocalData.currentLoop.id) {
                        bodyBranch = ifi.onTrue;
                    }
                } else if (loopLocalData.loopItem.commands.size() == 2
                        && (loopLocalData.loopItem.commands.get(1) instanceof BreakItem)
                        && ifi.onFalse.isEmpty()
                        && !ifi.onTrue.isEmpty()) {
                    BreakItem bi = (BreakItem) loopLocalData.loopItem.commands.get(1);
                    if (ifi.onTrue.isEmpty()) {
                        inverted = true;
                    }
                    bodyBranch = inverted ? ifi.onFalse : ifi.onTrue;
                    breakpos2 = true;
                    if (bi.loopId != loopLocalData.currentLoop.id) { //it's break of another parent loop
                        addBreakItem = bi; //we must add it after the loop
                    } else {
                        if (!(bodyBranch.get(bodyBranch.size() - 1) instanceof ContinueItem)
                                && !(bodyBranch.get(bodyBranch.size() - 1) instanceof BreakItem)
                                && !(bodyBranch.get(bodyBranch.size() - 1) instanceof ExitItem)) {
                            bodyBranch.add(loopLocalData.loopItem.commands.get(1));
                        }
                    }
                }
                /*else if ((ifi.onTrue.size() == 1)
                        && (ifi.onTrue.get(0) instanceof ContinueItem)
                        && (((ContinueItem) ifi.onTrue.get(0)).loopId != currentLoop.id)) {
                    addContinueItem = (ContinueItem) ifi.onTrue.get(0);
                    bodyBranch = ifi.onFalse;
                    inverted = true;
                } else if ((ifi.onFalse.size() == 1)
                        && (ifi.onFalse.get(0) instanceof ContinueItem)
                        && (((ContinueItem) ifi.onFalse.get(0)).loopId != currentLoop.id)) {
                    addContinueItem = (ContinueItem) ifi.onFalse.get(0);
                    bodyBranch = ifi.onTrue;
                } else if (loopItem.commands.size() == 2
                        && (loopItem.commands.get(1) instanceof ContinueItem)
                        && (((ContinueItem) loopItem.commands.get(1)).loopId != currentLoop.id)) {
                    addContinueItem = (ContinueItem) loopItem.commands.get(1);
                    if (ifi.onTrue.isEmpty()) {
                        inverted = true;
                    }
                    bodyBranch = inverted ? ifi.onFalse : ifi.onTrue;
                    breakpos2 = true;
                }*/
                if (bodyBranch != null) { //FIXME
                    int index = loopLocalData.ret.indexOf(loopLocalData.loopItem);
                    loopLocalData.ret.remove(index);
                    List<GraphTargetItem> exprList = new ArrayList<>();
                    GraphTargetItem expr = ifi.expression;
                    if (inverted) {
                        if (expr instanceof LogicalOpItem) {
                            expr = ((LogicalOpItem) expr).invert(null);
                        } else {
                            expr = new NotItem(dialect, null, expr.getLineStartItem(), expr);
                        }
                    }
                    exprList.add(expr);
                    List<GraphTargetItem> commands = new ArrayList<>();
                    commands.addAll(bodyBranch);
                    loopLocalData.loopItem.commands.remove(0);
                    if (breakpos2) {
                        loopLocalData.loopItem.commands.remove(0); //remove that break too
                    }
                    commands.addAll(loopLocalData.loopItem.commands);
                    checkContinueAtTheEnd(commands, loopLocalData.currentLoop);
                    List<GraphTargetItem> finalComm = new ArrayList<>();

                    //findGotoTargets - comment this out:
                    if (!loopLocalData.precontinueCommands.isEmpty()) {

                        List<List<GraphTargetItem>> continueCommands = new ArrayList<>();
                        getContinuesCommands(commands, continueCommands, loopLocalData.currentLoop.id);

                        if (continueCommands.isEmpty()) {
                            commands.addAll(loopLocalData.precontinueCommands);
                            loopLocalData.precontinueCommands = new ArrayList<>();

                            //Single continue and there is break/continue/return/throw at end of the commands
                        } else if (!commands.isEmpty() && continueCommands.size() == 1) {
                            GraphTargetItem lastItem = commands.get(commands.size() - 1);
                            if ((lastItem instanceof BreakItem) || (lastItem instanceof ContinueItem) || (lastItem instanceof ExitItem)) {
                                continueCommands.get(0).addAll(continueCommands.get(0).size() - 1, loopLocalData.precontinueCommands);
                                loopLocalData.precontinueCommands = new ArrayList<>();
                            }
                        }

                        finalComm.addAll(loopLocalData.precontinueCommands);
                    }
                    if (!finalComm.isEmpty()) {
                        loopLocalData.ret.add(index, loopLocalData.li = new ForItem(dialect, expr.getSrc(), expr.getLineStartItem(), loopLocalData.currentLoop, new ArrayList<>(), exprList.get(exprList.size() - 1), finalComm, commands));
                    } else {
                        loopLocalData.ret.add(index, loopLocalData.li = new WhileItem(dialect, expr.getSrc(), expr.getLineStartItem(), loopLocalData.currentLoop, exprList, commands));
                    }
                    if (addBreakItem != null) {
                        loopLocalData.ret.add(index + 1, addBreakItem);
                    }
                    if (addContinueItem != null) {
                        loopLocalData.ret.add(index + 1, addContinueItem);
                    }

                    loopLocalData.loopTypeFound = true;
                }
            }
        }

        if (!loopLocalData.loopTypeFound && !loopLocalData.precontinueCommands.isEmpty()) {
            List<List<GraphTargetItem>> continueCommands = new ArrayList<>();
            getContinuesCommands(loopLocalData.loopItem.commands, continueCommands, loopLocalData.currentLoop.id);
            if (continueCommands.isEmpty()) {
                loopLocalData.loopItem.commands.addAll(loopLocalData.precontinueCommands);
            } else {
                // A continue skips the end of a while loop, but it executes the update of a for loop.
                loopLocalData.li = new ForItem(dialect, null, null, loopLocalData.currentLoop, new ArrayList<>(),
                        new TrueItem(dialect, null, null), loopLocalData.precontinueCommands, loopLocalData.loopItem.commands);
                loopLocalData.ret.set(loopLocalData.ret.indexOf(loopLocalData.loopItem), loopLocalData.li);
                loopLocalData.loopTypeFound = true;
            }
        }

        //Loop with condition at the end (Do..While)
        //A continue here jumps to the start of the body, in do..while it would evaluate the condition.
        if (!loopLocalData.loopTypeFound && (!loopLocalData.loopItem.commands.isEmpty())
                && !hasContinue(loopLocalData.loopItem.commands.subList(0, loopLocalData.loopItem.commands.size() - 1), loopLocalData.currentLoop.id)) {
            if (loopLocalData.loopItem.commands.get(loopLocalData.loopItem.commands.size() - 1) instanceof IfItem) {
                IfItem ifi = (IfItem) loopLocalData.loopItem.commands.get(loopLocalData.loopItem.commands.size() - 1);
                List<GraphTargetItem> bodyBranch = null;
                boolean inverted = false;
                if ((ifi.onTrue.size() == 1) && (ifi.onTrue.get(0) instanceof BreakItem)) {
                    BreakItem bi = (BreakItem) ifi.onTrue.get(0);
                    if (bi.loopId == loopLocalData.currentLoop.id) {
                        bodyBranch = ifi.onFalse;
                        inverted = true;
                    }
                } else if ((ifi.onFalse.size() == 1) && (ifi.onFalse.get(0) instanceof BreakItem)) {
                    BreakItem bi = (BreakItem) ifi.onFalse.get(0);
                    if (bi.loopId == loopLocalData.currentLoop.id) {
                        bodyBranch = ifi.onTrue;
                    }
                }
                if (bodyBranch != null) {
                    //Condition at the beginning
                    int index = loopLocalData.ret.indexOf(loopLocalData.loopItem);
                    if (index > -1) {
                        loopLocalData.ret.remove(index);
                        List<GraphTargetItem> exprList = new ArrayList<>();
                        GraphTargetItem expr = ifi.expression;
                        if (inverted) {
                            expr = expr.invert(null);
                        }

                        checkContinueAtTheEnd(bodyBranch, loopLocalData.currentLoop);

                        List<GraphTargetItem> commands = new ArrayList<>();

                        if (!bodyBranch.isEmpty()) {
                            loopLocalData.ret.add(index, loopLocalData.loopItem);
                        } else {
                            loopLocalData.loopItem.commands.remove(loopLocalData.loopItem.commands.size() - 1);
                            commands.addAll(loopLocalData.loopItem.commands);
                            commands.addAll(bodyBranch);
                            exprList.add(expr);
                            checkContinueAtTheEnd(commands, loopLocalData.currentLoop);
                            loopLocalData.ret.add(index, loopLocalData.li = new DoWhileItem(dialect, null, exprList.get(0).getLineStartItem(), loopLocalData.currentLoop, commands, exprList));
                        }

                        loopLocalData.loopTypeFound = true;
                    }
                }
            }
        }

        if (!loopLocalData.loopTypeFound) {
            checkContinueAtTheEnd(loopLocalData.loopItem.commands, loopLocalData.currentLoop);
        }
        loopLocalData.currentLoop.phase = 2;

        GraphTargetItem replaced = checkLoop(loopLocalData.ret, loopLocalData.li, localData, loops, throwStates, loopLocalData.sPreLoop);
        if (replaced != loopLocalData.li) {
            int index = loopLocalData.ret.indexOf(loopLocalData.li);
            loopLocalData.ret.remove(index);
            if (replaced != null) {
                loopLocalData.ret.add(index, replaced);
            }
        }

        if (loopLocalData.currentLoop.loopBreak != null) {
            printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, localData, loopLocalData.sPreLoop, allParts, loopLocalData.part, loopLocalData.currentLoop.loopBreak, loopLocalData.stopPart, loopLocalData.stopPartKind, loops, throwStates, loopLocalData.ret, staticOperation, path, recursionLevel + 1);
        }
    }

    /**
     * Checks switch statement. Override this method to add custom switch
     * handling.
     *
     * @param localData Local data
     * @param switchItem Switch item
     * @param otherSides Other sides
     * @param output Output
     */
    protected void checkSwitch(BaseLocalData localData, SwitchItem switchItem, Collection<? extends GraphTargetItem> otherSides, List<GraphTargetItem> output) {

    }

    /**
     * Checks all parts of the graph after they are populated. Override this
     * method to add custom checks.
     *
     * @param allBlocks All blocks
     */
    protected void checkGraph(List<GraphPart> allBlocks) {
    }

    /**
     * Checks IP and allows to modify it. Override this method to add custom IP
     * checks.
     *
     * @param ip Current IP
     * @return New IP
     */
    protected int checkIp(int ip) {
        return ip;
    }

    /**
     * Searches for part by IP.
     *
     * @param ip IP
     * @param allParts All parts
     * @return Part
     */
    public GraphPart searchPart(int ip, Collection<? extends GraphPart> allParts) {
        if (ip < 0) {
            return null;
        }
        for (GraphPart p : allParts) {
            if (ip >= p.start && ip <= p.end) {
                return p;
            }
        }
        return null;
    }

    private void flattenJumps(List<GraphPart> heads, List<GraphPart> allBlocks) {
        boolean modified;
        do {
            modified = false;
            for (int i = 0; i < allBlocks.size(); i++) {
                GraphPart part = allBlocks.get(i);
                if (heads.contains(part)) {
                    continue;
                }
                if (part.getHeight() != 1) {
                    continue;
                }
                if (part.start < 0) {
                    continue;
                }
                if (part.start >= code.size()) {
                    continue;
                }
                if (!code.get(part.start).isJump()) {
                    continue;
                }

                if (part.nextParts.size() != 1) {
                    continue;
                }

                GraphPart nextPart = part.nextParts.get(0);
                if (nextPart == part) {
                    continue;
                }

                for (GraphPart r : part.refs) {
                    while (true) {
                        int ind = r.nextParts.indexOf(part);
                        if (ind == -1) {
                            break;
                        }
                        r.nextParts.set(ind, nextPart);
                    }

                }

                nextPart.refs.remove(part);
                nextPart.refs.addAll(part.refs);
                allBlocks.remove(i);
                modified = true;
            }
        } while (modified);
    }

    /**
     * Makes connected set of GraphParts from GraphSource.
     *
     * @param code Graph source
     * @param allBlocks All blocks to populate parts into.
     * @param exceptions Exceptions
     * @return List of entry points
     * @throws InterruptedException On interrupt
     */
    public List<GraphPart> makeGraph(GraphSource code, List<GraphPart> allBlocks, List<GraphException> exceptions) throws InterruptedException {
        List<Integer> alternateEntries = new ArrayList<>();
        for (GraphException ex : exceptions) {
            alternateEntries.add(ex.start);
            //alternateEntries.add(ex.end);
            alternateEntries.add(ex.target);
        }
        HashMap<Integer, List<Integer>> refs = code.visitCode(alternateEntries);
        List<GraphPart> gret = new ArrayList<>();
        boolean[] visited = new boolean[code.size()];

        Queue<MakeGraphWindow> q = new ArrayDeque<>();

        //ret.add(makeGraph(null, new GraphPath(), code, startIp, 0, allBlocks, refs, visited));
        q.offer(new MakeGraphWindow(null, new GraphPath(), startIp, 0));
        for (int pos : alternateEntries) {
            GraphPart e1 = new GraphPart(-1, -1);
            e1.path = new GraphPath("e");
            //ret.add(makeGraph(e1, new GraphPath("e"), code, pos, pos, allBlocks, refs, visited));
            q.offer(new MakeGraphWindow(e1, new GraphPath("e"), pos, pos));
        }

        loopq:
        while (!q.isEmpty()) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            MakeGraphWindow window = q.poll();
            GraphPart parent = window.parent;
            GraphPath path = window.path;
            int startIp = window.startIp;
            int lastIp = window.lastIp;

            int ip = startIp;
            GraphPart existingPart = searchPart(ip, allBlocks);
            if (existingPart != null) {
                if (parent != null) {
                    existingPart.refs.add(parent);
                    parent.nextParts.add(existingPart);
                }
                //return existingPart;
                continue;
            }
            GraphPart ret = new GraphPart(ip, -1);
            ret.path = path;
            GraphPart part = ret;
            if (parent != null) {
                ret.refs.add(parent);
                parent.nextParts.add(ret);
            }
            while (ip < code.size()) {
                int aip = checkIp(ip);
                if (ip >= code.size()) {
                    break;
                }
                if (aip >= code.size()) {
                    ip = aip;
                    break;
                }
                if (visited[ip] || ((ip != startIp) && (refs.get(ip).size() > 1))) {
                    part.end = lastIp;
                    GraphPart found = searchPart(aip, allBlocks);

                    allBlocks.add(part);

                    if (found != null) {
                        part.nextParts.add(found);
                        found.refs.add(part);
                        break;
                    } else {
                        GraphPart nextPart = new GraphPart(aip, -1);
                        nextPart.path = path;
                        part.nextParts.add(nextPart);
                        nextPart.refs.add(part);
                        part = nextPart;
                    }
                }
                visited[ip] = true;
                ip = aip;
                lastIp = ip;
                GraphSourceItem ins = code.get(ip);
                if (ins.isIgnored()) {
                    ip++;
                    continue;
                }
                if (ins instanceof GraphSourceItemContainer) {
                    GraphSourceItemContainer cnt = (GraphSourceItemContainer) ins;
                    if (ins instanceof Action) { //TODO: Remove dependency of AVM1
                        long endAddr = ((Action) ins).getAddress() + cnt.getHeaderSize();
                        for (long size : cnt.getContainerSizes()) {
                            endAddr += size;
                        }
                        ip = code.adr2pos(endAddr);

                        if ((ins instanceof ActionDefineFunction) || (ins instanceof ActionDefineFunction2)) {
                            part.end = lastIp;
                            allBlocks.add(part);
                            GraphPart nextGraphPart = new GraphPart(ip, -1);
                            nextGraphPart.path = path;
                            part.nextParts.add(nextGraphPart);
                            nextGraphPart.refs.add(part);
                            part = nextGraphPart;
                        }
                    }

                    continue;
                } else if (ins.isExit()) {
                    part.end = ip;
                    allBlocks.add(part);
                    break;
                } else if (ins.isJump()) {
                    part.end = ip;
                    allBlocks.add(part);
                    ip = ins.getBranches(code).get(0);
                    ip = checkIp(ip);
                    //makeGraph(part, path, code, ip, lastIp, allBlocks, refs, visited);
                    q.offer(new MakeGraphWindow(part, path, ip, lastIp));
                    lastIp = -1;
                    break;
                } else if (ins.isBranch()) {
                    part.end = ip;

                    allBlocks.add(part);
                    List<Integer> branches = ins.getBranches(code);
                    for (int i = 0; i < branches.size(); i++) {
                        //makeGraph(part, path.sub(i, ip), code, checkIp(branches.get(i)), ip, allBlocks, refs, visited);
                        q.offer(new MakeGraphWindow(part, path.sub(i, ip), checkIp(branches.get(i)), ip));
                    }
                    break;
                }
                ip++;
            }
            if ((part.end == -1) && (ip >= code.size())) {
                if (part.start == code.size()) {
                    part.end = code.size();
                    allBlocks.add(part);
                } else {
                    part.end = ip - 1;
                    for (GraphPart p : allBlocks) {
                        if (p.start == ip) {
                            p.refs.add(part);
                            part.nextParts.add(p);
                            allBlocks.add(part);
                            //return ret;
                            continue loopq;
                        }
                    }
                    GraphPart gp = new GraphPart(ip, ip);
                    allBlocks.add(gp);
                    gp.refs.add(part);
                    part.nextParts.add(gp);
                    allBlocks.add(part);
                }
            }
        }

        gret.add(searchPart(startIp, allBlocks));
        for (int pos : alternateEntries) {
            gret.add(searchPart(pos, allBlocks));
        }

        if (Configuration.autoDeobfuscate.get()) {
            flattenJumps(gret, allBlocks);
        }
        checkGraph(allBlocks);
        return gret;
    }

    private class MakeGraphWindow {

        GraphPart parent;
        GraphPath path;
        int startIp;
        int lastIp;

        public MakeGraphWindow(GraphPart parent, GraphPath path, int startIp, int lastIp) {
            this.parent = parent;
            this.path = path;
            this.startIp = startIp;
            this.lastIp = lastIp;
        }
    }

    /**
     * Converts list of TreeItems to string.
     *
     * @param tree List of TreeItem
     * @param writer Writer
     * @param localData Local data
     * @return Writer
     * @throws InterruptedException On interrupt
     */
    public static GraphTextWriter graphToString(List<GraphTargetItem> tree, GraphTextWriter writer, LocalData localData) throws InterruptedException {
        boolean lastNewLine = true;
        int tsize = tree.size();
        if (!tree.isEmpty() && (tree.get(tree.size() - 1) instanceof ScriptEndItem)) {
            tsize--;
        }
        for (int i = 0; i < tsize; i++) {
            GraphTargetItem ti = tree.get(i);
            if (!ti.isEmpty()) {
                if (ti.hasSingleNewLineAround() && !lastNewLine) {
                    writer.newLine();
                }
                ti.toStringSemicoloned(writer, localData);
                if (!ti.handlesNewLine()) {
                    if (!ti.comment.isEmpty()) {
                        writer.append(" //").append(ti.comment);
                    }
                    writer.newLine();
                }
                lastNewLine = false;
                if (ti.hasSingleNewLineAround() && (i < tsize - 1)) {
                    writer.newLine();
                    lastNewLine = true;
                }
            }
        }
        return writer;
    }

    /**
     * Prepares local data for branch. Override this method to add custom branch
     * handling.
     *
     * @param localData Local data
     * @return Local data for a branch
     */
    public BaseLocalData prepareBranchLocalData(BaseLocalData localData) {
        return localData;
    }

    /**
     * Backs up the local data that walking parts changes, so a walk whose
     * result is discarded can be undone. Override this method when the local
     * data has such state.
     *
     * @param localData Local data
     * @return Backup to pass to restoreWalkedLocalData
     */
    protected Object backupWalkedLocalData(BaseLocalData localData) {
        return null;
    }

    /**
     * Restores the local data backed up by backupWalkedLocalData.
     *
     * @param localData Local data
     * @param backup Backup
     */
    protected void restoreWalkedLocalData(BaseLocalData localData, Object backup) {
    }

    /**
     * Get source items for a part
     *
     * @param part Part
     * @return List of source items
     */
    protected final List<GraphSourceItem> getPartItems(GraphPart part) {
        List<GraphSourceItem> ret = new ArrayList<>();
        do {
            for (int i = 0; i < part.getHeight(); i++) {
                if (part.getPosAt(i) < code.size()) {
                    if (part.getPosAt(i) < 0) {
                        continue;
                    }
                    GraphSourceItem s = code.get(part.getPosAt(i));
                    if (!s.isJump()) {
                        ret.add(s);
                    }
                }
            }
            if (part.nextParts.size() == 1 && part.nextParts.get(0).refs.size() == 1) {
                part = part.nextParts.get(0);
            } else {
                part = null;
            }
        } while (part != null);
        return ret;
    }

    /**
     * Moves all pushitems from commands to stack.
     *
     * @param commands Commands
     * @param stack Stack
     */
    protected static void makeAllStack(List<GraphTargetItem> commands, TranslateStack stack) {
        int pcnt = 0;
        for (int i = commands.size() - 1; i >= 0; i--) {
            if (commands.get(i) instanceof PushItem) {
                pcnt++;
            } else {
                break;
            }
        }
        for (int i = commands.size() - pcnt; i < commands.size(); i++) {
            stack.push(commands.remove(i).value);
            i--;
        }
    }

    /**
     * Moves all stack items to commands. (If it's not a branch stack resistant
     * or other special case)
     *
     * @param commands Commands
     * @param stack Stack
     */
    public void makeAllCommands(List<GraphTargetItem> commands, TranslateStack stack) {
        stack.finishBlock(commands, true);
    }

    /**
     * Moves all stack items of if branch to commands.
     *
     * @param commands Commands
     * @param stack Stack
     * @param branchesLeaveValues Both branches leave the same number of values
     * on stack (ternar operator candidate)
     */
    protected void makeAllBranchCommands(List<GraphTargetItem> commands, TranslateStack stack, boolean branchesLeaveValues) {
        makeAllCommands(commands, stack);
    }

    /**
     * Finds a shared tail when every case is independent until reaching it.
     * A non-null result allows skipping fallthrough checks and case ordering.
     *
     * @param cases Case entries, including the default entry
     * @param loops Loops
     * @param throwStates Throw states
     * @return Shared tail, or null when independence has not been proved
     */
    protected GraphPart getIndependentSwitchCaseTail(List<GraphPart> cases, List<Loop> loops, List<ThrowState> throwStates) {
        return null;
    }

    private boolean haveIndependentSwitchCases(BaseLocalData localData, List<GraphPart> cases,
            GraphPart sharedTail, List<ThrowState> throwStates) throws InterruptedException {
        if (!throwStates.isEmpty()) {
            return false;
        }
        Set<GraphPart> entries = new HashSet<>(cases);
        if (entries.contains(sharedTail) && cases.stream().noneMatch(entry -> entry == sharedTail)) {
            return false;
        }
        Set<GraphPart> visited = new HashSet<>(entries);
        Deque<GraphPart> pending = new ArrayDeque<>(entries);
        entries.remove(sharedTail);
        while (!pending.isEmpty()) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            GraphPart part = pending.pop();
            if (checkPart(null, localData, null, part, null) != part) {
                return false;
            }
            for (GraphPart next : part.nextParts) {
                if (entries.contains(next)) {
                    return false;
                }
                if (visited.add(next)) {
                    pending.push(next);
                }
            }
        }
        return true;
    }

    private boolean switchCaseLeadsTo(BaseLocalData localData, GraphPart from, GraphPart to,
            GraphPart sharedTail, Set<GraphPart> casesReachingTail, List<Loop> loops,
            List<ThrowState> throwStates) throws InterruptedException {
        if (casesReachingTail != null) {
            return to == sharedTail && casesReachingTail.contains(from);
        }
        return from.leadsTo(localData, this, code, to, loops, throwStates, false);
    }

    /**
     * Handles switch statement.
     *
     * @param switchedObject Switched object
     * @param switchStartItem Switch start item
     * @param foundGotos Found gotos
     * @param partCodes Part codes
     * @param partCodePos Part code positions
     * @param visited Visited
     * @param allParts All parts
     * @param stack Stack
     * @param stopPart Stop part
     * @param stopPartKind Stop part kind
     * @param loops Loops
     * @param throwStates Throw states
     * @param localData Local data
     * @param staticOperation Unused
     * @param path Path
     * @param caseValuesMap Case values map
     * @param defaultPart Default part
     * @param caseBodyParts Case body parts
     * @param nextRef Next reference
     * @param tiRef Target item reference
     * @param hasEmptyStackPops Has empty stack pops
     * @return Switch item
     * @throws InterruptedException On interrupt
     */
    protected SwitchItem handleSwitch(GraphTargetItem switchedObject,
            GraphSourceItem switchStartItem, List<GotoItem> foundGotos, Map<GraphPart, List<GraphTargetItem>> partCodes, Map<GraphPart, Integer> partCodePos, Set<GraphPart> visited, Set<GraphPart> allParts, TranslateStack stack, List<GraphPart> stopPart, List<StopPartKind> stopPartKind, List<Loop> loops, List<ThrowState> throwStates, BaseLocalData localData, int staticOperation, String path,
            List<GraphTargetItem> caseValuesMap, GraphPart defaultPart, List<GraphPart> caseBodyParts, Reference<GraphPart> nextRef, Reference<GraphTargetItem> tiRef, Reference<Boolean> hasEmptyStackPops) throws InterruptedException {

        List<GraphPart> allCaseBodies = new ArrayList<>(caseBodyParts);
        allCaseBodies.add(defaultPart);
        boolean terminalCases = throwStates.isEmpty();
        if (terminalCases) {
            for (GraphPart casePart : allCaseBodies) {
                if (!casePart.nextParts.isEmpty() || checkPart(null, localData, null, casePart, null) != casePart) {
                    terminalCases = false;
                    break;
                }
            }
        }
        GraphPart independentCaseTail = getIndependentSwitchCaseTail(allCaseBodies, loops, throwStates);
        boolean independentCases = terminalCases || independentCaseTail != null;
        boolean hasDefault = caseValuesMap.stream().anyMatch(value -> value instanceof DefaultItem);
        /*
                case 4:
                case 5:
                default: 
                    trace("5 & def");
                    ...
                case 6:
                
         */
        //must go backwards to hit case 5, not case 4
        for (int i = caseBodyParts.size() - 1; !hasDefault && i >= 0; i--) {
            if (caseBodyParts.get(i) == defaultPart) {
                DefaultItem di = new DefaultItem(dialect);
                caseValuesMap.add(i + 1, di);
                caseBodyParts.add(i + 1, defaultPart);
                hasDefault = true;
                break;
            }
        }

        if (!hasDefault && !independentCases) {
            /*
                    case 1:
                        trace("1");
                    case 2:
                        trace("2"); //no break
                    default:
                        trace("def");
                        ...
                    case 3:  
             */
            //must go backwards to hit case 2, not case 1
            for (int i = caseBodyParts.size() - 1; i >= 0; i--) {
                if (caseBodyParts.get(i).leadsTo(localData, this, code, defaultPart, loops, throwStates, false)) {
                    DefaultItem di = new DefaultItem(dialect);
                    caseValuesMap.add(i + 1, di);
                    caseBodyParts.add(i + 1, defaultPart);
                    hasDefault = true;
                    break;
                }
            }
        }

        if (!hasDefault && !independentCases) {
            /*
                    case 1:
                        trace("1");
                        break;
                    default:
                        trace("def"); //no break
                    case 2:
                        trace("2");                    
             */
            for (int i = 0; i < caseBodyParts.size(); i++) {
                if (defaultPart.leadsTo(localData, this, code, caseBodyParts.get(i), loops, throwStates, false)) {
                    DefaultItem di = new DefaultItem(dialect);
                    caseValuesMap.add(i, di);
                    caseBodyParts.add(i, defaultPart);
                    hasDefault = true;
                    break;
                }
            }
        }

        if (!hasDefault) {
            /*
                        case 1:
                        ...
                        case 2:
                        ...
                        default:
                            trace("def");                        
             */
            caseValuesMap.add(new DefaultItem(dialect));
            caseBodyParts.add(defaultPart);
        }

        //gotoTargets
        // A fallthrough must not make the next case's internal branches look
        // like tails shared by independent cases. A case entry itself can
        // still be a shared tail, including an implicit default after a switch.
        Set<GraphPart> caseEntries = new HashSet<>(caseBodyParts);
        GraphPart breakPart = independentCaseTail != null ? independentCaseTail
                : terminalCases ? null : getMostCommonPart(localData, caseBodyParts, loops, throwStates, stopPart, caseEntries);
        if (breakPart != null && isPartReturnOnly(breakPart)) {
            // A case which returns directly must not pull the shared tail of
            // the other cases into the first case body.
            List<GraphPart> continuingCases = new ArrayList<>(new LinkedHashSet<>(caseBodyParts));
            int caseCount = continuingCases.size();
            continuingCases.removeIf(this::isPartReturnOnly);
            if (continuingCases.size() > 1 && continuingCases.size() < caseCount) {
                GraphPart sharedTail = getMostCommonPart(localData, continuingCases, loops, throwStates, stopPart, caseEntries);
                // A tail which is a case itself is only a fallthrough. Its
                // body belongs to the switch.
                if (sharedTail != null && !caseEntries.contains(sharedTail)) {
                    breakPart = sharedTail;
                }
            }
        }
        //removeEdgeToFromList(gotoTargets, breakPart);

        List<List<GraphTargetItem>> caseCommands = new ArrayList<>();
        GraphPart next = breakPart;

        //create switch as new loop break command detection to work
        Loop currentLoop = new Loop(loops.size(), null, next);
        currentLoop.phase = 1;
        loops.add(currentLoop);
        List<Integer> valuesMapping = new ArrayList<>();
        List<GraphPart> caseBodies = new ArrayList<>(new LinkedHashSet<>(caseBodyParts));
        // Prove the absence of fallthroughs once instead of searching every
        // pair of case bodies. A shared tail can itself have a case label;
        // retain its reachability and use the same ordering rules below.
        Set<GraphPart> casesReachingTail = null;
        if (!independentCases && caseBodies.size() > 1
                && haveIndependentSwitchCases(localData, caseBodies, breakPart, throwStates)) {
            casesReachingTail = new HashSet<>();
            if (caseBodies.contains(breakPart)) {
                for (GraphPart entry : caseBodies) {
                    if (entry != breakPart && entry.leadsTo(localData, this, code, breakPart, loops, throwStates, false)) {
                        casesReachingTail.add(entry);
                    }
                }
            }
        }

        //Sort bodies by leadsto to proper handle clauses without a break statement
        loopi:
        for (int i = 0; !independentCases && i < caseBodies.size(); i++) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            GraphPart b = caseBodies.get(i);
            for (int j = i + 1; j < caseBodies.size(); j++) {
                GraphPart b2 = caseBodies.get(j);
                if (switchCaseLeadsTo(localData, b2, b, breakPart, casesReachingTail, loops, throwStates)) {
                    if (switchCaseLeadsTo(localData, b, b2, breakPart, casesReachingTail, loops, throwStates)) { //unstructured code
                        continue;
                    }
                    caseBodies.remove(j);
                    caseBodies.add(i, b2);
                    i--;
                    continue loopi;
                } else if (j > i + 1) {
                    if (switchCaseLeadsTo(localData, b, b2, breakPart, casesReachingTail, loops, throwStates)) {
                        caseBodies.remove(j);
                        caseBodies.add(i + 1, b2);
                        continue loopi;
                    }
                }
            }
        }

        Map<GraphPart, Integer> caseBodyIndices = new HashMap<>();
        for (int i = 0; i < caseBodies.size(); i++) {
            caseBodyIndices.put(caseBodies.get(i), i);
        }
        for (int i = 0; i < caseValuesMap.size(); i++) {
            GraphPart cur = caseBodyParts.get(i);
            valuesMapping.add(caseBodyIndices.get(cur));
        }

        for (int i = 0; i < caseBodies.size(); i++) {
            List<GraphTargetItem> currentCaseCommands = new ArrayList<>();
            boolean willHaveBreak = false;
            if (i < caseBodies.size() - 1) {
                if (independentCases || !switchCaseLeadsTo(localData, caseBodies.get(i), caseBodies.get(i + 1), breakPart, casesReachingTail, loops, throwStates)) {
                    willHaveBreak = true;
                }
            }

            List<GraphPart> stopPart2x = new ArrayList<>(stopPart);
            List<StopPartKind> stopPartKind2x = new ArrayList<>(stopPartKind);
            if (!independentCases) {
                for (GraphPart b : caseBodies) {
                    if (b != caseBodies.get(i)) {
                        stopPart2x.add(b);
                        stopPartKind2x.add(StopPartKind.OTHER);
                    }
                }
            }
            if (breakPart != null) {
                stopPart2x.add(breakPart);
                stopPartKind2x.add(StopPartKind.OTHER);
            }
            TranslateStack subStack = (TranslateStack) stack.clone();
            currentCaseCommands = printGraph(hasEmptyStackPops, foundGotos, partCodes, partCodePos, visited, prepareBranchLocalData(localData), subStack, allParts, null, caseBodies.get(i), stopPart2x, stopPartKind2x, loops, throwStates, staticOperation, path);
            if (willHaveBreak) {
                if (!currentCaseCommands.isEmpty()) {
                    GraphTargetItem last = currentCaseCommands.get(currentCaseCommands.size() - 1);
                    if (!(last instanceof ContinueItem) && !(last instanceof BreakItem) && !(last instanceof GotoItem) && !(last instanceof ExitItem) && !(last instanceof ScriptEndItem)) {
                        currentCaseCommands.add(new BreakItem(dialect, null, localData.lineStartInstruction, currentLoop.id));
                    }
                }
            }
            subStack.finishBlock(currentCaseCommands, true);
            caseCommands.add(currentCaseCommands);
        }

        /*
        switch(a)
        {
        case 0:
        case 1:
            break;
        case 2:
            break;        
        }
        
        =>
        
        switch(a)
        {
        case 0:
        case 1:
        case 2:
            break;        
        }
        
         */
        for (int i = 0; i < caseCommands.size(); i++) {
            if (caseCommands.get(i).size() == 1
                    && (caseCommands.get(i).get(0) instanceof BreakItem)
                    && (((BreakItem) caseCommands.get(i).get(0)).loopId == currentLoop.id)) {
                for (int j = i + 1; j < caseCommands.size(); j++) {
                    if (caseCommands.get(j).size() == 1
                            && (caseCommands.get(j).get(0) instanceof BreakItem)
                            && (((BreakItem) caseCommands.get(j).get(0)).loopId == currentLoop.id)) {
                        caseCommands.get(j - 1).remove(0);
                    } else {
                        break;
                    }
                }
            }
        }

        nextRef.setVal(next);

        List<GraphPart> switchCases = new ArrayList<>();

        for (int index : valuesMapping) {
            switchCases.add(caseBodies.get(index));
        }

        localData.switchCases.add(switchCases);
        localData.switchBreaks.add(breakPart);

        currentLoop.phase = 2;
        GraphTargetItem ti = checkLoop(new ArrayList<>() /*??*/, next, stopPart, loops, throwStates);
        tiRef.setVal(ti);

        SwitchItem ret = new SwitchItem(dialect, null, switchStartItem, currentLoop, switchedObject, caseValuesMap, caseCommands, valuesMapping);
        fixSwitchEnd(ret);
        return ret;
    }

    protected void fixSwitchEnd(SwitchItem sw) {

        List<GraphTargetItem> caseValuesMap = sw.caseValues;
        List<Integer> valuesMapping = sw.valuesMapping;
        List<List<GraphTargetItem>> caseCommands = sw.caseCommands;
        long loopId = sw.loop.id;

        //Remove empty default clauses:
        loopj:
        for (int j = 0; j < caseValuesMap.size(); j++) {
            if (caseValuesMap.get(j) instanceof DefaultItem) {
                int m = valuesMapping.get(j);
                List<GraphTargetItem> cc = caseCommands.get(m);
                if (cc.size() == 1) {
                    if (cc.get(0) instanceof BreakItem) {
                        BreakItem br = (BreakItem) cc.get(0);
                        if (br.loopId == loopId) {
                            caseValuesMap.remove(j);
                            valuesMapping.remove(j);
                            boolean hasOther = false;
                            for (int k = 0; k < valuesMapping.size(); k++) {
                                if (valuesMapping.get(k) == m) {
                                    hasOther = true;
                                    break;
                                }
                            }
                            if (!hasOther) {
                                caseCommands.remove(m);
                                for (int k = 0; k < valuesMapping.size(); k++) {
                                    int vm = valuesMapping.get(k);
                                    if (vm > m) {
                                        valuesMapping.set(k, vm - 1);
                                    }
                                }
                                
                                if (j > 0) {
                                    int mp = valuesMapping.get(j - 1);
                                    GraphTargetItem last = null;
                                    if (!caseCommands.get(mp).isEmpty()) {
                                        last = caseCommands.get(mp).get(caseCommands.get(mp).size() - 1);
                                    }
                                    if (
                                            last == null 
                                            || (!(last instanceof BreakItem || last instanceof ContinueItem || last instanceof ExitItem))
                                    ) {
                                        caseCommands.get(mp).add(new BreakItem(br.dialect, null, null, loopId));
                                    }
                                }
                            }
                            break;
                        }
                    }
                }
            }
        }

        //If the lastone is default empty and alone, remove it                       
        if (!caseCommands.isEmpty()) {
            List<GraphTargetItem> lastc = caseCommands.get(caseCommands.size() - 1);
            if (!lastc.isEmpty() && (lastc.get(lastc.size() - 1) instanceof BreakItem)) {
                BreakItem bi = (BreakItem) lastc.get(lastc.size() - 1);
                if (bi.loopId == loopId) {
                    lastc.remove(lastc.size() - 1);
                }
            }
            if (lastc.isEmpty()) {
                int cnt2 = 0;
                int defaultIndex = -1;
                for (int i = 0; i < valuesMapping.size(); i++) {
                    if (valuesMapping.get(i) == caseCommands.size() - 1) {
                        if (caseValuesMap.get(i) instanceof DefaultItem) {
                            defaultIndex = i;
                            break;
                        }
                    }
                }
                if (defaultIndex > -1) {
                    for (int i = valuesMapping.size() - 1; i >= 0; i--) {
                        if (valuesMapping.get(i) == caseCommands.size() - 1) {
                            cnt2++;
                        }
                    }

                    caseValuesMap.remove(defaultIndex);
                    valuesMapping.remove(defaultIndex);
                    if (cnt2 == 1) {
                        caseCommands.remove(caseCommands.size() - 1);
                    }
                }
            }
        }

        //remove last break from last section                
        if (!caseCommands.isEmpty()) {
            List<GraphTargetItem> lastc = caseCommands.get(caseCommands.size() - 1);
            if (!lastc.isEmpty() && (lastc.get(lastc.size() - 1) instanceof BreakItem)) {
                BreakItem bi = (BreakItem) lastc.get(lastc.size() - 1);
                if (bi.loopId == loopId) {
                    lastc.remove(lastc.size() - 1);
                }
            }
        }
    }

    /**
     * Checks if part is a switch. Defaults to false. Override this method to
     * add custom switch handling.
     *
     * @param part Part
     * @return True if part is a switch
     */
    protected boolean partIsSwitch(GraphPart part) {
        return false;
    }

    /**
     * Replaces ternar with custom value
     *
     * @param ternar Ternar
     * @param localData Local data
     * @return Custom item
     */
    protected GraphTargetItem handleTernar(TernarOpItem ternar, BaseLocalData localData) {
        return ternar;
    }
}
