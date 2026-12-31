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
import com.jpexs.decompiler.flash.abc.AVM2LocalData;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.AVM2ConstantPool;
import com.jpexs.decompiler.flash.abc.avm2.FixItemCounterTranslateStack;
import com.jpexs.decompiler.flash.abc.avm2.OffsetUpdater;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.instructions.DeobfuscatePopIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.IfTypeIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.InstructionDefinition;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.AddIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.AddIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.DecrementIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.DecrementIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.DivideIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.IncrementIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.IncrementIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.ModuloIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.MultiplyIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.MultiplyIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.NegateIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.NegateIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.NotIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.SubtractIIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.arithmetic.SubtractIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.BitAndIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.BitNotIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.BitOrIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.BitXorIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.LShiftIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.RShiftIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.bitwise.URShiftIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.EqualsIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.GreaterEqualsIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.GreaterThanIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.LessEqualsIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.LessThanIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.comparison.StrictEqualsIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.construction.ConstructIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.construction.NewArrayIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.construction.NewFunctionIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.construction.NewObjectIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.debug.DebugFileIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.debug.DebugIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.debug.DebugLineIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.executing.CallIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.jumps.JumpIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.jumps.LookupSwitchIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.localregs.GetLocalTypeIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.localregs.SetLocalTypeIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.other.GetPropertyIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.other.NopIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.DupIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PopIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushByteIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushDoubleIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushFalseIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushIntIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushNullIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushShortIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushStringIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushTrueIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.PushUndefinedIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.stack.SwapIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.types.CoerceOrConvertTypeIns;
import com.jpexs.decompiler.flash.abc.avm2.instructions.types.TypeOfIns;
import com.jpexs.decompiler.flash.abc.avm2.model.DoubleValueAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.GetPropertyAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.IntegerValueAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NewArrayAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NewFunctionAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.NullAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.StringAVM2Item;
import com.jpexs.decompiler.flash.abc.avm2.model.UndefinedAVM2Item;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.ecma.Null;
import com.jpexs.decompiler.flash.ecma.Undefined;
import com.jpexs.decompiler.graph.GraphTargetItem;
import com.jpexs.decompiler.graph.NotCompileTimeItem;
import com.jpexs.decompiler.graph.ScopeStack;
import com.jpexs.decompiler.graph.TranslateException;
import com.jpexs.decompiler.graph.model.FalseItem;
import com.jpexs.decompiler.graph.model.TrueItem;
import com.jpexs.helpers.CancellableWorker;
import com.jpexs.helpers.Reference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.Stack;
import java.util.TreeMap;

/**
 * Simple deobfuscator for AVM2 code. (Old version)
 *
 * @author JPEXS
 */
public class AVM2DeobfuscatorSimpleOld extends AVM2DeobfuscatorZeroJumpsNullPushes {

    /**
     * Undefined item
     */
    private static final UndefinedAVM2Item UNDEFINED_ITEM = new UndefinedAVM2Item(null, null);

    /**
     * Not compile time undefined item
     */
    private static final NotCompileTimeItem NOT_COMPILE_TIME_UNDEFINED_ITEM = new NotCompileTimeItem(null, null, UNDEFINED_ITEM);

    /**
     * Local registers for independent interpreter attempts. Instruction
     * translation changes registers through put(); keep all initial entries
     * available to get() and containsKey(), but reset only the changed ones.
     */
    static final class ResettableLocalRegs extends HashMap<Integer, GraphTargetItem> {

        private final int reserved;
        private final int count;
        private final Set<Integer> changed = new HashSet<>();

        ResettableLocalRegs(int reserved, int maxRegs) {
            this.reserved = reserved;
            this.count = Math.max(reserved, maxRegs);
            for (int i = 0; i < count; i++) {
                super.put(i, initialValue(i));
            }
        }

        private GraphTargetItem initialValue(int register) {
            return register < reserved ? NOT_COMPILE_TIME_UNDEFINED_ITEM : UNDEFINED_ITEM;
        }

