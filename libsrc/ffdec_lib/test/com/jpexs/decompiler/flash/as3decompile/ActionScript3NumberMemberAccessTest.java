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
 * Numbers used as the object of a member access.
 */
public class ActionScript3NumberMemberAccessTest {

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
        return compile("package { public class Test { public function run(s:String):* { " + body + " } } }");
    }

    @DataProvider(name = "numberObjects")
    public Object[][] numberObjects() {
        return new Object[][]{
            {"return (2.0).toString();", "return (2).toString();"},
            {"return (2.0).x;", "return (2).x;"},
            {"return (2.0)[s];", "return (2)[s];"},
            {"return (0.0).x;", "return (0).x;"},
            {"return (-2.0).x;", "return (-2).x;"},
            {"return (4294967296).x;", "return (4294967296).x;"},
            {"return (-2147483649).toString();", "return (-2147483649).toString();"},
            {"return (-2.5).x;", "return (-2.5).x;"},
            {"return (2).x;", "return (2).x;"},
            {"return (2.5).x;", "return 2.5.x;"}
        };
    }

    @Test(dataProvider = "numberObjects")
    public void testNumberBeforeMemberAccessKeepsParentheses(String body, String expected) throws Exception {
        String source = decompile(compileRun(body));
        Assert.assertTrue(source.contains(expected), source);
        Assert.assertEquals(pcode(compile(source)), pcode(compileRun(expected)));
    }
}
