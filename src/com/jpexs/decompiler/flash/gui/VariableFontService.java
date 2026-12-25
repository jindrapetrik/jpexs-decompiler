// SPDX-License-Identifier: GPL-3.0-or-later
package com.jpexs.decompiler.flash.gui;

import com.jpexs.decompiler.flash.helpers.fontvar.VariableTrueType;
import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/** One source and a small preview cache per embedding dialog. */
final class VariableFontService {

    static final class Result {

        final VariableTrueType data;
        final Font font;
        final Map<String, Double> values;

        Result(VariableTrueType data, Font font, Map<String, Double> values) {
            this.data = data;
            this.font = font;
            this.values = values;
        }

        boolean isBold() {
            return values.getOrDefault("wght", font.isBold() ? 700.0 : 400.0) >= 700;
        }

        boolean isItalic() {
            return font.isItalic() || values.getOrDefault("ital", 0.0) >= 0.5 || values.getOrDefault("slnt", 0.0) != 0;
        }
    }

    static boolean isVariable(File file) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            if (input.length() < 12 || input.readInt() != 65536) {
                return false;
            }
            int count = input.readUnsignedShort();
            if (12L + 16L * count > input.length()) {
                return false;
            }
            boolean glyf = false;
            boolean fvar = false;
            boolean gvar = false;
            for (int i = 0; i < count; i++) {
                input.seek(12L + i * 16L);
                int tag = input.readInt();
                glyf |= tag == 0x676c7966;
                fvar |= tag == 0x66766172;
                gvar |= tag == 0x67766172;
            }
            return glyf && fvar && gvar;
        }
    }

    static final class Session {

        private final File source;
        private VariableTrueType data;
        private final Map<Map<String, Double>, Font> cache = new LinkedHashMap<Map<String, Double>, Font>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Map<String, Double>, Font> entry) {
                return size() > 6;
            }
        };

        Session(File file) {
            this.source = file;
        }

        Result render(Map<String, Double> values, boolean preview) throws IOException, FontFormatException {
            if (data == null) {
                if (source.length() > 67108864) {
                    throw new FontFormatException("TTF exceeds 64 MiB");
                }
                data = new VariableTrueType(Files.readAllBytes(source.toPath()));
            }
            if (values == null) {
                return new Result(data, null, null);
            }
            Font font = cache.get(values);
            if (font == null) {
                byte[] bytes = data.instantiate(values);
                font = Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(bytes));
                cache.put(new LinkedHashMap<>(values), font);
            }
            return new Result(data, preview ? font : data.withKerning(font, values), values);
        }
    }
}
