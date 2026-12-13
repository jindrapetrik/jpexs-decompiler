/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.avm2.deobfuscation;

import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.helpers.Reference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Random;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Batch cleanup must retain the individual-removal offset semantics. */
public class AVM2DeobfuscatorNullPushesTest {

    private static class Cleaner extends AVM2DeobfuscatorZeroJumpsNullPushes {
        boolean clean(AVM2Code code, MethodBody body) throws InterruptedException {
            return removeNullPushes(code, body);
        }

        int zeroJumps(AVM2Code code, MethodBody body) throws InterruptedException {
            Reference<Integer> first = new Reference<>(-1);
            removeZeroJumps(code, body, first);
            return first.getVal();
        }
    }

    private void add(AVM2Code code, int opcode, int... operands) {
        code.code.add(new AVM2Instruction(code.getEndOffset(), opcode, operands.length == 0 ? null : operands));
    }

    private MethodBody body(int start, int end, int target) {
        MethodBody body = new MethodBody();
        ABCException ex = new ABCException();
        ex.start = start;
        ex.end = end;
        ex.target = target;
        body.exceptions = new ABCException[]{ex};
        return body;
    }

    private MethodBody copyBody(MethodBody body) {
        return body == null ? null : body(body.exceptions[0].start, body.exceptions[0].end, body.exceptions[0].target);
    }

    private void assertSameCode(AVM2Code actual, MethodBody actualBody, AVM2Code expected, MethodBody expectedBody) {
        Assert.assertEquals(actual.getBytes(), expected.getBytes());
        Assert.assertEquals(actual.code.size(), expected.code.size());
        for (int i = 0; i < actual.code.size(); i++) {
            Assert.assertEquals(actual.code.get(i).getAddress(), expected.code.get(i).getAddress());
            Assert.assertEquals(actual.code.get(i).isIgnored(), expected.code.get(i).isIgnored());
        }
        if (actualBody != null) {
            Assert.assertEquals(actualBody.exceptions[0].start, expectedBody.exceptions[0].start);
            Assert.assertEquals(actualBody.exceptions[0].end, expectedBody.exceptions[0].end);
            Assert.assertEquals(actualBody.exceptions[0].target, expectedBody.exceptions[0].target);
        }
    }

    @Test
    public void testBatchMatchesIndividualCleanupWithTargetsAndExceptionBoundaries() throws Exception {
        Random random = new Random(477);
        Method legacy = AVM2DeobfuscatorZeroJumpsNullPushes.class.getDeclaredMethod("removeNullPushesIndividually", AVM2Code.class, MethodBody.class);
        legacy.setAccessible(true);
        Cleaner cleaner = new Cleaner();
        int[] opcodes = {AVM2Instructions.PushByte, AVM2Instructions.PushTrue, AVM2Instructions.PushNull,
            AVM2Instructions.Not, AVM2Instructions.Pop, AVM2Instructions.Nop, AVM2Instructions.Jump, AVM2Instructions.IfTrue};
        for (int run = 0; run < 300; run++) {
            AVM2Code actual = new AVM2Code();
            for (int i = 0; i < 80; i++) {
                int op = opcodes[random.nextInt(opcodes.length)];
                if (op == AVM2Instructions.PushByte || op == AVM2Instructions.Jump || op == AVM2Instructions.IfTrue) {
                    add(actual, op, 0);
                } else {
                    add(actual, op);
                }
                actual.code.get(i).setIgnored(random.nextInt(8) == 0, 0);
            }
            add(actual, AVM2Instructions.ReturnVoid);
            for (AVM2Instruction ins : actual.code) {
                if (ins.definition.instructionCode == AVM2Instructions.Jump || ins.definition.instructionCode == AVM2Instructions.IfTrue) {
                    long target = actual.code.get(random.nextInt(actual.code.size())).getAddress();
                    ins.operands[0] = (int) (target - ins.getAddress() - ins.getBytesLength());
                }
            }
            int start = random.nextInt(actual.code.size());
            int end = start + random.nextInt(actual.code.size() - start);
            MethodBody actualBody = run % 2 == 0 ? null : body((int) actual.code.get(start).getAddress(),
                    (int) actual.code.get(end).getAddress(), (int) actual.code.get(random.nextInt(actual.code.size())).getAddress());
            AVM2Code expected = actual.clone();
            MethodBody expectedBody = copyBody(actualBody);
            boolean changed = (Boolean) legacy.invoke(cleaner, expected, expectedBody);
            Assert.assertEquals(cleaner.clean(actual, actualBody), changed);
            assertSameCode(actual, actualBody, expected, expectedBody);
        }
    }

    @DataProvider(name = "protectedPushes")
    public Object[][] protectedPushes() {
        return new Object[][]{{false}, {true}};
    }

