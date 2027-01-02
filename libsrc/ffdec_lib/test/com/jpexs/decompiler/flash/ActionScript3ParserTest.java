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
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.ScriptPack;
import com.jpexs.decompiler.flash.abc.avm2.instructions.AVM2Instructions;
import com.jpexs.decompiler.flash.abc.avm2.parser.AVM2ParseException;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.AbcIndexing;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3SimpleParser;
import com.jpexs.decompiler.flash.abc.types.Multiname;
import com.jpexs.decompiler.flash.abc.types.Namespace;
import com.jpexs.decompiler.flash.importers.As3ScriptReplaceException;
import com.jpexs.decompiler.flash.importers.As3ScriptReplaceExceptionItem;
import com.jpexs.decompiler.flash.importers.FFDecAs3ScriptReplacer;
import com.jpexs.decompiler.flash.simpleparser.SimpleParseException;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import com.jpexs.helpers.Reference;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.fail;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionScript3ParserTest {

    private static final String COMPUTED_ATTRIBUTES_SOURCE = "package { public class Test {\n"
            + "private function parseAttributeAsString(param1:XML, param2:String):String {\n"
            + "if (param1.@[param2].length() > 0) { return param1.@[param2]; }\n"
            + "return null;\n"
            + "}\n"
            + "private function readOther(xml:XML, name:String):Array {\n"
            + "return [(xml).@ [name], xml[name]];\n"
            + "}\n"
            + "} }";

    private void parse(String source) throws Exception {
        ABC abc = new DoABC2Tag(new SWF()).getABC();
        AbcIndexing index = new AbcIndexing();
        index.selectAbc(abc);
        ActionScript3Parser parser = new ActionScript3Parser(index);
        parser.scriptTraitsFromString(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                source, "Test.as", 0, new Reference<>(null), abc,
                new Reference<>(false), new ArrayList<>(), new Reference<>(null));
    }

    @DataProvider(name = "duplicateFields")
    public Object[][] duplicateFields() {
        return new Object[][]{
            {"public var value:int;", "public var value:String;"},
            {"public const value:int = 1;", "public const value:int = 2;"},
            {"public var value:int;", "public const value:int = 2;"},
            {"public const value:int = 1;", "public var value:int;"},
            {"public var value:int;", "private var value:int;"},
            {"var value:int;", "internal var value:int;"},
            {"protected var value:int;", "public var value:int;"},
            {"public static var value:int;", "private static var value:int;"},
            {"public static const value:int = 1;", "public static var value:int;"},
            {"public namespace custom = \"urn:custom\"; custom var value:int;", "custom var value:int;"},
            {"§§namespace(\"urn:custom\") var value:int;", "§§namespace(\"urn:custom\") const value:int = 1;"}
        };
    }

    @Test(dataProvider = "duplicateFields")
    public void testDuplicateFields(String first, String second) throws Exception {
        try {
            parse("package {\npublic class Test {\n" + first + "\n" + second + "\n}\n}");
            fail("Duplicate field must be rejected");
        } catch (AVM2ParseException ex) {
            assertEquals(ex.text, "Duplicate class field \"value\"");
            assertEquals(ex.line, 4L);
        }
    }

    @DataProvider(name = "validFields")
    public Object[][] validFields() {
        return new Object[][]{
            {"public var first:int; public var second:int;"},
            {"public var value:int; public static var value:int;"},
            {"public const value:int = 1; public static const value:int = 2;"},
            {"public namespace first = \"urn:first\"; public namespace second = \"urn:second\";"
                + "first var value:int; second var value:int; public var value:int;"},
            {"§§namespace(\"urn:first\") var value:int; §§namespace(\"urn:second\") var value:int;"},
            {"public var value:int; public function run():void { var value:int; }"},
            {"public function get value():int { return 0; } public function set value(v:int):void {}"}
        };
    }

    @Test(dataProvider = "validFields")
    public void testValidFields(String fields) throws Exception {
        parse("package { public class Test { " + fields + " } }");
    }

    @DataProvider(name = "nanAndInfinity")
    public Object[][] nanAndInfinity() {
        return new Object[][]{
            {"Number.NaN"},
            {"a.NaN()"},
            {"this.Infinity"},
            {"{NaN:1, Infinity:2}"},
            {"Infinity.toString()"},
            {"(a-Infinity)"}
        };
    }

    @Test(dataProvider = "nanAndInfinity")
    public void testNaNAndInfinity(String expression) throws Exception {
        parse("package { public class Test { public function run(a:Object = NaN):* { return " + expression + "; } } }");
    }

    @Test
    public void testFieldsInDifferentClasses() throws Exception {
        parse("package { public class Test { public var value:int; } }"
                + "class Other { public var value:int; }");
    }

    @Test
    public void testComputedXmlAttributeBytecode() throws Exception {
        SWF swf = new SWF();
        ABC abc = new DoABC2Tag(swf).getABC();
        AbcIndexing index = swf.getAbcIndex();
        index.selectAbc(abc);
        new ActionScript3Parser(index).addScript(COMPUTED_ATTRIBUTES_SOURCE, "Test.as", 0, 0, null, abc);

        List<Integer> propertyKinds = new ArrayList<>();
        abc.bodies.forEach(body -> body.getCode().code.forEach(instruction -> {
            if (instruction.definition.instructionCode == AVM2Instructions.GetProperty) {
                propertyKinds.add(abc.constants.getMultiname(instruction.operands[0]).kind);
            }
        }));
        assertEquals(Collections.frequency(propertyKinds, Multiname.MULTINAMELA), 3);
        assertEquals(Collections.frequency(propertyKinds, Multiname.MULTINAMEL), 1);
    }

    @Test
    public void testMembersAndLocalsHideClasses() throws Exception {
        SWF swf = new SWF();
        ABC abc = new DoABC2Tag(swf).getABC();
        AbcIndexing index = swf.getAbcIndex();
        index.selectAbc(abc);
        ActionScript3Parser parser = new ActionScript3Parser(index);
        parser.addScript("package { public class Item { } }", "Item.as", 0, 0, null, abc);
        parser.addScript("package { public class Test {\n"
                + "private function Item(s:String):String { return s; }\n"
                + "public function member():String { return this.Item(\"a\") + Item(\"b\"); }\n"
                + "public function type(item:Item):Item { return item; }\n"
                + "public function local():String {\n"
                + "var Item:Function = function(s:String):String { return s; };\n"
                + "return Item(\"c\");\n"
                + "}\n"
                + "} }", "Test.as", 1, 1, null, abc);

        List<Integer> calledNamespaceKinds = new ArrayList<>();
        List<Integer> calledLocals = new ArrayList<>();
        abc.bodies.forEach(body -> body.getCode().code.forEach(instruction -> {
            if (instruction.definition.instructionCode == AVM2Instructions.CallProperty) {
                calledNamespaceKinds.add(abc.constants.getMultiname(instruction.operands[0]).getSimpleNamespaceKind(abc.constants));
            } else if (instruction.definition.instructionCode == AVM2Instructions.Call) {
                calledLocals.add(instruction.operands[0]);
            }
        }));
        assertEquals(calledNamespaceKinds, Arrays.asList(Namespace.KIND_PRIVATE, Namespace.KIND_PRIVATE));
        assertEquals(calledLocals, Collections.singletonList(1));
    }

    private byte[] compile(String source) throws Exception {
        SWF swf = new SWF();
        ABC abc = new DoABC2Tag(swf).getABC();
        AbcIndexing index = swf.getAbcIndex();
        index.selectAbc(abc);
        new ActionScript3Parser(index).addScript(source, "Test.as", 0, 0, null, abc);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        abc.saveToStream(baos);
        return baos.toByteArray();
    }

    @DataProvider(name = "variableLists")
    public Object[][] variableLists() {
        return new Object[][]{
            {"private var a:int = 1, b:String, c = 3;", "private var a:int = 1; private var b:String; private var c = 3;"},
            {"public static const A:int = 1, B:int = A + 2;", "public static const A:int = 1; public static const B:int = A + 2;"},
            {"function run():* { var a:int = 1, b:String, c = a + 1; return c; }",
                "function run():* { var a:int = 1; var b:String; var c = a + 1; return c; }"},
            {"function run():* { const a:int = 1, b:int = 2; return a + b; }",
                "function run():* { const a:int = 1; const b:int = 2; return a + b; }"},
            {"function run():* { for (var i:int = 0, n:int = 5; i < n; i++, n--) { i++; } }",
                "function run():* { var i:int = 0; var n:int = 5; for (; i < n; i++, n--) { i++; } }"}
        };
    }

    @Test(dataProvider = "variableLists")
    public void testVariableLists(String list, String separate) throws Exception {
        String source = "package { public class Test { " + list + " } }";
        assertEquals(compile(source), compile("package { public class Test { " + separate + " } }"));
        assertEquals(simpleParse(source).size(), 0);
    }

    @Test
    public void testScriptVariableList() throws Exception {
        String source = "package { public class Test { } } ";
        assertEquals(compile(source + "var a:int = 1, b:int = 2;"), compile(source + "var a:int = 1; var b:int = 2;"));
        assertEquals(simpleParse(source + "var a:int = 1, b:int = 2;").size(), 0);
        assertFalse(simpleParse(source + "var a:int = 1, ;").isEmpty());
    }

    private List<SimpleParseException> simpleParse(String source) throws Exception {
        List<SimpleParseException> errors = new ArrayList<>();
        new ActionScript3SimpleParser(new DoABC2Tag(new SWF()).getABC()).parse(source, new HashMap<>(), new HashMap<>(), errors,
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), null, new ArrayList<>());
        return errors;
    }

    @Test
    public void testComputedXmlAttributeReferences() throws Exception {
        ABC abc = new DoABC2Tag(new SWF()).getABC();
        List<SimpleParseException> errors = new ArrayList<>();
        Map<Integer, Integer> references = new HashMap<>();
        String source = COMPUTED_ATTRIBUTES_SOURCE;
        new ActionScript3SimpleParser(abc).parse(source, new HashMap<>(), references, errors,
                new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, new HashMap<>(),
                new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(),
                new HashMap<>(), null, new ArrayList<>());

        assertEquals(errors.size(), 0, errors.toString());
        Integer param2Definition = source.indexOf("param2:String");
        assertEquals(references.get(source.indexOf("param2]")), param2Definition);
        assertEquals(references.get(source.lastIndexOf("param2]")), param2Definition);
        assertEquals(references.get(source.indexOf("name]")), Integer.valueOf(source.indexOf("name:String")));
    }

    @Test
    public void testReplacementWithDuplicateFieldKeepsOriginalScript() throws Exception {
        SWF swf;
        try (FileInputStream input = new FileInputStream("testdata/as3/as3.swf")) {
            swf = new SWF(input, false);
        }
        ScriptPack pack = swf.getScriptPacksByClassNames(Collections.singletonList("classes.TestClass1")).get(0);
        ABC abc = pack.abc;
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        abc.saveToStream(original);
        try {
            new FFDecAs3ScriptReplacer(false).replaceScript(pack,
                    "package classes {\npublic class TestClass1 {\n"
                    + "public var value:int;\npublic var value:int;\n}\n}", new ArrayList<>());
            fail("Replacement with duplicate field must be rejected");
        } catch (As3ScriptReplaceException ex) {
            assertEquals(ex.getExceptionItems().size(), 1);
            As3ScriptReplaceExceptionItem error = ex.getExceptionItems().get(0);
            assertEquals(error.getMessage(), "Duplicate class field \"value\"");
            assertEquals(error.getLine(), 4);
        }
        ByteArrayOutputStream after = new ByteArrayOutputStream();
        abc.saveToStream(after);
        assertEquals(after.toByteArray(), original.toByteArray());
        assertFalse(abc.script_info.get(pack.scriptIndex).deleted);
        assertFalse(abc.script_info.get(pack.scriptIndex).isModified());
    }
}
