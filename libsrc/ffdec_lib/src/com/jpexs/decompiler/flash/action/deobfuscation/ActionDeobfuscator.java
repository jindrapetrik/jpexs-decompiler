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
package com.jpexs.decompiler.flash.action.deobfuscation;

import com.jpexs.decompiler.flash.IdentifiersDeobfuscation;
import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.ActionList;
import com.jpexs.decompiler.flash.action.ActionListReader;
import com.jpexs.decompiler.flash.action.ActionScriptArray;
import com.jpexs.decompiler.flash.action.ActionScriptObject;
import com.jpexs.decompiler.flash.action.LocalDataArea;
import com.jpexs.decompiler.flash.action.SkipNextAction;
import com.jpexs.decompiler.flash.action.Stage;
import com.jpexs.decompiler.flash.action.fastactionlist.ActionItem;
import com.jpexs.decompiler.flash.action.fastactionlist.FastActionList;
import com.jpexs.decompiler.flash.action.fastactionlist.FastActionListIterator;
import com.jpexs.decompiler.flash.action.special.ActionEnd;
import com.jpexs.decompiler.flash.action.special.ActionStore;
import com.jpexs.decompiler.flash.action.swf4.ActionAdd;
import com.jpexs.decompiler.flash.action.swf4.ActionAnd;
import com.jpexs.decompiler.flash.action.swf4.ActionAsciiToChar;
import com.jpexs.decompiler.flash.action.swf4.ActionCharToAscii;
import com.jpexs.decompiler.flash.action.swf4.ActionDivide;
import com.jpexs.decompiler.flash.action.swf4.ActionEquals;
import com.jpexs.decompiler.flash.action.swf4.ActionGetTime;
import com.jpexs.decompiler.flash.action.swf4.ActionGetVariable;
import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf4.ActionLess;
import com.jpexs.decompiler.flash.action.swf4.ActionMBAsciiToChar;
import com.jpexs.decompiler.flash.action.swf4.ActionMBStringLength;
import com.jpexs.decompiler.flash.action.swf4.ActionMultiply;
import com.jpexs.decompiler.flash.action.swf4.ActionNot;
import com.jpexs.decompiler.flash.action.swf4.ActionOr;
import com.jpexs.decompiler.flash.action.swf4.ActionPop;
import com.jpexs.decompiler.flash.action.swf4.ActionPush;
import com.jpexs.decompiler.flash.action.swf4.ActionSetVariable;
import com.jpexs.decompiler.flash.action.swf4.ActionStringAdd;
import com.jpexs.decompiler.flash.action.swf4.ActionStringEquals;
import com.jpexs.decompiler.flash.action.swf4.ActionStringLength;
import com.jpexs.decompiler.flash.action.swf4.ActionStringLess;
import com.jpexs.decompiler.flash.action.swf4.ActionSubtract;
import com.jpexs.decompiler.flash.action.swf4.ActionToInteger;
import com.jpexs.decompiler.flash.action.swf4.ConstantIndex;
import com.jpexs.decompiler.flash.action.swf4.RegisterNumber;
import com.jpexs.decompiler.flash.action.swf5.ActionAdd2;
import com.jpexs.decompiler.flash.action.swf5.ActionBitAnd;
import com.jpexs.decompiler.flash.action.swf5.ActionBitLShift;
import com.jpexs.decompiler.flash.action.swf5.ActionBitOr;
import com.jpexs.decompiler.flash.action.swf5.ActionBitRShift;
import com.jpexs.decompiler.flash.action.swf5.ActionBitURShift;
import com.jpexs.decompiler.flash.action.swf5.ActionBitXor;
import com.jpexs.decompiler.flash.action.swf5.ActionCallFunction;
import com.jpexs.decompiler.flash.action.swf5.ActionConstantPool;
import com.jpexs.decompiler.flash.action.swf5.ActionDecrement;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineFunction;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineLocal;
import com.jpexs.decompiler.flash.action.swf5.ActionEquals2;
import com.jpexs.decompiler.flash.action.swf5.ActionIncrement;
import com.jpexs.decompiler.flash.action.swf5.ActionInitArray;
import com.jpexs.decompiler.flash.action.swf5.ActionInitObject;
import com.jpexs.decompiler.flash.action.swf5.ActionLess2;
import com.jpexs.decompiler.flash.action.swf5.ActionModulo;
import com.jpexs.decompiler.flash.action.swf5.ActionNewObject;
import com.jpexs.decompiler.flash.action.swf5.ActionPushDuplicate;
import com.jpexs.decompiler.flash.action.swf5.ActionReturn;
import com.jpexs.decompiler.flash.action.swf5.ActionToNumber;
import com.jpexs.decompiler.flash.action.swf5.ActionToString;
import com.jpexs.decompiler.flash.action.swf5.ActionTypeOf;
import com.jpexs.decompiler.flash.action.swf5.ActionWith;
import com.jpexs.decompiler.flash.action.swf6.ActionGreater;
import com.jpexs.decompiler.flash.action.swf6.ActionStringGreater;
import com.jpexs.decompiler.flash.action.swf7.ActionDefineFunction2;
import com.jpexs.decompiler.flash.action.swf7.ActionTry;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.ecma.EcmaScript;
import com.jpexs.decompiler.flash.helpers.SWFDecompilerAdapter;
import com.jpexs.decompiler.flash.helpers.collections.FixItemCounterStack;
import com.jpexs.decompiler.graph.GraphSourceItemContainer;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.model.FalseItem;
import com.jpexs.decompiler.graph.model.PushItem;
import com.jpexs.helpers.CancellableWorker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Stack;

/**
 * ActionScript 1/2 deobfuscator.
 *
 * @author JPEXS
 */
public class ActionDeobfuscator extends SWFDecompilerAdapter {

    /**
     * Constructor.
     */
    public ActionDeobfuscator() {
        super();
    }

