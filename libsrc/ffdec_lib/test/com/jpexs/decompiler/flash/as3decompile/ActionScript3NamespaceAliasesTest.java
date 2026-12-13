/*
 * Copyright (C) 2010-2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3.0 of the License, or (at your option) any later version.
 */
package com.jpexs.decompiler.flash.as3decompile;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.ScriptPack;
import com.jpexs.decompiler.flash.abc.avm2.AVM2Code;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instruction;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3SimpleParser;
import com.jpexs.decompiler.flash.abc.types.ConvertData;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.abc.types.traits.TraitSlotConst;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.exporters.modes.ScriptExportMode;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.helpers.NamespaceAliases;
import com.jpexs.decompiler.flash.importers.As3ScriptReplaceException;
import com.jpexs.decompiler.flash.importers.FFDecAs3ScriptReplacer;
import com.jpexs.decompiler.flash.simpleparser.SimpleParseException;
import com.jpexs.decompiler.flash.simpleparser.LinkHandler;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

public class ActionScript3NamespaceAliasesTest {

    @BeforeClass
    public void init() {
        if (Configuration.getPlayerSWC() == null) {
            Configuration.playerLibLocation.set(new File("../../dist/flashlib/playerglobal32_0.swc").getAbsolutePath());
        }
        Configuration.autoDeobfuscate.set(false);
        Configuration.autoDeobfuscateIdentifiers.set(false);
    }

    private static class Fixture {

        final SWF swf = new SWF();
        final DoABC2Tag tag = new DoABC2Tag(swf);
        final ABC abc = tag.getABC();
        final int first;
        final int second;

        Fixture() throws Exception {
            this("", "");
        }

        Fixture(String extraMembers, String extraDeclarations) throws Exception {
            swf.addTag(tag);
            swf.getAbcIndex().selectAbc(abc);
            new ActionScript3Parser(swf.getAbcIndex()).addScript(
                    "package { public class Test { "
                    + "first static var value:int = 1; second static var value:int = 2; "
                    + "pkg static var value:int = 3; "
                    + "public function read():int { return Test.first::value + Test.second::value + Test.pkg::value; } "
                    + "public function choose(flag:Boolean):Namespace { if(flag) return first; return second; } "
                    + "public function lookup1(name:String):int { return Test[name]; } "
                    + "public function lookup2(name:String):int { return Test[name]; } "
                    + "public function lookupSingle(name:String):int { return Test[name]; } "
                    + extraMembers
                    + "} } namespace first = \"urn:first\"; namespace second = \"urn:second\"; namespace pkg = \"urn:package\";"
                    + extraDeclarations,
                    "Test.as", 0, 0, null, abc);
            first = abc.constants.getNamespaceId(Namespace.KIND_NAMESPACE, "urn:first", 0, false);
            second = abc.constants.getNamespaceId(Namespace.KIND_NAMESPACE, "urn:second", 0, false);
            for (int n : new int[]{first, second}) {
                abc.constants.getNamespace(n).kind = Namespace.KIND_PRIVATE;
                abc.constants.getNamespace(n).name_index = 0;
            }
            abc.constants.getNamespace(abc.constants.getNamespaceId(Namespace.KIND_NAMESPACE,
                    "urn:package", 0, false)).kind = Namespace.KIND_PACKAGE;
            // Obfuscated ABCs push the private namespace identity directly,
            // without a source-level namespace declaration lookup.
            for (MethodBody body : abc.bodies) {
                for (int i = 0; i < body.getCode().code.size(); i++) {
                    AVM2Instruction ins = body.getCode().code.get(i);
                    if (ins.definition.instructionCode == AVM2Instructions.GetLex) {
                        Multiname m = abc.constants.getMultiname(ins.operands[0]);
                        String name = abc.constants.getString(m.name_index);
                        if ("first".equals(name) || "second".equals(name)) {
                            body.getCode().code.set(i, new AVM2Instruction(ins.getAddress(),
                                    AVM2Instructions.PushNamespace, new int[]{"first".equals(name) ? first : second}));
                        }
                    }
                }
            }
            swf.resetAbcIndex();
        }

