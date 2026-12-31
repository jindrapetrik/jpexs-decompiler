/*
 *  Copyright (C) 2010-2026 JPEXS, All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation, either
 * version 3.0 of the License, or (at your option) any later version.
 */
package com.jpexs.decompiler.flash.simpleparser;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.action.parser.ActionParseException;
import com.jpexs.decompiler.flash.action.parser.script.ActionScript2Parser;
import com.jpexs.decompiler.flash.action.parser.script.ActionScript2SimpleParser;
import com.jpexs.decompiler.flash.types.BUTTONCONDACTION;
import com.jpexs.decompiler.flash.types.CLIPACTIONRECORD;
import com.jpexs.decompiler.flash.types.CLIPACTIONS;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import org.testng.annotations.Test;

/**
 * Tests for errors reported by the AS1/2 simple parser.
 */
public class ActionScript2SimpleParserTest {

    private List<SimpleParseException> parse(String source) throws Exception {
        SWF swf = new SWF();
        swf.version = 10;
        return parse(source, new ActionScript2SimpleParser(swf));
    }

    private List<SimpleParseException> parse(String source, ActionScript2SimpleParser parser) throws Exception {
        List<SimpleParseException> errors = new ArrayList<>();
        parser.parse(
                source,
                new HashMap<>(),
                new HashMap<>(),
                errors,
                new ArrayList<>(),
                new HashMap<>(),
                new HashMap<>(),
                null,
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                null,
                new ArrayList<>()
        );
        return errors;
    }

    @Test
    public void classWithClosingBraceHasNoErrors() throws Exception {
        List<SimpleParseException> errors = parse("class Menu extends MovieClip\n{\n   var count:Number = 0;\n}\n");
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    public void codeAfterClassIsParsed() throws Exception {
        List<SimpleParseException> errors = parse("class Menu\n{\n}\nvar x = 1;\n");
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    public void multipleVariablesInOneVarAreParsed() throws Exception {
        List<SimpleParseException> errors = parse("var x = 1, y:Number, z = x;\nfor (var i = 0, j = 5; i < j; i++) {\n}\n");
        assertTrue(errors.isEmpty(), errors.toString());
        assertTrue(!parse("var x = 1, ;\n").isEmpty());
    }

    @Test
    public void classWithoutClosingBraceIsReported() throws Exception {
        List<SimpleParseException> errors = parse("class Menu extends MovieClip\n{\n   var count:Number = 0;\n");
        assertEquals(errors.size(), 1);
        String message = errors.get(0).getMessage();
        assertTrue(message.startsWith("CURLY_CLOSE expected but EOF found"), message);
    }

    @Test
    public void eventHeadersRoundTrip() throws Exception {
        SWF swf = new SWF();
        swf.version = 8;
        CLIPACTIONS parent = new CLIPACTIONS();
        CLIPACTIONRECORD record = new CLIPACTIONRECORD(swf, null);
        parent.clipActionRecords.add(record);
        record.setParentClipActions(parent);
        ActionScript2Parser compiler = new ActionScript2Parser(swf, record);
        for (String event : new String[]{"load", "unload", "enterFrame", "mouseMove", "mouseUp", "mouseDown",
            "keyUp", "keyDown", "data", "initialize", "construct"}) {
            String header = "onClipEvent(" + event + ")";
            String source = header + "{trace(1);}";
            assertTrue(parse(source).isEmpty(), header);
            compiler.actionsFromString(source, swf.getCharset());
            assertEquals(record.getHeader(), header);
            assertEquals(parent.allEventFlags.getHeader(0, false), header);
        }
        BUTTONCONDACTION button = new BUTTONCONDACTION(swf, null);
        for (String event : new String[]{"press", "release", "releaseOutside", "rollOver", "rollOut",
            "dragOver", "dragOut", "keyPress \"<Enter>\"", "release,press"}) {
            String header = "on(" + event + ")";
            String source = header + "{}";
            assertTrue(parse(source).isEmpty(), header);
            compiler.actionsFromString(source, swf.getCharset());
            assertEquals(record.getHeader(), header);
            new ActionScript2Parser(swf, button).actionsFromString(source, swf.getCharset());
            assertEquals(button.toString(), "BUTTONCONDACTION " + header.replace("release,press", "press, release"));
        }
        button.condIdleToOverDown = true;
        button.condOverDownToIdle = true;
        new ActionScript2Parser(swf, button).actionsFromString("on(dragOver,dragOut){}", swf.getCharset());
        assertTrue(button.condIdleToOverDown && button.condOverDownToIdle);
        assertTrue(!button.condOutDownToOverDown && !button.condOverDownToOutDown);
    }

    @Test
    public void invalidEventHeadersAreRejected() throws Exception {
        SWF swf = new SWF();
        swf.version = 8;
        ActionScript2Parser compiler = new ActionScript2Parser(swf, new CLIPACTIONRECORD());
        for (String header : new String[]{"on(load)", "on(initialize)", "on(construct)", "onClipEvent(press)",
            "onClipEvent(keyPress \"a\")", "onClipEvent(load,data)", "on(press,)", "on()", "onClipEvent()",
            "on(keyPress 1)", "on(keyPress \"a\",keyPress \"b\")"}) {
            String source = header + "{}";
            assertTrue(!parse(source).isEmpty(), header);
            try {
                compiler.actionsFromString(source, swf.getCharset());
                org.testng.Assert.fail(header);
            } catch (ActionParseException expected) {
                // Invalid headers must fail before modifying the record.
            }
        }
    }

    @Test
    public void flash5ClipAndButtonSyntax() throws Exception {
        SWF swf = new SWF();
        swf.version = 5;
        CLIPACTIONRECORD record = new CLIPACTIONRECORD();
        String source = "onClipEvent(mouseDown){trace(1);}";
        new ActionScript2Parser(swf, record).actionsFromString(source, swf.getCharset());
        assertEquals(record.getHeader(), "onClipEvent(mouseDown)");
        assertTrue(parse(source, new ActionScript2SimpleParser(swf, record)).isEmpty());
        ActionScript2SimpleParser buttonParser = new ActionScript2SimpleParser(swf, new BUTTONCONDACTION());
        assertTrue(!parse(source, buttonParser).isEmpty());
        assertTrue(parse("on(release){}", buttonParser).isEmpty());
    }

    @Test
    public void editingBodyPreservesAdditionalSwfTriggers() throws Exception {
        SWF swf = new SWF();
        swf.version = 8;
        CLIPACTIONRECORD record = new CLIPACTIONRECORD();
        record.eventFlags.clipEventLoad = true;
        record.eventFlags.clipEventMouseDown = true;
        record.eventFlags.clipEventPress = true;
        ActionScript2Parser parser = new ActionScript2Parser(swf, record);
        parser.actionsFromString(record.getHeader() + "{trace(1);}", swf.getCharset());
        assertTrue(record.eventFlags.clipEventLoad && record.eventFlags.clipEventMouseDown && record.eventFlags.clipEventPress);
        parser.actionsFromString("onClipEvent(data){}", swf.getCharset());
        assertTrue(record.eventFlags.clipEventData && !record.eventFlags.clipEventLoad && !record.eventFlags.clipEventPress);
    }

    @Test(expectedExceptions = ActionParseException.class)
    public void buttonRejectsClipEvent() throws Exception {
        SWF swf = new SWF();
        new ActionScript2Parser(swf, new BUTTONCONDACTION()).actionsFromString("onClipEvent(load){}", swf.getCharset());
    }
}
