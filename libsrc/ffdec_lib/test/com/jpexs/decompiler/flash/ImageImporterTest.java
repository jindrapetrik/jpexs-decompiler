package com.jpexs.decompiler.flash;

import com.jpexs.decompiler.flash.importers.ImageImporter;
import com.jpexs.decompiler.flash.tags.DefineBitsLossless2Tag;
import com.jpexs.decompiler.flash.tags.Tag;
import com.jpexs.decompiler.flash.tags.base.ImageTag;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.testng.Assert;
import org.testng.annotations.Test;

public class ImageImporterTest {

    @Test
    public void testBulkImportExtensionPriority() throws IOException {
        SWF swf = new SWF();
        DefineBitsLossless2Tag image = new DefineBitsLossless2Tag(swf);
        swf.addTag(image);
        Path dir = Files.createTempDirectory("images");
        Path png = dir.resolve(image.getCharacterId() + ".png");
        Path jpg = dir.resolve(image.getCharacterId() + ".JPG");
        try {
            byte[] preferred = {1};
            Files.write(png, preferred);
            Files.write(jpg, new byte[]{2});
            ImageImporter importer = new ImageImporter() {
                @Override
                public Tag importImage(ImageTag tag, byte[] data) {
                    Assert.assertEquals(data, preferred);
                    return tag;
                }
            };
            Assert.assertEquals(importer.bulkImport(dir.toFile(), swf, false), 1);
        } finally {
            Files.deleteIfExists(png);
            Files.deleteIfExists(jpg);
            Files.deleteIfExists(dir);
        }
    }
}