        ScriptPack pack() {
            return abc.findScriptPackByPath("Test", Collections.singletonList(abc));
        }

        String source() throws Exception {
            HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
            ScriptPack pack = pack();
            pack.toSource(swf.getAbcIndex(), writer, abc.script_info.get(pack.scriptIndex).traits.traits,
                    new ConvertData(), ScriptExportMode.AS, false, false, false);
            return writer.toString();
        }
    }

    @Test
    public void testActivationLocalsNeverUseNamespaceAliases() throws Exception {
        Fixture f = new Fixture("pkg var i:int = 0; public function activation(n:int):int { "
                + "var i:int; var read:Function = function():int { return i; }; "
                + "if(n > 0) { i = n; } else { i = -n; } this.pkg::i = n; return read(); }",
                "namespace ns_public_4 = \"\";");
        MethodBody outer = f.abc.findBody(f.abc.findMethodInfoByName(0, "activation"));
        int localName = 0;
        for (Trait t : outer.traits.traits) {
            if ("i".equals(f.abc.constants.getString(t.getName(f.abc).name_index))) {
                localName = t.name_index;
            }
        }
        assertTrue(localName > 0, "Expected an activation slot for i");
        // A captured variable may be read lexically instead of with getslot.
        for (AVM2Instruction ins : outer.getCode().code) {
            if (ins.definition.instructionCode == AVM2Instructions.NewFunction) {
                f.abc.findBody(ins.operands[0]).setCode(new AVM2Code(new ArrayList<>(Arrays.asList(
                        new AVM2Instruction(0, AVM2Instructions.GetLex, new int[]{localName}),
                        new AVM2Instruction(0, AVM2Instructions.ReturnValue, null)))));
            }
        }
        String source = f.source();
        assertTrue(source.contains("var i:int;"), source);
        assertTrue(source.contains("return i;"), source);
        assertTrue(source.contains("i = n;"), source);
        assertFalse(source.contains("ns_public_4::i"), source);
        assertFalse(source.contains("first::i"), source);
        assertTrue(source.contains("this.pkg::i = n;"), source);
        assertTrue(source.contains("ns_private_" + f.first + " static var value:int"), source);
        new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), source, new ArrayList<>());
    }

    @Test
    public void testRoundTripKeepsPrivateIdentitiesAndNamespaceValues() throws Exception {
        Fixture f = new Fixture();
        NamespaceAliases aliases = new NamespaceAliases(f.abc, f.swf.getAbcIndex());
        String firstUri = aliases.getUri(f.first);
        String secondUri = aliases.getUri(f.second);
        assertNotEquals(firstUri, secondUri);
        String source = f.source();
        assertTrue(source.contains("ns_private_" + f.first + " static var value:int"), source);
        assertTrue(source.contains("ns_private_" + f.second + " static var value:int"), source);
        assertTrue(source.contains("::value"), source);
        assertTrue(source.contains("return ns_private_" + f.first + ";"), source);
        assertTrue(source.contains("return ns_private_" + f.second + ";"), source);
        assertFalse(source.contains("value#"), source);
        assertFalse(source.contains("§§namespace"), source);
        assertFalse(source.contains("new Namespace"), source);
        new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), source, new ArrayList<>());
        int c = f.abc.findClassByName("Test");
        Set<String> fieldUris = new HashSet<>();
        for (Trait t : f.abc.class_info.get(c).static_traits.traits) {
            Multiname m = t.getName(f.abc);
            if ("value".equals(f.abc.constants.getString(m.name_index))) {
                fieldUris.add(f.abc.constants.getNamespace(m.namespace_index).getRawName(f.abc.constants));
            }
        }
        assertEquals(fieldUris, new HashSet<>(Arrays.asList(firstUri, secondUri, "urn:package")));
        Set<String> pushedUris = new HashSet<>();
        for (AVM2Instruction ins : f.abc.findBody(f.abc.findMethodInfoByName(c, "choose")).getCode().code) {
            if (ins.definition.instructionCode == AVM2Instructions.PushNamespace) {
                pushedUris.add(f.abc.constants.getNamespace(ins.operands[0]).getRawName(f.abc.constants));
            } else if (ins.definition.instructionCode == AVM2Instructions.GetLex) {
                for (Trait t : f.abc.script_info.get(f.pack().scriptIndex).traits.traits) {
                    if (t.name_index == ins.operands[0] && t instanceof TraitSlotConst) {
                        TraitSlotConst slot = (TraitSlotConst) t;
                        if (slot.isNamespace()) {
                            pushedUris.add(f.abc.constants.getNamespace(slot.value_index).getRawName(f.abc.constants));
                        }
                    }
                }
            }
        }
        assertEquals(pushedUris, new HashSet<>(Arrays.asList(firstUri, secondUri)));
    }

    @Test
    public void testDynamicNamespaceSetsStayInTheirMethodScope() throws Exception {
        Fixture f = new Fixture();
        int publicNs = f.abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, "", 0, true);
        for (String method : Arrays.asList("lookup1", "lookup2", "lookupSingle")) {
            int privateNs = method.equals("lookup2") ? f.second : f.first;
            int[] namespaces = method.equals("lookupSingle") ? new int[]{privateNs} : new int[]{privateNs, publicNs};
            MethodBody body = f.abc.findBody(f.abc.findMethodInfoByName(0, method));
            for (AVM2Instruction ins : body.getCode().code) {
                if (ins.definition.instructionCode == AVM2Instructions.GetProperty) {
                    ins.operands[0] = f.abc.constants.getMultinameId(Multiname.createMultinameL(false,
                            f.abc.constants.getNamespaceSetId(namespaces, true)), true);
                }
            }
        }
        String source = f.source();
        String first = source.substring(source.indexOf("public function lookup1"), source.indexOf("public function lookup2"));
        String second = source.substring(source.indexOf("public function lookup2"), source.indexOf("public function lookupSingle"));
        assertTrue(first.contains("use namespace ns_private_" + f.first + ";"), first);
        assertFalse(first.contains("use namespace ns_private_" + f.second + ";"), first);
        assertTrue(second.contains("use namespace ns_private_" + f.second + ";"), second);
        assertFalse(second.contains("use namespace ns_private_" + f.first + ";"), second);
        assertTrue(source.contains(".ns_private_" + f.first + "::[name]"), source);
        List<SimpleParseException> errors = new ArrayList<>();
        LinkHandler links = (LinkHandler) Proxy.newProxyInstance(LinkHandler.class.getClassLoader(),
                new Class<?>[]{LinkHandler.class}, (proxy, method, args)
                -> method.getReturnType() == boolean.class ? false : null);
        new ActionScript3SimpleParser(f.abc).parse(source, new HashMap<>(), new HashMap<>(), errors,
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), links, new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), null, new ArrayList<>());
        assertEquals(errors.size(), 0, errors.toString());
        NamespaceAliases aliases = new NamespaceAliases(f.abc, f.swf.getAbcIndex());
        String firstUri = aliases.getUri(f.first);
        String secondUri = aliases.getUri(f.second);
        new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), source, new ArrayList<>());
        int c = f.abc.findClassByName("Test");
        for (String method : Arrays.asList("lookup1", "lookup2")) {
            Set<String> uris = new HashSet<>();
            MethodBody body = f.abc.findBody(f.abc.findMethodInfoByName(c, method));
            for (AVM2Instruction ins : body.getCode().code) {
                if (ins.definition.instructionCode == AVM2Instructions.GetProperty) {
                    Multiname m = f.abc.constants.getMultiname(ins.operands[0]);
                    for (int n : m.getNamespaceSet(f.abc.constants).namespaces) {
                        uris.add(f.abc.constants.getNamespace(n).getRawName(f.abc.constants));
                    }
                }
            }
            assertTrue(uris.contains(method.equals("lookup1") ? firstUri : secondUri));
            assertFalse(uris.contains(method.equals("lookup1") ? secondUri : firstUri));
        }
        String reexport = f.source();
        assertFalse(reexport.substring(0, reexport.indexOf("public class Test")).contains("use namespace"), reexport);
        new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), reexport, new ArrayList<>());
    }

    @Test
    public void testReplacementKeepsReferencesInAnotherScript() throws Exception {
        Fixture f = new Fixture();
        f.swf.getAbcIndex().selectAbc(f.abc);
        new ActionScript3Parser(f.swf.getAbcIndex()).addScript(
                "package { public class Other { public function read():int { return 0; } } }",
                "Other.as", f.abc.instance_info.size(), 1, null, f.abc);
        MethodBody other = f.abc.findBody(f.abc.findMethodInfoByName(f.abc.findClassByName("Other"), "read"));
        int property = f.abc.constants.getMultinameId(Multiname.createQName(false,
                f.abc.constants.getStringId("value", true), f.first), true);
        other.setCode(new AVM2Code(new ArrayList<>(Arrays.asList(
                new AVM2Instruction(0, AVM2Instructions.GetLex, new int[]{f.abc.instance_info.get(0).name_index}),
                new AVM2Instruction(0, AVM2Instructions.GetProperty, new int[]{property}),
                new AVM2Instruction(0, AVM2Instructions.ReturnValue, null)))));
        String source = f.source();
        String expectedUri = new NamespaceAliases(f.abc, f.swf.getAbcIndex()).getUri(f.first);
        new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), source, new ArrayList<>());
        assertEquals(f.abc.constants.getNamespace(f.first).kind, Namespace.KIND_NAMESPACE);
        assertEquals(f.abc.constants.getNamespace(f.first).getRawName(f.abc.constants), expectedUri);
        assertEquals(other.getCode().code.get(1).operands[0], property);
        assertEquals(f.abc.constants.getMultiname(property).namespace_index, f.first);
    }

    @Test
    public void testNameAndUriCollisionsAndSeparateAbcs() throws Exception {
        Fixture f = new Fixture();
        NamespaceAliases original = new NamespaceAliases(f.abc, f.swf.getAbcIndex());
        String uri = original.getUri(f.first);
        f.abc.constants.getStringId("ns_private_" + f.first, true);
        f.abc.constants.getNamespaceId(Namespace.KIND_PACKAGE, uri, 0, true);
        NamespaceAliases collision = new NamespaceAliases(f.abc, f.swf.getAbcIndex());
        assertNotEquals(collision.getUri(f.first), uri);
        assertEquals(collision.getAlias(f.first).getLast(), "ns_private_" + f.first + "_2");
        DoABC2Tag second = (DoABC2Tag) f.tag.cloneTag();
        f.swf.addTag(second);
        f.swf.resetAbcIndex();
        NamespaceAliases other = new NamespaceAliases(second.getABC(), f.swf.getAbcIndex());
        assertNotEquals(collision.getUri(f.first), other.getUri(f.first));
        assertEquals(collision.getUri(f.first), new NamespaceAliases(f.abc, f.swf.getAbcIndex()).getUri(f.first));
    }

    @Test
    public void testFailedReplacementRestoresOriginalNamespaces() throws Exception {
        Fixture f = new Fixture();
        String source = f.source().replaceFirst("(public class Test[^\\{]*\\{)",
                "$1\npublic var broken:int; public var broken:int;");
        ByteArrayOutputStream before = new ByteArrayOutputStream();
        f.abc.saveToStream(before);
        try {
            new FFDecAs3ScriptReplacer(false).replaceScript(f.pack(), source, new ArrayList<>());
            fail("Duplicate fields must be rejected");
        } catch (As3ScriptReplaceException expected) {
            assertTrue(expected.getExceptionItems().get(0).getMessage().contains("Duplicate class field"));
        }
        ByteArrayOutputStream after = new ByteArrayOutputStream();
        f.abc.saveToStream(after);
        assertEquals(after.toByteArray(), before.toByteArray());
        assertEquals(f.abc.constants.getNamespace(f.first).kind, Namespace.KIND_PRIVATE);
    }
}
