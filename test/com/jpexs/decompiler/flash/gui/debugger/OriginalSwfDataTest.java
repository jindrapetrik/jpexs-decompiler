/*
 *  Copyright (C) 2010-2026 JPEXS
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
package com.jpexs.decompiler.flash.gui.debugger;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.types.ABCException;
import com.jpexs.decompiler.flash.abc.types.ClassInfo;
import com.jpexs.decompiler.flash.abc.types.InstanceInfo;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.MethodInfo;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.NamespaceSet;
import com.jpexs.decompiler.flash.tags.DefineBinaryDataTag;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.decompiler.flash.tags.FileAttributesTag;
import com.jpexs.decompiler.flash.tags.ShowFrameTag;
import com.jpexs.decompiler.flash.tags.SymbolClassTag;
import com.jpexs.decompiler.flash.tags.Tag;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class OriginalSwfDataTest {

    /** Prepares the AS3 runtime fixture for a standalone Flash Player. */
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected compiled fixture SWF and output directory");
        }
        SWF swf = new SWF(new ByteArrayInputStream(Files.readAllBytes(Paths.get(args[0]))), false);
        byte[] original = swf.originalUncompressedData.clone();
        assertTrue(OriginalSwfData.inject(swf, original));
        Path output = Paths.get(args[1]);
        Files.createDirectories(output);
        Files.write(output.resolve("original.swf"), original);
        ByteArrayOutputStream movie = new ByteArrayOutputStream();
        swf.saveTo(movie);
        Files.write(output.resolve("instrumented.swf"), movie.toByteArray());
    }

    @DataProvider(name = "names")
    public Object[][] names() {
        return new Object[][]{{false, false}, {false, true}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "names")
    public void preservesControlFlowAndFallbackLookup(boolean late, boolean mixedNamespaces) {
        ABC abc = new ABC(null);
        int publicNs = abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, "", 0, true);
        int privateNs = abc.constants.getNamespaceId(Namespace.KIND_PRIVATE, "test", 0, true);
        int nsSet = abc.constants.addNamespaceSet(new NamespaceSet(mixedNamespaces
                ? new int[]{privateNs, publicNs} : new int[]{publicNs}));
        int name = abc.constants.addMultiname(late ? Multiname.createMultinameL(false, nsSet)
                : Multiname.createMultiname(false, abc.constants.getStringId("bytes", true), nsSet));
        MethodBody body = new MethodBody();
        AVM2Code code = body.getCode();
        AVM2Instruction forward = ins(AVM2Instructions.Jump, 0);
        AVM2Instruction lookup = ins(AVM2Instructions.GetProperty, name);
        AVM2Instruction backward = ins(AVM2Instructions.Jump, 0);
        AVM2Instruction end = ins(AVM2Instructions.ReturnValue);
        code.code.add(forward);
        code.code.add(lookup);
        code.code.add(backward);
        code.code.add(end);
        code.markOffsets();
        forward.operands[0] = 0;
        backward.operands[0] = (int) (lookup.getAddress() - backward.getAddress() - backward.getBytesLength());
        ABCException exception = new ABCException();
        exception.start = (int) lookup.getAddress();
        exception.end = (int) backward.getAddress();
        exception.target = (int) end.getAddress();
        body.exceptions = new ABCException[]{exception};
        body.max_regs = 4;
        body.max_stack = 5;
        abc.bodies.add(body);

        assertTrue(OriginalSwfData.rewrite(abc, "test.original"));
        AVM2Instruction first = code.code.get(1);
        assertEquals(first.definition.instructionCode, AVM2Instructions.SetLocal);
        assertEquals(forward.getTargetAddress(), first.getAddress());
        assertEquals(backward.getTargetAddress(), first.getAddress());
        assertEquals(exception.start, first.getAddress());
        assertEquals(exception.end, backward.getAddress());
        assertEquals(exception.target, end.getAddress());
        assertEquals(body.max_regs, 6);
        assertEquals(body.max_stack, 8);
        int fallbackLookups = 0;
        for (AVM2Instruction instruction : code.code) {
            if (instruction.definition.instructionCode == AVM2Instructions.GetProperty
                    && instruction.operands[0] == name) {
                fallbackLookups++;
            }
            if (instruction.isBranch()) {
                assertTrue(code.code.stream().anyMatch(target -> target.getAddress() == instruction.getTargetAddress()));
            }
        }
        assertEquals(fallbackLookups, late ? 2 : 1);
        assertTrue(body.getCodeBytes().length > 0);
    }

    @Test
    public void skipsPrivateAttributesAndMissingNames() {
        ABC abc = new ABC(null);
        int privateName = abc.constants.getQnameId("bytes", Namespace.KIND_PRIVATE, "test", true);
        int attribute = abc.constants.addMultiname(Multiname.createQName(true,
                abc.constants.getStringId("bytes", true),
                abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, "", 0, true)));
        MethodBody body = new MethodBody();
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, privateName));
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, attribute));
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, 0));
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, 100000));
        abc.bodies.add(body);
        assertFalse(OriginalSwfData.rewrite(abc, "test.original"));
        assertEquals(body.getCode().code.size(), 4);
    }

    @Test
    public void embedsExactOriginalDataBeforeEagerAbcAndSurvivesSaving() throws Exception {
        SWF swf = new SWF();
        FileAttributesTag attributes = new FileAttributesTag(swf);
        attributes.actionScript3 = true;
        swf.addTag(attributes);
        DoABC2Tag original = new DoABC2Tag(swf);
        swf.addTag(original);
        swf.addTag(new ShowFrameTag(swf));
        MethodBody body = new MethodBody();
        body.max_regs = 1;
        body.max_stack = 1;
        body.getCode().code.add(ins(AVM2Instructions.GetProperty,
                original.getABC().constants.getPublicQnameId("bytes", true)));
        original.getABC().bodies.add(body);
        byte[] bytes = new byte[]{70, 87, 83, 9, 0, 0, 0, 0, 0, -1, 37};

        assertTrue(OriginalSwfData.inject(swf, bytes));
        assertSame(swf.getTags().get(0), attributes);
        DefineBinaryDataTag binary = (DefineBinaryDataTag) swf.getTags().get(1);
        DoABC2Tag helper = (DoABC2Tag) swf.getTags().get(2);
        SymbolClassTag symbol = (SymbolClassTag) swf.getTags().get(3);
        assertSame(binary.getTimelined(), swf);
        assertSame(helper.getTimelined(), swf);
        assertSame(symbol.getTimelined(), swf);
        assertSame(swf.getTags().get(4), original);
        assertEquals(binary.binaryData.getRangeData(), bytes);
        assertEquals(symbol.tags.get(0).intValue(), binary.getCharacterId());
        assertEquals(symbol.names.get(0), helper.name + ".OriginalData");
        assertEquals(helper.getABC().instance_info.size(), 1);
        assertEquals(helper.getABC().bodies.size(), 3);
        assertFalse(OriginalSwfData.inject(swf, bytes));
        assertEquals(swf.getTags().size(), 6);
        // DebuggerTools attaches its ABC before the first ABC in this exact
        // way. Missing getTimelined() silently prevented Loader replacement.
        DoABC2Tag debuggerProbe = new DoABC2Tag(swf);
        SWF.addTagBefore(debuggerProbe, helper);
        assertSame(debuggerProbe.getTimelined(), swf);
        assertEquals(swf.indexOfTag(debuggerProbe) + 1, swf.indexOfTag(helper));
        swf.removeTag(debuggerProbe);
        // A valid ABC method table is needed for serialization of the test body.
        original.getABC().method_info.add(new MethodInfo());
        for (MethodBody generated : helper.getABC().bodies) {
            int stack = generated.max_stack;
            int registers = generated.max_regs;
            int scope = generated.max_scope_depth;
            assertTrue(generated.autoFillStats(helper.getABC(), generated.init_scope_depth, true));
            assertEquals(generated.max_stack, stack);
            assertEquals(generated.max_regs, registers);
            assertEquals(generated.max_scope_depth, scope);
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        swf.saveTo(output);
        SWF reread = new SWF(new ByteArrayInputStream(output.toByteArray()), false);
        for (Tag tag : reread.getTags()) {
            if (tag instanceof DefineBinaryDataTag) {
                assertEquals(((DefineBinaryDataTag) tag).binaryData.getRangeData(), bytes);
            }
        }
        assertFalse(OriginalSwfData.inject(reread, bytes));
    }

    @Test
    public void leavesAs2AndMoviesWithoutReadsAlone() {
        SWF swf = new SWF();
        assertFalse(OriginalSwfData.inject(swf, new byte[0]));
        FileAttributesTag attributes = new FileAttributesTag(swf);
        attributes.actionScript3 = true;
        swf.addTag(attributes);
        assertFalse(OriginalSwfData.inject(swf, new byte[0]));
        assertEquals(swf.getTags().size(), 1);
        DoABC2Tag abc = new DoABC2Tag(swf);
        MethodBody getterOnly = new MethodBody();
        getterOnly.getCode().code.add(ins(AVM2Instructions.GetProperty,
                abc.getABC().constants.getPublicQnameId("loaderInfo", true)));
        abc.getABC().bodies.add(getterOnly);
        swf.addTag(abc);
        swf.clearAbcListCache();
        assertFalse(OriginalSwfData.inject(swf, new byte[0]));
        assertEquals(swf.getTags().size(), 2);
    }

    @Test
    public void relocatesSwitchesAndManyReadsInOneBody() {
        ABC abc = new ABC(null);
        int bytes = abc.constants.getPublicQnameId("bytes", true);
        MethodBody body = new MethodBody();
        body.max_regs = 2;
        body.max_stack = 2;
        AVM2Code code = body.getCode();
        AVM2Instruction lookupSwitch = ins(AVM2Instructions.LookupSwitch, 0, 0, 0);
        code.code.add(lookupSwitch);
        AVM2Instruction first = ins(AVM2Instructions.GetProperty, bytes);
        code.code.add(first);
        for (int i = 0; i < 2000; i++) {
            code.code.add(ins(AVM2Instructions.GetProperty, bytes));
        }
        AVM2Instruction end = ins(AVM2Instructions.ReturnValue);
        code.code.add(end);
        code.markOffsets();
        lookupSwitch.operands[0] = (int) end.getAddress();
        lookupSwitch.operands[2] = (int) first.getAddress();
        ABCException exception = new ABCException();
        exception.start = (int) first.getAddress();
        exception.end = (int) end.getAddress();
        exception.target = (int) end.getAddress();
        body.exceptions = new ABCException[]{exception};
        abc.bodies.add(body);
        assertTrue(OriginalSwfData.rewrite(abc, "test.original"));
        assertEquals(lookupSwitch.operands[0], end.getAddress());
        assertEquals(lookupSwitch.operands[2], code.code.get(1).getAddress());
        assertEquals(exception.start, code.code.get(1).getAddress());
        assertEquals(exception.end, end.getAddress());
        assertEquals(exception.target, end.getAddress());
    }

    @Test
    public void recognizesDocumentObjectFromAnotherAbcWithObfuscatedName() {
        SWF swf = new SWF();
        FileAttributesTag attributes = new FileAttributesTag(swf);
        attributes.actionScript3 = true;
        swf.addTag(attributes);
        String className = "while(cacheAsBi{invalid_utf8=255}tmap){\n\tgraphics;\n}";
        DoABC2Tag definition = new DoABC2Tag(swf);
        InstanceInfo instance = new InstanceInfo();
        instance.name_index = definition.getABC().constants.getPublicQnameId(className, true);
        instance.interfaces = new int[0];
        definition.getABC().instance_info.add(instance);
        definition.getABC().class_info.add(new ClassInfo());
        swf.addTag(definition);
        SymbolClassTag symbol = new SymbolClassTag(swf);
        symbol.tags.add(0);
        symbol.names.add(className);
        swf.addTag(symbol);
        DoABC2Tag reader = new DoABC2Tag(swf);
        ABC abc = reader.getABC();
        MethodBody body = new MethodBody();
        body.max_regs = 1;
        body.max_stack = 1;
        body.getCode().code.add(ins(AVM2Instructions.GetLocal0));
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, abc.constants.getPublicQnameId("loaderInfo", true)));
        body.getCode().code.add(ins(AVM2Instructions.GetProperty, abc.constants.getPublicQnameId("bytes", true)));
        body.getCode().code.add(ins(AVM2Instructions.ReturnValue));
        body.getCode().markOffsets();
        abc.bodies.add(body);
        swf.addTag(reader);

        assertTrue(OriginalSwfData.inject(swf, new byte[16]));
        int rootType = abc.constants.getPublicQnameId(className, false);
        assertTrue(rootType > 0);
        assertTrue(body.getCode().code.stream().anyMatch(instruction
                -> instruction.definition.instructionCode == AVM2Instructions.IsType
                && instruction.operands[0] == rootType));
        int savedDocument = abc.constants.getPublicQnameId("documentLoaderInfo", false);
        assertTrue(body.getCode().code.stream().anyMatch(instruction
                -> instruction.definition.instructionCode == AVM2Instructions.SetProperty
                && instruction.operands[0] == savedDocument));
        assertTrue(body.getCode().code.stream().anyMatch(instruction
                -> instruction.definition.instructionCode == AVM2Instructions.GetProperty
                && instruction.operands[0] == savedDocument));
        abc.method_info.add(new MethodInfo());
        assertTrue(body.autoFillStats(abc, 0, true));
        assertTrue(body.max_stack <= 4);
    }

    private static AVM2Instruction ins(int opcode, int... operands) {
        return new AVM2Instruction(0, opcode, operands);
    }
}