    @Override
    public void actionListParsed(ActionList actions, SWF swf) throws InterruptedException {
        FastActionList fastActions = new FastActionList(actions);
        removeImmediatelyExitedTryHeaders(fastActions);
        fastActions.removeUnknownActions();
        fastActions.expandPushes();
        Map<String, Object> fakeFunctions = getFakeFunctionResults(fastActions);
        removeObfuscationAtEntry(fastActions, fakeFunctions);
        removeObfuscationInFlowOrder(fastActions, fakeFunctions);
        boolean changed = true;
        boolean useVariables = false;
        // Keep the original jump targets even beyond a function's declared
        // end. Its body may also be entered from a different function, whose
        // execution range has a different end.
        while (changed) {
            while (changed) {
                changed = removeGetTimes(fastActions);
                changed |= removeObfuscationIfs(fastActions, fakeFunctions, useVariables);
                actions.setActions(fastActions.toActionList());
                changed |= ActionListReader.fixConstantPools(null, actions);
                if (!changed && !useVariables) {
                    useVariables = true;
                    changed = true;
                }
            }
            if (Configuration.deobfuscateAs12RemoveInvalidNamesAssignments.get()) {
                changed = removeObfuscatedUnusedVariables(fastActions);
                actions.setActions(fastActions.toActionList());
            }
        }
    }

    private void removeImmediatelyExitedTryHeaders(FastActionList actions) {
        FastActionListIterator iterator = actions.iterator();
        while (iterator.hasNext()) {
            ActionItem item = iterator.next();
            if (!(item.action instanceof ActionTry)) {
                continue;
            }
            ActionTry action = (ActionTry) item.action;
            long start = action.getAddress() + action.getHeaderSize();
            long end = start + action.getContainerSizes().get(0);
            ActionItem first = item.next;
            if (action.finallyBlockFlag || first.action.getAddress() >= end) {
                continue;
            }
            Set<ActionItem> visited = new HashSet<>();
            while (first.action instanceof ActionJump && first.getJumpTarget() != null && visited.add(first)) {
                first = first.getJumpTarget();
                long target = first.action.getAddress();
                if (target >= start && target < end) {
                    continue;
                }
                // The initial jump cannot throw and leaves the protected range
                // immediately. Its catch handler can never run. Keep all body
                // actions, since the jump may enter them again from outside.
                iterator.remove();
                break;
            }
        }
    }

    private boolean removeGetTimes(FastActionList actions) throws InterruptedException {
        if (actions.isEmpty()) {
            return false;
        }

        boolean ret = false;
        boolean changed = true;
        int getTimeCount = 1;
        while (changed && getTimeCount > 0) {
            changed = false;
            actions.removeUnreachableActions();
            actions.removeZeroJumps();
            getTimeCount = 0;

            // GetTime, If => Jump, assume GetTime > 0
            FastActionListIterator iterator = actions.iterator();
            while (iterator.hasNext()) {
                Action a = iterator.next().action;
                ActionItem a2Item = iterator.peek(0);
                Action a2 = a2Item.action;
                boolean isGetTime = a instanceof ActionGetTime;
                if (isGetTime) {
                    getTimeCount++;
                }

                if (isGetTime && a2 instanceof ActionIf) {
                    ActionJump jump = new ActionJump(0, actions.getCharset());
                    ActionItem jumpItem = new ActionItem(jump);
                    jumpItem.setJumpTarget(a2Item.getJumpTarget());

                    /* This simple approach does not work                    
                    
                    iterator.remove(); // GetTime
                    iterator.next();
                    iterator.remove(); // If
                    iterator.add(jumpItem); // replace If with Jump
                     */
                    //Must remove + add in this particular order,
                    //otherwise if will map the jumpsTo after the new jumpItem.
                    iterator.next(); //to If
                    iterator.add(jumpItem);  // Add Jump after If

                    //Now go back and remove GetTime, If...
                    iterator.prev(); //to If
                    iterator.prev(); //to GetTime

                    iterator.remove(); //GetTime
                    iterator.next();
                    iterator.remove(); //If
                    iterator.next();

                    changed = true;
                    ret = true;
                    getTimeCount--;
                }
            }

            if (!changed && getTimeCount > 0) {
                // GetTime, Increment If => Jump
                iterator = actions.iterator();
                while (iterator.hasNext()) {
                    Action a = iterator.next().action;
                    Action a1 = iterator.peek(0).action;
                    ActionItem a2Item = iterator.peek(1);
                    Action a2 = a2Item.action;
                    if (a instanceof ActionGetTime && a1 instanceof ActionIncrement && a2 instanceof ActionIf) {
                        ActionJump jump = new ActionJump(0, actions.getCharset());
                        ActionItem jumpItem = new ActionItem(jump);
                        jumpItem.setJumpTarget(a2Item.getJumpTarget());
                        /* This simple approach does not work
                        iterator.remove(); // GetTime
                        iterator.next();
                        iterator.remove(); // Increment
                        iterator.next();
                        iterator.remove(); // If
                        iterator.add(jumpItem); // replace If with Jump
                         */

                        //Must remove + add in this particular order,
                        //otherwise if will map the jumpsTo after the new jumpItem.
                        iterator.next(); //to Increment
                        iterator.next(); //to If
                        iterator.add(jumpItem); // Add Jump after If

                        //Now go back and remove GetTime, Increment, If...
                        iterator.prev(); //to If
                        iterator.prev(); //to Increment
                        iterator.prev(); //to GetTime

                        iterator.remove(); //GetTime
                        iterator.next();
                        iterator.remove(); //Increment
                        iterator.next();
                        iterator.remove(); //If

                        iterator.next();

                        changed = true;
                        ret = true;
                    }
                }
            }
        }

        return ret;
    }

