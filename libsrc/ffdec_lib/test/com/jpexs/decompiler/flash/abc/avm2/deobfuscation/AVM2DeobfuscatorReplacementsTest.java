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

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.MethodInfo;
import com.jpexs.decompiler.flash.abc.types.ValueKind;
import com.jpexs.decompiler.flash.abc.types.traits.Traits;
import com.jpexs.decompiler.flash.abc.avm2.parser.pcode.ASM3Parser;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import java.io.StringReader;
import org.testng.Assert;
import org.testng.annotations.Test;
import org.testng.annotations.DataProvider;

public class AVM2DeobfuscatorReplacementsTest {
    @DataProvider(name = "branchFolds")
    public Object[][] branchFolds() {
        return new Object[][]{{false, false, 1}, {true, false, 1}, {false, true, 2}, {true, true, 2}};
    }

    @Test(dataProvider = "branchFolds")
    public void testBatchBranchesMatchSequentialEdits(boolean firstTaken, boolean switchTaken, int firstPops) {
        MethodBody sequential = body();
        MethodBody batched = body();
        AVM2DeobfuscatorSimpleOld.InstructionReplacements replacements =
                new AVM2DeobfuscatorSimpleOld.InstructionReplacements(batched.getCode(), batched);
        sequential.getCode().replaceInstruction(0, new AVM2Instruction(0, AVM2Instructions.PushByte, new int[]{7}), sequential);
        replacements.put(0, new AVM2Instruction(0, AVM2Instructions.PushByte, new int[]{7}));
        // Keep the original indices while applying edits from the end. The
        // switch jumps to the other replaced branch, exercising its pop anchor.
        int[] indices = {3, 1};
        int[] targets = {switchTaken ? 1 : -1, firstTaken ? 5 : -1};
        int[] pops = {1, firstPops};
        java.util.List<AVM2Instruction> originals = new java.util.ArrayList<>(sequential.getCode().code);
        for (int i = 0; i < indices.length; i++) {
            int index = indices[i];
            if (targets[i] >= 0) {
                AVM2Instruction target = originals.get(targets[i]);
                AVM2Instruction jump = new AVM2Instruction(0, AVM2Instructions.Jump, new int[]{0});
                sequential.getCode().replaceInstruction(index, jump, sequential);
                for (int p = 0; p < pops[i]; p++) {
                    sequential.getCode().insertInstruction(index, new AVM2Instruction(0,
                            com.jpexs.decompiler.flash.abc.avm2.instructions.DeobfuscatePopIns.getInstance(), null), true, sequential);
                }
                jump.operands[0] = (int) (target.getAddress() - jump.getAddress() - jump.getBytesLength());
            } else {
                sequential.getCode().replaceInstruction(index, new AVM2Instruction(0,
                        com.jpexs.decompiler.flash.abc.avm2.instructions.DeobfuscatePopIns.getInstance(), null), sequential);
                for (int p = 1; p < pops[i]; p++) {
                    sequential.getCode().insertInstruction(index, new AVM2Instruction(0,
                            com.jpexs.decompiler.flash.abc.avm2.instructions.DeobfuscatePopIns.getInstance(), null), true, sequential);
                }
            }
            replacements.foldBranch(index, targets[i], pops[i]);
        }
        replacements.flush();
        Assert.assertTrue(replacements.flushBranches());
        Assert.assertFalse(replacements.flushBranches());
        Assert.assertEquals(batched.getCode().code.size(), sequential.getCode().code.size());
        for (int i = 0; i < sequential.getCode().code.size(); i++) {
            AVM2Instruction expected = sequential.getCode().code.get(i);
            AVM2Instruction actual = batched.getCode().code.get(i);
            Assert.assertEquals(actual.getAddress(), expected.getAddress());
            Assert.assertEquals(actual.getBytes(), expected.getBytes());
        }
        Assert.assertEquals(batched.exceptions[0].start, sequential.exceptions[0].start);
        Assert.assertEquals(batched.exceptions[0].end, sequential.exceptions[0].end);
        Assert.assertEquals(batched.exceptions[0].target, sequential.exceptions[0].target);
        batched.getCode().checkValidOffsets(batched);
    }

    private MethodBody body() {
        AVM2Code code = new AVM2Code();
        code.code.add(new AVM2Instruction(0, AVM2Instructions.GetLocal, new int[]{128}));
        code.code.add(new AVM2Instruction(3, AVM2Instructions.IfTrue, new int[]{3}));
        code.code.add(new AVM2Instruction(7, AVM2Instructions.GetLocal, new int[]{129}));
        code.code.add(new AVM2Instruction(10, AVM2Instructions.LookupSwitch, new int[]{-10, 1, -3, 11}));
        code.code.add(new AVM2Instruction(21, AVM2Instructions.Jump, new int[]{-25}));
        code.code.add(new AVM2Instruction(25, AVM2Instructions.ReturnVoid, null));
        ABCException exception = new ABCException();
        exception.start = 3;
        exception.end = 26;
        exception.target = 21;
        MethodBody body = new MethodBody(null, new Traits(), new byte[0], new ABCException[]{exception});
        body.setCode(code);
        return body;
    }

