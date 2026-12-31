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
import com.jpexs.decompiler.flash.action.ActionScriptArray;
import com.jpexs.decompiler.flash.action.LocalDataArea;
import com.jpexs.decompiler.flash.action.parser.pcode.ASMParser;
import com.jpexs.decompiler.flash.action.parser.script.ActionScript2Parser;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.flash.tags.DefineSpriteTag;
import com.jpexs.decompiler.flash.tags.DoActionTag;
import com.jpexs.decompiler.flash.tags.DoInitActionTag;
import com.jpexs.decompiler.flash.tags.ExportAssetsTag;
import com.jpexs.decompiler.flash.tags.base.ASMSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ActionPopTest {

    @BeforeClass
    public void init() {
        Configuration.simplifyExpressions.set(false);
    }

    private String arrayWithDiscardedLiterals(String literal) {
        return "Push 4, 3, 2\nInitArray\nPush " + literal + "\nPop\nPush 1\nGetMember\n"
                + "Push 2, 1, 2\nInitArray\nPush " + literal + "\nPop\nPush 0\nGetMember\nPush 2\nInitArray\n";
    }

    private String decompile(SWF swf, ASMSource tag, List<Action> actions, int mode) throws Exception {
        byte[] bytes = Action.actionsToBytes(actions, true, swf.version);
        ActionList read = ActionListReader.readActionListTimeout(tag, new ArrayList<>(),
                new SWFInputStream(swf, bytes), swf.version, 0, bytes.length, "", mode);
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        Action.actionsToSource(new HashMap<>(), tag, read, "", writer, swf.getCharset());
        writer.finishHilights();
        return writer.toString().trim().replace("\r\n", "\n");
    }

    @DataProvider(name = "literals")
    public Object[][] literals() {
        return new Object[][]{{"270"}, {"\"unused\""}, {"true"}, {"false"}, {"null"}, {"0.25"}};
    }

    @Test(dataProvider = "literals")
    public void testDiscardedLiteralDoesNotSplitClassInitializer(String literal) throws Exception {
        SWF swf = new SWF();
        DefineSpriteTag sprite = new DefineSpriteTag(swf);
        swf.addTag(sprite);
        ExportAssetsTag exports = new ExportAssetsTag(swf);
        exports.tags.add(sprite.spriteId);
        exports.names.add(SWF.AS2_PKG_PREFIX + "Sample");
        swf.addTag(exports);
        DoInitActionTag tag = new DoInitActionTag(swf);
        tag.spriteId = sprite.spriteId;
        swf.addTag(tag);
        List<Action> actions = ASMParser.parse(0, true,
                "Push \"_global\"\nGetVariable\nPush \"Sample\"\nGetMember\nNot\nNot\nIf done\n"
                + "Push \"_global\"\nGetVariable\nPush \"Sample\"\nDefineFunction \"\", 0 {\n}\n"
                + "StoreRegister 1\nSetMember\nPush register1, \"prototype\"\nGetMember\nStoreRegister 2\nPop\n"
                + "Push register1, \"items\"\n" + arrayWithDiscardedLiterals(literal) + "SetMember\n"
                + "Push 1, null, register2, 3, \"ASSetPropFlags\"\nCallFunction\ndone: Pop\n",
                swf.version, false, swf.getCharset(), swf.getSwfProfile());
        String expected = "class Sample\n{\n   static var items = [[1,2][0],[3,4][1]];\n   function Sample()\n   {\n   }\n}";
        for (int mode : new int[]{0, 1}) {
            String result = decompile(swf, tag, actions, mode);
            Assert.assertEquals(result, expected);
            List<Action> compiled = new ActionScript2Parser(swf, tag).actionsFromString(result, swf.getCharset());
            Assert.assertEquals(decompile(swf, tag, compiled, mode), expected);
        }
    }

    private void assertArrayResult(List<Action> actions) {
        LocalDataArea local = new LocalDataArea(null);
        for (Action action : actions) {
            if (action.isExit()) {
                break;
            }
            Assert.assertTrue(action.execute(local), action.toString());
        }
        Assert.assertTrue(local.stack.isEmpty());
        ActionScriptArray result = (ActionScriptArray) local.localVariables.get("result");
        Assert.assertEquals(((Number) result.getMember("0")).doubleValue(), 1d);
        Assert.assertEquals(((Number) result.getMember("1")).doubleValue(), 4d);
    }

    @Test(dataProvider = "literals")
    public void testDiscardedLiteralPreservesArrayEvaluation(String literal) throws Exception {
        SWF swf = new SWF();
        DoActionTag tag = new DoActionTag(swf);
        List<Action> actions = ASMParser.parse(0, true,
                "Push \"result\"\n" + arrayWithDiscardedLiterals(literal) + "SetVariable\n",
                swf.version, false, swf.getCharset(), swf.getSwfProfile());
        assertArrayResult(actions);
        for (int mode : new int[]{0, 1}) {
            String result = decompile(swf, tag, actions, mode);
            Assert.assertEquals(result, "result = [[1,2][0],[3,4][1]];");
            assertArrayResult(new ActionScript2Parser(swf, tag).actionsFromString(result, swf.getCharset()));
        }
    }

    @DataProvider(name = "observedExpressions")
    public Object[][] observedExpressions() {
        return new Object[][]{
            {"Push 0, \"read\"\nCallFunction\nPop\n", "read();"},
            {"Push \"observed\"\nGetVariable\nPop\n", "observed;"},
            {"Push \"object\"\nGetVariable\nPush \"field\"\nGetMember\nPop\n", "object.field;"},
            {"Push register1\nPop\n", "_loc1_;"}
        };
    }

    @Test(dataProvider = "observedExpressions")
    public void testDiscardedExpressionsKeepTheirEvaluation(String pcode, String expected) throws Exception {
        SWF swf = new SWF();
        List<Action> actions = ASMParser.parse(0, true, pcode, swf.version, false, swf.getCharset(), swf.getSwfProfile());
        Assert.assertEquals(decompile(swf, new DoActionTag(swf), actions, 0), expected);
    }
}
