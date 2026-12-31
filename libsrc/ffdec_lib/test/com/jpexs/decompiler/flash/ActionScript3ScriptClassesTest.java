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
import com.jpexs.decompiler.flash.abc.avm2.parser.script.AbcIndexing;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.types.InstanceInfo;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.abc.types.traits.Trait;
import com.jpexs.decompiler.flash.abc.types.traits.TraitClass;
import com.jpexs.decompiler.flash.abc.types.traits.TraitSlotConst;
import com.jpexs.decompiler.flash.exporters.modes.ScriptExportMode;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Compiles scripts with more classes than the one in the package.
 */
public class ActionScript3ScriptClassesTest {

    private ABC compile(String source) throws Exception {
        SWF swf = new SWF();
        ABC abc = new DoABC2Tag(swf).getABC();
        AbcIndexing index = swf.getAbcIndex();
        index.selectAbc(abc);
        new ActionScript3Parser(index).addScript(source, "Test.as", 0, 0, null, abc);
        return abc;
    }

    private String getName(ABC abc, int multinameIndex) {
        return abc.constants.getMultiname(multinameIndex).getName(new HashSet<>(), abc, abc.constants, null, true, false);
    }

    @DataProvider(name = "classInPackage")
    public Object[][] classInPackage() {
        return new Object[][]{
            {"package", "Test", "Test"},
            {"package pkg", "pkg.Test", "pkg:Test"}
        };
    }

    @Test(dataProvider = "classInPackage")
    public void testParentsInSameScript(String pkg, String parent, String parentNamespace) throws Exception {
        ABC abc = compile(pkg + " { public class Test { protected static var count:int; } }\n"
                + "class Base extends " + parent + " {\n"
                + "var id:int;\n"
                + "protected static var label:String;\n"
                + "protected function text():String { return label; }\n"
                + "}\n"
                + "class Sub extends Base { }\n"
                + "class Last extends Sub {\n"
                + "override protected function text():String { return super.text() + label + count + this.id; }\n"
                + "}");
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        for (MethodBody body : abc.bodies) {
            body.getCode().toASMSource(abc, abc.constants, null, body, ScriptExportMode.PCODE, writer);
        }
        writer.finishHilights();
        String pcode = writer.toString().replaceAll("\\r?\\n *", "\n");

        assertTrue(pcode.contains("getlex QName(PrivateNamespace(\"Test.as$0\"),\"Sub\")\nnewclass 3\n"), pcode);
        assertTrue(pcode.contains("callsuper QName(ProtectedNamespace(\"Test.as$0:Base\"),\"text\"), 0\n"), pcode);
        assertTrue(pcode.contains("StaticProtectedNs(\"Test.as$0:Sub\"),StaticProtectedNs(\"Test.as$0:Base\"),"
                + "StaticProtectedNs(\"" + parentNamespace + "\")"), pcode);
        Trait id = abc.instance_info.get(1).instance_traits.traits.get(0);
        assertEquals(id.getName(abc).toString(abc.constants, new ArrayList<>()), "QName(PrivateNamespace(\"Test.as$0\"),\"id\")");
    }

    @Test
    public void testClassesAreAfterTheirParents() throws Exception {
        ABC abc = compile("package { public class Test { } }\n"
                + "class First implements IB { }\n"
                + "class Second extends First implements IA { }\n"
                + "interface IA extends IC, IB { }\n"
                + "interface IB extends IC { }\n"
                + "interface IC { }");
        List<String> classes = new ArrayList<>();
        for (InstanceInfo info : abc.instance_info) {
            StringBuilder sb = new StringBuilder(getName(abc, info.name_index));
            if (info.super_index != 0) {
                sb.append(" ").append(getName(abc, info.super_index));
            }
            for (int iface : info.interfaces) {
                sb.append(" ").append(getName(abc, iface));
            }
            classes.add(sb.toString());
        }
        assertEquals(classes, Arrays.asList("Test Object", "IC", "IB IC", "First Object IB", "IA IC IB", "Second First IA"));
    }

    @Test
    public void testSlots() throws Exception {
        ABC abc = compile("package { public class Test { } }\n"
                + "interface IA { }\n"
                + "class First implements IA { }\n"
                + "var value:int = 1;\n"
                + "class Second { }");
        List<Integer> slots = new ArrayList<>();
        for (Trait trait : abc.script_info.get(0).traits.traits) {
            slots.add(trait instanceof TraitClass ? ((TraitClass) trait).slot_id : ((TraitSlotConst) trait).slot_id);
        }
        //0 = the player uses the next free slot
        assertEquals(slots, Arrays.asList(1, 0, 3, 0, 5));
    }
}
