/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.as3decompile;

import com.jpexs.decompiler.flash.ActionScript3DecompileTestBase;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.tags.ABCContainerTag;
import com.jpexs.decompiler.graph.DottedChain;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Counted loops in bytecode without debug lines. */
public class ActionScript3CountedForDecompileTest extends ActionScript3DecompileTestBase {

    @BeforeClass
    public void init() throws Exception {
        loadWithoutDebugLines("counted");
    }

    private void loadWithoutDebugLines(String identifier) throws Exception {
        addSwf(identifier, "testdata/as3_new/bin/as3_new.flex.swf");
        for (ABCContainerTag tag : getSwf(identifier).getAbcList()) {
            ABC abc = tag.getABC();
            for (MethodBody body : abc.bodies) {
                AVM2Code code = body.getCode();
                for (int i = code.code.size() - 1; i >= 0; i--) {
                    int instruction = code.code.get(i).definition.instructionCode;
                    if (instruction == AVM2Instructions.DebugLine || instruction == AVM2Instructions.DebugFile) {
                        code.removeInstruction(i, body);
                    } else {
                        code.code.get(i).setFileLine(null, 0);
                    }
                }
            }
        }
    }

    @DataProvider(name = "compoundUpdates")
    public Object[][] compoundUpdates() {
        return new Object[][]{{false}, {true}};
    }

    @Test(dataProvider = "compoundUpdates")
    public void testCompoundUpdateWithoutDebugLines(boolean subtract) throws Exception {
        loadWithoutDebugLines("compound");
        MethodBody body = null;
        for (ABCContainerTag tag : getSwf("compound").getAbcList()) {
            ABC abc = tag.getABC();
            int classIndex = abc.findClassByName(new DottedChain(new String[]{"tests", "TestFor"}));
            if (classIndex >= 0) {
                body = abc.bodies.get(abc.findMethodBodyByName(classIndex, "run"));
                break;
            }
        }
        Assert.assertNotNull(body);
        AVM2Code code = body.getCode();
        int replacements = 0;
        for (int i = code.code.size() - 1; i >= 0; i--) {
            int instruction = code.code.get(i).definition.instructionCode;
            if (instruction == AVM2Instructions.Increment || instruction == AVM2Instructions.IncrementI) {
                int operation = instruction == AVM2Instructions.IncrementI
                        ? (subtract ? AVM2Instructions.SubtractI : AVM2Instructions.AddI)
                        : (subtract ? AVM2Instructions.Subtract : AVM2Instructions.Add);
                code.replaceInstruction(i, new AVM2Instruction(0, operation, null), body);
                code.insertInstruction(i, new AVM2Instruction(0, AVM2Instructions.PushByte, new int[]{2}), body);
                replacements++;
            }
        }
        Assert.assertEquals(replacements, 1);
        decompileMethod("compound", "testFor", "for(var a:* = 0; a < 10; a " + (subtract ? "-=" : "+=") + " 2)\r\n"
                + "{\r\ntrace(\"a=\" + a);\r\n}\r\n", false);
    }

    @Test
    public void testForWithoutDebugLines() {
        decompileMethod("counted", "testFor", "for(var a:* = 0; a < 10; a++)\r\n"
                + "{\r\ntrace(\"a=\" + a);\r\n}\r\n", false);
    }

    @Test
    public void testWhileWithoutDebugLines() {
        decompileMethod("counted", "testWhileSwitch", "var a:Boolean = true;\r\n"
                + "var d:int = 5;\r\nvar e:Boolean = true;\r\n"
                + "for(var i:int = 0; i < 100; i++)\r\n{\r\n"
                + "trace(\"start\");\r\nif(a)\r\n{\r\ntrace(\"A\");\r\n}\r\n"
                + "else\r\n{\r\nswitch(d)\r\n{\r\ncase 1:\r\ntrace(\"D1\");\r\n}\r\n}\r\n"
                + "if(e)\r\n{\r\ntrace(\"E\");\r\n}\r\n}\r\n", false);
    }
}