        @Override
        public GraphTargetItem put(Integer key, GraphTargetItem value) {
            changed.add(key);
            return super.put(key, value);
        }

        void reset() {
            for (Integer key : changed) {
                if (key != null && key >= 0 && key < count) {
                    super.put(key, initialValue(key));
                } else {
                    super.remove(key);
                }
            }
            changed.clear();
        }
    }

    /**
     * Execution limit
     */
    private final int executionLimit = 30000;

    /**
     * Constructor.
     */
    public AVM2DeobfuscatorSimpleOld() {

    }

    /**
     * Creates a push instruction from a graph target item.
     *
     * @param cpool Constant pool
     * @param graphTargetItem Graph target item
     * @return Push instruction
     */
    protected AVM2Instruction makePush(AVM2ConstantPool cpool, GraphTargetItem graphTargetItem) {
        if (graphTargetItem instanceof IntegerValueAVM2Item) {
            IntegerValueAVM2Item iv = (IntegerValueAVM2Item) graphTargetItem;
            return cpool.makePush(iv.value);
        } else if (graphTargetItem instanceof DoubleValueAVM2Item) {
            DoubleValueAVM2Item fv = (DoubleValueAVM2Item) graphTargetItem;
            return cpool.makePush(fv.value);
        } else if (graphTargetItem instanceof StringAVM2Item) {
            StringAVM2Item fv = (StringAVM2Item) graphTargetItem;
            return cpool.makePush(fv.getValue());
        } else if (graphTargetItem instanceof TrueItem) {
            return cpool.makePush(Boolean.TRUE);
        } else if (graphTargetItem instanceof FalseItem) {
            return cpool.makePush(Boolean.FALSE);
        } else if (graphTargetItem instanceof NullAVM2Item) {
            return cpool.makePush(Null.INSTANCE);
        } else if (graphTargetItem instanceof UndefinedAVM2Item) {
            return cpool.makePush(Undefined.INSTANCE);
        }

        return null;
    }

    /**
     * Removes obfuscation ifs.
     *
     * @param classIndex Class index
     * @param isStatic Is static
     * @param scriptIndex Script index
     * @param abc ABC
     * @param body Method body
     * @param inlineIns Inline instructions
     * @return True if removed, false otherwise
     * @throws InterruptedException On interrupt
     */
    protected boolean removeObfuscationIfs(int classIndex, boolean isStatic, int scriptIndex, ABC abc, MethodBody body, List<AVM2Instruction> inlineIns) throws InterruptedException {
        AVM2Code code = body.getCode();
        if (code.code.isEmpty()) {
            return false;
        }

        Map<Integer, GraphTargetItem> staticRegs = new HashMap<>();
        for (AVM2Instruction ins : inlineIns) {
            if (ins.definition instanceof GetLocalTypeIns) {
                staticRegs.put(((GetLocalTypeIns) ins.definition).getRegisterId(ins), new UndefinedAVM2Item(ins, null));
            }
        }

        if (code.code.isEmpty()) {
            return false;
        }

        // find jump targets
        List<Integer> jumpTargets = new ArrayList<>();
        for (int i = 0; i < code.code.size(); i++) {
            AVM2Instruction ins = code.code.get(i);
            if (ins.definition instanceof JumpIns) {
                long address = ins.getTargetAddress();
                jumpTargets.add(code.adr2pos(address));
            }
        }

        AVM2LocalData localData = newLocalData(scriptIndex, abc, abc.constants, body, isStatic, classIndex);
        int localReservedCount = body.getLocalReservedCount();
        ResettableLocalRegs registers = new ResettableLocalRegs(localReservedCount, body.max_regs);
        localData.localRegs = registers;
        InstructionReplacements replacements = new InstructionReplacements(code, body);
        Reference<Set<Long>> importantOffsets = new Reference<>(code.getImportantOffsets(body, isStatic));
        boolean branchesChanged;
        do {
            for (int i = 0; i < code.code.size(); i++) {
                if (CancellableWorker.isInterrupted()) {
                    throw new InterruptedException();
                }

                // Every attempt starts with an empty operand stack.
                if (code.code.get(i).getStackPopCount(localData) > 0) {
                    continue;
                }
                localData.scopeStack.clear();
                localData.localScopeStack.clear();
                localData.localRegAssignmentIps.clear();
                registers.reset();
                Reference<Integer> minChangedIpRef = new Reference<>(-1);
                if (executeInstructions(replacements, importantOffsets, staticRegs, body, abc, code, localData, i, code.code.size() - 1, null, inlineIns, jumpTargets, minChangedIpRef)) {
                    int minChangedIp = minChangedIpRef.getVal();
                    if (minChangedIp < i + 1) {
                        i = minChangedIp - 1;
                    }
                }
            }

            replacements.flush();
            branchesChanged = replacements.flushBranches();
            if (branchesChanged) {
                code.removeDeadCode(body);
                removeZeroJumps(code, body);
                // Removing a dead incoming edge can expose another constant branch.
                importantOffsets.setVal(null);
                jumpTargets.clear();
                for (AVM2Instruction instruction : code.code) {
                    if (instruction.definition instanceof JumpIns) {
                        jumpTargets.add(code.adr2pos(instruction.getTargetAddress()));
                    }
                }
            }
        } while (branchesChanged);
        return false;
    }

