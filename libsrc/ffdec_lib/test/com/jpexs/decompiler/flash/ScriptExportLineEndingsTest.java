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

import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.configuration.ConfigurationItem;
import com.jpexs.decompiler.flash.configuration.enums.ScriptExportLineEndings;
import com.jpexs.decompiler.flash.helpers.StreamTextWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.testng.Assert;
import org.testng.annotations.Test;

public class ScriptExportLineEndingsTest {

    @Test
    public void testScriptLineEndings() throws IOException {
        ConfigurationItem<ScriptExportLineEndings> setting = Configuration.scriptExportLineEndings;
        ScriptExportLineEndings previous = setting.hasValue() ? setting.get() : null;
        try {
            setting.unset();
            Assert.assertEquals(setting.get(), ScriptExportLineEndings.auto);
            checkOutput(System.lineSeparator());
            setting.set(ScriptExportLineEndings.lf);
            checkOutput("\n");
            setting.set(ScriptExportLineEndings.crlf);
            checkOutput("\r\n");
        } finally {
            if (previous == null) {
                setting.unset();
            } else {
                setting.set(previous);
            }
        }
    }

    private void checkOutput(String separator) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (StreamTextWriter writer = new StreamTextWriter(Configuration.getScriptExportFormatting(), output)) {
            writer.append("a").newLine().append("b\r\nc\nd\re");
        }
        Assert.assertEquals(output.toString("UTF-8"), String.join(separator, "a", "b", "c", "d", "e"));
        Assert.assertEquals(Configuration.getCodeFormatting().newLineChars, "\r\n");
    }
}