    @Test
    public void testMatchesSequentialReplacementAcrossBranchesAndExceptions() {
        MethodBody sequential = body();
        MethodBody batched = body();
        AVM2DeobfuscatorSimpleOld.InstructionReplacements replacements =
                new AVM2DeobfuscatorSimpleOld.InstructionReplacements(batched.getCode(), batched);
        // Out-of-order replacements, including replacing one position twice,
        // shrinking and growing encodings, and targets at replaced positions.
        int[] indices = {2, 0, 2};
        int[] opcodes = {AVM2Instructions.PushUndefined, AVM2Instructions.PushString, AVM2Instructions.PushByte};
        int[][] operands = {null, new int[]{2097152}, new int[]{7}};
        for (int i = 0; i < indices.length; i++) {
            sequential.getCode().replaceInstruction(indices[i], new AVM2Instruction(0, opcodes[i], operands[i]), sequential);
            replacements.put(indices[i], new AVM2Instruction(0, opcodes[i], operands[i]));
        }
        replacements.flush();
        replacements.flush();
        for (int i = 0; i < sequential.getCode().code.size(); i++) {
            AVM2Instruction expected = sequential.getCode().code.get(i);
            AVM2Instruction actual = batched.getCode().code.get(i);
            Assert.assertEquals(actual.getAddress(), expected.getAddress());
            Assert.assertEquals(actual.getBytes(), expected.getBytes());
        }
        Assert.assertEquals(batched.exceptions[0].start, sequential.exceptions[0].start);
        Assert.assertEquals(batched.exceptions[0].end, sequential.exceptions[0].end);
        Assert.assertEquals(batched.exceptions[0].target, sequential.exceptions[0].target);
        batched.getCode().checkValidOffsets(batched);
    }

    @Test
    public void testRepeatedAssignmentsOnlyInStraightLineCode() {
        MethodBody body = new MethodBody(null, new Traits(), new byte[0], new ABCException[0]);
        AVM2Code code = new AVM2Code();
        body.setCode(code);
        code.code.add(new AVM2Instruction(0, AVM2Instructions.SetLocal, new int[]{8}));
        code.code.add(new AVM2Instruction(2, AVM2Instructions.SetLocal, new int[]{8}));
        code.code.add(new AVM2Instruction(4, AVM2Instructions.SetLocal, new int[]{9}));
        Assert.assertEquals(AVM2DeobfuscatorRegistersOld.getRepeatedlyAssignedRegisters(body), java.util.Collections.singleton(8));
        code.code.add(new AVM2Instruction(6, AVM2Instructions.Jump, new int[]{-6}));
        Assert.assertEquals(AVM2DeobfuscatorRegistersOld.getRepeatedlyAssignedRegisters(body), java.util.Collections.singleton(8));
        code.code.remove(code.code.size() - 1);
        int[] unsafe = {AVM2Instructions.IfTrue, AVM2Instructions.LookupSwitch, AVM2Instructions.NewFunction};
        for (int opcode : unsafe) {
            code.code.add(new AVM2Instruction(6, opcode, new int[]{0, 0, 0}));
            Assert.assertTrue(AVM2DeobfuscatorRegistersOld.getRepeatedlyAssignedRegisters(body).isEmpty());
            code.code.remove(code.code.size() - 1);
        }
        body.exceptions = new ABCException[]{new ABCException()};
        Assert.assertTrue(AVM2DeobfuscatorRegistersOld.getRepeatedlyAssignedRegisters(body).isEmpty());
    }

    private static class CountingCode extends AVM2Code {

        final int[] clones = {0};

        @Override
        public AVM2Code clone() {
            clones[0]++;
            return super.clone();
        }
    }

    @Test
    public void testJumpSeparatedRepeatedAssignmentsAvoidSpeculativeCopies() throws Exception {
        SWF swf = new SWF();
        ABC abc = new DoABC2Tag(swf).getABC();
        MethodInfo info = new MethodInfo(new int[0], 0, 0, 0, new ValueKind[0], new int[0]);
        abc.addMethodInfo(info);
        MethodBody body = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        body.max_regs = 33;
        body.max_stack = 1;
        StringBuilder pcode = new StringBuilder("code\njump initialize\nassign:\n");
        for (int reg = 1; reg < body.max_regs; reg++) {
            pcode.append("getlocal0\nsetlocal ").append(reg).append('\n');
        }
        pcode.append("returnvoid\ninitialize:\n");
        for (int reg = 1; reg < body.max_regs; reg++) {
            pcode.append("pushnull\nsetlocal ").append(reg).append('\n');
        }
        pcode.append("jump assign\n");
        CountingCode code = new CountingCode();
        code.code.addAll(ASM3Parser.parse(abc, new StringReader(pcode.toString()), null, body, info).code);
        body.setCode(code);
        byte[] expected = body.getCodeBytes();

        new AVM2DeobfuscatorRegistersOld().avm2CodeRemoveTraps("test", -1, false, 0, abc, null, 0, body);
        Assert.assertEquals(body.getCodeBytes(), expected);
        Assert.assertTrue(code.clones[0] <= 2, "Repeated writes must not cause a copy per register: " + code.clones[0]);
    }
}
