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
package com.jpexs.decompiler.flash.abc.avm2.deobfuscation;

import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.InstructionDefinition;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.NotIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.jumps.JumpIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PopIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushByteIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushDoubleIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushFalseIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushIntIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushNanIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushNullIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushShortIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushStringIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushTrueIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushUIntIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushUndefinedIns;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.helpers.SWFDecompilerAdapter;
import com.jpexs.helpers.CancellableWorker;
import com.jpexs.helpers.Reference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Deobfuscator for removing zero jumps and null pushes.
 *
 * @author JPEXS
 */
public class AVM2DeobfuscatorZeroJumpsNullPushes extends SWFDecompilerAdapter {

    /**
     * Constructor.
     */
    public AVM2DeobfuscatorZeroJumpsNullPushes() {

    }

    /**
     * Removes zero jumps from the code.
     *
     * @param code AVM2 code
     * @param body Method body
     * @return True if any zero jumps were removed
     * @throws InterruptedException On interrupt
     */
    protected boolean removeZeroJumps(AVM2Code code, MethodBody body) throws InterruptedException {
        return removeZeroJumps(code, body, new Reference<>(-1));
    }

    /**
     * Removes zero jumps from the code.
     *
     * @param code AVM2 code
     * @param body Method body
     * @param minChangedIpRef Reference to the minimum changed instruction
     * pointer
     * @return True if any zero jumps were removed
     * @throws InterruptedException On interrupt
     */
    protected boolean removeZeroJumps(AVM2Code code, MethodBody body, Reference<Integer> minChangedIpRef) throws InterruptedException {
        Set<AVM2Instruction> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        int minChangedIp = -1;
        for (int i = 0; i < code.code.size(); i++) {
            AVM2Instruction ins = code.code.get(i);
            if (ins.definition instanceof JumpIns) {
                if (ins.operands[0] == 0) {
                    if (CancellableWorker.isInterrupted()) {
                        throw new InterruptedException();
                    }

                    if (minChangedIp == -1) {
                        minChangedIp = i;
                    }
                    removed.add(ins);
                }
            }
        }
        minChangedIpRef.setVal(minChangedIp);
        if (!removed.isEmpty()) {
            code.removeInstructions(removed, body);
        }
        return !removed.isEmpty();
    }

    /**
     * Checks if the instruction is a simple push.
     *
     * @param def Instruction definition
     * @return True if the instruction is a simple push
     */
    private boolean isSimplePush(InstructionDefinition def) {
        return (def instanceof PushByteIns
                || def instanceof PushDoubleIns
                || def instanceof PushFalseIns
                || def instanceof PushIntIns
                || def instanceof PushNanIns
                || def instanceof PushNullIns
                || def instanceof PushShortIns
                || def instanceof PushStringIns
                || def instanceof PushTrueIns
                || def instanceof PushUIntIns
                || def instanceof PushUndefinedIns);
    }

