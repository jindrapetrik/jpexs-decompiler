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
package com.jpexs.decompiler.flash.action;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.action.special.ActionStore;
import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf4.ActionPop;
import com.jpexs.decompiler.flash.action.swf4.ActionPush;
import com.jpexs.decompiler.flash.action.swf4.RegisterNumber;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineFunction;
import com.jpexs.decompiler.flash.action.swf5.ActionReturn;
import com.jpexs.decompiler.flash.action.swf5.ActionStackSwap;
import com.jpexs.decompiler.flash.action.swf5.ActionStoreRegister;
import com.jpexs.decompiler.flash.action.swf7.ActionDefineFunction2;
import com.jpexs.decompiler.flash.action.swf7.ActionTry;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.flash.helpers.SWFDecompilerAdapter;
import com.jpexs.decompiler.graph.GraphSourceItemContainer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Cleaner for ActionDefineFunction push registers. From Flash 7 onwards,
 * functions are stored as ActionDefineFunction2 with use up to 255 local
 * registers. When exporting SWF to lower formats Flash5-Flash6 in Flash IDE
 * (for example MX 2004), all ActionDefineFunction2 are replaced with
 * ActionDefineFunction, and it also use local registers (4 of them are
 * available). The code of ActionDefineFunction is also modified that it pushes
 * all previous values of registers on the code start and pops them back on code
 * exit or when return action shows up. All returns are replaced with jump to
 * popping part. This makes code flow tangled and the decompiler cannot properly
 * handle it. The cleaner will fix this mess.
 *
 * @author JPEXS
 */
public class ActionDefineFunctionPushRegistersCleaner extends SWFDecompilerAdapter {

    /**
     * Constructor.
     */
    public ActionDefineFunctionPushRegistersCleaner() {
    }

    /**
     * Called when an action list is parsed
     *
     * @param actions Action list
     * @param swf SWF object
     * @throws InterruptedException On interrupt
     */
    @Override
    public void actionListParsed(ActionList actions, SWF swf) throws InterruptedException {
        cleanActionDefineFunctions(actions);
    }

    /**
     * Cleans ActionDefineFunctions
     *
     * @param actions Action list
     */
    private void cleanActionDefineFunctions(ActionList actions) {
        for (int i = actions.size() - 1; i >= 0; i--) {
            Action action = actions.get(i);
            if (action instanceof ActionDefineFunction) {
                ActionDefineFunction def = (ActionDefineFunction) action;

                List<Long> sizes = def.getContainerSizes();
                long endAddress = action.getAddress() + def.getHeaderSize() + sizes.get(0);
                int lastIndex = actions.getIndexByAddress(endAddress);
                int startIndex = i + 1;
                int count = lastIndex - startIndex;
                if (!cleanPushRegisters(actions, startIndex, count)) {
                    cleanJumpSeparatedRegisters(actions, startIndex, lastIndex);
                }
            }
        }
    }

