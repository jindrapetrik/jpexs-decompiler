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
package com.jpexs.decompiler.flash.flexsdk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.testng.Assert;
import org.testng.annotations.Test;

public class MxmlcRunnerTest {

    @Test
    public void testMxmlcPathUsesPlatformExecutableName() throws IOException {
        Path sdk = Files.createTempDirectory("mxmlc-sdk-");
        Path bin = Files.createDirectories(sdk.resolve("bin"));
        Path unixExecutable = Files.createFile(bin.resolve("mxmlc"));
        Path windowsExecutable = Files.createFile(bin.resolve("mxmlc.exe"));
        Path windowsBatch = Files.createFile(bin.resolve("mxmlc.bat"));
        String originalOsName = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Linux");
            Assert.assertEquals(MxmlcRunner.getMxmlcPath(sdk.toString()), unixExecutable.toString());

            System.setProperty("os.name", "Windows 11");
            Assert.assertEquals(MxmlcRunner.getMxmlcPath(sdk.toString()), windowsExecutable.toString());
            Files.delete(windowsExecutable);
            Assert.assertEquals(MxmlcRunner.getMxmlcPath(sdk.toString()), windowsBatch.toString());
            Files.delete(windowsBatch);
            Files.delete(unixExecutable);
            Assert.assertNull(MxmlcRunner.getMxmlcPath(sdk.toString()));
        } finally {
            System.setProperty("os.name", originalOsName);
            Files.deleteIfExists(windowsExecutable);
            Files.deleteIfExists(windowsBatch);
            Files.deleteIfExists(unixExecutable);
            Files.deleteIfExists(bin);
            Files.deleteIfExists(sdk);
        }
    }
}
