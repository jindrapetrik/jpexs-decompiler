/*
 *  Copyright (C) 2010-2026 JPEXS
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.tags.SetBackgroundColorTag;
import com.jpexs.decompiler.flash.tags.ShowFrameTag;
import com.jpexs.decompiler.flash.types.RGB;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

public class SWFSaveTest {

    @DataProvider(name = "compression")
    public Object[][] compression() {
        return new Object[][]{{SWFCompression.NONE}, {SWFCompression.ZLIB}};
    }

    @Test(dataProvider = "compression")
    public void savesEditsWithoutChangingIdentity(SWFCompression compression) throws Exception {
        SWF fixture = new SWF();
        fixture.compression = compression;
        SetBackgroundColorTag background = new SetBackgroundColorTag(fixture);
        background.backgroundColor = new RGB(10, 20, 30);
        fixture.addTag(background);
        fixture.addTag(new ShowFrameTag(fixture));
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        fixture.saveTo(original);
        SWF swf = new SWF(new ByteArrayInputStream(original.toByteArray()), false);
        String originalHash = swf.getHashSha256();
        byte[] originalData = swf.originalUncompressedData.clone();

        SetBackgroundColorTag edited = (SetBackgroundColorTag) swf.getTags().get(0);
        edited.backgroundColor.red = 170;
        edited.setModified(true);
        swf.frameRate = 37;
        swf.setHeaderModified(true);
        ByteArrayOutputStream playerData = new ByteArrayOutputStream();
        swf.saveTo(playerData, swf.gfx, false, false);

        SWF played = new SWF(new ByteArrayInputStream(playerData.toByteArray()), false);
        assertEquals(((SetBackgroundColorTag) played.getTags().get(0)).backgroundColor.red, 170);
        assertEquals(played.frameRate, 37f);
        assertEquals(swf.getHashSha256(), originalHash);
        assertNotEquals(played.getHashSha256(), originalHash);
        assertEquals(swf.originalUncompressedData, originalData);
        assertTrue(swf.isModified());
        assertTrue(edited.isModified());

        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        swf.saveTo(saved);
        assertEquals(swf.getHashSha256(), played.getHashSha256());
        assertEquals(saved.toByteArray(), playerData.toByteArray());
    }
}