    /**
     * Some obfuscators shuffle the instructions of the register prologue and
     * epilogue, connecting them with jumps. Recognize their execution order,
     * while leaving the function's body and its branches in place.
     */
    private boolean cleanJumpSeparatedRegisters(ActionList code, int start, int end) {
        if (start >= end) {
            return false;
        }
        List<Integer> registers = new ArrayList<>();
        Map<Integer, Integer> pushes = new HashMap<>();
        Set<Integer> prologue = new HashSet<>();
        int pos = followJumps(code, start, start, end, prologue);
        while (pos >= 0 && code.get(pos) instanceof ActionPush) {
            ActionPush push = (ActionPush) code.get(pos);
            int prefix = 0;
            for (Object value : push.values) {
                if (!(value instanceof RegisterNumber)) {
                    break;
                }
                int register = ((RegisterNumber) value).number;
                if (registers.contains(register)) {
                    return false;
                }
                registers.add(register);
                prefix++;
            }
            if (prefix == 0) {
                break;
            }
            pushes.put(pos, prefix);
            prologue.add(pos);
            if (prefix < push.values.size()) {
                break;
            }
            pos = followJumps(code, pos + 1, start, end, prologue);
        }
        if (registers.isEmpty() || pos < 0) {
            return false;
        }

        Set<Integer> entries = new HashSet<>();
        Set<Integer> voidEntries = new HashSet<>();
        Set<Integer> cleanup = new HashSet<>();
        Set<Integer> exits = new HashSet<>();
        for (int i = start; i < end; i++) {
            Action action = code.get(i);
            // Containers and frame-loading guards have their own control flow.
            // Do not infer their exits from this flat graph.
            if (action instanceof GraphSourceItemContainer || action instanceof ActionStore) {
                return false;
            }
            if (!(action instanceof ActionStoreRegister)) {
                continue;
            }
            int resultRegister = ((ActionStoreRegister) action).registerNumber;
            // Void functions restore the registers and fall through their
            // declared end, without saving a result or executing Return.
            if (resultRegister == registers.get(registers.size() - 1)) {
                Set<Integer> path = new HashSet<>();
                int next = i;
                int lastPop = -1;
                for (int r = registers.size() - 1; r >= 0; r--) {
                    if (next < start || next >= end || !(code.get(next) instanceof ActionStoreRegister)
                            || ((ActionStoreRegister) code.get(next)).registerNumber != registers.get(r)) {
                        next = -1;
                        break;
                    }
                    path.add(next);
                    next = followJumps(code, next + 1, start, end, path);
                    if (next < 0 || !(code.get(next) instanceof ActionPop)) {
                        next = -1;
                        break;
                    }
                    path.add(next);
                    lastPop = next;
                    next = followJumps(code, next + 1, start, end, path, true);
                }
                if (next == end) {
                    entries.add(i);
                    voidEntries.add(i);
                    exits.add(lastPop);
                    cleanup.addAll(path);
                }
            }
            if (registers.contains(resultRegister)) {
                continue;
            }
            Set<Integer> path = new HashSet<>();
            path.add(i);
            int next = followJumps(code, i + 1, start, end, path);
            if (next < 0 || !(code.get(next) instanceof ActionPop)) {
                continue;
            }
            path.add(next);
            for (int r = registers.size() - 1; r >= 0 && next >= 0; r--) {
                next = followJumps(code, next + 1, start, end, path);
                if (next < 0 || !(code.get(next) instanceof ActionStoreRegister)
                        || ((ActionStoreRegister) code.get(next)).registerNumber != registers.get(r)) {
                    next = -1;
                    break;
                }
                path.add(next);
                next = followJumps(code, next + 1, start, end, path);
                if (next < 0 || !(code.get(next) instanceof ActionPop)) {
                    next = -1;
                    break;
                }
                path.add(next);
            }
            if (next < 0) {
                continue;
            }
            next = followJumps(code, next + 1, start, end, path);
            if (next < 0 || !(code.get(next) instanceof ActionPush)) {
                continue;
            }
            ActionPush result = (ActionPush) code.get(next);
            if (result.values.size() != 1 || !(result.values.get(0) instanceof RegisterNumber)
                    || ((RegisterNumber) result.values.get(0)).number != resultRegister) {
                continue;
            }
            path.add(next);
            next = followJumps(code, next + 1, start, end, path);
            if (next < 0 || !(code.get(next) instanceof ActionReturn)) {
                continue;
            }
            path.add(next);
            entries.add(i);
            exits.add(next);
            cleanup.addAll(path);
        }
        if (entries.isEmpty()) {
            return false;
        }

        // Every reachable exit must restore the saved registers. Also reject
        // branches entering the middle of either protection sequence.
        Set<Integer> visited = new HashSet<>();
        List<Integer> pending = new ArrayList<>();
        pending.add(start);
        while (!pending.isEmpty()) {
            int index = pending.remove(pending.size() - 1);
            if (index < start || index >= end) {
                return false;
            }
            if (!visited.add(index)) {
                continue;
            }
            Action action = code.get(index);
            if (action.isExit() || exits.contains(index)) {
                if (!exits.contains(index)) {
                    return false;
                }
                continue;
            }
            List<Integer> targets = new ArrayList<>();
            if (action instanceof ActionJump) {
                targets.add(code.getIndexByAddress(((ActionJump) action).getTargetAddress()));
            } else {
                targets.add(index + 1);
                if (action instanceof ActionIf) {
                    targets.add(code.getIndexByAddress(((ActionIf) action).getTargetAddress()));
                } else if (action.isBranch() || action.isJump()) {
                    return false;
                }
            }
            for (int target : targets) {
                if (prologue.contains(target) && !prologue.contains(index)
                        || cleanup.contains(target) && !entries.contains(target) && !cleanup.contains(index)) {
                    return false;
                }
                pending.add(target);
            }
        }

        // Keep the now unreachable restore instructions in place. Deleting
        // their scattered blocks could redirect unrelated physical fallthrough.
        Map<ActionPush, Integer> savedPushes = new HashMap<>();
        for (int index : pushes.keySet()) {
            savedPushes.put((ActionPush) code.get(index), pushes.get(index));
        }
        List<Integer> entryPositions = new ArrayList<>(entries);
        entryPositions.sort(Comparator.reverseOrder());
        for (int entry : entryPositions) {
            Action original = code.get(entry);
            ActionReturn replacement = new ActionReturn();
            replacement.setVirtualAddress(original.getVirtualAddress());
            replacement.fileOffset = original.fileOffset;
            if (voidEntries.contains(entry)) {
                ActionPush undefined = new ActionPush(Undefined.INSTANCE, code.getCharset());
                undefined.setVirtualAddress(original.getVirtualAddress());
                undefined.fileOffset = original.fileOffset;
                ActionListReader.addAction(code, entry, undefined, false, true);
                ActionListReader.addAction(code, entry + 1, replacement, false, false);
                code.removeAction(entry + 2);
            } else {
                ActionListReader.addAction(code, entry, replacement, false, true);
                code.removeAction(entry + 1);
            }
        }
        List<Integer> pushPositions = new ArrayList<>();
        for (ActionPush push : savedPushes.keySet()) {
            pushPositions.add(code.indexOf(push));
        }
        pushPositions.sort(Comparator.reverseOrder());
        for (int index : pushPositions) {
            ActionPush original = (ActionPush) code.get(index);
            int prefix = savedPushes.get(original);
            if (prefix < original.values.size()) {
                ActionPush replacement = new ActionPush(original.values.subList(prefix, original.values.size()).toArray(), code.getCharset());
                replacement.constantPool = original.constantPool;
                replacement.setVirtualAddress(original.getVirtualAddress());
                replacement.fileOffset = original.fileOffset;
                ActionListReader.addAction(code, index, replacement, false, true);
                code.removeAction(index + 1);
            } else {
                code.removeAction(index);
            }
        }
        return true;
    }