    @Test
    public void testMalformedTargetsAndAddressesKeepIndividualCleanup() throws Exception {
        Method legacy = AVM2DeobfuscatorZeroJumpsNullPushes.class.getDeclaredMethod("removeNullPushesIndividually", AVM2Code.class, MethodBody.class);
        legacy.setAccessible(true);
        Cleaner cleaner = new Cleaner();
        for (int target : new int[]{-5, 1, 100}) {
            for (boolean gap : new boolean[]{false, true}) {
                AVM2Code actual = new AVM2Code();
                add(actual, AVM2Instructions.PushByte, 1);
                add(actual, AVM2Instructions.PushNull);
                add(actual, AVM2Instructions.Pop);
                add(actual, AVM2Instructions.Pop);
                add(actual, AVM2Instructions.ReturnVoid);
                if (gap) {
                    actual.code.get(1).setAddress(actual.code.get(1).getAddress() + 1);
                }
                MethodBody actualBody = body(0, (int) actual.getEndOffset(), target);
                AVM2Code expected = actual.clone();
                MethodBody expectedBody = copyBody(actualBody);
                boolean expectedChanged = (Boolean) legacy.invoke(cleaner, expected, expectedBody);
                Assert.assertEquals(cleaner.clean(actual, actualBody), expectedChanged);
                assertSameCode(actual, actualBody, expected, expectedBody);
            }
        }
    }

    @Test(dataProvider = "protectedPushes")
    public void testRemovedPushTransfersItsIncomingBoundaryToFollowingPop(boolean exception) throws Exception {
        AVM2Code code = new AVM2Code();
        add(code, AVM2Instructions.PushByte, 1);
        add(code, AVM2Instructions.PushByte, 2);
        add(code, AVM2Instructions.Pop);
        add(code, AVM2Instructions.Pop);
        add(code, exception ? AVM2Instructions.ReturnVoid : AVM2Instructions.Jump, exception ? new int[0] : new int[]{-8});
        MethodBody body = exception ? body(0, (int) code.getEndOffset(), 2) : null;
        Assert.assertTrue(new Cleaner().clean(code, body));
        Assert.assertEquals(code.code.size(), 3);
        Assert.assertEquals(code.code.get(0).definition.instructionCode, AVM2Instructions.PushByte);
        Assert.assertEquals(code.code.get(1).definition.instructionCode, AVM2Instructions.Pop);
        if (exception) {
            Assert.assertEquals(body.exceptions[0].target, 2);
        } else {
            Assert.assertEquals(code.code.get(2).getAddress() + 4 + code.code.get(2).operands[0], 2);
        }
    }

    @Test
    public void testSelectedRemovalPreservesOtherIgnoredInstructions() throws Exception {
        AVM2Code code = new AVM2Code();
        add(code, AVM2Instructions.PushNull);
        add(code, AVM2Instructions.Nop);
        add(code, AVM2Instructions.ReturnVoid);
        code.code.get(0).setIgnored(true, 0);
        code.removeInstructions(Collections.singleton(code.code.get(1)), null);
        Assert.assertEquals(code.code.size(), 2);
        Assert.assertTrue(code.code.get(0).isIgnored());
        Assert.assertEquals(code.code.get(0).definition.instructionCode, AVM2Instructions.PushNull);
    }

    @DataProvider(name = "cleanupKinds")
    public Object[][] cleanupKinds() {
        return new Object[][]{{false, false}, {false, true}, {true, false}};
    }

    @Test(dataProvider = "cleanupKinds")
    public void testLargeCleanupUpdatesOffsetsInLinearTime(boolean zeroJumps, boolean not) throws Exception {
        int count = 2000;
        long[] updates = {0};
        AVM2Code code = new AVM2Code();
        for (int i = 0; i < count; i++) {
            add(code, zeroJumps ? AVM2Instructions.Jump : AVM2Instructions.PushByte, 0);
            if (!zeroJumps) {
                if (not) {
                    add(code, AVM2Instructions.Not);
                }
                add(code, AVM2Instructions.Pop);
            }
        }
        add(code, AVM2Instructions.ReturnVoid);
        for (int i = 0; i < code.code.size(); i++) {
            AVM2Instruction original = code.code.get(i);
            code.code.set(i, new AVM2Instruction(original.getAddress(), original.definition.instructionCode, original.operands) {
                @Override
                public void setAddress(long address) {
                    super.setAddress(address);
                    updates[0]++;
                }
            });
        }
        updates[0] = 0;
        if (zeroJumps) {
            Assert.assertEquals(new Cleaner().zeroJumps(code, null), 0);
        } else {
            Assert.assertTrue(new Cleaner().clean(code, null));
        }
        Assert.assertEquals(code.code.size(), 1);
        Assert.assertEquals(code.code.get(0).getAddress(), 0);
        Assert.assertTrue(updates[0] < count * 8, "Offset updates must be linear: " + updates[0]);
    }
}
