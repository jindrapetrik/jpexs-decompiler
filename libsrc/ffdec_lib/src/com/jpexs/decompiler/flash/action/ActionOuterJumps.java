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

import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineFunction;
import com.jpexs.decompiler.flash.action.swf5.ActionReturn;
import com.jpexs.decompiler.flash.action.swf7.ActionDefineFunction2;
import com.jpexs.decompiler.graph.GraphSourceItemContainer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Jumps from a with/try section to the loops which enclose it. The section is
 * decompiled as a graph of its own, so the targets of these jumps are replaced
 * with stubs standing for break/continue of the enclosing loops.
 *
 * @author JPEXS
 */
class ActionOuterJumps {

    /**
     * Placed at the position of a stub. It is never decompiled.
     */
    private static final Action STUB = new ActionReturn();

    /**
     * Actions of the section with the stubs
     */
    final List<Action> actions;

    /**
     * Positions of the stubs by the original jump target
     */
    private final Map<Long, Integer> positions = new HashMap<>();

    /**
     * Enclosing loops by the original jump target
     */
    private final Map<Long, Target> targets;

    /**
     * First loop id which is not used by the enclosing loops
     */
    final long nextLoopId;

    /**
     * Constructs jumps of a section.
     *
     * @param sectionActions Actions up to the end of the section
     * @param targets Enclosing loops by the jump target
     * @param nextLoopId First loop id which is not used by the enclosing loops
     */
    private ActionOuterJumps(List<Action> sectionActions, Map<Long, Target> targets, long nextLoopId) {
        this.actions = new ArrayList<>(sectionActions);
        this.targets = targets;
        this.nextLoopId = nextLoopId;
    }

    /**
     * Creates jumps of a section.
     *
     * @param graph Graph containing the with/try action
     * @param container With/try action
     * @param sectionActions Actions up to the end of the section
     * @param startIp Start of the section
     * @param firstPass True when breaks of the loops are not detected yet
     * @return Jumps or null when there are none
     */
    static ActionOuterJumps create(ActionGraph graph, Action container, List<Action> sectionActions, int startIp, boolean firstPass) {
        Set<Long> addresses = getTargets(container, sectionActions, startIp, sectionActions.size());
        if (addresses.isEmpty()) {
            return null;
        }
        Map<Long, Target> targets = new LinkedHashMap<>();
        ActionOuterJumps result = new ActionOuterJumps(sectionActions, targets, graph.getNextLoopId());
        // Nothing before the section can be executed from it except through
        // these jumps, so its place can be used for the stubs.
        int position = startIp;
        for (long address : addresses) {
            Target target = position == 0 ? null : graph.getLoopTarget(address);
            if (target != null) {
                position--;
                result.actions.set(position, STUB);
                result.positions.put(address, position);
                targets.put(address, target);
            } else if (firstPass || graph.isUndetectedLoopTarget(address)) {
                result.positions.put(address, sectionActions.size());
            }
        }
        return result;
    }

    /**
     * Gets addresses outside a with/try action to which its body jumps.
     *
     * @param container With/try action
     * @param actions Actions
     * @param startIp Start of the body or its part
     * @param endIp End of the body or its part
     * @return Addresses
     */
    static Set<Long> getTargets(Action container, List<Action> actions, int startIp, int endIp) {
        long containerEnd = getEndAddress(container);
        Set<Long> result = new LinkedHashSet<>();
        long skipTo = 0;
        for (int ip = startIp; ip < endIp; ip++) {
            Action action = actions.get(ip);
            if (action.getAddress() < skipTo || action.isIgnored()) {
                continue;
            }
            long target;
            if (action instanceof ActionJump) {
                target = ((ActionJump) action).getTargetAddress();
            } else if (action instanceof ActionIf) {
                target = ((ActionIf) action).getTargetAddress();
            } else {
                if (action instanceof ActionDefineFunction || action instanceof ActionDefineFunction2) {
                    skipTo = getEndAddress(action);
                }
                continue;
            }
            if (target <= container.getAddress() || target > containerEnd) {
                result.add(target);
            }
        }
        return result;
    }

    /**
     * Gets address after the last section of a container.
     *
     * @param container Container
     * @return Address
     */
    static long getEndAddress(Action container) {
        long address = container.getAddress() + ((GraphSourceItemContainer) container).getHeaderSize();
        for (long size : ((GraphSourceItemContainer) container).getContainerSizes()) {
            address += size;
        }
        return address;
    }

    /**
     * Gets position of the stub.
     *
     * @param address Original jump target
     * @return Position or null when the jump target is not replaced
     */
    Integer getPosition(long address) {
        return positions.get(address);
    }

    /**
     * Gets enclosing loops by the original jump target.
     *
     * @return Enclosing loops by the jump target
     */
    Map<Long, Target> getLoopTargets() {
        return targets;
    }

    /**
     * Break or continue of an enclosing loop
     */
    static class Target {

        /**
         * Loop id
         */
        final long loopId;

        /**
         * True for continue, false for break
         */
        final boolean isContinue;

        /**
         * Constructs target.
         *
         * @param loopId Loop id
         * @param isContinue True for continue, false for break
         */
        Target(long loopId, boolean isContinue) {
            this.loopId = loopId;
            this.isContinue = isContinue;
        }
    }
}