    private int followJumps(ActionList code, int pos, int start, int end, Set<Integer> path) {
        return followJumps(code, pos, start, end, path, false);
    }

    private int followJumps(ActionList code, int pos, int start, int end, Set<Integer> path, boolean allowEnd) {
        while (pos >= start && pos < end) {
            Action action = code.get(pos);
            if (!(action instanceof ActionJump)) {
                return path.contains(pos) ? -1 : pos;
            }
            if (!path.add(pos)) {
                return -1;
            }
            pos = code.getIndexByAddress(((ActionJump) action).getTargetAddress());
        }
        return allowEnd && pos == end ? end : -1;
    }

    /**
     * Cleans push registers from ActionDefineFunction
     *
     * @param code Action list
     * @param startIndex Index of first Action in DefineFunction body
     * @param count Count of actions in DefineFunction
     * @return True if registers were cleaned, false otherwise
     */
    private boolean cleanPushRegisters(ActionList code, int startIndex, int count) {
        if (count == 0) {
            return false;
        }

        /*
        ON BEGINNING:
        Push register1 register2 normalval
         */
        List<Integer> pushedRegisters = new ArrayList<>();
        int pos = startIndex;
        loopregs:
        while (code.get(pos) instanceof ActionPush) {
            ActionPush ap = (ActionPush) code.get(pos);
            for (int i = 0; i < ap.values.size(); i++) {
                if (ap.values.get(i) instanceof RegisterNumber) {
                    RegisterNumber rn = (RegisterNumber) ap.values.get(i);
                    pushedRegisters.add(rn.number);
                } else {
                    break loopregs;
                }
            }
            pos++;
            if (pos >= code.size()) {
                return false;
            }
        }
        if (pushedRegisters.isEmpty()) {
            return false;
        }
        if (cleanTryFinallyRegisters(code, startIndex, count, pos, pushedRegisters)) {
            return true;
        }
        if (cleanStackSwapReturns(code, startIndex, count, pushedRegisters)) {
            return true;
        }

        /*
        ON FINISH:
        
        when function returns something:
        StoreRegister 0     ;return value
        Pop
        StoreRegister 2
        Pop
        StoreRegister 1
        Pop
        Push register0
        Return
        
        when function does not return anything:
        StoreRegister 2
        Pop
        StoreRegister 1
        Pop
        
        when original function has some returns, but no return at the end of function:
        Push undefined
        locjump: StoreRegister 0
        Pop
        ...
        
         */
        int returnReg = -1;
        pos = startIndex + count - 1;
        if (code.get(pos) instanceof ActionReturn) {
            pos--;
            if (pos < startIndex) {
                return false;
            }
            if (!(code.get(pos) instanceof ActionPush)) {
                return false;
            }
            ActionPush pu = (ActionPush) code.get(pos);
            if (pu.values.size() != 1) {
                return false;
            }
            if (!(pu.values.get(0) instanceof RegisterNumber)) {
                return false;
            }
            RegisterNumber rn = (RegisterNumber) pu.values.get(0);
            returnReg = rn.number;
            pos--;
            if (pos < startIndex) {
                return false;
            }

        }
        for (int i = 0; i < pushedRegisters.size(); i++) {
            if (!(code.get(pos) instanceof ActionPop)) {
                return false;
            }
            pos--;
            if (pos < startIndex) {
                return false;
            }
            if (!(code.get(pos) instanceof ActionStoreRegister)) {
                return false;
            }
            ActionStoreRegister asr = (ActionStoreRegister) code.get(pos);
            int expectedReg = pushedRegisters.get(i);
            if (asr.registerNumber != expectedReg) {
                return false;
            }
            pos--;
            if (pos < startIndex) {
                return false;
            }
        }

        Set<Integer> jumpsToReturnPositions = new TreeSet<>(new Comparator<Integer>() {
            @Override
            public int compare(Integer o1, Integer o2) {
                return o2 - o1; //biggest first
            }
        });

        int posBeforeFinishPart;
        Action actionBeforeFinishPart = null;
        Action sharedReturnTarget = null;
        if (returnReg > -1) {
            if (!(code.get(pos) instanceof ActionPop)) {
                return false;
            }
            pos--;
            if (pos < startIndex) {
                return false;
            }
            if (!(code.get(pos) instanceof ActionStoreRegister)) {
                return false;
            }
            ActionStoreRegister asr = (ActionStoreRegister) code.get(pos);
            int expectedReg = returnReg;
            if (asr.registerNumber != expectedReg) {
                return false;
            }

            Action actionWithRefs = asr;
            // A zero jump may replace an unreachable push of undefined.
            // Keep it as a shared return when a conditional expression targets it.
            if (code.get(pos - 1) instanceof ActionJump
                    && ((ActionJump) code.get(pos - 1)).getJumpOffset() == 0) {
                int refCount = 0;
                Iterator<Action> refs = code.getReferencesFor(asr);
                while (refs.hasNext()) {
                    refs.next();
                    refCount++;
                }
                boolean conditionalJoin = false;
                refs = code.getReferencesFor(code.get(pos - 1));
                while (refs.hasNext()) {
                    conditionalJoin |= refs.next() instanceof ActionIf;
                }
                if (refCount == 1 && !conditionalJoin) {
                    actionWithRefs = code.get(pos - 1);
                    pos--;
                }
            }

            Iterator<Action> ait = code.getReferencesFor(actionWithRefs);
            while (ait.hasNext()) {
                Action a = ait.next();
                if (a instanceof ActionIf) {
                    sharedReturnTarget = asr;
                    continue;
                }
                if (!(a instanceof ActionJump)) {
                    return false;
                }
                jumpsToReturnPositions.add(code.indexOf(a));
            }
            pos--;

            if (!(code.get(pos) instanceof ActionJump)) {
                actionBeforeFinishPart = code.get(pos);
            }
            posBeforeFinishPart = pos;
        } else {
            posBeforeFinishPart = pos;
        }

        //process code...
        //replace jumps to return with returns
        for (Integer jp : jumpsToReturnPositions) {
            int index = jp;
            Action jump = code.get(index);
            ActionReturn ret = new ActionReturn();
            ret.setVirtualAddress(jump.getVirtualAddress());
            ret.fileOffset = jump.fileOffset;
            // A zero-offset jump can also be the join of a short-circuit expression.
            // Keep incoming branches aimed at its replacement return.
            ActionListReader.addAction(code, index, ret, false, true);
            code.removeAction(index + 1);
        }

        if (sharedReturnTarget != null) {
            int index = code.indexOf(sharedReturnTarget);
            ActionReturn ret = new ActionReturn();
            ret.setVirtualAddress(sharedReturnTarget.getVirtualAddress());
            ret.fileOffset = sharedReturnTarget.fileOffset;
            ActionListReader.addAction(code, index, ret, false, true);
            posBeforeFinishPart = index;
            actionBeforeFinishPart = null;
            count++;
        }

        //previous action (not jump) also leads to finishpart, we might add return there aswell
        if (returnReg > -1 && actionBeforeFinishPart != null) {
            if ((actionBeforeFinishPart instanceof ActionPush) && ((ActionPush) actionBeforeFinishPart).values.size() == 1 && ((ActionPush) actionBeforeFinishPart).values.get(0) == Undefined.INSTANCE) {
                //its return undefined, which is same as no return
                code.removeAction(posBeforeFinishPart);
                posBeforeFinishPart--;
                count--;
            } else if (actionBeforeFinishPart instanceof ActionReturn) {
                //it was a jump that was replaced with Return
            } else if (actionBeforeFinishPart instanceof ActionJump) {
                //its jump to another location, we will not add return there
            } else { //might be another returned value
                posBeforeFinishPart++;
                ActionReturn ret = new ActionReturn();
                ret.setVirtualAddress(code.get(posBeforeFinishPart).getVirtualAddress());
                ret.fileOffset = code.get(posBeforeFinishPart).fileOffset;
                code.addAction(posBeforeFinishPart, ret);
                count++; //action added, but not removed, we increase total count
            }
        }

        //remove finishPart
        int removeStartIndex = posBeforeFinishPart + 1;
        int removeCount = startIndex + count - removeStartIndex;
        code.removeAction(removeStartIndex, removeCount);

        removeRegisterPushes(code, startIndex, pushedRegisters.size());
        return true;
    }