    /**
     * Removes null pushes from the code.
     *
     * @param code AVM2 code
     * @param body Method body
     * @return True if any null pushes were removed
     * @throws InterruptedException On interrupt
     */
    protected boolean removeNullPushes(AVM2Code code, MethodBody body) throws InterruptedException {
        boolean candidate = false;
        for (int i = 1; i < code.code.size(); i++) {
            if (code.code.get(i).definition instanceof PopIns
                    && (isSimplePush(code.code.get(i - 1).definition)
                    || i > 1 && code.code.get(i - 1).definition instanceof NotIns
                    && isSimplePush(code.code.get(i - 2).definition))) {
                candidate = true;
                break;
            }
        }
        if (!candidate) {
            return false;
        }
        Set<Long> offsets = code.getImportantOffsets(body, true);
        Set<Long> boundaries = new HashSet<>();
        long address = code.code.isEmpty() ? 0 : code.code.get(0).getAddress();
        if (address < 0) {
            return removeNullPushesIndividually(code, body);
        }
        for (AVM2Instruction ins : code.code) {
            if (ins.getAddress() != address || ins.getBytesLength() <= 0) {
                return removeNullPushesIndividually(code, body);
            }
            boundaries.add(address);
            address += ins.getBytesLength();
        }
        boundaries.add(address);
        if (!boundaries.containsAll(offsets)) {
            return removeNullPushesIndividually(code, body);
        }

        List<AVM2Instruction> kept = new ArrayList<>();
        List<Boolean> important = new ArrayList<>();
        Set<AVM2Instruction> removed = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean pendingBoundary = false;
        for (AVM2Instruction ins : code.code) {
            if (CancellableWorker.isInterrupted()) {
                throw new InterruptedException();
            }
            boolean boundary = pendingBoundary || offsets.contains(ins.getAddress());
            pendingBoundary = false;
            int count = kept.size();
            int first = -1;
            if (ins.definition instanceof PopIns && !boundary) {
                if (count > 0 && isSimplePush(kept.get(count - 1).definition)) {
                    first = count - 1;
                } else if (count > 1 && kept.get(count - 1).definition instanceof NotIns
                        && !important.get(count - 1) && isSimplePush(kept.get(count - 2).definition)) {
                    first = count - 2;
                }
            }
            if (first >= 0) {
                // A target at the removed push moves to the next surviving
                // instruction. Keep that boundary when further pairs collapse.
                pendingBoundary = important.get(first);
                removed.add(ins);
                while (kept.size() > first) {
                    removed.add(kept.remove(kept.size() - 1));
                    important.remove(important.size() - 1);
                }
            } else {
                kept.add(ins);
                important.add(boundary);
            }
        }
        if (!removed.isEmpty()) {
            code.removeInstructions(removed, body);
        }
        return !removed.isEmpty();
    }

    private boolean removeNullPushesIndividually(AVM2Code code, MethodBody body) throws InterruptedException {
        boolean result = false;
        Set<Long> offsets = code.getImportantOffsets(body, true);

        for (int i = 0; i < code.code.size(); i++) {
            if (i == 0) {
                // Deliberately skip over instruction zero
                continue;
            }
            AVM2Instruction ins1 = code.code.get(i - 1);
            AVM2Instruction ins2 = code.code.get(i);
            if (ins2.definition instanceof PopIns
                    && !offsets.contains(ins2.getAddress())
                    && isSimplePush(ins1.definition)) {
                if (CancellableWorker.isInterrupted()) {
                    throw new InterruptedException();
                }

                code.removeInstruction(i - 1, body);
                i--;
                code.removeInstruction(i, body);
                i--;
                offsets = code.getImportantOffsets(body, true); //update offsets, they changed because of removing instruction
                result = true;
            } else if (i >= 2) {
                AVM2Instruction ins0 = code.code.get(i - 2);
                if ((ins2.definition instanceof PopIns)
                        && (ins1.definition instanceof NotIns)
                        && !offsets.contains(ins2.getAddress())
                        && !offsets.contains(ins1.getAddress())
                        && isSimplePush(ins0.definition)) {
                    if (CancellableWorker.isInterrupted()) {
                        throw new InterruptedException();
                    }
                    code.removeInstruction(i - 2, body);
                    i--;
                    code.removeInstruction(i - 1, body);
                    i--;
                    code.removeInstruction(i, body);
                    i--;
                    offsets = code.getImportantOffsets(body, true); //update offsets, they changed because of removing instruction
                    result = true;
                }
            }
        }
        return result;
    }

    /**
     * Removes zero jumps and null pushes from the code.
     *
     * @param path Path
     * @param classIndex Class index
     * @param isStatic Is static
     * @param scriptIndex Script index
     * @param abc ABC
     * @param trait Trait
     * @param methodInfo Method info
     * @param body Method body
     * @throws InterruptedException On interrupt
     */
    @Override
    public void avm2CodeRemoveTraps(String path, int classIndex, boolean isStatic, int scriptIndex, ABC abc, Trait trait, int methodInfo, MethodBody body) throws InterruptedException {
        AVM2Code code = body.getCode();
        removeZeroJumps(code, body);
        removeNullPushes(code, body);
    }
}
