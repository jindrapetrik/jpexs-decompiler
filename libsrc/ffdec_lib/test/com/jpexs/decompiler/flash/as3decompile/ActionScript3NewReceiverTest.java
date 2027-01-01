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
package com.jpexs.decompiler.flash.as3decompile;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.abc.ABC;
import com.jpexs.decompiler.flash.abc.ScriptPack;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.abc.types.ConvertData;
import com.jpexs.decompiler.flash.abc.types.MethodBody;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.exporters.modes.ScriptExportMode;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.tags.DoABC2Tag;
import java.io.File;
import java.util.Collections;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Calls and new expressions used as the object of a new expression.
 */
public class ActionScript3NewReceiverTest {

    @BeforeClass
    public void init() {
        if (Configuration.getPlayerSWC() == null) {
            Configuration.playerLibLocation.set(new File("../../dist/flashlib/playerglobal32_0.swc").getAbsolutePath());
        }
        Configuration.autoDeobfuscate.set(false);
        Configuration.autoDeobfuscateIdentifiers.set(false);
        Configuration.simplifyExpressions.set(false);
    }

    private ABC compile(String source) throws Exception {
        SWF swf = new SWF();
        DoABC2Tag tag = new DoABC2Tag(swf);
        swf.addTag(tag);
        ABC abc = tag.getABC();
        swf.getAbcIndex().selectAbc(abc);
        new ActionScript3Parser(swf.getAbcIndex()).addScript(source, "Test.as", 0, 0, null, abc);
        swf.resetAbcIndex();
        return abc;
    }

    private String decompile(ABC abc) throws Exception {
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        ScriptPack pack = abc.findScriptPackByPath("Test", Collections.singletonList(abc));
        pack.toSource(abc.getSwf().getAbcIndex(), writer, abc.script_info.get(pack.scriptIndex).traits.traits,
                new ConvertData(), ScriptExportMode.AS, false, false, false);
        writer.finishHilights();
        return writer.toString();
    }

    private String pcode(ABC abc) throws Exception {
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        MethodBody body = abc.findBody(abc.findMethodInfoByName(0, "run"));
        body.getCode().toASMSource(abc, abc.constants, null, body, ScriptExportMode.PCODE, writer);
        writer.finishHilights();
        return writer.toString();
    }

    private ABC compileRun(String body) throws Exception {
        return compile("package { public class Test { public function run(o:Object, s:String):* { " + body + " } } }");
    }

    @DataProvider(name = "newReceivers")
    public Object[][] newReceivers() {
        return new Object[][]{
            {"return new (o.f().W)();", "return new (o.f().W)();"},
            {"return new (o.f().W)(s);", "return new (o.f().W)(s);"},
            {"return new (o.f().ui.W)();", "return new (o.f().ui.W)();"},
            {"return new (o.f()[s])();", "return new (o.f()[s])();"},
            {"return new (o.f()[s].W)();", "return new (o.f()[s].W)();"},
            {"return new (s.toString().length)();", "return new (s.toString().length)();"},
            {"return new (super.toString().W)();", "return new (super.toString().W)();"},
            {"return new (new o.F().W)();", "return new (new o.F().W)();"},
            {"return new (new o.F())();", "return new (new o.F())();"},
            {"return new (o.f())();", "return new (o.f())();"},
            {"return new o.F().w();", "return new o.F().w();"},
            {"return new o.a.F(o.f());", "return new o.a.F(o.f());"},
            {"return new o[o.f()]();", "return new o[o.f()]();"},
            {"return new Object();", "return new Object();"}
        };
    }

    @Test(dataProvider = "newReceivers")
    public void testNewReceiverParentheses(String body, String expected) throws Exception {
        String source = decompile(compileRun(body));
        Assert.assertTrue(source.contains(expected), source);
        Assert.assertEquals(pcode(compile(source)), pcode(compileRun(expected)));
    }
}