    /**
     * The compiler also preserves register zero. Its return cleanup uses
     * StackSwap to keep the returned value on the stack instead of borrowing
     * another global register. Returns inside With remain inside their block.
     */
    private boolean cleanStackSwapReturns(ActionList code, int startIndex, int count, List<Integer> registers) {
        List<int[]> cleanupRanges = new ArrayList<>();
        long nestedFunctionEnd = -1;
        int endIndex = startIndex + count;
        for (int i = startIndex; i < endIndex; i++) {
            Action action = code.get(i);
            if (action.getAddress() < nestedFunctionEnd) {
                continue;
            }
            if (action instanceof ActionDefineFunction || action instanceof ActionDefineFunction2) {
                GraphSourceItemContainer container = (GraphSourceItemContainer) action;
                nestedFunctionEnd = action.getAddress() + container.getHeaderSize() + container.getContainerSizes().get(0);
                continue;
            }
            if (action instanceof ActionReturn) {
                int cleanupStart = i - registers.size() * 3;
                if (!matchesRestore(code, cleanupStart, startIndex, registers, true)) {
                    return false;
                }
                cleanupRanges.add(new int[]{cleanupStart, registers.size() * 3});
            }
        }
        if (cleanupRanges.isEmpty()) {
            return false;
        }
        if (!(code.get(endIndex - 1) instanceof ActionReturn)) {
            int cleanupStart = endIndex - registers.size() * 2;
            if (!matchesRestore(code, cleanupStart, startIndex, registers, false)) {
                return false;
            }
            cleanupRanges.add(new int[]{cleanupStart, registers.size() * 2});
        }
        for (int i = cleanupRanges.size() - 1; i >= 0; i--) {
            int[] range = cleanupRanges.get(i);
            code.removeAction(range[0], range[1]);
        }
        removeRegisterPushes(code, startIndex, registers.size());
        return true;
    }

