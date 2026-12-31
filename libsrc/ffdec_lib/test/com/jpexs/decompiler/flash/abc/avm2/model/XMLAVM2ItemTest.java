/*
 * Copyright (C) 2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License, version 3 or later.
 */
package com.jpexs.decompiler.flash.abc.avm2.model;

import com.jpexs.decompiler.flash.abc.avm2.parser.script.AbcIndexing;
import com.jpexs.decompiler.flash.abc.avm2.parser.script.ActionScript3Parser;
import com.jpexs.decompiler.flash.helpers.CodeFormatting;
import com.jpexs.decompiler.flash.helpers.HighlightedTextWriter;
import com.jpexs.decompiler.graph.GraphTargetItem;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class XMLAVM2ItemTest {

    private String render(String... fragments) throws InterruptedException {
        List<GraphTargetItem> parts = new ArrayList<>();
        for (String fragment : fragments) {
            parts.add(new StringAVM2Item(null, null, fragment));
        }
        HighlightedTextWriter writer = new HighlightedTextWriter(new CodeFormatting(), false);
        new XMLAVM2Item(null, null, parts).appendTo(writer, null);
        writer.finishHilights();
        return writer.toString();
    }

    @DataProvider(name = "xmlLiterals")
    public Object[][] xmlLiterals() {
        return new Object[][]{
            {"<root value=\"one\r\n\ttwo\"/>", "<root value=\"one&#13;&#10;&#9;two\"/>"},
            {"<root>one\r\n\ttwo</root>", "<root>one\r\n\ttwo</root>"},
            {"<p:root xmlns:p=\"urn:test\"><p:child-1.name value=\"a\nb\"/></p:root>",
                "<p:root xmlns:p=\"urn:test\"><p:child-1.name value=\"a&#10;b\"/></p:root>"},
            {"<root><!-- comment --><![CDATA[<child>text</child>]]></root>",
                "<root><!-- comment --><![CDATA[<child>text</child>]]></root>"},
            {"not XML", "new XML(\"not XML\")"}
        };
    }

    @Test(dataProvider = "xmlLiterals")
    public void testXmlLiteralKeepsTextAndEscapesAttributeWhitespace(String xml, String expected) throws InterruptedException {
        Assert.assertEquals(render(xml), expected);
    }

    @Test
    public void testAttributeStateIsSharedAcrossXmlFragments() throws InterruptedException {
        Assert.assertEquals(render("<z:my_root xmlns:z=\"urn:test\" value=\"one\r\n", "\ttwo\">text\n</z:my_root>"),
                "<z:my_root xmlns:z=\"urn:test\" value=\"one&#13;&#10;&#9;two\">text\n</z:my_root>");
    }

    @DataProvider(name = "xmlValidation")
    public Object[][] xmlValidation() {
        return new Object[][]{
            {"<root/>", true}, {"<root><child>text</child></root>", true},
            {"<root><child></root>", false}, {"<root>", false},
            {"<root/><other/>", false}, {"<root/>; trace(1);", false}
        };
    }

    @Test(dataProvider = "xmlValidation")
    public void testValidationKeepsTagMatchingAndEndOfInputChecks(String xml, boolean valid) throws IOException, InterruptedException {
        Assert.assertEquals(new ActionScript3Parser(new AbcIndexing()).checkBasicXmlOnly(xml), valid);
    }

    @Test(timeOut = 10000)
    public void testLargeFlatXmlLiteralPreservesAllElements() throws InterruptedException {
        StringBuilder xml = new StringBuilder("<root>");
        for (int i = 0; i < 40000; i++) {
            xml.append("<entry id=\"").append(i).append("\">value</entry>");
        }
        xml.append("</root>");
        Assert.assertEquals(render(xml.toString()), xml.toString());
    }
}
