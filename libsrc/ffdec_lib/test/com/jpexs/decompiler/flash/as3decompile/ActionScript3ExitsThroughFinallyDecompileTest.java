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

import com.jpexs.decompiler.flash.ActionScript3DecompileTestBase;
import java.io.IOException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * A return, break, continue or throw which leaves a try through finally.
 *
 * @see testdata/as3_exits_through_finally/README.md
 */
public class ActionScript3ExitsThroughFinallyDecompileTest extends ActionScript3DecompileTestBase {

    @BeforeClass
    public void init() throws IOException, InterruptedException {
        addSwf("exits_through_finally", "testdata/as3_exits_through_finally/bin/as3_exits_through_finally.swf");
    }

    @Test
    public void testThrowFinally() {
        decompileMethod("exits_through_finally", "testThrowFinally", "try\r\n"
                + "{\r\n"
                + "throw new Error(\"a\");\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "trace(\"caught\");\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally\");\r\n"
                + "}\r\n"
                + "trace(\"after\");\r\n",
                false);
    }

    @Test
    public void testReturnCatchFinally() {
        decompileMethod("exits_through_finally", "testReturnCatchFinally", "try\r\n"
                + "{\r\n"
                + "trace(\"try\");\r\n"
                + "return 1;\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "return 2;\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally\");\r\n"
                + "}\r\n",
                false);
    }

    @Test
    public void testEmptyFinally() {
        decompileMethod("exits_through_finally", "testEmptyFinally", "trace(\"try\");\r\n"
                + "trace(\"after\");\r\n",
                false);
    }

    @Test
    public void testReturnFinallyInTry() {
        decompileMethod("exits_through_finally", "testReturnFinallyInTry", "try\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "return 1;\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally\");\r\n"
                + "}\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "trace(\"caught\");\r\n"
                + "}\r\n"
                + "return 2;\r\n",
                false);
    }

    @Test
    public void testReturnTwoFinally() {
        decompileMethod("exits_through_finally", "testReturnTwoFinally", "var i:int;\r\n"
                + "var a:int = 5;\r\n"
                + "if(a <= 3)\r\n"
                + "{\r\n"
                + "trace(\"else\");\r\n"
                + "trace(\"after\");\r\n"
                + "i = 0;\r\n"
                + "while(i < 2)\r\n"
                + "{\r\n"
                + "trace(i);\r\n"
                + "i++;\r\n"
                + "}\r\n"
                + "return 2;\r\n"
                + "}\r\n"
                + "try\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "return 1;\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally 1\");\r\n"
                + "}\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally 2\");\r\n"
                + "}\r\n",
                false);
    }

    @Test
    public void testContinueTwoFinally() {
        decompileMethod("exits_through_finally", "testContinueTwoFinally", "var i:int = 0;\r\n"
                + "i = 0;\r\n"
                + "for(; i < 3; i++)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "throw new Error(\"a\");\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "trace(\"inner\");\r\n"
                + "if(i == 1)\r\n"
                + "{\r\n"
                + "continue;\r\n"
                + "}\r\n"
                + "}\r\n"
                + "catch(e2:Error)\r\n"
                + "{\r\n"
                + "continue;\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "if(i > 1)\r\n"
                + "{\r\n"
                + "trace(\"finally 1\");\r\n"
                + "}\r\n"
                + "}\r\n"
                + "trace(\"after inner\");\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally 2\");\r\n"
                + "}\r\n"
                + "trace(\"after\");\r\n"
                + "}\r\n",
                false);
    }

    @Test
    public void testContinueInCatch() {
        decompileMethod("exits_through_finally", "testContinueInCatch", "var i:int = 0;\r\n"
                + "for(; i < 3; i++)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "throw new Error(\"a\");\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "continue;\r\n"
                + "}\r\n"
                + "catch(e2:Error)\r\n"
                + "{\r\n"
                + "trace(\"inner\");\r\n"
                + "}\r\n"
                + "finally\r\n"
                + "{\r\n"
                + "trace(\"finally\");\r\n"
                + "}\r\n"
                + "trace(e.message);\r\n"
                + "}\r\n"
                + "}\r\n",
                false);
    }

    @Test
    public void testBreakInCatch() {
        decompileMethod("exits_through_finally", "testBreakInCatch", "var i:int = 0;\r\n"
                + "while(i < 3)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "throw new Error(\"a\");\r\n"
                + "}\r\n"
                + "catch(e:Error)\r\n"
                + "{\r\n"
                + "try\r\n"
                + "{\r\n"
                + "break;\r\n"
                + "}\r\n"
                + "catch(e2:Error)\r\n"
                + "{\r\n"
                + "trace(\"inner\");\r\n"
                + "}\r\n"
                + "trace(e.message);\r\n"
                + "i++;\r\n"
                + "}\r\n"
                + "}\r\n",
                false);
    }
}
