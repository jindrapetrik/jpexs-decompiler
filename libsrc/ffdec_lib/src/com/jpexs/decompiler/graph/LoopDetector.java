package com.jpexs.decompiler.graph;

import com.jpexs.decompiler.graph.precontinues.GraphPrecontinueDetector;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.Stack;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Detector of loops.
 *
 * @author JPEXS
 */
public class LoopDetector {

    /**
     * First instruction position outside the source, when known.
     */
    private final int codeSize;

    /**
     * Creates a detector for a graph without a known instruction limit.
     */
    public LoopDetector() {
        this(Integer.MAX_VALUE);
    }

    /**
     * @param codeSize First position after the real instructions; parts at this
     * position represent implicit method completion rather than shared code.
     */
    public LoopDetector(int codeSize) {
        this.codeSize = codeSize;
    }

    /**
     * Detects loops.
     *
     * @param heads
     * @param loops
     * @param throwStates
     * @param allParts
     * @param switchParts
     * @throws InterruptedException
     */
    public void detectLoops(List<GraphPart> heads, List<Loop> loops, List<ThrowState> throwStates, Set<GraphPart> allParts, List<List<GraphPart>> switchParts, List<GraphPart> switchBreaks, boolean detectBreaks) throws InterruptedException {
        PrevNextWalker pnw = new ThrowPrevNextWalker(throwStates);

        List<GraphPart> loopHeaders = new ArrayList<>();
        List<GraphPart> loopTails = new ArrayList<>();
        List<Set<GraphPart>> loopBodys = new ArrayList<>();

        Set<GraphPartEdge> backEdges = getBackEdges(heads.get(0), throwStates);

        for (GraphPartEdge edge : backEdges) {
            loopBodys.add(buildNaturalLoop(edge.from, edge.to, pnw));
            loopHeaders.add(edge.to);
            loopTails.add(edge.from);
        }

        //Join loops with the same header
        Map<GraphPart, Loop> loopByHeader = new LinkedHashMap<>();

        for (int i = 0; i < loopHeaders.size(); i++) {
            GraphPart header = loopHeaders.get(i);
            GraphPart tail = loopTails.get(i);
            Set<GraphPart> body = loopBodys.get(i);

            if (loopByHeader.containsKey(header)) {
                Loop loop = loopByHeader.get(header);
                loop.backEdges.add(tail);
                loop.loopBody.addAll(body);
            } else {
                Loop loop = new Loop(loops.size(), header, null);
                loop.orderPart = header;
                loop.loopBody.addAll(body);
                loop.backEdges.add(tail);

                loopByHeader.put(header, loop);
                loops.add(loop);
            }
        }

        computeParentLoops(loops);

        //Calculate closed time
        calculateClosedTime(heads, loops);

        //Find loops without header
        //findLoopsWithoutHeader(loops, backEdges, allParts);
        loops.sort(new LoopDetector.LoopComparator());

        for (int i = 0; i < loops.size(); i++) {
            loops.get(i).id = i;
        }

        if (!detectBreaks) {
            return;
        }

        Set<GraphPartEdge> ignoredEdges = new LinkedHashSet<>();

        Set<GraphPart> multipleSameCase = new LinkedHashSet<>();
        boolean orderedCases = !switchParts.isEmpty() && hasTopologicalClosedTimes(allParts, pnw);
        
        for (List<GraphPart> switchCases : switchParts) {
            for (int i = 1; i < switchCases.size(); i++) {
                GraphPart case1 = switchCases.get(i - 1);
                GraphPart case2 = switchCases.get(i);
                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "checking case {0} and {1}", new Object[]{case1, case2});
                if (case1 == case2) {
                    multipleSameCase.add(case1);
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "duplicate case {0} detected", new Object[]{case1});
                    continue;
                }
                GraphPart leadsToPrev = partLeadsToGetPrev(case1, case2, backEdges, pnw, orderedCases);
                if (leadsToPrev != null) {
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- leadsto, ignoring edge {0} => {1}", new Object[]{leadsToPrev, case2});
                    ignoredEdges.add(new GraphPartEdge(leadsToPrev, case2));
                }
            }
        }

        for (GraphPart part : multipleSameCase) {
            List<? extends GraphPart> prev = pnw.getPrev(part);
            for (int r = 0; r < prev.size() - 1; r++) {
                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "ignoring edge {0}->{1} detected", new Object[]{part.refs.get(r), part});
                ignoredEdges.add(new GraphPartEdge(prev.get(r), part));
            }
        }

        // Both fallthroughs and grouped case labels can hide an edge which
        // also exits a loop. Such edges must participate in exit selection.
        for (Loop loop : loops) {
            ignoredEdges.removeIf(edge -> loop.loopBody.contains(edge.from) && !loop.loopBody.contains(edge.to));
        }

        new GraphPrecontinueDetector().detectPrecontinues(heads, allParts, loops, throwStates);

        findBreaks(loops, backEdges, throwStates, ignoredEdges, switchParts, switchBreaks);

        loops.sort(new LoopDetector.LoopComparator());

        for (int i = 0; i < loops.size(); i++) {
            loops.get(i).id = i;
        }

        new GraphPrecontinueDetector().detectPrecontinues(heads, allParts, loops, throwStates);
    }

    public void computeParentLoops(List<Loop> loops) {
        int n = loops.size();

        List<Set<GraphPart>> sets = new ArrayList<>(n);
        for (Loop loop : loops) {
            sets.add(loop.loopBody);
        }

        for (int i = 0; i < n; i++) {
            Set<GraphPart> child = sets.get(i);

            int bestParentIndex = -1;
            int bestParentSize = Integer.MAX_VALUE;

            for (int j = 0; j < n; j++) {
                if (i == j) {
                    continue;
                }

                Set<GraphPart> candidate = sets.get(j);

                if (candidate.size() > child.size() && candidate.containsAll(child)) {
                    if (candidate.size() < bestParentSize) {
                        bestParentSize = candidate.size();
                        bestParentIndex = j;
                    }
                }
            }
            if (bestParentIndex > -1) {
                loops.get(i).parentLoop = loops.get(bestParentIndex);
            }
        }
    }

    /**
     * Calculates time of closing the node. The node is closed when all its
     * input edges are already visited (including back edges), then all its
     * output edges are processed.
     * <p>
     * This time is useful when sorting nodes according their occurrence in
     * getMostCommonPart method - used for switch detection
     *
     * @param heads Heads
     * @param loops Already calculated loops to get backedges from.
     */
    public void calculateClosedTime(List<GraphPart> heads, List<Loop> loops) {
        ArrayDeque<GraphPart> openedNodes = new ArrayDeque<>();
        Set<GraphPart> closedNodes = new HashSet<>();
        Set<LevelMapEdge> visitedEdges = new HashSet<>();
        for (GraphPart h : heads) {
            for (GraphPart r : h.refs) {
                visitedEdges.add(new LevelMapEdge(r, h));
            }
        }

        for (Loop el : loops) {
            for (GraphPart be : el.backEdges) {
                visitedEdges.add(new LevelMapEdge(be, el.loopContinue));
            }
        }

        int closedTime = 1;

        for (GraphPart h : heads) {
            openedNodes.add(h);

            loopopened:
            while (!openedNodes.isEmpty()) {
                GraphPart part = openedNodes.remove();
                if (closedNodes.contains(part)) {
                    continue;
                }
                //boolean canClose = true;
                for (GraphPart r : part.refs) {
                    LevelMapEdge e = new LevelMapEdge(r, part);
                    /*if (backEdges.contains(e) && !visitedEdges.contains(e)) {
                        canClose = false;
                        continue;
                    }*/
                    if (!visitedEdges.contains(e)) {
                        continue loopopened;
                    }
                }
                for (GraphPart n : part.nextParts) {
                    openedNodes.add(n);
                    visitedEdges.add(new LevelMapEdge(part, n));
                }
                //if (canClose) {
                closedNodes.add(part);
                part.closedTime = closedTime++;
                //}
                //System.err.println("part " + part + " closedTime: " + part.closedTime);
            }
        }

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

    /*
    private void findLoopsWithoutHeader(List<Loop> loops, Set<GraphPartEdge> backEdges, Set<GraphPart> allParts) {
        List<GraphPart> sortedParts = new ArrayList<>(allParts);
        sortedParts.sort(new Comparator<GraphPart>() {
            @Override
            public int compare(GraphPart o1, GraphPart o2) {
                return o1.closedTime - o2.closedTime;
            }
        });

        PrevNextWalker pnw = new BasicPrevNextWalker();

        Set<GraphPart> ignored = new HashSet<>();

        Loop currentLoop = null;

        for (GraphPart ifPart : sortedParts) {
            List<? extends GraphPart> branches = pnw.getNext(ifPart);

            for (Loop loop : loops) {
                if (loop.loopContinue != null && loop.loopContinue == ifPart) {
                    currentLoop = loop;
                }
            }

            if (branches.size() > 2) {
                GraphPart breakPart = getMostCommonPart(new HashSet<>(branches), backEdges, pnw, false);
                if (breakPart != null) {
                    Loop loop = new Loop(loops.size(), null, breakPart);
                    loop.orderPart = ifPart;
                    loops.add(loop);
                    ignored.add(breakPart);
                }
                continue;
            }

            if (branches.size() != 2) {
                continue;
            }
            GraphPart ifCommonPart = getCommonPart(new HashSet<>(branches), backEdges, pnw);
            //System.err.println("IF at " + ifPart + ", commonPart " + ifCommonPart);            
            if (ifCommonPart == null) {
                //System.err.println("- ignored");
                continue;
            }
            Set<GraphPart> visited = new HashSet<>();

            Stack<GraphPart> stack = new Stack<>();
            stack.push(ifCommonPart);
            loopstack:
            while (!stack.isEmpty()) {
                GraphPart part = stack.pop();
                if (part == ifPart) {
                    continue;
                }
                visited.add(part);
                //System.err.println("popped " + part);
                for (GraphPart r : pnw.getPrev(part)) {
                    //System.err.println("checking ref " + r);
                    if (r == part) {
                        //System.err.println("- is part");
                        continue;
                    }
                    if (backEdges.contains(new GraphPartEdge(r, part))) {
                        //System.err.println("- is backedge");
                        continue;
                    }
                    if (!partLeadsTo(ifPart, r, backEdges, pnw)) {
                        //System.err.println("- ifPart does not lead to it");
                        continue;
                    }
                    if (ignored.contains(r)) {
                        //System.err.println("- is ignored");
                        continue;
                    }
                    if (visited.contains(r)) {
                        //System.err.println("- already visited");
                        continue;
                    }
                    //System.err.println("used ref " + r);
                    for (GraphPart n : pnw.getNext(r)) {
                        //System.err.println("- checking n = " + n);
                        if (visited.contains(n)) {
                            //System.err.println("- visited contains");
                            continue;
                        }
                        if (!partLeadsTo(n, ifCommonPart, backEdges, pnw)) {
                            GraphPart breakPart = getCommonPart(new HashSet<>(Arrays.asList(n, ifCommonPart)), backEdges, pnw);
                            //System.err.println("next " +n + ", breakPart " + breakPart);
                            if (breakPart != null && !ignored.contains(breakPart)) {                                
                                Loop loop = new Loop(loops.size(), ifPart, breakPart);
                                loop.orderPart = ifPart;
                                loops.add(loop);
                                currentLoop = loop;
                                //}
                                ignored.add(breakPart);
                                ignored.add(currentLoop.loopContinue);
                                if (!ignored.contains(ifCommonPart)) {
                                    stack.clear();
                                    stack.push(ifCommonPart);
                                    visited.clear();
                                    continue loopstack;
                                }
                            }
                        } else {
                            //System.err.println("- n leads to commonpart, skip");
                        }
                    }
                    stack.push(r);
                }
            }
        }
    }
     */
    /**
     * Find loop breaks. Make sure you call Graph.calculateClosedTime to loops
     * before calling this method.
     *
     * @param loops Loops
     */
    private void findBreaks(List<Loop> loops, Set<GraphPartEdge> backEdges, List<ThrowState> throwStates, Set<GraphPartEdge> ignoredEdges, List<List<GraphPart>> switchParts, List<GraphPart> switchBreaks) {
        PrevNextWalker pnw = new BasicPrevNextWalker();
        //PrevNextWalker tpnw = new ThrowPrevNextWalker(throwStates); //new BasicPrevNextWalker();                        

        Set<GraphPartEdge> throwEdges = new LinkedHashSet<>();

        for (ThrowState ts : throwStates) {
            for (GraphPart tp : ts.throwingParts) {
                throwEdges.add(new GraphPartEdge(tp, ts.targetPart));
            }
        }

        Map<Loop, PrevNextWalker> loopWalkers = new LinkedHashMap<>();
        Map<Loop, List<ThrowState>> loopThrowStates = new LinkedHashMap<>();

        //Find outside edges
        for (Loop loop : loops) {

            List<ThrowState> subThrowStates = new ArrayList<>();

            for (ThrowState ts : throwStates) {
                boolean contains = false;
                if (ts.throwingParts.contains(loop.loopContinue)) {
                    contains = true;
                }
                if (ts.catchParts.contains(loop.loopContinue)) {
                    //contains = true;
                }
                if (!contains) {
                    subThrowStates.add(ts);
                }
            }
            loopThrowStates.put(loop, subThrowStates);

            PrevNextWalker walker = new ThrowPrevNextWalker(subThrowStates);
            loopWalkers.put(loop, walker);

            Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "Body of loop with continue {0}:", loop.loopContinue);
            for (GraphPart part : loop.loopBody) {
                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- {0}", part);
                for (GraphPart next : walker.getNext(part)) {
                    GraphPartEdge edge = new GraphPartEdge(part, next);
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- checking next {0}", next);
                    if (!loop.loopBody.contains(next)) {
                        Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- is outside");
                        loop.edgesOutside.add(new GraphPartEdge(part, next));
                    }
                }
            }
        }

        int loopIndex = -1;
        //Detect breaks
        for (Loop loop : loops) {
            loopIndex++;

            if (loop.loopBreak != null) {
                continue;
            }

            Set<GraphPart> parentContinues = new LinkedHashSet<>();
            Set<GraphPart> parentBreaks = new LinkedHashSet<>();
            Loop parentLoop = loop.parentLoop;
            while (parentLoop != null) {
                if (parentLoop.loopBreak != null) {
                    parentBreaks.add(parentLoop.loopBreak);
                }
                if (parentLoop.loopContinue != null) {
                    parentContinues.add(parentLoop.loopContinue);
                }
                if (parentLoop.loopPreContinue != null) {
                    parentContinues.add(parentLoop.loopPreContinue);
                }
                parentLoop = parentLoop.parentLoop;
            }

            //The natural exit of this loop (from its continue part) leading to the precontinue
            //of a parent loop, or to the continue of the direct parent when this loop ends its
            //body (as in a for each), is the code after this loop, not a continue of the parent loop
            Set<GraphPart> naturalParentContinues = new LinkedHashSet<>();
            for (GraphPartEdge edge : loop.edgesOutside) {
                if (edge.from == loop.loopContinue
                        && !ignoredEdges.contains(edge)
                        && parentContinues.contains(edge.to)
                        && (isParentPreContinueOnly(loop, edge.to)
                        || (loop.parentLoop != null && loop.parentLoop.loopContinue == edge.to))) {
                    parentContinues.remove(edge.to);
                    naturalParentContinues.add(edge.to);
                }
            }

            for (int i = 0; i < switchBreaks.size(); i++) {
                GraphPart switchBreak = switchBreaks.get(i);
                Set<GraphPart> dispatchParts = new LinkedHashSet<>(loop.loopBody);
                for (GraphPart casePart : switchParts.get(i)) {
                    dispatchParts.retainAll(casePart.refs);
                }
                // A switch in a branch which exits the loop is outside its
                // natural cycle too. Only an enclosing switch has a case which
                // reaches the loop header without traversing a back edge.
                if (dispatchParts.isEmpty()) {
                    for (GraphPart casePart : switchParts.get(i)) {
                        if (getReachable(casePart, backEdges, Collections.emptySet(), pnw, ignoredEdges).contains(loop.loopContinue)) {
                            parentBreaks.add(switchBreak);
                            break;
                        }
                    }
                }
            }

            PrevNextWalker walker = loopWalkers.get(loop);
            List<ThrowState> subThrowStates = loopThrowStates.get(loop);

            Set<GraphPart> exceptionTargets = new LinkedHashSet<>();
            for (ThrowState ts : subThrowStates) {
                Set<GraphPart> catchParts = ts.catchParts;
                if (catchParts.isEmpty()) {
                    catchParts = new HashSet<>();
                    catchParts.add(ts.targetPart);
                    //This handles only first part of the catch. We should somehow better detect the actual catchParts,
                    //but for now, it's better than nothing.
                    //The catchparts are empty usually in swftools scripts
                }

                catchParts = new HashSet<>(catchParts);

                if (catchParts.contains(loop.loopContinue)) {
                    continue;
                }

                catchParts.removeAll(parentContinues);
                catchParts.removeAll(parentBreaks);
                exceptionTargets.addAll(catchParts);

                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "removing catchparts:");
                for (GraphPart part : catchParts) {
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- {0}", part);
                }
            }

            Set<GraphPart> abruptTargets = new LinkedHashSet<>();
            abruptTargets.addAll(parentBreaks);
            abruptTargets.addAll(parentContinues);

            Set<GraphPart> allOutReachable = new LinkedHashSet<>();
            List<Set<GraphPart>> allReachable = new ArrayList<>();
            Logger.getLogger(LoopDetector.class.getName()).log(Level.FINE, "loop {0} outside:", loopIndex);
            Set<GraphPart> outParts = new LinkedHashSet<>();
            Set<GraphPart> naturalOutParts = new LinkedHashSet<>();
            List<GraphPartEdge> consideredOutsideEdges = new ArrayList<>();
            for (GraphPartEdge edge : loop.edgesOutside) {
                if (ignoredEdges.contains(edge)) {
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "Ignored outside edge {0}->{1}", new Object[]{edge.from, edge.to});
                    continue;
                }
                consideredOutsideEdges.add(edge);
                outParts.add(edge.to);
                if (edge.from == loop.loopContinue) {
                    naturalOutParts.add(edge.to);
                }
            }

            if (naturalOutParts.isEmpty()) {
                // A short-circuit condition can leave from a later part, not
                // the loop header itself. Its join may also be the parent's
                // branching precontinue. Retain that join when all local exits
                // must reach it before any enclosing loop boundary.
                for (GraphPart target : parentContinues) {
                    if (!outParts.contains(target) || parentBreaks.contains(target)
                            || target.nextParts.size() <= 1 || !isParentPreContinueOnly(loop, target)) {
                        continue;
                    }
                    Set<GraphPart> boundaries = new LinkedHashSet<>(abruptTargets);
                    boundaries.addAll(exceptionTargets);
                    boundaries.remove(target);
                    Set<GraphPart> localExits = new LinkedHashSet<>(outParts);
                    localExits.removeAll(boundaries);
                    if (localExits.size() > 1 && findNearestCommonPostDominator(localExits, backEdges,
                            boundaries, walker, ignoredEdges, boundaries, outParts) == target) {
                        abruptTargets.remove(target);
                    }
                }
            }

            Set<GraphPart> classifiedAbruptTargets = new LinkedHashSet<>(abruptTargets);
            if (!naturalOutParts.isEmpty() && !abruptTargets.isEmpty()) {
                Set<GraphPart> stopTargets = new LinkedHashSet<>(abruptTargets);
                stopTargets.addAll(exceptionTargets);
                stopTargets.addAll(naturalParentContinues);
                Set<GraphPart> boundaryTargets = new LinkedHashSet<>(stopTargets);
                // An early exit can join the natural exit after their first blocks.
                Set<GraphPart> naturalContinuation = getReachable(naturalOutParts, backEdges, stopTargets, walker, ignoredEdges, false);
                boundaryTargets.addAll(naturalContinuation);
                // A branching precontinue may be emitted as part of the parent body.
                // A linear cleanup prefix can be the join too, provided all
                // local exits must reach it before an enclosing loop boundary.
                for (GraphPart target : parentContinues) {
                    if (naturalContinuation.contains(target) && !parentBreaks.contains(target)
                            && isParentPreContinueOnly(loop, target)
                            && (target.nextParts.size() > 1 || isSharedPreContinueJoin(target, outParts,
                                    abruptTargets, exceptionTargets, backEdges, walker, ignoredEdges))) {
                        abruptTargets.remove(target);
                        classifiedAbruptTargets.remove(target);
                    }
                }
                for (GraphPart outPart : outParts) {
                    if (boundaryTargets.contains(outPart)) {
                        continue;
                    }
                    if (leadsOnlyToAbruptTargets(
                            outPart,
                            boundaryTargets,
                            abruptTargets,
                            backEdges,
                            walker,
                            ignoredEdges
                    )) {
                        classifiedAbruptTargets.add(outPart);
                        Logger.getLogger(LoopDetector.class.getName()).log(
                                Level.FINE,
                                "classified exit prefix {0} as abrupt",
                                outPart
                        );
                    }
                }
            }

            GraphPart onlyContinuation = getOnlyContinuation(loop, outParts, parentContinues, parentBreaks,
                    switchBreaks, exceptionTargets, backEdges, walker);
            if (onlyContinuation != null && !isSwitchFallthroughExit(loop, onlyContinuation, switchParts, backEdges, walker)) {
                loop.loopBreak = onlyContinuation;
                continue;
            }

            Set<GraphPart> excludedTargets = new LinkedHashSet<>(classifiedAbruptTargets);
            excludedTargets.addAll(exceptionTargets);

            Set<GraphPart> localOutParts = new LinkedHashSet<>(outParts);
            localOutParts.removeAll(excludedTargets);

            GraphPart conditionCompletion = localOutParts.stream().anyMatch(part -> part.start >= codeSize)
                    ? getConditionCompletion(loop, walker, backEdges, ignoredEdges) : null;
            if (conditionCompletion != null && localOutParts.contains(conditionCompletion)
                    && findNearestCommonPostDominator(localOutParts, backEdges, classifiedAbruptTargets,
                            walker, ignoredEdges, excludedTargets, outParts) == conditionCompletion) {
                // The condition can finish the script without statements. Keep
                // that exit instead of pulling a shared terminating branch out
                // of the loop. Linear jump prefixes may precede the condition.
                loop.loopBreak = conditionCompletion;
                continue;
            }

            //An exit which only ends the method (return, throw) without code shared
            //with other paths can be printed in place. It is not the break
            //when the loop has another exit, otherwise the other exit is lost.
            Set<GraphPart> deadEndOutParts = new LinkedHashSet<>();
            for (GraphPart outPart : localOutParts) {
                if (isDeadEnd(loop, outPart, backEdges, walker, ignoredEdges)) {
                    deadEndOutParts.add(outPart);
                }
            }
            if (deadEndOutParts.size() == localOutParts.size()) {
                // Keep the condition's normal continuation when every exit
                // eventually finishes the method. Other exits can return inline.
                deadEndOutParts.removeAll(naturalOutParts);
            }
            if (!deadEndOutParts.isEmpty() && deadEndOutParts.size() < localOutParts.size()) {
                localOutParts.removeAll(deadEndOutParts);
                excludedTargets.addAll(deadEndOutParts);
            } else {
                deadEndOutParts.clear();
            }

            for (GraphPartEdge edge : consideredOutsideEdges) {
                GraphPart outPart = edge.to;
                if (deadEndOutParts.contains(outPart)) {
                    continue;
                }
                Set<GraphPart> reachable = getReachable(outPart, backEdges, parentBreaks, walker, ignoredEdges);

                if (parentContinues.contains(outPart)) {
                    reachable.clear();
                    reachable.add(outPart);
                }

                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "Reachables of {0}:", outPart);
                for (GraphPart r : reachable) {
                    Logger.getLogger(LoopDetector.class.getName()).log(Level.FINEST, "- {0}:", r);
                }
                allReachable.add(reachable);
                allOutReachable.addAll(reachable);
            }

            allOutReachable.removeAll(exceptionTargets);

            if (allOutReachable.isEmpty()) {
                continue;
            }

            GraphPart commonLocalExit = findNearestCommonPostDominator(
                    localOutParts,
                    backEdges,
                    classifiedAbruptTargets,
                    walker,
                    ignoredEdges,
                    excludedTargets,
                    outParts
            );
            if (commonLocalExit != null) {
                loop.loopBreak = isSwitchFallthroughExit(loop, commonLocalExit, switchParts, backEdges, walker) ? null : commonLocalExit;
                continue;
            }

            
            //outParts.removeAll(allSwitchCases);
            
            List<CandidateResult> candidateList = new ArrayList<>();
            for (GraphPart part : allOutReachable) {
                int numBranches = 0;
                for (Set<GraphPart> reachable : allReachable) {                
                    if (reachable.contains(part)) {                        
                        numBranches++;
                    }
                }
                candidateList.add(new CandidateResult(part, numBranches, outParts.contains(part), parentBreaks.contains(part)));
            }

            candidateList.sort(new Comparator<CandidateResult>() {
                @Override
                public int compare(CandidateResult o1, CandidateResult o2) {
                    boolean op1 = outParts.contains(o1.part);
                    boolean op2 = outParts.contains(o2.part);

                    boolean a1 = parentBreaks.contains(o1.part);
                    boolean a2 = parentBreaks.contains(o2.part);

                    if (a1 != a2) {
                        if (a1) {
                            return 1;
                        }
                        return -1;
                    }

                    int branches = Integer.compare(o2.numBranches, o1.numBranches);
                    if (branches != 0) {
                        return branches;
                    }

                    if (op1 != op2) {
                        if (op1) {
                            return -1;
                        }
                        return 1;
                    }

                    return o1.part.closedTime - o2.part.closedTime;
                }
            });
            Logger.getLogger(LoopDetector.class.getName()).log(Level.FINE, "candidates:");
            for (CandidateResult cand : candidateList) {
                Logger.getLogger(LoopDetector.class.getName()).log(Level.FINE, "- {0}", cand);
            }
            GraphPart candidate = candidateList.get(0).part;
            loop.loopBreak = isSwitchFallthroughExit(loop, candidate, switchParts, backEdges, walker) ? null : candidate;
        }
    }

    private GraphPart getConditionCompletion(Loop loop, PrevNextWalker walker,
            Set<GraphPartEdge> backEdges, Set<GraphPartEdge> ignoredEdges) {
        GraphPart part = loop.loopContinue;
        Set<GraphPart> visited = new HashSet<>();
        while (part != null && loop.loopBody.contains(part) && visited.add(part)) {
            List<? extends GraphPart> nextParts = walker.getNext(part);
            for (GraphPart next : nextParts) {
                if (next.start >= codeSize && !ignoredEdges.contains(new GraphPartEdge(part, next))) {
                    return next;
                }
            }
            if (nextParts.size() != 1) {
                break;
            }
            GraphPart next = nextParts.get(0);
            GraphPartEdge edge = new GraphPartEdge(part, next);
            if (backEdges.contains(edge) || ignoredEdges.contains(edge)) {
                break;
            }
            part = next;
        }
        return null;
    }

    private boolean isSharedPreContinueJoin(GraphPart target, Set<GraphPart> outParts,
            Set<GraphPart> abruptTargets, Set<GraphPart> exceptionTargets, Set<GraphPartEdge> backEdges,
            PrevNextWalker walker, Set<GraphPartEdge> ignoredEdges) {
        Set<GraphPart> boundaries = new LinkedHashSet<>(abruptTargets);
        boundaries.addAll(exceptionTargets);
        boundaries.remove(target);
        GraphPart continuation = target;
        Set<GraphPart> visited = new HashSet<>();
        while (continuation.nextParts.size() == 1) {
            GraphPart next = continuation.nextParts.get(0);
            if (!visited.add(continuation) || boundaries.contains(next)
                    || backEdges.contains(new GraphPartEdge(continuation, next))) {
                return false;
            }
            continuation = next;
        }
        // Keep a plain outer continue abrupt. The shared prefix must lead to
        // a branching tail before reaching another enclosing loop boundary.
        if (continuation.nextParts.size() <= 1) {
            return false;
        }
        Set<GraphPart> localExits = new LinkedHashSet<>(outParts);
        localExits.removeAll(boundaries);
        return localExits.size() > 1 && findNearestCommonPostDominator(localExits, backEdges,
                boundaries, walker, ignoredEdges, boundaries, outParts) == target;
    }

    private boolean isSwitchFallthroughExit(Loop loop, GraphPart exit, List<List<GraphPart>> switchParts,
            Set<GraphPartEdge> backEdges, PrevNextWalker walker) {
        for (List<GraphPart> cases : switchParts) {
            if (!cases.contains(exit)) {
                continue;
            }
            Set<GraphPart> dispatchParts = new LinkedHashSet<>(loop.loopBody);
            for (GraphPart casePart : cases) {
                dispatchParts.retainAll(casePart.refs);
            }
            if (dispatchParts.isEmpty()) {
                continue;
            }
            // These cases are outside the natural cycle but still belong to
            // its switch. Splitting a fallthrough chain here would require a
            // jump from after the loop back into another case of that loop.
            Set<GraphPart> reachable = getReachable(exit, backEdges, Collections.emptySet(), walker, Collections.emptySet());
            for (GraphPart casePart : cases) {
                if (casePart != exit && !loop.loopBody.contains(casePart) && reachable.contains(casePart)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks whether the part is a precontinue of some parent loop and not a
     * continue of any parent loop.
     *
     * @param loop Loop
     * @param part Part
     * @return True if the part is only a parent precontinue
     */
    private boolean isParentPreContinueOnly(Loop loop, GraphPart part) {
        boolean isPreContinue = false;
        for (Loop parentLoop = loop.parentLoop; parentLoop != null; parentLoop = parentLoop.parentLoop) {
            if (parentLoop.loopContinue == part) {
                return false;
            }
            if (parentLoop.loopPreContinue == part) {
                isPreContinue = true;
            }
        }
        return isPreContinue;
    }

    /**
     * Checks whether the loop exit part only ends the method and its code is
     * not shared with other paths.
     *
     * @param loop Loop
     * @param outPart Exit part
     * @param backEdges Back edges
     * @param walker Walker
     * @param ignoredEdges Ignored edges
     * @return True if the part is a dead end
     */
    private boolean isDeadEnd(Loop loop, GraphPart outPart, Set<GraphPartEdge> backEdges, PrevNextWalker walker, Set<GraphPartEdge> ignoredEdges) {
        Set<GraphPart> reachable = getReachable(outPart, backEdges, new HashSet<>(), walker, ignoredEdges);
        for (GraphPart part : reachable) {
            if (part.start >= codeSize) {
                // Sharing the empty end-of-code node does not share statements.
                continue;
            }
            for (GraphPart prev : walker.getPrev(part)) {
                if (prev.start < 0) {
                    continue;
                }
                if (!loop.loopBody.contains(prev) && !reachable.contains(prev)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Gets the exit where the code continues after a loop inside another loop
     * or a switch, when all its other exits end the method. That exit is the
     * break, even when it only leads to the next round of the parent loop or to
     * the break of the switch.
     *
     * @param loop Loop
     * @param outParts Exit parts
     * @param parentContinues Continues and precontinues of the parent loops
     * @param parentBreaks Breaks of the parent loops and switches
     * @param switchBreaks Breaks of the switches
     * @param exceptionTargets Exception targets
     * @param backEdges Back edges
     * @param walker Walker
     * @return The exit or null
     */
    private GraphPart getOnlyContinuation(Loop loop, Set<GraphPart> outParts, Set<GraphPart> parentContinues,
            Set<GraphPart> parentBreaks, List<GraphPart> switchBreaks, Set<GraphPart> exceptionTargets,
            Set<GraphPartEdge> backEdges, PrevNextWalker walker) {
        if ((loop.parentLoop == null && parentBreaks.isEmpty()) || outParts.size() < 2) {
            return null;
        }
        Set<GraphPart> loopCode = new HashSet<>(loop.loopBody);
        for (GraphPart outPart : outParts) {
            loopCode.addAll(getReachable(outPart, backEdges, Collections.emptySet(), walker, Collections.emptySet()));
        }
        GraphPart continuation = null;
        for (GraphPart outPart : outParts) {
            if (exceptionTargets.contains(outPart)
                    || !continuesOutside(loop, outPart, loopCode, backEdges, walker)) {
                continue;
            }
            if (continuation != null) {
                return null;
            }
            continuation = outPart;
        }
        if (continuation == null || (parentBreaks.contains(continuation) && !switchBreaks.contains(continuation))) {
            return null;
        }
        if (parentContinues.contains(continuation)
                && (continuation.nextParts.size() <= 1 || !isParentPreContinueOnly(loop, continuation))) {
            return null;
        }
        return continuation;
    }

    /**
     * Checks whether the exit leads to the next round of a parent loop, or to
     * code which can be reached without the loop.
     *
     * @param loop Loop
     * @param outPart Exit part
     * @param loopCode Body of the loop and everything after its exits
     * @param backEdges Back edges
     * @param walker Walker
     * @return False if the exit only ends the method
     */
    private boolean continuesOutside(Loop loop, GraphPart outPart, Set<GraphPart> loopCode, Set<GraphPartEdge> backEdges, PrevNextWalker walker) {
        if (getReachable(outPart, Collections.emptySet(), Collections.emptySet(), walker, Collections.emptySet()).contains(loop.loopContinue)) {
            return true;
        }
        for (GraphPart part : getReachable(outPart, backEdges, Collections.emptySet(), walker, Collections.emptySet())) {
            if (part.start >= codeSize) {
                continue;
            }
            for (GraphPart prev : walker.getPrev(part)) {
                if (prev.start >= 0 && !loopCode.contains(prev)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean leadsOnlyToAbruptTargets(
            GraphPart startPart,
            Set<GraphPart> boundaryTargets,
            Set<GraphPart> abruptTargets,
            Set<GraphPartEdge> backEdges,
            PrevNextWalker pnw,
            Set<GraphPartEdge> ignoredEdges
    ) {
        Map<GraphPart, List<GraphPart>> successors = new LinkedHashMap<>();
        Queue<GraphPart> queue = new ArrayDeque<>();
        queue.offer(startPart);
        boolean abruptTargetFound = false;

        while (!queue.isEmpty()) {
            GraphPart part = queue.poll();
            if (successors.containsKey(part)) {
                continue;
            }

            List<GraphPart> nextParts = new ArrayList<>();
            successors.put(part, nextParts);
            boolean hasSuccessor = false;

            for (GraphPart next : pnw.getNext(part)) {
                GraphPartEdge edge = new GraphPartEdge(part, next);
                if (ignoredEdges.contains(edge) || backEdges.contains(edge)) {
                    continue;
                }
                hasSuccessor = true;
                if (boundaryTargets.contains(next)) {
                    if (!abruptTargets.contains(next)) {
                        return false;
                    }
                    abruptTargetFound = true;
                    continue;
                }
                nextParts.add(next);
                queue.offer(next);
            }

            if (!hasSuccessor) {
                return false;
            }
        }

        if (!abruptTargetFound) {
            return false;
        }

        Map<GraphPart, Integer> incomingEdgeCounts = new LinkedHashMap<>();
        for (GraphPart part : successors.keySet()) {
            incomingEdgeCounts.put(part, 0);
        }
        for (List<GraphPart> nextParts : successors.values()) {
            for (GraphPart next : nextParts) {
                incomingEdgeCounts.put(next, incomingEdgeCounts.get(next) + 1);
            }
        }

        Queue<GraphPart> zeroIncoming = new ArrayDeque<>();
        for (Map.Entry<GraphPart, Integer> entry : incomingEdgeCounts.entrySet()) {
            if (entry.getValue() == 0) {
                zeroIncoming.offer(entry.getKey());
            }
        }

        int processed = 0;
        while (!zeroIncoming.isEmpty()) {
            GraphPart part = zeroIncoming.poll();
            processed++;
            for (GraphPart next : successors.get(part)) {
                int incoming = incomingEdgeCounts.get(next) - 1;
                incomingEdgeCounts.put(next, incoming);
                if (incoming == 0) {
                    zeroIncoming.offer(next);
                }
            }
        }
        return processed == successors.size();
    }

    private GraphPart findNearestCommonPostDominator(
            Set<GraphPart> startParts,
            Set<GraphPartEdge> backEdges,
            Set<GraphPart> stopParts,
            PrevNextWalker pnw,
            Set<GraphPartEdge> ignoredEdges,
            Set<GraphPart> excludedCandidates,
            Set<GraphPart> directOutParts
    ) {
        if (startParts.isEmpty()) {
            return null;
        }

        Map<GraphPart, List<GraphPart>> successors = new LinkedHashMap<>();
        Queue<GraphPart> queue = new ArrayDeque<>();
        queue.addAll(startParts);

        while (!queue.isEmpty()) {
            GraphPart part = queue.poll();
            if (successors.containsKey(part)) {
                continue;
            }

            List<GraphPart> nextParts = new ArrayList<>();
            successors.put(part, nextParts);
            if (stopParts.contains(part)) {
                continue;
            }

            for (GraphPart next : pnw.getNext(part)) {
                GraphPartEdge edge = new GraphPartEdge(part, next);
                if (ignoredEdges.contains(edge) || backEdges.contains(edge)) {
                    continue;
                }
                nextParts.add(next);
                queue.offer(next);
            }
        }

        List<GraphPart> parts = new ArrayList<>(successors.keySet());
        Map<GraphPart, Integer> indices = new LinkedHashMap<>();
        int[] allIndices = new int[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            indices.put(parts.get(i), i);
            allIndices[i] = i;
        }
        int[][] nextIndices = new int[parts.size()][];
        BitSet[] postDominators = new BitSet[parts.size()];
        // Set iteration order is used to break otherwise equal candidate ties.
        // Share the initial order, and only copy it when membership changes.
        int[][] postDominatorOrder = new int[parts.size()][];
        for (int i = 0; i < parts.size(); i++) {
            List<GraphPart> nextParts = successors.get(parts.get(i));
            nextIndices[i] = new int[nextParts.size()];
            for (int j = 0; j < nextParts.size(); j++) {
                nextIndices[i][j] = indices.get(nextParts.get(j));
            }
            BitSet initial = new BitSet(parts.size());
            if (nextParts.isEmpty()) {
                initial.set(i);
                postDominatorOrder[i] = new int[]{i};
            } else {
                initial.set(0, parts.size());
                postDominatorOrder[i] = allIndices;
            }
            postDominators[i] = initial;
        }

        boolean changed;
        do {
            changed = false;
            for (int i = 0; i < parts.size(); i++) {
                int[] next = nextIndices[i];
                BitSet updated = new BitSet(parts.size());
                if (next.length != 0) {
                    updated.or(postDominators[next[0]]);
                    for (int j = 1; j < next.length; j++) {
                        updated.and(postDominators[next[j]]);
                    }
                }
                updated.set(i);
                if (!updated.equals(postDominators[i])) {
                    int[] order = new int[updated.cardinality()];
                    int position = 0;
                    order[position++] = i;
                    if (next.length != 0) {
                        for (int candidate : postDominatorOrder[next[0]]) {
                            if (candidate != i && updated.get(candidate)) {
                                order[position++] = candidate;
                            }
                        }
                    }
                    postDominatorOrder[i] = order;
                    postDominators[i] = updated;
                    changed = true;
                }
            }
        } while (changed);

        BitSet common = null;
        int[] commonOrder = null;
        for (GraphPart startPart : startParts) {
            Integer index = indices.get(startPart);
            if (index == null) {
                return null;
            }
            if (common == null) {
                common = (BitSet) postDominators[index].clone();
                commonOrder = postDominatorOrder[index];
            } else {
                common.and(postDominators[index]);
            }
        }
        if (common == null) {
            return null;
        }
        Set<GraphPart> commonPostDominators = new LinkedHashSet<>();
        for (int candidate : commonOrder) {
            if (common.get(candidate)) {
                commonPostDominators.add(parts.get(candidate));
            }
        }
        commonPostDominators.removeAll(excludedCandidates);
        if (commonPostDominators.isEmpty()) {
            return null;
        }

        Map<GraphPart, Long> distanceSums = new LinkedHashMap<>();
        for (GraphPart candidate : commonPostDominators) {
            distanceSums.put(candidate, 0L);
        }

        for (GraphPart startPart : startParts) {
            Map<GraphPart, Integer> distances = new LinkedHashMap<>();
            Queue<GraphPart> distanceQueue = new ArrayDeque<>();
            distances.put(startPart, 0);
            distanceQueue.offer(startPart);

            while (!distanceQueue.isEmpty()) {
                GraphPart part = distanceQueue.poll();
                int nextDistance = distances.get(part) + 1;
                for (GraphPart next : successors.get(part)) {
                    if (!distances.containsKey(next)) {
                        distances.put(next, nextDistance);
                        distanceQueue.offer(next);
                    }
                }
            }

            for (GraphPart candidate : commonPostDominators) {
                Integer distance = distances.get(candidate);
                if (distance == null) {
                    return null;
                }
                distanceSums.put(candidate, distanceSums.get(candidate) + distance);
            }
        }

        GraphPart result = null;
        for (GraphPart candidate : commonPostDominators) {
            if (result == null) {
                result = candidate;
                continue;
            }

            int distanceCompare = Long.compare(distanceSums.get(candidate), distanceSums.get(result));
            if (distanceCompare < 0
                    || (distanceCompare == 0
                    && directOutParts.contains(candidate)
                    && !directOutParts.contains(result))
                    || (distanceCompare == 0
                    && directOutParts.contains(candidate) == directOutParts.contains(result)
                    && candidate.closedTime < result.closedTime)) {
                result = candidate;
            }
        }

        Logger.getLogger(LoopDetector.class.getName()).log(
                Level.FINE,
                "nearest common local exit postdominator: {0}",
                result
        );
        return result;
    }

    private Set<GraphPart> buildNaturalLoop(GraphPart tail, GraphPart header, PrevNextWalker pnw) {
        Set<GraphPart> loop = new LinkedHashSet<>();
        Deque<GraphPart> stack = new ArrayDeque<>();

        if (tail == header) {
            loop.add(header);
            return loop;
        }

        loop.add(header);
        loop.add(tail);
        stack.push(tail);

        while (!stack.isEmpty()) {
            GraphPart x = stack.pop();
            for (GraphPart p : pnw.getPrev(x)) {
                if (!loop.contains(p)) {
                    loop.add(p);
                    stack.push(p);
                }
            }
        }
        return loop;
    }

    private static class CandidateResult {

        GraphPart part;
        int numBranches;
        boolean inOutParts;
        boolean inBreaks;

        public CandidateResult(GraphPart part, int numBranches, boolean inOutParts, boolean inBreaks) {
            this.part = part;
            this.numBranches = numBranches;
            this.inOutParts = inOutParts;
            this.inBreaks = inBreaks;
        }

        @Override
        public String toString() {
            return "" + part + " (numBranches: " + numBranches + ", closedTime: " + part.closedTime + ", inOutParts: " + inOutParts + ", inBreaks: " + inBreaks + ")";
        }
    }

    /*
    private GraphPart getMostCommonPart(Set<GraphPart> parts, Set<GraphPartEdge> backEdges, PrevNextWalker pnw, boolean includeTheseParts) {

        if (parts.isEmpty()) {
            return null;
        }
        if (parts.size() == 1) {
            return parts.iterator().next();
        }

        List<Set<GraphPart>> reachables = new ArrayList<>();
        List<GraphPart> allPartsReachable = new ArrayList<>();

        for (GraphPart part : parts) {
            Set<GraphPart> reachable = getReachable(part, backEdges, new HashSet<>(), pnw);            
            reachables.add(reachable);
            allPartsReachable.addAll(reachable);
        }

        if (!includeTheseParts) {
            allPartsReachable.removeAll(parts);
        }

        allPartsReachable.sort(new Comparator<GraphPart>() {
            @Override
            public int compare(GraphPart o1, GraphPart o2) {
                return o1.closedTime - o2.closedTime;
            }
        });

        List<CandidateResult> candidates = new ArrayList<>();
        for (GraphPart part : allPartsReachable) {
            int numBranches = 0;
            for (Set<GraphPart> reachable : reachables) {
                if (reachable.contains(part)) {
                    numBranches++;
                }
            }
            candidates.add(new CandidateResult(part, numBranches, 0));
        }

        candidates.sort(new Comparator<CandidateResult>() {
            @Override
            public int compare(CandidateResult o1, CandidateResult o2) {
                int ret = o2.numBranches - o1.numBranches;
                if (ret != 0) {
                    return ret;
                }
                return o1.part.closedTime - o2.part.closedTime;
            }
        });

        return candidates.get(0).part;
    }

    private GraphPart getCommonPart(Set<GraphPart> parts, Set<GraphPartEdge> backEdges, PrevNextWalker pnw) {
        List<Set<GraphPart>> reachables = new ArrayList<>();
        List<GraphPart> allPartsReachable = new ArrayList<>();

        for (GraphPart part : parts) {
            Set<GraphPart> reachable = getReachable(part, backEdges, new HashSet<>(), pnw);
            reachables.add(reachable);
            allPartsReachable.addAll(reachable);
        }

        allPartsReachable.sort(new Comparator<GraphPart>() {
            @Override
            public int compare(GraphPart o1, GraphPart o2) {
                return o1.closedTime - o2.closedTime;
            }
        });

        for (GraphPart part : allPartsReachable) {
            boolean allContains = true;
            for (Set<GraphPart> reachable : reachables) {
                if (!reachable.contains(part)) {
                    allContains = false;
                    break;
                }
            }
            if (allContains) {
                return part;
            }
        }
        return null;
    }*/
    private Set<GraphPart> getReachable(GraphPart startPart, Set<GraphPartEdge> backEdges, Set<GraphPart> ignoredParts, PrevNextWalker pnw, Set<GraphPartEdge> ignoredEdges) {
        return getReachable(Collections.singleton(startPart), backEdges, ignoredParts, pnw, ignoredEdges, true);
    }

    private Set<GraphPart> getReachable(Set<GraphPart> startParts, Set<GraphPartEdge> backEdges, Set<GraphPart> stopParts,
            PrevNextWalker pnw, Set<GraphPartEdge> ignoredEdges, boolean includeBackEdgeTargets) {
        Set<GraphPart> visited = new LinkedHashSet<>();

        Queue<GraphPart> q = new ArrayDeque<>(startParts);
        while (!q.isEmpty()) {
            GraphPart part = q.poll();
            if (!visited.add(part) || stopParts.contains(part)) {
                continue;
            }

            for (GraphPart next : pnw.getNext(part)) {
                GraphPartEdge edge = new GraphPartEdge(part, next);

                if (ignoredEdges.contains(edge)) {
                    continue;
                }
                if (backEdges.contains(edge)) {
                    if (includeBackEdgeTargets) {
                        visited.add(edge.to);
                    }
                    continue;
                }
                q.offer(next);
            }
        }
        return visited;
    }

    private boolean hasTopologicalClosedTimes(Set<GraphPart> parts, PrevNextWalker pnw) {
        for (GraphPart part : parts) {
            if (part.closedTime <= 0) {
                return false;
            }
            for (GraphPart next : pnw.getNext(part)) {
                if (next.closedTime <= part.closedTime) {
                    return false;
                }
            }
        }
        return true;
    }

    private GraphPart partLeadsToGetPrev(GraphPart part1, GraphPart part2, Set<GraphPartEdge> backEdges, PrevNextWalker pnw, boolean ordered) {
        if (part1 == part2) {
            return null;
        }
        Stack<GraphPart> stack = new Stack<>();
        stack.push(part1);
        Set<GraphPart> visited = new HashSet<>();
        while (!stack.isEmpty()) {
            GraphPart part = stack.pop();
            if (ordered && part.closedTime >= part2.closedTime) {
                // All edges advance in this verified topological order. A
                // shared suffix beyond the target cannot lead back to it.
                continue;
            }
            if (visited.contains(part)) {
                continue;
            }
            visited.add(part);

            for (GraphPart next : pnw.getNext(part)) {
                GraphPartEdge edge = new GraphPartEdge(part, next);
                if (backEdges.contains(edge)) {
                    continue;
                }

                if (next == part2) {
                    return part;
                }

                stack.push(next);
            }
        }
        return null;
    }

    /*
    private boolean partLeadsTo(GraphPart part1, GraphPart part2, Set<GraphPartEdge> backEdges, PrevNextWalker pnw) {
        if (part1 == part2) {
            return false;
        }
        Stack<GraphPart> stack = new Stack<>();
        stack.push(part1);
        Set<GraphPart> visited = new HashSet<>();
        while (!stack.isEmpty()) {
            GraphPart part = stack.pop();
            if (visited.contains(part)) {
                continue;
            }
            visited.add(part);

            if (part == part2) {
                return true;
            }

            for (GraphPart next : pnw.getNext(part)) {
                GraphPartEdge edge = new GraphPartEdge(part, next);
                if (backEdges.contains(edge)) {
                    continue;
                }
                stack.push(next);
            }
        }
        return false;
    }
     */
    private Set<GraphPartEdge> getBackEdges(GraphPart firstPart, List<ThrowState> throwStates) throws InterruptedException {
        Deque<GraphPartEdge> stack = new ArrayDeque<>();
        stack.push(new GraphPartEdge(null, firstPart));
        Set<GraphPart> visited = new HashSet<>();
        Set<GraphPart> active = new HashSet<>();

        Set<GraphPartEdge> backEdges = new LinkedHashSet<>();

        while (!stack.isEmpty()) {
            GraphPartEdge edge = stack.pop();
            GraphPart part = edge.to;
            if (part == null) {
                active.remove(edge.from);
                continue;
            }
            if (active.contains(part)) {
                backEdges.add(edge);
                continue;
            }
            if (!visited.add(part)) {
                continue;
            }
            active.add(part);
            // This entry closes the part after all its successors have been visited.
            stack.push(new GraphPartEdge(part, null));
            for (GraphPart next : part.nextParts) {
                stack.push(new GraphPartEdge(part, next));
            }
            for (ThrowState ts : throwStates) {
                if (ts.throwingParts.contains(part)) {
                    stack.push(new GraphPartEdge(part, ts.targetPart));
                }
            }
        }

        return backEdges;
    }

    public static class LoopComparator implements Comparator<Loop> {

        public int compare(Loop o1, Loop o2) {
            GraphPart order1 = o1.orderPart;
            if (order1 == null) {
                order1 = o1.loopContinue;
            }
            GraphPart order2 = o2.orderPart;
            if (order2 == null) {
                order2 = o2.loopContinue;
            }

            int ret = order1.closedTime - order2.closedTime;
            if (ret != 0) {
                return ret;
            }
            ret = (o1.loopBreak == null ? 1 : 0) - (o2.loopBreak == null ? 1 : 0);
            if (ret != 0) {
                return ret;
            }
            if (o1.loopBreak == null) {
                return 0;
            }
            return o2.loopBreak.closedTime - o1.loopBreak.closedTime;
        }

    }
}