    /**
     * Follow the script entry with known variable assignments before examining
     * every block. A constant dispatcher can otherwise keep thousands of dead
     * branches alive until the later variable-aware passes.
     */
    private void removeObfuscationAtEntry(FastActionList actions, Map<String, Object> fakeFunctions) throws InterruptedException {
        if (actions.isEmpty()) {
            return;
        }
        LocalDataArea localData = new LocalDataArea(new Stage(null), true);
        localData.stack = new FixItemCounterStack();
        localData.checkStackSize = false;
        ExecutionResult result = new ExecutionResult();
        FastActionListIterator iterator = actions.iterator();
        ActionItem entry = iterator.next();
        executeActions(entry, localData, getConstantPool(actions), result, fakeFunctions, true, true, getLoopHeaders(actions));
        if (result.item != null && result.resultValue == null) {
            replaceExecutionResult(actions, iterator, entry, result, false);
        }
    }

    /**
     * Prefer reachable paths from the entry over the physical instruction
     * order. An opaque branch after a real operation can otherwise keep large
     * blocks of decoy instructions alive during the general passes.
     */
    private void removeObfuscationInFlowOrder(FastActionList actions, Map<String, Object> fakeFunctions) throws InterruptedException {
        actions.removeUnreachableActions();
        Set<ActionItem> visited = new HashSet<>();
        Deque<ActionItem> pending = new ArrayDeque<>();
        if (!actions.isEmpty()) {
            pending.add(actions.first());
        }
        Map<ActionItem, ActionConstantPool> pools = getKnownConstantPools(actions);
        Set<ActionItem> loopHeaders = getLoopHeaders(actions);
        LocalDataArea localData = new LocalDataArea(new Stage(null), true);
        localData.stack = new FixItemCounterStack();
        ExecutionResult result = new ExecutionResult();
        while (!pending.isEmpty()) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            ActionItem item = pending.removeLast();
            if (!visited.add(item)) {
                continue;
            }
            localData.clear();
            // Real operations may change variables or consume stack values.
            // Only fold a new, self-contained constant prefix after them.
            localData.checkStackSize = true;
            result.clear();
            ActionItem stoppedAt = executeActions(item, localData, pools.get(item), result, fakeFunctions, false, false, loopHeaders);
            if (result.item != null && result.resultValue == null) {
                FastActionListIterator iterator = actions.iterator();
                iterator.next();
                iterator.setCurrent(item.next);
                if (replaceExecutionResult(actions, iterator, item, result, true)) {
                    visited.clear();
                    pending.clear();
                    pending.add(actions.first());
                    pools = getKnownConstantPools(actions);
                    loopHeaders = getLoopHeaders(actions);
                    continue;
                }
            }
            if (stoppedAt != item) {
                // Do not simulate every suffix of a long literal prefix again.
                if (stoppedAt != null) {
                    pending.add(stoppedAt);
                }
                continue;
            }
            Action action = item.action;
            if (action.isExit() || action instanceof GraphSourceItemContainer || action instanceof ActionStore) {
                continue;
            }
            if (action instanceof ActionJump || action instanceof ActionIf) {
                if (item.getJumpTarget() != null) {
                    pending.add(item.getJumpTarget());
                }
                // A real condition is unknown here: visit both successors
                // without assuming its result or carrying its operand stack.
                if (action instanceof ActionIf) {
                    pending.add(item.next);
                }
            } else if (!action.isBranch() && !action.isJump()) {
                pending.add(item.next);
            }
        }
    }

    private boolean removeObfuscationIfs(FastActionList actions, Map<String, Object> fakeFunctions, boolean useVariables) throws InterruptedException {
        if (actions.isEmpty()) {
            return false;
        }

        boolean ret = false;
        actions.removeUnreachableActions();
        actions.removeZeroJumps();

        Map<ActionItem, ActionConstantPool> pools = getKnownConstantPools(actions);
        Set<ActionItem> loopHeaders = getLoopHeaders(actions);
        Set<ActionItem> unproductivePushes = getUnproductivePushStarts(actions, pools);
        LocalDataArea localData = new LocalDataArea(new Stage(null), true);
        localData.stack = new FixItemCounterStack();
        ExecutionResult result = new ExecutionResult();
        FastActionListIterator iterator = actions.iterator();
        boolean first = true;
        while (iterator.hasNext()) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }

            ActionItem actionItem = iterator.next();
            if (!first && unproductivePushes.contains(actionItem)) {
                // This empty-stack attempt cannot produce a replacement.
                continue;
            }
            result.clear();
            localData.clear();

            /*
            When running code from first action,
            there can be pops from stack when the stack is empty
            which results in Undefined popped.
            Some obfuscated code checks for these undefineds like:
            
            Not
            If loc1
                ConstantPool
                Jump loc2
            loc1:
                <code>
            loc2:
            
             */
            localData.checkStackSize = !first; //this enables popping undefineds

            executeActions(actionItem, localData, pools.get(actionItem), result, fakeFunctions, useVariables, first, loopHeaders);

            if (result.item != null && result.resultValue == null) {
                boolean changed = replaceExecutionResult(actions, iterator, actionItem, result, true);
                ret |= changed;
                if (changed && !unproductivePushes.isEmpty()) {
                    unproductivePushes = getUnproductivePushStarts(actions, pools);
                }
            }

            first = false;
        }

        //actions.setExcludedFlags(false);
        return ret;
    }

    /** Literal starts that cannot produce a result before interpretation stops. */
    private Set<ActionItem> getUnproductivePushStarts(FastActionList actions, Map<ActionItem, ActionConstantPool> pools) {
        Set<ActionItem> result = Collections.newSetFromMap(new IdentityHashMap<>());
        long requiredValues = 0;
        boolean stopsAtConstructor = false;
        int remaining = actions.size();
        for (ActionItem item = actions.last(); remaining > 0; remaining--, item = item.prev) {
            if (item.action instanceof ActionPush && ((ActionPush) item.action).values.size() == 1) {
                if (stopsAtConstructor || requiredValues > 1) {
                    result.add(item);
                }
                requiredValues = Math.max(0, requiredValues - 1);
                continue;
            }
            if (remaining > 1 && (item.action instanceof ActionInitArray || item.action instanceof ActionInitObject)
                    && item.prev.action instanceof ActionPush) {
                ActionPush countPush = (ActionPush) item.prev.action;
                Object value = countPush.values.size() == 1 ? countPush.values.get(0) : null;
                if (value instanceof Number) {
                    double count = ((Number) value).doubleValue();
                    int slotsPerItem = item.action instanceof ActionInitObject ? 2 : 1;
                    if (count >= 0 && count <= Integer.MAX_VALUE / slotsPerItem && count == Math.floor(count)) {
                        // Walk backwards through nested initializers without
                        // constructing their values. Each consumes its inputs
                        // and supplies one value to the remaining literal run.
                        requiredValues = (long) count * slotsPerItem + Math.max(0, requiredValues - 1);
                        item = item.prev;
                        remaining--;
                        if (stopsAtConstructor || requiredValues > 0) {
                            result.add(item);
                        }
                        continue;
                    }
                }
            }
            // Do not carry stack requirements across branches or operations
            // which could capture a useful result before a later underflow.
            requiredValues = 0;
            stopsAtConstructor = item.action instanceof ActionNewObject;
        }
        addUnproductiveAssignmentStarts(actions, pools, result);
        return result;
    }

    /** A terminal run of distinct literal assignments is already minimal. */
    private void addUnproductiveAssignmentStarts(FastActionList actions, Map<ActionItem, ActionConstantPool> pools,
            Set<ActionItem> result) {
        Set<String> names = new HashSet<>();
        boolean literalSuffix = false;
        int remaining = actions.size();
        for (ActionItem item = actions.last(); remaining > 0; remaining--, item = item.prev) {
            if (item.action instanceof ActionEnd) {
                literalSuffix = true;
                names.clear();
                continue;
            }
            if (literalSuffix && remaining > 2 && item.action instanceof ActionSetVariable
                    && item.prev.action instanceof ActionPush && item.prev.prev.action instanceof ActionPush) {
                Object value = getSinglePushValue(item.prev, pools);
                Object name = getSinglePushValue(item.prev.prev, pools);
                if (name instanceof String && isLiteralPushValue(value) && names.add((String) name)) {
                    // Re-emitting these assignments needs at least the same
                    // three instructions each. Do not simulate every suffix
                    // and copy its growing variable map at every assignment.
                    item = item.prev.prev;
                    remaining -= 2;
                    result.add(item);
                    continue;
                }
            }
            // A read, branch, computation or repeated name may allow folding.
            literalSuffix = false;
            names.clear();
        }
    }

    private Object getSinglePushValue(ActionItem item, Map<ActionItem, ActionConstantPool> pools) {
        ActionPush push = (ActionPush) item.action;
        if (push.values.size() != 1) {
            return null;
        }
        Object value = push.values.get(0);
        if (value instanceof ConstantIndex) {
            ActionConstantPool pool = pools.get(item);
            int index = ((ConstantIndex) value).index;
            if (pool != null && index >= 0 && index < pool.constantPool.size()) {
                return pool.constantPool.get(index);
            }
        }
        return value;
    }

    private boolean replaceExecutionResult(FastActionList actions, FastActionListIterator iterator, ActionItem actionItem, ExecutionResult result, boolean allActionsReachable) throws InterruptedException {
        if (result.trailingResult != null
                && replaceExecutionResultCandidate(actions, iterator, actionItem, result.trailingResult, allActionsReachable, result.loopEntries)) {
            return true;
        }
        if (replaceExecutionResultCandidate(actions, iterator, actionItem, result, allActionsReachable, result.loopEntries)) {
            return true;
        }
        return result.stackOnlyResult != null
                && replaceExecutionResultCandidate(actions, iterator, actionItem, result.stackOnlyResult, allActionsReachable, result.loopEntries);
    }

    private boolean replaceExecutionResultCandidate(FastActionList actions, FastActionListIterator iterator, ActionItem actionItem, ExecutionResult result, boolean allActionsReachable, List<ExecutionResult> loopEntries) throws InterruptedException {
        result = preserveLoopEntry(actions, actionItem, result, loopEntries);
        // Count each literal as at least one instruction before constructing the replacement.
        int minReplacementCount = 1 + result.stack.size() + 3 * result.variables.size();
        if (result.constantPool != null) {
            minReplacementCount++;
        }
        if (minReplacementCount >= result.maxSkippedInstructions) {
            return false;
        }

        String charset = actions.getCharset();
        List<Action> replacement = new ArrayList<>();
        Set<ActionScriptObject> seenObjects = Collections.newSetFromMap(new IdentityHashMap<>());
        if (result.constantPool != null) {
            replacement.add(new ActionConstantPool(new ArrayList<>(result.constantPool.constantPool), charset));
        }
        for (Map.Entry<String, Object> variable : result.variables.entrySet()) {
            String name = variable.getKey();
            if (!appendLiteral(replacement, name, seenObjects, charset)
                    || !appendLiteral(replacement, variable.getValue(), seenObjects, charset)) {
                return false;
            }
            replacement.add(result.defines.contains(name) ? new ActionDefineLocal() : new ActionSetVariable());
        }
        for (Object value : result.stack) {
            if (!appendLiteral(replacement, value, seenObjects, charset)) {
                return false;
            }
        }

        int newInstructionCount = replacement.size() + 1;
        if (newInstructionCount >= result.maxSkippedInstructions) {
            return false;
        }
        if (newInstructionCount >= result.minSkippedInstructions
                && newInstructionCount >= actions.getUnreachableActionCount(actionItem, result.item, allActionsReachable)) {
            return false;
        }

        if (replacement.isEmpty() && actionItem.action instanceof ActionJump) {
            actionItem.setJumpTarget(result.item);
        } else {
            ActionItem previous = actionItem.prev;
            for (Action action : replacement) {
                iterator.addBefore(new ActionItem(action));
            }
            ActionItem jump = new ActionItem(new ActionJump(0, charset));
            jump.setJumpTarget(result.item);
            iterator.addBefore(jump);
            actions.replaceJumpTargets(actionItem, previous.next);
        }

        ActionItem prevItem = actionItem.prev;
        actions.removeUnreachableActions();
        actions.removeZeroJumps();
        iterator.setCurrent(prevItem.next.next);
        return true;
    }

    /** Include forward entries into a loop, not just the targets of its backward edges. */
    private Set<ActionItem> getLoopHeaders(FastActionList actions) {
        Map<ActionItem, Integer> positions = new IdentityHashMap<>();
        int position = 0;
        for (ActionItem item : actions) {
            positions.put(item, position++);
        }
        // Mark the union of backward-edge spans in linear time. Reachability
        // from the proposed shortcut below verifies whether an entry survives.
        int[] spans = new int[positions.size() + 1];
        position = 0;
        for (ActionItem item : actions) {
            Integer target = positions.get(item.getJumpTarget());
            if (target != null && target <= position) {
                spans[target]++;
                spans[position + 1]--;
            }
            position++;
        }
        Set<ActionItem> headers = Collections.newSetFromMap(new IdentityHashMap<>());
        int activeSpans = 0;
        position = 0;
        for (ActionItem item : actions) {
            activeSpans += spans[position++];
            if (activeSpans > 0 && item.isJumpTarget()) {
                headers.add(item);
            }
        }
        return headers;
    }

    /** Do not specialize a first iteration when the replacement still enters its cycle. */
    private ExecutionResult preserveLoopEntry(FastActionList actions, ActionItem start, ExecutionResult result,
            List<ExecutionResult> loopEntries) throws InterruptedException {
        Set<ActionItem> headers = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ExecutionResult entry : loopEntries) {
            // Replacing the header itself redirects every incoming edge, so
            // its simplified prefix runs on every iteration, not just the first.
            if (entry.item != start && entry.instructionsProcessed < result.instructionsProcessed) {
                headers.add(entry.item);
            }
        }
        if (headers.isEmpty()) {
            return result;
        }
        Set<ActionItem> reachable = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<ActionItem> pending = new ArrayDeque<>();
        pending.add(result.item);
        while (!pending.isEmpty()) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            ActionItem item = pending.removeLast();
            if (!reachable.add(item)) {
                continue;
            }
            if (item == start) {
                // This outgoing edge will be replaced by the shortcut.
                continue;
            }
            if (item.getJumpTarget() != null) {
                pending.add(item.getJumpTarget());
            }
            if (!item.action.isExit() && !(item.action instanceof ActionJump) && item != actions.last()) {
                pending.add(item.next);
            }
            if (item.action instanceof GraphSourceItemContainer) {
                for (ActionItem last : item.getContainerLastActions()) {
                    if (last != null && last != actions.last()) {
                        pending.add(last.next);
                    }
                }
            }
        }
        for (ExecutionResult entry : loopEntries) {
            if (headers.contains(entry.item) && reachable.contains(entry.item)) {
                return entry;
            }
        }
        return result;
    }

    private static boolean isLiteralPushValue(Object value) {
        return ActionPush.isValidValue(value) && !(value instanceof RegisterNumber) && !(value instanceof ConstantIndex);
    }

    private static boolean appendLiteral(List<Action> output, Object value, Set<ActionScriptObject> seenObjects, String charset) {
        if (isLiteralPushValue(value)) {
            output.add(new ActionPush(value, charset));
            return true;
        }

        // Build backwards so nested initializers can be emitted without recursive calls.
        List<Object> pending = new ArrayList<>();
        List<Action> reversed = new ArrayList<>();
        pending.add(value);
        while (!pending.isEmpty()) {
            Object item = pending.remove(pending.size() - 1);
            if (isLiteralPushValue(item)) {
                reversed.add(new ActionPush(item, charset));
                continue;
            }
            if (item == null || (item.getClass() != ActionScriptArray.class && item.getClass() != ActionScriptObject.class)) {
                return false;
            }
            ActionScriptObject object = (ActionScriptObject) item;
            // A literal cannot recreate shared references, cycles or inheritance state.
            if (!seenObjects.add(object) || object.hasNonLiteralState()) {
                return false;
            }
            Map<String, Object> members = object.getOwnMembers();
            if (object instanceof ActionScriptArray) {
                if (!members.isEmpty()) {
                    return false;
                }
                ActionScriptArray array = (ActionScriptArray) object;
                reversed.add(new ActionInitArray());
                reversed.add(new ActionPush((long) array.getLength(), charset));
                for (int i = array.getLength() - 1; i >= 0; i--) {
                    pending.add(array.getValueAtIndex(i));
                }
            } else {
                reversed.add(new ActionInitObject());
                reversed.add(new ActionPush((long) members.size(), charset));
                List<Map.Entry<String, Object>> entries = new ArrayList<>(members.entrySet());
                for (int i = entries.size() - 1; i >= 0; i--) {
                    Map.Entry<String, Object> entry = entries.get(i);
                    pending.add(entry.getKey());
                    pending.add(entry.getValue());
                }
            }
        }
        Collections.reverse(reversed);
        output.addAll(reversed);
        return true;
    }

    private boolean removeObfuscatedUnusedVariables(FastActionList actions) throws InterruptedException {
        if (actions.isEmpty()) {
            return false;
        }

        Map<String, Integer> pushValues = getPushValues(actions);

        boolean ret = false;

        // Push, Push DefineLocal => remove when first pushed value is obfuscated and never used
        FastActionListIterator iterator = actions.iterator();
        while (iterator.hasNext()) {
            Action a = iterator.next().action;
            Action a1 = iterator.peek(0).action;
            Action a2 = iterator.peek(1).action;
            if (a instanceof ActionPush && a1 instanceof ActionPush && a2 instanceof ActionDefineLocal) {
                ActionPush pushName = (ActionPush) a;
                ActionPush pushValue = (ActionPush) a1;
                if (pushName.values.size() == 1 && pushValue.values.size() == 1) {
                    String strName = EcmaScript.toString(pushName.values.get(0), pushName.constantPool);
                    if (isFakeName(strName) && pushValues.get(strName) == 1) {
                        iterator.remove(); // Push name
                        iterator.next();
                        iterator.remove(); // Push value
                        iterator.next();
                        iterator.remove(); // DefineLocal
                        ret = true;
                    }
                }
            }
        }

        return ret;
    }

    private Map<String, Integer> getPushValues(FastActionList actions) {
        Map<String, Integer> ret = new HashMap<>();
        for (ActionItem actionItem : actions) {
            Action action = actionItem.action;
            if (action instanceof ActionPush) {
                ActionPush push = (ActionPush) action;
                for (int i = 0; i < push.values.size(); i++) {
                    String str = EcmaScript.toString(push.values.get(i), push.constantPool);
                    Integer cnt = ret.get(str);
                    cnt = cnt == null ? 1 : cnt + 1;
                    ret.put(str, cnt);
                }
            }
        }

        return ret;
    }

    private Map<ActionItem, ActionConstantPool> getKnownConstantPools(FastActionList actions) {
        Map<ActionItem, ActionConstantPool> result = new IdentityHashMap<>();
        ActionConstantPool fallback = getConstantPool(actions);
        // Their implicit skip edges are not recorded as jump targets.
        // Retain the previous conservative behavior for such scripts.
        for (ActionItem item : actions) {
            if (item.action instanceof ActionStore || item.action instanceof SkipNextAction) {
                for (ActionItem other : actions) {
                    result.put(other, fallback);
                }
                return result;
            }
        }
        if (actions.isEmpty()) {
            return result;
        }
        Deque<ActionItem> pending = new ArrayDeque<>();
        mergeConstantPool(result, pending, actions.first(), fallback);
        while (!pending.isEmpty()) {
            ActionItem item = pending.removeFirst();
            ActionConstantPool pool = result.get(item);
            Action action = item.action;
            if (action instanceof ActionConstantPool) {
                pool = (ActionConstantPool) action;
            } else if (action instanceof GraphSourceItemContainer) {
                // A function body has its own execution range. With/try can
                // also leave through handlers, so do not infer pools across
                // container boundaries from their physical instruction order.
                pool = fallback;
                for (ActionItem last : item.getContainerLastActions()) {
                    if (last != actions.last()) {
                        mergeConstantPool(result, pending, last.next, fallback);
                    }
                }
            }
            if (action instanceof ActionJump || action instanceof ActionIf) {
                if (item.getJumpTarget() != null) {
                    mergeConstantPool(result, pending, item.getJumpTarget(), pool);
                }
            }
            if (!action.isExit() && !(action instanceof ActionJump) && item != actions.last()) {
                mergeConstantPool(result, pending, item.next, item.isContainerLastAction() ? fallback : pool);
            }
        }
        return result;
    }

    private void mergeConstantPool(Map<ActionItem, ActionConstantPool> pools, Deque<ActionItem> pending,
            ActionItem item, ActionConstantPool pool) {
        if (!pools.containsKey(item)) {
            pools.put(item, pool);
            pending.addLast(item);
        } else if (pools.get(item) != null && pools.get(item) != pool) {
            // Different incoming pools make the state unknown. Do not fold an
            // indexed constant until every incoming path agrees on its pool.
            pools.put(item, null);
            pending.addLast(item);
        }
    }

    private ActionConstantPool getConstantPool(FastActionList actions) {
        ActionConstantPool cPool = null;
        for (ActionItem actionItem : actions) {
            Action action = actionItem.action;
            if (action instanceof ActionConstantPool) {
                if (cPool != null) {
                    // there are multiple constant pools
                    return null;
                }
                cPool = (ActionConstantPool) action;
            }
        }
        return cPool;
    }

    private Map<String, Object> getFakeFunctionResults(FastActionList actions) throws InterruptedException {
        /*
         DefineFunction "fakeName" 0  {
         Push 1777
         Return
         }
         */

        Map<String, Object> results = new HashMap<>();

        LocalDataArea localData = new LocalDataArea(new Stage(null));
        localData.stack = new FixItemCounterStack();
        ExecutionResult result = new ExecutionResult();
        Set<ActionItem> loopHeaders = getLoopHeaders(actions);
        for (ActionItem actionItem : actions) {
            Action action = actionItem.action;
            if (action instanceof ActionDefineFunction) {
                ActionDefineFunction def = (ActionDefineFunction) action;
                if (def.paramNames.isEmpty() && def.functionName.length() > 0) {
                    // remove function only when the function name contains only non printable characters
                    if (!isFakeName(def.functionName)) {
                        continue;
                    }

                    result.clear();
                    if (markContainerActions(actionItem, actions)) {
                        localData.clear();
                        executeActions(actionItem.next, localData, null, result, null, true, false, loopHeaders);
                        if (isLiteralPushValue(result.resultValue)) {
                            results.put(def.functionName, result.resultValue);
                            actions.removeIncludedActions();
                        }
                    }
                }
            }
        }

        actions.setExcludedFlags(false);
        return results;
    }

    private boolean markContainerActions(ActionItem actionItem, FastActionList actions) {
        ActionItem lastActionItem = actionItem.getContainerLastActions().get(0);
        // has at least 1 inner item
        if (lastActionItem != actionItem) {
            actions.setExcludedFlags(true);
            ActionItem actionItem2 = actionItem;
            do {
                actionItem2.excluded = false;
                actionItem2 = actionItem2.next;
            } while (actionItem2 != lastActionItem && actionItem2 != actions.last());
            actionItem2.excluded = false;

            return true;
        }

        return false;
    }

    /**
     * Check if the name is fake.
     *
     * @param name Name
     * @return True if the name is fake
     */
    protected boolean isFakeName(String name) {
        return !IdentifiersDeobfuscation.isValidName(false, name);
    }

    private static boolean canSkipContainerBoundaryAtScriptEntry(Action action) {
        // The simulator stops at these headers. A jump from the script entry can run
        // bytes in their bodies without opening a with scope, calling a function or entering a try.
        return action instanceof ActionWith || action instanceof ActionDefineFunction
                || action instanceof ActionDefineFunction2 || action instanceof ActionTry;
    }

    /**
     * Execute actions.
     *
     * @param item Action item
     * @param localData Local data
     * @param constantPool Constant pool
     * @param result Execution result
     * @param fakeFunctions Fake functions
     * @param useVariables Use variables
     * @param startsAtScriptEntry Whether execution starts at the script entry
     * @param loopHeaders Possible loop entries
     * @return First action not executed, or the final action when execution ends
     * @throws InterruptedException On interrupt
     */
    private ActionItem executeActions(ActionItem item, LocalDataArea localData, ActionConstantPool constantPool, ExecutionResult result, Map<String, Object> fakeFunctions, boolean useVariables, boolean startsAtScriptEntry, Set<ActionItem> loopHeaders) throws InterruptedException {
        if (item.action.isExit()) {
            return item;
        }

        // Push metadata may still refer to a discarded obfuscation pool.
        // Interpret indices using the known pool, then any pool executed below.
        localData.constantPool = constantPool == null ? null : constantPool.constantPool;
        FixItemCounterStack stack = (FixItemCounterStack) localData.stack;
        int instructionsProcessed = 0;
        int skippedInstructions = 0;
        ActionConstantPool lastConstantPool = null;

        int executionLimit = Configuration.as12DeobfuscatorExecutionLimit.get();
        boolean skippedInstructionsUnknown = false;
        boolean jumpedHere = true;
        boolean jumpFound = false;
        boolean pushDuplicateBefore = false;
        Set<ActionItem> enteredLoops = new HashSet<>();
        while (true) {
            if (item.isExcluded()) {
                break;
            }
            
            if (instructionsProcessed > executionLimit) {
                break;
            }

            if (loopHeaders.contains(item) && stack.allItemsFixed() && enteredLoops.add(item)) {
                ExecutionResult entry = new ExecutionResult();
                entry.defines.addAll(result.defines);
                captureExecutionResult(item, localData, entry, instructionsProcessed, skippedInstructions,
                        skippedInstructionsUnknown ? Integer.MAX_VALUE : skippedInstructions, lastConstantPool);
                result.loopEntries.add(entry);
            }

            Action action = item.action;

            if (action instanceof ActionPush) {
                for (Object value : ((ActionPush) action).values) {
                    if (value instanceof RegisterNumber
                            || (value instanceof ConstantIndex && (localData.constantPool == null
                            || ((ConstantIndex) value).index >= localData.constantPool.size()))) {
                        // An unresolved index is not a literal "constantN" string.
                        return item;
                    }
                }
            }

            /*System.out.print(action.getASMSource(actions, new ArrayList<Long>(), ScriptExportMode.PCODE));
             for (int j = 0; j < stack.size(); j++) {
             System.out.print(" '" + stack.get(j).getResult() + "'");
             }
             System.out.println();*/
            if (!useVariables && (action instanceof ActionDefineLocal
                    || action instanceof ActionGetVariable
                    || action instanceof ActionSetVariable
                    || action instanceof ActionConstantPool
                    || action instanceof ActionCallFunction
                    || action instanceof ActionReturn
                    || action instanceof ActionEnd)) {
                break;
            }

            if (!(action instanceof ActionPush
                    || action instanceof ActionPushDuplicate
                    || (action instanceof ActionPop && pushDuplicateBefore)
                    || action instanceof ActionAsciiToChar
                    || action instanceof ActionCharToAscii
                    || action instanceof ActionDecrement
                    || action instanceof ActionIncrement
                    || action instanceof ActionNot
                    || action instanceof ActionToInteger
                    || action instanceof ActionToNumber
                    || action instanceof ActionToString
                    || action instanceof ActionTypeOf
                    || action instanceof ActionStringLength
                    || action instanceof ActionMBAsciiToChar
                    || action instanceof ActionMBStringLength
                    || action instanceof ActionAnd
                    || action instanceof ActionAdd
                    || action instanceof ActionAdd2
                    || action instanceof ActionBitAnd
                    || action instanceof ActionBitLShift
                    || action instanceof ActionBitOr
                    || action instanceof ActionBitRShift
                    || action instanceof ActionBitURShift
                    || action instanceof ActionBitXor
                    || action instanceof ActionDivide
                    || action instanceof ActionEquals
                    || action instanceof ActionEquals2
                    || action instanceof ActionGreater
                    || action instanceof ActionLess
                    || action instanceof ActionLess2
                    || action instanceof ActionModulo
                    || action instanceof ActionMultiply
                    || action instanceof ActionOr
                    || action instanceof ActionStringAdd
                    || action instanceof ActionStringEquals
                    || action instanceof ActionStringGreater
                    || action instanceof ActionStringLess
                    || action instanceof ActionSubtract
                    || action instanceof ActionIf
                    || action instanceof ActionJump
                    || action instanceof ActionDefineLocal
                    || action instanceof ActionGetVariable
                    || action instanceof ActionSetVariable
                    || action instanceof ActionConstantPool
                    || action instanceof ActionCallFunction
                    || action instanceof ActionReturn
                    || action instanceof ActionInitArray
                    || action instanceof ActionInitObject
                    || action instanceof ActionEnd
                    )) {
                if (startsAtScriptEntry && jumpFound && !(action instanceof ActionPop) && instructionsProcessed > 0) {
                    // At the script entry the entire stack is known. Keep
                    // literal call arguments too, so opaque branches before
                    // a real operation can be removed in this first pass.
                    // A Pop can instead separate repeated condition operands.
                    // Keep the earlier prefix as a fallback: emitting arguments
                    // can require duplicating an object shared with a variable.
                    ExecutionResult trailing = result;
                    if (result.item != null) {
                        trailing = new ExecutionResult();
                        trailing.defines.addAll(result.defines);
                        result.trailingResult = trailing;
                    }
                    captureExecutionResult(item, localData, trailing, instructionsProcessed, skippedInstructions,
                            skippedInstructionsUnknown ? Integer.MAX_VALUE : skippedInstructions, lastConstantPool);
                }
                break;
            }

            if (action instanceof ActionConstantPool) {
                lastConstantPool = (ActionConstantPool) action;
            } else if (action instanceof ActionDefineLocal) {
                if (stack.size() < 2) {
                    break;
                }

                String variableName = EcmaScript.toString(stack.peek(2));
                result.defines.add(variableName);
            } else if (action instanceof ActionGetVariable) {
                if (stack.isEmpty()) {
                    break;
                }

                String variableName = stack.peek().toString();
                if (!localData.localVariables.containsKey(variableName)
                        && (!startsAtScriptEntry || !isFakeName(variableName))) {
                    break;
                }
            }

            if (action instanceof ActionCallFunction) {
                if (stack.size() < 2) {
                    break;
                }

                String functionName = stack.pop().toString();
                long numArgs = EcmaScript.toUint32(stack.pop());
                if (numArgs == 0) {
                    if (fakeFunctions != null && fakeFunctions.containsKey(functionName)) {
                        stack.push(fakeFunctions.get(functionName));
                    } else {
                        break;
                    }
                } else {
                    break;
                }
            } else if (!action.execute(localData)) {
                break;
            }

            if (action instanceof ActionPush) {
                ActionPush push = (ActionPush) action;
                instructionsProcessed += push.values.size() - 1;
            }
            
            if (action instanceof ActionPushDuplicate) {
                pushDuplicateBefore = true;
            } else if (!(action instanceof ActionIf) && !(action instanceof ActionJump) && !(action instanceof ActionNot)) {
                pushDuplicateBefore = false;
            }

            boolean isEnd = action instanceof ActionEnd;
            if (!isEnd) {
                ActionItem prevItem = item;
                boolean prevJumpedHere = jumpedHere;
                if (localData.jump != null) {
                    item = item.getJumpTarget();
                    jumpedHere = true;
                    localData.jump = null;
                } else {
                    if (item.action instanceof SkipNextAction) {
                        item = item.next;
                    }            
                    item = item.next;
                    jumpedHere = false;
                }

                instructionsProcessed++;
                if (!skippedInstructionsUnknown) {
                    boolean isJumpTarget = prevItem.isJumpTarget() || prevItem.prev.isContainerLastAction();
                    if (isJumpTarget) {
                        if (prevJumpedHere && prevItem.jumpsHereSize() == 1) {
                            isJumpTarget = false;
                        }
                    }

                    if (isJumpTarget) {
                        skippedInstructionsUnknown = true;
                    } else {
                        skippedInstructions++;
                        if (action instanceof ActionIf) {
                            skippedInstructionsUnknown = true;
                        }
                    }

                    if (jumpedHere) {
                        skippedInstructionsUnknown = true;
                    }
                }
            }

            if (isEnd || (stack.allItemsFixed() && (action instanceof ActionPop || action instanceof ActionIf || (jumpFound && action instanceof ActionJump) || action instanceof ActionSetVariable))) {
                captureExecutionResult(item, localData, result, instructionsProcessed, skippedInstructions,
                        skippedInstructionsUnknown ? Integer.MAX_VALUE : skippedInstructions, lastConstantPool);

                if (isEnd) {
                    break;
                }
            }

            if (jumpedHere && item.prev.isContainerLastAction()
                    && (!startsAtScriptEntry || item.prev.lastActionOf.stream().anyMatch(container -> !canSkipContainerBoundaryAtScriptEntry(container.action)))) {
                break;
            }

            if (action instanceof ActionReturn) {
                result.resultValue = localData.returnValue;
                break;
            }

            if (action instanceof ActionJump) {
                jumpFound = true;
            }
        }
        return item;
    }

    private void captureExecutionResult(ActionItem item, LocalDataArea localData, ExecutionResult result,
            int instructionsProcessed, int minSkippedInstructions, int maxSkippedInstructions, ActionConstantPool constantPool) {
        if (result.item != null && result.variables.isEmpty() && !localData.localVariables.isEmpty()) {
            // Keep the last stack-only prefix if emitting the later assignments
            // would make the replacement larger than the original code.
            result.stackOnlyResult = new ExecutionResult();
            result.stackOnlyResult.item = result.item;
            result.stackOnlyResult.instructionsProcessed = result.instructionsProcessed;
            result.stackOnlyResult.minSkippedInstructions = result.minSkippedInstructions;
            result.stackOnlyResult.maxSkippedInstructions = result.maxSkippedInstructions;
            result.stackOnlyResult.constantPool = result.constantPool;
            result.stackOnlyResult.stack.addAll(result.stack);
        }
        result.item = item;
        result.instructionsProcessed = instructionsProcessed;
        result.minSkippedInstructions = minSkippedInstructions;
        result.maxSkippedInstructions = maxSkippedInstructions;
        result.constantPool = constantPool;
        result.variables.clear();
        result.variables.putAll(localData.localVariables);
        result.stack.clear();
        result.stack.addAll(localData.stack);
    }

    @Override
    public void actionTreeCreated(List<GraphTargetItem> tree, SWF swf) {
        if (tree.size() > 0) {
            GraphTargetItem firstItem = tree.get(0);
            if (firstItem instanceof PushItem && firstItem.value instanceof FalseItem) {
                tree.remove(0);
            }
        }
    }

    class ExecutionResult {

        public ActionItem item;

        public int instructionsProcessed;

        public int minSkippedInstructions;

        public int maxSkippedInstructions;

        public Stack<Object> stack = new Stack<>();

        public Object resultValue;

        public ActionConstantPool constantPool;

        public Map<String, Object> variables = new LinkedHashMap<>();

        public Set<String> defines = new HashSet<>();

        public ExecutionResult stackOnlyResult;

        public ExecutionResult trailingResult;

        public List<ExecutionResult> loopEntries = new ArrayList<>();

        public void clear() {
            item = null;
            instructionsProcessed = 0;
            minSkippedInstructions = 0;
            maxSkippedInstructions = 0;
            stack.clear();
            resultValue = null;
            constantPool = null;
            variables.clear();
            defines.clear();
            stackOnlyResult = null;
            trailingResult = null;
            loopEntries.clear();
        }
    }
}
