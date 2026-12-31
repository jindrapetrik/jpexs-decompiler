/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.types;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.DeobfuscateInvalidIns;
import com.jpexs.decompiler.flash.abc.types.traits.Traits;
import com.jpexs.decompiler.flash.exporters.modes.ScriptExportMode;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.helpers.NulWriter;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.decompiler.graph.ScopeStack;
import java.util.ArrayList;
import java.util.HashSet;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class MethodBodyInvalidMultinameTest {

    private static class Fixture {

        final SWF swf = new SWF();
        final DoABC2Tag tag = new DoABC2Tag(swf);
        final ABC abc = tag.getABC();
        final MethodBody body = new MethodBody(abc, new Traits(), new byte[0], new ABCException[0]);
        final AVM2Code code = new AVM2Code();
        final int trace;

        Fixture() {
            swf.addTag(tag);
            trace = name("trace");
            abc.addMethodInfo(new MethodInfo(new int[]{0}, 0, 0, 0, new ValueKind[0], new int[0]));
            InstanceInfo instance = new InstanceInfo();
            instance.name_index = name("Sample");
            abc.addClass(new ClassInfo(), instance, 0);
            abc.script_info.add(new ScriptInfo(new Traits()));
            body.max_stack = 4;
            body.max_regs = 2;
            body.max_scope_depth = 1;
            body.setCode(code);
            abc.addMethodBody(body);
            add(AVM2Instructions.GetLocal0);
            add(AVM2Instructions.PushScope);
        }

        int name(String value) {
            return abc.constants.addMultiname(Multiname.createQName(false, abc.constants.getStringId(value, true),
                    abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, "", 0, true)));
        }

        AVM2Instruction add(int opcode, int... operands) {
            AVM2Instruction ins = new AVM2Instruction(code.getEndOffset(), opcode, operands.length == 0 ? null : operands);
            code.code.add(ins);
            return ins;
        }

        void trace(String value) {
            add(AVM2Instructions.FindPropertyStrict, trace);
            add(AVM2Instructions.PushString, abc.constants.getStringId(value, true));
            add(AVM2Instructions.CallPropVoid, trace, 1);
        }

        String source(boolean deobfuscate) throws InterruptedException {
            ConvertData data = new ConvertData();
            data.deobfuscationMode = deobfuscate ? 1 : 0;
            body.convert(swf.version, new ArrayList<>(), swf.getAbcIndex(), data, "Sample.test", ScriptExportMode.AS,
                    false, 0, 0, 0, abc, null, new ScopeStack(), 0, new NulWriter(), new ArrayList<>(), new Traits(),
                    true, new HashSet<>(), new ArrayList<>(), new HashSet<>());
            HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
            body.toString(new HashSet<>(), swf.version, new ArrayList<>(), swf.getAbcIndex(), "Sample.test",
                    ScriptExportMode.AS, abc, null, writer, new ArrayList<>(), new HashSet<>(), 0);
            writer.finishHilights();
            return writer.toString();
        }
    }

    @DataProvider(name = "invalidInstructions")
    public Object[][] invalidInstructions() {
        return new Object[][]{
            {AVM2Instructions.SetSuper, false}, {AVM2Instructions.SetSuper, true},
            {AVM2Instructions.GetProperty, false}, {AVM2Instructions.GetProperty, true},
            {AVM2Instructions.GetLex, false}, {AVM2Instructions.GetLex, true}
        };
    }

    @Test(dataProvider = "invalidInstructions")
    public void testInvalidOperandKeepsPrefixAndOtherBranch(int opcode, boolean deobfuscate) throws Exception {
        Fixture f = new Fixture();
        f.trace("before");
        f.add(AVM2Instructions.GetLocal1);
        AVM2Instruction branch = f.add(AVM2Instructions.IfFalse, 0);
        AVM2Instruction invalid = f.add(opcode, f.abc.constants.getMultinameCount() + 99);
        f.trace("unreachable");
        long healthy = f.code.getEndOffset();
        f.trace("healthy");
        f.add(AVM2Instructions.ReturnVoid);
        branch.operands[0] = (int) (healthy - branch.getAddress() - branch.getBytesLength());
        byte[] original = f.body.getCodeBytes().clone();
        String source = f.source(deobfuscate);
        Assert.assertTrue(source.contains("trace(\"before\")"), source);
        Assert.assertTrue(source.contains("trace(\"healthy\")"), source);
        Assert.assertTrue(source.contains("§§invalid(\"Invalid multiname index"), source);
        Assert.assertFalse(source.contains("unreachable"), source);
        Assert.assertFalse(source.contains("Decompilation error"), source);
        Assert.assertFalse(invalid.definition instanceof DeobfuscateInvalidIns);
        Assert.assertEquals(f.body.getCodeBytes(), original);
    }

    @Test
    public void testUnreachableInvalidOperandDoesNotHideValidMethod() throws Exception {
        Fixture f = new Fixture();
        f.trace("kept");
        f.add(AVM2Instructions.ReturnVoid);
        f.add(AVM2Instructions.GetLex, f.abc.constants.getMultinameCount() + 99);
        String source = f.source(false);
        Assert.assertTrue(source.contains("trace(\"kept\")"), source);
        Assert.assertFalse(source.contains("§§invalid"), source);
        Assert.assertFalse(source.contains("Decompilation error"), source);
    }

    @Test
    public void testWildcardCoercionIsNotMarkedInvalid() throws Exception {
        Fixture f = new Fixture();
        f.add(AVM2Instructions.PushNull);
        AVM2Instruction coerce = f.add(AVM2Instructions.Coerce, 0);
        f.add(AVM2Instructions.Pop);
        f.add(AVM2Instructions.ReturnVoid);
        MethodBody converted = f.body.convertMethodBody(false, "Sample.test", false, 0, 0, f.abc, null);
        Assert.assertFalse(converted.getCode().code.stream().anyMatch(ins -> ins.definition instanceof DeobfuscateInvalidIns));
        Assert.assertEquals(coerce.operands[0], 0);
    }
}