    private boolean matchesRestore(ActionList code, int pos, int startIndex, List<Integer> registers, boolean returning) {
        if (pos <= startIndex) {
            return false;
        }
        for (int i = registers.size() - 1; i >= 0; i--) {
            if (returning && !(code.get(pos++) instanceof ActionStackSwap)) {
                return false;
            }
            Action action = code.get(pos++);
            if (!(action instanceof ActionStoreRegister)
                    || ((ActionStoreRegister) action).registerNumber != registers.get(i)
                    || !(code.get(pos++) instanceof ActionPop)) {
                return false;
            }
        }
        return true;
    }

    private boolean cleanTryFinallyRegisters(ActionList code, int startIndex, int count, int pos, List<Integer> registers) {
        if (!(code.get(pos) instanceof ActionTry)) {
            return false;
        }
        ActionTry action = (ActionTry) code.get(pos);
        int endIndex = startIndex + count;
        int cleanupStart = endIndex - registers.size() * 2;
        Action last = code.get(endIndex - 1);
        long end = last.getAddress() + last.getTotalActionLength();
        if (action.catchBlockFlag || !action.finallyBlockFlag
                || action.getContainerSizes().get(1) != registers.size() * 5
                || action.getAddress() + action.getHeaderSize() + action.getTrySize() + action.getContainerSizes().get(1) != end
                || !matchesRestore(code, cleanupStart, startIndex, registers, false)) {
            return false;
        }
        code.removeAction(cleanupStart, registers.size() * 2);
        code.removeAction(pos);
        removeRegisterPushes(code, startIndex, registers.size());
        return true;
    }

    private void removeRegisterPushes(ActionList code, int startIndex, int registerCount) {
        //remove pushes from beginning part
        int pos = startIndex;
        int registersLeft = registerCount;
        loopregs2:
        while (code.get(pos) instanceof ActionPush) {
            ActionPush currentPush = (ActionPush) code.get(pos);

            List<Object> currentPushedValues = currentPush.values;
            List<Object> newPushedValues = new ArrayList<>();
            for (int i = 0; i < currentPushedValues.size(); i++) {
                if (registersLeft > 0 && currentPushedValues.get(i) instanceof RegisterNumber) {
                    registersLeft--;
                } else {
                    newPushedValues.add(currentPushedValues.get(i));
                }
            }
            if (newPushedValues.size() != currentPushedValues.size()) {
                code.removeAction(pos); //remove that push
                if (!newPushedValues.isEmpty()) {
                    ActionPush newPush = new ActionPush(newPushedValues.toArray(), code.getCharset());
                    newPush.constantPool = currentPush.constantPool;
                    code.addAction(pos, newPush); //replace with different push
                } else {
                    pos--; //action removed, but not added
                }
            }
            if (registersLeft == 0) { //we removed all unwanted registers
                break;
            }
            pos++;
        }
    }
}
