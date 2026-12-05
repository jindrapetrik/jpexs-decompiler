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
import com.jpexs.decompiler.flash.action.parser.script.ActionScript2SimpleParser;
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
        List<SimpleParseException> errors = new ArrayList<>();
        new ActionScript2SimpleParser(swf).parse(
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
    public void classWithoutClosingBraceIsReported() throws Exception {
        List<SimpleParseException> errors = parse("class Menu extends MovieClip\n{\n   var count:Number = 0;\n");
        assertEquals(errors.size(), 1);
        String message = errors.get(0).getMessage();
        assertTrue(message.startsWith("CURLY_CLOSE expected but EOF found"), message);
    }
}