    /**
     * Batches replacements while simulation uses the original instruction
     * positions. Folded branches end that simulation attempt; another pass can
     * use the updated control flow after all folds have been committed.
     */
    static final class InstructionReplacements {

        private final AVM2Code code;
        private final MethodBody body;
        private final SortedMap<Integer, AVM2Instruction> pending = new TreeMap<>();
        private final SortedMap<Integer, int[]> branches = new TreeMap<>();
        private final boolean batchBranches;

        private Map<Integer, List<Integer>> predecessors;

        InstructionReplacements(AVM2Code code, MethodBody body) {
            this.code = code;
            this.body = body;
            // Removing a function literal changes instruction indices during
            // simulation. Keep the existing eager algorithm for those methods.
            this.batchBranches = code.code.stream().noneMatch(ins -> ins.definition instanceof NewFunctionIns);
        }

        void foldBranch(int index, int target, int popCount) {
            branches.put(index, new int[]{target, popCount});
        }

        boolean flushBranches() {
            if (branches.isEmpty()) {
                return false;
            }
            final long[] addresses = new long[branches.size()];
            final int[] deltas = new int[branches.size() + 1];
            final int[] anchors = new int[branches.size()];
            int i = 0;
            for (Map.Entry<Integer, int[]> entry : branches.entrySet()) {
                AVM2Instruction original = code.code.get(entry.getKey());
                int[] branch = entry.getValue();
                boolean taken = branch[0] >= 0;
                addresses[i] = original.getAddress();
                anchors[i] = taken ? branch[1] : branch[1] - 1;
                deltas[i + 1] = deltas[i] + branch[1] + (taken ? 4 : 0) - original.getBytesLength();
                i++;
            }
            code.updateOffsets(new OffsetUpdater() {
                private int shift(long address) {
                    int index = Arrays.binarySearch(addresses, address);
                    // Sequential insertion maps incoming targets past the new
                    // pops, to the original (replaced) branch instruction.
                    return index >= 0 ? deltas[index] + anchors[index] : deltas[-index - 1];
                }

                @Override
                public long updateInstructionOffset(long address) {
                    return address + shift(address);
                }

                @Override
                public int updateOperandOffset(long insAddr, long targetAddress, int offset) {
                    int targetShift = shift(targetAddress);
                    int targetIndex = Arrays.binarySearch(addresses, targetAddress);
                    if (insAddr > targetAddress && targetIndex >= 0) {
                        // Match insertInstruction(..., true): a backward jump
                        // to the insertion point still enters before its pops.
                        targetShift -= anchors[targetIndex];
                    }
                    return offset + targetShift - shift(insAddr);
                }
            }, body);
            List<AVM2Instruction> result = new ArrayList<>(code.code.size() + branches.size());
            for (i = 0; i < code.code.size(); i++) {
                AVM2Instruction original = code.code.get(i);
                int[] branch = branches.get(i);
                if (branch == null) {
                    result.add(original);
                    continue;
                }
                boolean taken = branch[0] >= 0;
                long address = original.getAddress() - (taken ? branch[1] : branch[1] - 1);
                for (int p = 0; p < branch[1]; p++) {
                    result.add(new AVM2Instruction(address++, DeobfuscatePopIns.getInstance(), null));
                }
                if (taken) {
                    long target = code.code.get(branch[0]).getAddress();
                    int[] targetBranch = branches.get(branch[0]);
                    if (branch[0] < i && targetBranch != null) {
                        target -= targetBranch[0] >= 0 ? targetBranch[1] : targetBranch[1] - 1;
                    }
                    result.add(new AVM2Instruction(address, AVM2Instructions.Jump, new int[]{(int) (target - address - 4)}));
                }
            }
            code.code = result;
            branches.clear();
            invalidateControlFlow();
            return true;
        }

