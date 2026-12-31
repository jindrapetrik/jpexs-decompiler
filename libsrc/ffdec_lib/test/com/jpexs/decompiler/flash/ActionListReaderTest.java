/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.action.Action;
import com.jpexs.decompiler.flash.action.ActionList;
import com.jpexs.decompiler.flash.action.ActionListReader;
import com.jpexs.decompiler.flash.action.parser.pcode.ASMParser;
import com.jpexs.decompiler.flash.action.special.ActionEnd;
import com.jpexs.decompiler.flash.action.swf4.ActionIf;
import com.jpexs.decompiler.flash.action.swf4.ActionJump;
import com.jpexs.decompiler.flash.action.swf4.ActionPush;
import com.jpexs.decompiler.flash.action.swf4.ActionTrace;
import com.jpexs.decompiler.flash.action.swf5.ActionDefineFunction;
import com.jpexs.decompiler.flash.action.swf5.ActionWith;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.types.BUTTONCONDACTION;
import com.jpexs.decompiler.flash.tags.DoActionTag;
import com.jpexs.decompiler.graph.GraphSourceItemContainer;
import com.jpexs.helpers.ByteArrayRange;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionListReaderTest {

    @DataProvider(name = "booleanBranches")
    public Object[][] booleanBranches() {
        return new Object[][]{{false, false}, {false, true}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "booleanBranches")
    public void deobfuscatingReaderDoesNotDecodeUntakenLiteralBranch(boolean value, boolean negate) throws Exception {
        SWF swf = new SWF();
        String pcode = "Push " + value + "\n" + (negate ? "Not\n" : "")
                + "If taken\nPush \"fallthrough\"\nTrace\nJump done\n"
                + "taken: Push \"taken\"\nTrace\ndone: End\n";
        String live = value != negate ? "taken" : "fallthrough";
        String dead = value != negate ? "fallthrough" : "taken";
        for (int mode : new int[]{0, 1}) {
            ActionList parsed = ASMParser.parse(0, true, pcode, swf.version, false, swf.getCharset(), swf.getSwfProfile());
            Action livePush = parsed.stream().filter(a -> a instanceof ActionPush && ((ActionPush) a).values.contains(live)).findFirst().get();
            Action deadPush = parsed.stream().filter(a -> a instanceof ActionPush && ((ActionPush) a).values.contains(dead)).findFirst().get();
            Set<Long> readEnds = new HashSet<>();
            DisassemblyListener listener = new DisassemblyListener() {
                @Override
                public void progressReading(long position, long total) {
                    readEnds.add(position);
                }
                @Override
                public void progressToString(long position, long total) {
                }
                @Override
                public void progressDeobfuscating(long position, long total) {
                }
            };
            byte[] bytes = Action.actionsToBytes(parsed, true, swf.version);
            ActionListReader.readActionListTimeout(new DoActionTag(swf), Collections.singletonList(listener),
                    new SWFInputStream(swf, bytes), swf.version, 0, bytes.length, "", mode);
            Assert.assertTrue(readEnds.contains(livePush.getAddress() + livePush.getTotalActionLength()));
            Assert.assertEquals(readEnds.contains(deadPush.getAddress() + deadPush.getTotalActionLength()), mode == 0);
        }
    }

    @DataProvider(name = "joinedBooleanInputs")
    public Object[][] joinedBooleanInputs() {
        return new Object[][]{
            {"Push \"choose\"\nGetVariable\nIf other\nPush false\nJump joined\nother: Push true\n"
                    + "joined: If yes\nPush \"no\"\nTrace\nJump end\nyes: Push \"yes\"\nTrace\nend: End\n", "yes", "no"},
            {"Push \"choose\"\nGetVariable\nIf other\nPush false\nJump joined\nother: Push \"unknown\"\nGetVariable\n"
                    + "joined: If yes\nPush \"no\"\nTrace\nJump end\nyes: Push \"yes\"\nTrace\nend: End\n", "yes", "no"},
            {"Push true\nagain: If body\nPush \"done\"\nTrace\nJump end\n"
                    + "body: Push \"flag\"\nGetVariable\nJump again\nend: End\n", "done", "flag"},
            {"Push false\nWaitForFrame 2, 1\nNot\nIf yes\nPush \"no\"\nTrace\nJump end\n"
                    + "yes: Push \"yes\"\nTrace\nend: End\n", "yes", "no"},
            {"Push false\ncondition: If after\nDefineFunction \"sample\", 0 {\n"
                    + "Push \"flag\"\nGetVariable\nJump condition\n}\nJump done\n"
                    + "after: Push \"after\"\nTrace\ndone: End\n", "after", "flag"}
        };
    }

    @Test(dataProvider = "joinedBooleanInputs")
    public void deobfuscatingReaderKeepsEveryPossibleBranch(String pcode, String first, String second) throws Exception {
        SWF swf = new SWF();
        ActionList parsed = ASMParser.parse(0, true, pcode, swf.version, false, swf.getCharset(), swf.getSwfProfile());
        byte[] bytes = Action.actionsToBytes(parsed, true, swf.version);
        ActionList result = ActionListReader.readActionListTimeout(new DoActionTag(swf), Collections.emptyList(),
                new SWFInputStream(swf, bytes), swf.version, 0, bytes.length, "", 1);
        Assert.assertTrue(result.stream().anyMatch(a -> a instanceof ActionPush && ((ActionPush) a).values.contains(first)), first);
        Assert.assertTrue(result.stream().anyMatch(a -> a instanceof ActionPush && ((ActionPush) a).values.contains(second)), second);
    }

    @DataProvider(name = "containers")
    public Object[][] containers() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "containers")
    public void cachedReaderKeepsBackwardJumpsWithinTheScriptEnd(boolean function) throws Exception {
        SWF swf = new SWF();
        String charset = swf.getCharset();
        Action container = function
                ? new ActionDefineFunction("overlap", Collections.emptyList(), 60000, charset)
                : new ActionWith(60000, charset);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(container.getBytes(swf.version));
        bytes.write(new ActionPush("inside", charset).getBytes(swf.version));
        bytes.write(new ActionTrace().getBytes(swf.version));
        // The oversized body jumps across the source's ten-byte entry stub.
        bytes.write(new ActionJump(10, charset).getBytes(swf.version));
        int start = bytes.size();
        bytes.write(new ActionPush(true, charset).getBytes(swf.version));
        bytes.write(new ActionIf(-(bytes.size() + 5), charset).getBytes(swf.version));
        int end = bytes.size();
        bytes.write(new ActionPush("outside", charset).getBytes(swf.version));
        bytes.write(new ActionTrace().getBytes(swf.version));
        bytes.write(0);
        byte[] data = bytes.toByteArray();
        BUTTONCONDACTION source = new BUTTONCONDACTION(swf, null);
        source.actionBytes = new ByteArrayRange(data, start, end - start);
        boolean oldDeobfuscate = Configuration.autoDeobfuscate.get();
        Configuration.autoDeobfuscate.set(false);
        try {
            ActionList actions = source.getActions();
            Assert.assertTrue(actions.stream().anyMatch(a -> a instanceof ActionPush
                    && ((ActionPush) a).values.contains("inside")), "Backward jumps before the source entry must still be read");
            Assert.assertFalse(actions.stream().anyMatch(a -> a instanceof ActionPush
                    && ((ActionPush) a).values.contains("outside")), "A container must not extend reading into later tags");
            Assert.assertSame(actions.fileData, data);
            Assert.assertEquals(source.actionBytes.getLength(), end - start);
        } finally {
            Configuration.autoDeobfuscate.set(oldDeobfuscate);
        }
    }

    @Test
    public void bulkEndReplacementPreservesBranchesAndContainerTails() throws Exception {
        SWF swf = new SWF();
        StringBuilder pcode = new StringBuilder("DefineFunction \"sample\", 0 {\nEnd\n}\n");
        for (int i = 0; i < 1024; i++) {
            pcode.append("Push true\nIf end").append(i).append("\nJump end").append(i).append("\n");
        }
        for (int i = 0; i < 1024; i++) {
            pcode.append("end").append(i).append(": End\n");
        }
        pcode.append("Push \"tail\"\nTrace\nEnd\n");
        ActionList original = ASMParser.parse(0, true, pcode.toString(), swf.version, false, swf.getCharset(), swf.getSwfProfile());
        List<Integer> ends = new ArrayList<>();
        Map<Integer, Integer> branches = new HashMap<>();
        for (int i = 0; i < original.size(); i++) {
            Action action = original.get(i);
            if (action instanceof ActionEnd && i + 1 < original.size()) {
                ends.add(i);
            }
            if (action instanceof ActionIf || action instanceof ActionJump) {
                long target = action instanceof ActionIf ? ((ActionIf) action).getTargetAddress() : ((ActionJump) action).getTargetAddress();
                branches.put(i, original.getIndexByAddress(target));
            }
        }
        ActionList fixed = ActionListReader.fixActionList(original, null);
        Assert.assertEquals(fixed.size(), original.size());
        for (int index : ends) {
            Assert.assertTrue(fixed.get(index) instanceof ActionJump);
            Assert.assertEquals(((ActionJump) fixed.get(index)).getTargetAddress(), fixed.get(fixed.size() - 1).getAddress());
        }
        for (Map.Entry<Integer, Integer> branch : branches.entrySet()) {
            Action action = fixed.get(branch.getKey());
            long target = action instanceof ActionIf ? ((ActionIf) action).getTargetAddress() : ((ActionJump) action).getTargetAddress();
            Assert.assertEquals(target, fixed.get(branch.getValue()).getAddress());
        }
        GraphSourceItemContainer container = (GraphSourceItemContainer) fixed.get(0);
        Assert.assertEquals(container.getContainerSizes().get(0).longValue(), fixed.get(1).getTotalActionLength());
        Assert.assertSame(ActionListReader.getContainerLastActions(fixed, fixed.get(0)).get(0), fixed.get(1));
    }
}