        AVM2Instruction get(int index) {
            AVM2Instruction replacement = pending.get(index);
            return replacement == null ? code.code.get(index) : replacement;
        }

        void put(int index, AVM2Instruction instruction) {
            instruction.setAddress(code.code.get(index).getAddress());
            pending.put(index, instruction);
        }

        Map<Integer, List<Integer>> getPredecessors() throws InterruptedException {
            if (predecessors == null) {
                predecessors = code.visitCode(body);
            }
            return predecessors;
        }

        void invalidateControlFlow() {
            predecessors = null;
        }

        void flush() {
            if (pending.isEmpty()) {
                return;
            }
            final long[] addresses = new long[pending.size()];
            final int[] deltas = new int[pending.size() + 1];
            int i = 0;
            for (Map.Entry<Integer, AVM2Instruction> entry : pending.entrySet()) {
                AVM2Instruction original = code.code.get(entry.getKey());
                addresses[i] = original.getAddress();
                deltas[i + 1] = deltas[i] + entry.getValue().getBytesLength() - original.getBytesLength();
                i++;
            }
            code.updateOffsets(new OffsetUpdater() {
                private int delta(long address) {
                    int low = 0;
                    int high = addresses.length;
                    while (low < high) {
                        int mid = (low + high) >>> 1;
                        if (addresses[mid] < address) {
                            low = mid + 1;
                        } else {
                            high = mid;
                        }
                    }
                    return deltas[low];
                }

                @Override
                public long updateInstructionOffset(long address) {
                    return address + delta(address);
                }

                @Override
                public int updateOperandOffset(long insAddr, long targetAddress, int offset) {
                    return offset + delta(targetAddress) - delta(insAddr);
                }
            }, body);
            for (Map.Entry<Integer, AVM2Instruction> entry : pending.entrySet()) {
                entry.getValue().setAddress(code.code.get(entry.getKey()).getAddress());
                code.code.set(entry.getKey(), entry.getValue());
            }
            pending.clear();
        }
    }

    /**
     * Creates a new local data.
     *
     * @param scriptIndex Script index
     * @param abc ABC
     * @param cpool Constant pool
     * @param body Method body
     * @param isStatic Is static
     * @param classIndex Class index
     * @return New local data
     */
    protected AVM2LocalData newLocalData(int scriptIndex, ABC abc, AVM2ConstantPool cpool, MethodBody body, boolean isStatic, int classIndex) {
        AVM2LocalData localData = new AVM2LocalData();
        localData.isStatic = isStatic;
        localData.classIndex = classIndex;
        localData.localRegs = new HashMap<>(body.max_regs);
        localData.localRegAssignmentIps = new HashMap<>();
        localData.scopeStack = new ScopeStack(true);
        localData.localScopeStack = new ScopeStack(true);
        List<MethodBody> callStack = new ArrayList<>();
        callStack.add(body);
        localData.callStack = callStack;
        localData.methodBody = body;
        localData.abc = abc;
        localData.localRegNames = new HashMap<>();
        localData.localRegTypes = new HashMap<>();
        localData.scriptIndex = scriptIndex;
        localData.ip = 0;
        localData.code = body.getCode();
        return localData;
    }

    /**
     * Initializes local registers.
     *
     * @param localData Local data
     * @param localReservedCount Count of reserved local registers
     * @param maxRegs Maximal register id
     */
    protected void initLocalRegs(AVM2LocalData localData, int localReservedCount, int maxRegs) {
        for (int i = 0; i < localReservedCount; i++) {
            localData.localRegs.put(i, NOT_COMPILE_TIME_UNDEFINED_ITEM);
        }
        for (int i = localReservedCount; i < maxRegs; i++) {
            localData.localRegs.put(i, UNDEFINED_ITEM);
        }
    }

    /**
     * Executes instructions.
     *
     * @param replacements Pending non-branch replacements
     * @param importantOffsets Important offsets
     * @param staticRegs Static registers
     * @param body Method body
     * @param abc ABC
     * @param code AVM2 code
     * @param localData Local data
     * @param idx Index
     * @param endIdx End index
     * @param result Execution result
     * @param inlineIns Inline instructions
     * @param jumpTargets Jump targets
     * @param minChangedIpRef Minimal changed IP reference
     * @return True if executed, false otherwise
     * @throws InterruptedException On interrupt
     */
    private boolean executeInstructions(InstructionReplacements replacements, Reference<Set<Long>> importantOffsets, Map<Integer, GraphTargetItem> staticRegs, MethodBody body, ABC abc, AVM2Code code, AVM2LocalData localData, int idx, int endIdx, ExecutionResult result, List<AVM2Instruction> inlineIns, List<Integer> jumpTargets, Reference<Integer> minChangedIpRef) throws InterruptedException {
        List<GraphTargetItem> output = new ArrayList<>();

        FixItemCounterTranslateStack stack = new FixItemCounterTranslateStack("");
        int instructionsProcessed = 0;
        int executionStart = idx;
        boolean linearExecution = true;
        List<Integer> executionPath = new ArrayList<>();
        boolean pathInvalidated = false;

        int minChangedIp = Integer.MAX_VALUE;

        endIdx = code.code.size() - 1;
        while (true) {
            if (idx > endIdx) {
                break;
            }

            if (instructionsProcessed > executionLimit) {
                break;
            }

            // Its replacement will be committed at the end of this pass.
            // Do not evaluate the original condition a second time.
            if (replacements.branches.containsKey(idx)) {
                break;
            }

            executionPath.add(idx);

            AVM2Instruction ins = replacements.get(idx);
            InstructionDefinition def = ins.definition;
            if (!replacements.batchBranches && (def instanceof IfTypeIns || def instanceof LookupSwitchIns)) {
                replacements.flush();
            }
            //System.err.println("" + ins + " stack size:" + stack.size());
            /*if (ins.definition instanceof NewFunctionIns) {
             if (idx + 1 < code.code.size()) {
             if (code.code.get(idx + 1).definition instanceof PopIns) {
             code.removeInstruction(idx + 1, body);
             code.removeInstruction(idx, body);
             continue;
             }
             }
             } else */
            if (true) {
                // do not throw EmptyStackException, much faster
                int requiredStackSize = ins.getStackPopCount(localData);
                if (stack.size() < requiredStackSize) {
                    return false;
                }

                // Only the duplicated expression needs simplifying. Scanning
                // the entire stack here repeatedly revisits large array literals.
                if (def instanceof DupIns) {
                    int top = stack.size() - 1;
                    stack.set(top, stack.get(top).simplify(""));
                }

                if (def instanceof PopIns) {
                    if (!stack.isEmpty()) {
                        //System.err.println("pop:" + stack.peek().getClass());
                        if (stack.peek() instanceof NewFunctionAVM2Item) {
                            replacements.flush();
                            AVM2Instruction fins = ((AVM2Instruction) stack.peek().getSrc());
                            AVM2Instruction nins = idx + 1 < code.code.size() ? code.code.get(idx + 1) : null;
                            if (fins.definition instanceof NewFunctionIns) {
                                int fidx = code.code.indexOf(fins);
                                code.removeInstruction(fidx, body);
                                if (fidx < minChangedIp) {
                                    minChangedIp = fidx;
                                }
                            }
                            int nidx = code.code.indexOf(ins);
                            code.removeInstruction(nidx, body);
                            if (nidx < minChangedIp) {
                                minChangedIp = nidx;
                            }
                            if (nins == null) {
                                idx = code.code.size();
                            } else {
                                idx = code.code.indexOf(nins);
                            }
                            importantOffsets.setVal(null);
                            replacements.invalidateControlFlow();
                            pathInvalidated = true;
                            continue;
                        }
                    }
                }

                stack.setConnectedOutput(0, output, localData);        
                ins.translate(localData, stack, output, 0, "");
            }

            if (inlineIns.contains(ins)) {
                if (def instanceof SetLocalTypeIns) {
                    InstructionDefinition prevDef = code.code.get(idx - 1).definition;
                    if ((prevDef instanceof DupIns && !jumpTargets.contains(idx - 2)) || !jumpTargets.contains(idx - 1)) {
                        int regId = ((SetLocalTypeIns) def).getRegisterId(ins);
                        staticRegs.put(regId, localData.localRegs.get(regId).getNotCoerced());
                        replacements.put(idx, new AVM2Instruction(0, DeobfuscatePopIns.getInstance(), null));
                        if (idx < minChangedIp) {
                            minChangedIp = idx;
                        }

                        if (!replacements.batchBranches) {
                            importantOffsets.setVal(null);
                        }
                    }
                }
            }
            if (def instanceof GetLocalTypeIns) {
                int regId = ((GetLocalTypeIns) def).getRegisterId(ins);
                if (staticRegs.containsKey(regId)) {
                    if (stack.isEmpty()) {
                        return false;
                    }

                    stack.pop();
                    AVM2Instruction pushins = makePush(abc.constants, staticRegs.get(regId));
                    if (pushins == null) {
                        return false;
                    }

                    replacements.put(idx, pushins);
                    if (idx < minChangedIp) {
                        minChangedIp = idx;
                    }
                    stack.push(staticRegs.get(regId));
                    ins = pushins;
                    def = ins.definition;

                    if (!replacements.batchBranches) {
                        importantOffsets.setVal(null);
                    }
                }
            }

            boolean ok = false;
            // todo: honfika: order by statistics
            if (def instanceof PushByteIns
                    || def instanceof PushShortIns
                    || def instanceof PushIntIns
                    || def instanceof PushDoubleIns
                    || def instanceof PushStringIns
                    || def instanceof PushNullIns
                    || def instanceof PushUndefinedIns
                    || def instanceof PushFalseIns
                    || def instanceof PushTrueIns
                    || def instanceof DupIns
                    || def instanceof SwapIns
                    || def instanceof AddIns
                    || def instanceof AddIIns
                    || def instanceof SubtractIns
                    || def instanceof SubtractIIns
                    || def instanceof ModuloIns
                    || def instanceof MultiplyIns
                    || def instanceof MultiplyIIns//
                    || def instanceof DivideIns//
                    || def instanceof BitAndIns
                    || def instanceof BitXorIns
                    || def instanceof BitOrIns
                    || def instanceof LShiftIns
                    || def instanceof RShiftIns
                    || def instanceof URShiftIns
                    || def instanceof EqualsIns
                    || def instanceof NotIns
                    || def instanceof NegateIns//
                    || def instanceof NegateIIns//
                    || def instanceof IncrementIns//
                    || def instanceof IncrementIIns//
                    || def instanceof DecrementIns//
                    || def instanceof DecrementIIns //
                    || def instanceof IfTypeIns
                    || def instanceof LookupSwitchIns
                    || def instanceof JumpIns
                    || def instanceof EqualsIns
                    || def instanceof LessEqualsIns
                    || def instanceof GreaterEqualsIns
                    || def instanceof GreaterThanIns
                    || def instanceof LessThanIns
                    || def instanceof BitNotIns
                    || def instanceof StrictEqualsIns
                    || def instanceof PopIns
                    || def instanceof GetLocalTypeIns
                    || def instanceof NewFunctionIns
                    || def instanceof NewArrayIns
                    || def instanceof NewObjectIns
                    || def instanceof GetPropertyIns
                    || def instanceof CoerceOrConvertTypeIns
                    || def instanceof ConstructIns
                    || def instanceof CallIns
                    || def instanceof TypeOfIns
                    || def instanceof DebugLineIns
                    || def instanceof DebugFileIns
                    || def instanceof DebugIns
                    || def instanceof NopIns) {
                ok = true;
            }

            if (def instanceof GetPropertyIns) {
                GetPropertyAVM2Item avi = (GetPropertyAVM2Item) stack.peek();
                ok = false;
                if (avi.object instanceof NewArrayAVM2Item) {
                    if (((NewArrayAVM2Item) avi.object).values.isEmpty()) {
                        stack.pop();
                        stack.push(new UndefinedAVM2Item(null, null));
                        ok = true;
                    }
                }
            }

            if (!ok) {
                break;
            }

            if (def instanceof GetLocalTypeIns) {
                int regId = ((GetLocalTypeIns) def).getRegisterId(ins);
                if (staticRegs.containsKey(regId)) {
                    if (stack.isEmpty()) {
                        return false;
                    }

                    stack.pop();
                    stack.push(staticRegs.get(regId));
                } else if (regId > 0) {
                    break;
                }
            }
            boolean ifed = false;
            if (def instanceof PopIns) {
                replacements.put(idx, new AVM2Instruction(ins.getAddress(), DeobfuscatePopIns.getInstance(), null));
                if (idx < minChangedIp) {
                    minChangedIp = idx;
                }
                idx++;
            } else if (def instanceof JumpIns) {
                linearExecution = false;
                long address = ins.getTargetAddress();
                idx = code.adr2pos(address);
                if (idx == -1) {
                    throw new TranslateException("Jump target not found: " + address);
                }
            } else if (def instanceof IfTypeIns || def instanceof LookupSwitchIns) {

                long branchAddress = code.pos2adr(idx);
                // Rebuild jump targets only when a branch actually needs them.
                // Register substitutions can invalidate offsets thousands of times.
                if (importantOffsets.getVal() == null) {
                    importantOffsets.setVal(code.getImportantOffsets(body, false));
                }
                if (pathInvalidated) {
                    return false;
                }
                if (linearExecution) {
                    if (importantOffsets.getVal().contains(branchAddress)) {
                        // Another path may supply different operands directly to this branch.
                        return false;
                    }
                    for (int ip = executionStart + 1; ip < idx; ip++) {
                        if (importantOffsets.getVal().contains(code.code.get(ip).getAddress())) {
                            return false;
                        }
                    }
                } else {
                    // An unconditional jump may split a constant expression
                    // across blocks. Fold only if every instruction after the
                    // starting point has this path as its sole incoming edge.
                    // Merges and loop backedges may carry different operands.
                    Map<Integer, List<Integer>> predecessors = replacements.getPredecessors();
                    for (int ip = 1; ip < executionPath.size(); ip++) {
                        List<Integer> incoming = predecessors.get(executionPath.get(ip));
                        if (incoming == null || incoming.size() != 1
                                || !incoming.get(0).equals(executionPath.get(ip - 1))) {
                            return false;
                        }
                    }
                }
                if (stack.isEmpty()) {
                    return false;
                }

                GraphTargetItem top = stack.pop();
                boolean res;
                long address;
                if (def instanceof LookupSwitchIns) {
                    if (!top.isCompileTime() || top.hasSideEffect()) {
                        return false;
                    }
                    Object value = top.getResult();
                    if (!(value instanceof Number)) {
                        return false;
                    }
                    double number = ((Number) value).doubleValue();
                    int index = ((Number) value).intValue();
                    // lookupswitch expects an int, without coercing arbitrary values.
                    if (number != index) {
                        return false;
                    }
                    int offset = index >= 0 && index <= ins.operands[1] ? ins.operands[index + 2] : ins.operands[0];
                    address = ins.getAddress() + offset;
                    res = true;
                } else {
                    res = top.getResultAsBoolean();
                    address = ins.getTargetAddress();
                }
                int nidx = code.adr2pos(address);
                AVM2Instruction tarIns = code.code.get(nidx);

                //Some IfType instructions need more than 1 operand, we must pop out all of them
                int stackCount = -def.getStackDelta(ins, abc);
                if (replacements.batchBranches) {
                    replacements.foldBranch(idx, res ? nidx : -1, stackCount);
                    return false;
                }
                if (res) {
                    //System.err.println("replacing " + ins + " on " + idx + " with jump");
                    AVM2Instruction jumpIns = new AVM2Instruction(0, AVM2Instructions.Jump, new int[]{0});
                    //jumpIns.operands[0] = ins.operands[0] /*- ins.getBytes().length*/ + jumpIns.getBytes().length;
                    code.replaceInstruction(idx, jumpIns, body);
                    if (idx < minChangedIp) {
                        minChangedIp = idx;
                    }
                    jumpIns.operands[0] = (int) (tarIns.getAddress() - jumpIns.getAddress() - jumpIns.getBytesLength());
                    for (int s = 0; s < stackCount; s++) {
                        code.insertInstruction(idx, new AVM2Instruction(ins.getAddress(), DeobfuscatePopIns.getInstance(), null), true, body);
                    }

                    idx = code.adr2pos(jumpIns.getTargetAddress());
                } else {
                    //System.err.println("replacing " + ins + " on " + idx + " with pop");
                    if (idx < minChangedIp) {
                        minChangedIp = idx;
                    }
                    code.replaceInstruction(idx, new AVM2Instruction(ins.getAddress(), DeobfuscatePopIns.getInstance(), null), body);
                    for (int s = 1 /*first is replaced*/; s < stackCount; s++) {
                        code.insertInstruction(idx, new AVM2Instruction(ins.getAddress(), DeobfuscatePopIns.getInstance(), null), true, body);
                    }
                    //ins.definition = DeobfuscatePopIns.getInstance();
                    idx++;
                }

                Reference<Integer> minChangedIp2Ref = new Reference<>(-1);
                //this might be slow:-(, but makes importantOffsets relevant               
                code.removeDeadCode(body, minChangedIp2Ref);

                if (minChangedIp2Ref.getVal() != -1 && minChangedIp2Ref.getVal() < minChangedIp) {
                    minChangedIp = minChangedIp2Ref.getVal();
                }
                minChangedIp2Ref.setVal(-1);
                removeZeroJumps(code, body, minChangedIp2Ref);

                if (minChangedIp2Ref.getVal() != -1 && minChangedIp2Ref.getVal() < minChangedIp) {
                    minChangedIp = minChangedIp2Ref.getVal();
                }

                importantOffsets.setVal(null);
                replacements.invalidateControlFlow();

                minChangedIpRef.setVal(minChangedIp);
                return true;
                //endIdx = code.code.size()-1;

                //ifed = true;
                //break;
            } else {
                idx++;
            }

            instructionsProcessed++;

            if (result != null && stack.allItemsFixed()) {
                result.idx = idx == code.code.size() ? idx - 1 : idx;
                result.instructionsProcessed = instructionsProcessed;
                result.stack.clear();
                result.stack.addAll(stack);
            }

            if (ifed) {
                //break;
            }
        }
        return false;
    }

    /**
     * Simple deobfuscates AVM2 code.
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
        code.removeDeadCode(body);
        removeObfuscationIfs(classIndex, isStatic, scriptIndex, abc, body, new ArrayList<>());
        removeZeroJumps(code, body);
        removeNullPushes(code, body);
    }

    /**
     * Execution result.
     */
    class ExecutionResult {

        /**
         * Ip
         */
        public int idx = -1;

        /**
         * Number of instructions processed
         */
        public int instructionsProcessed = -1;

        /**
         * Stack
         */
        public Stack<Object> stack = new Stack<>();
    }
}
