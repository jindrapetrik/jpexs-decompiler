// SPDX-License-Identifier: LGPL-3.0-or-later
package com.jpexs.decompiler.flash.helpers.fontvar;

import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.check;
import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.round;

import java.awt.Font;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Reads TrueType variations and creates unhinted horizontal instances for SWF embedding. */
public final class VariableTrueType {

    private final Map<String, byte[]> tables = new TreeMap<>();
    private final List<Axis> axes = new ArrayList<>();
    private final Map<String, Map<String, Double>> presets = new LinkedHashMap<>();

    /** An fvar axis with its user-space range and default coordinate. */
    public static final class Axis {

        public final String tag;
        public final String name;
        public final double min;
        public final double value;
        public final double max;

        private Axis(String tag, String name, double min, double value, double max) {
            check(min <= value && value <= max && min < max);
            this.tag = tag;
            this.name = name;
            this.min = min;
            this.value = value;
            this.max = max;
        }
    }

    /** @return axes in the order used by variation tables */
    public List<Axis> getAxes() {
        return Collections.unmodifiableList(axes);
    }

    /** @return named instances mapped to their user-space coordinates */
    public Map<String, Map<String, Double>> getPresets() {
        return Collections.unmodifiableMap(presets);
    }

    private String name(int id, String fallback) {
        byte[] names = tables.get("name");
        VariationData in = new VariationData(names);
        in.skip(2);
        int count = in.word();
        int base = in.word();
        for (int i = 0; i < count; i++) {
            int platform = in.word();
            in.skip(2);
            int language = in.word();
            int key = in.word();
            int size = in.word();
            int start = in.word() + base;
            if (key == id && (platform == 3 || platform == 0) && size <= 1024) {
                check(start <= names.length - size);
                fallback = new String(names, start, size, StandardCharsets.UTF_16BE);
                if (language == 1033) {
                    break;
                }
            }
        }
        return fallback;
    }

    /**
     * Reads the table directory and the available design coordinates.
     * @param font Contents of a single variable TrueType font
     * @throws IllegalArgumentException for unsupported or invalid directory or axis data
     */
    public VariableTrueType(byte[] font) {
        VariationData dir = new VariationData(font);
        check(dir.integer() == 65536);
        int count = dir.word();
        check(count <= 256 && 12 + 16 * count <= font.length);
        dir.skip(6);
        int total = 0;
        for (int i = 0; i < count; i++) {
            String tag = new String(font, dir.pos, 4, StandardCharsets.ISO_8859_1);
            dir.skip(8);
            int start = dir.integer();
            int size = dir.integer();
            check(start >= 0 && size >= 0 && size <= font.length - start && size <= 67108864 - total);
            total += size;
            check(!tables.containsKey(tag));
            tables.put(tag, Arrays.copyOfRange(font, start, start + size));
        }
        check(tables.keySet().containsAll(Arrays.asList("fvar", "gvar", "glyf", "loca", "head", "hhea", "hmtx", "maxp", "name", "cmap")));
        check(!tables.containsKey("VARC"));
        byte[] data = tables.get("fvar");
        VariationData in = new VariationData(data);
        check(in.integer() == 65536);
        int start = in.word();
        in.skip(2);
        int n = in.word();
        int stride = in.word();
        int instances = in.word();
        int record = in.word();
        check(n > 0 && n <= 64 && stride >= 20 && record >= 4 + 4 * n && instances <= 1024);
        check(start >= 16 && start + n * stride + instances * record <= data.length);
        for (int i = 0; i < n; i++) {
            int offset = start + i * stride;
            String tag = new String(data, offset, 4, StandardCharsets.ISO_8859_1);
            for (Axis axis : axes) {
                check(!tag.equals(axis.tag));
            }
            in.pos = offset + 4;
            axes.add(new Axis(tag, name(in.ushort(offset + 18), tag), in.integer() / 65536.0,
                    in.integer() / 65536.0, in.integer() / 65536.0));
        }
        for (int j = 0; j < instances; j++) {
            in.pos = start + n * stride + j * record;
            String label = name(in.word(), Integer.toString(j + 1));
            in.skip(2);
            Map<String, Double> coords = new LinkedHashMap<>();
            for (Axis axis : axes) {
                coords.put(axis.tag, in.integer() / 65536.0);
            }
            presets.put(label, Collections.unmodifiableMap(coords));
        }
    }

    private double[] normalize(Map<String, Double> values) {
        double[] result = new double[axes.size()];
        VariationData map = null;
        if (tables.containsKey("avar")) {
            map = new VariationData(tables.get("avar"));
            check(map.integer() == 65536);
            map.skip(2);
            check(map.word() == axes.size());
        }
        for (int i = 0; i < axes.size(); i++) {
            Axis axis = axes.get(i);
            double value = values.getOrDefault(axis.tag, axis.value);
            check(value >= axis.min && value <= axis.max);
            double v = value == axis.value ? 0 : (value - axis.value)
                    / (value < axis.value ? axis.value - axis.min : axis.max - axis.value);
            if (map != null) {
                int count = map.word();
                double x = -1;
                double y = -1;
                double mapped = v;
                for (int j = 0; j < count; j++) {
                    double a = map.signed() / 16384.0;
                    double b = map.signed() / 16384.0;
                    if (x < v && v <= a) {
                        mapped = y + (v - x) * (b - y) / (a - x);
                    }
                    x = a;
                    y = b;
                }
                v = mapped;
            }
            result[i] = round(v * 16384) / 16384.0;
        }
        return result;
    }

    private int location(ByteBuffer loca, int id, boolean wide) {
        return wide ? loca.getInt(id * 4) : loca.getChar(id * 2) * 2;
    }

    /**
     * Associates the generated face with pair adjustments for SWF embedding.
     * @param font Static face created from the bytes returned by instantiate
     * @param values Axis coordinates used to generate that face
     * @return Face with horizontal pair adjustments
     */
    public InstancedFont withKerning(Font font, Map<String, Double> values) {
        return new InstancedFont(font, tables, normalize(values));
    }

    /**
     * Generates an unhinted static TrueType face for extracting glyph outlines.
     * @param values User-space coordinates by axis tag, omitting axes at their defaults
     * @return Font data suitable for Font.createFont
     * @throws IOException if interrupted or unable to encode a glyph
     * @throws IllegalArgumentException for invalid coordinates or unsupported variation data
     */
    public byte[] instantiate(Map<String, Double> values) throws IOException {
        double[] coordinates = normalize(values);
        Map<String, byte[]> result = new TreeMap<>();
        for (String tag : Arrays.asList("head", "hhea", "maxp", "OS/2", "name", "cmap", "post", "kern")) {
            if (tables.containsKey(tag)) {
                result.put(tag, tables.get(tag).clone());
            }
        }
        ByteBuffer head = ByteBuffer.wrap(result.get("head"));
        boolean wide = head.getShort(50) == 1;
        head.putInt(8, 0);
        head.putShort(50, (short) 1);
        head.putShort(16, (short) (head.getShort(16) & ~0x1c));
        ByteBuffer hhea = ByteBuffer.wrap(result.get("hhea"));
        int count = ByteBuffer.wrap(result.get("maxp")).getChar(4);
        int metrics = hhea.getChar(34);
        check(count > 0 && metrics > 0 && metrics <= count);
        hhea.putChar(34, (char) count);
        ByteBuffer original = ByteBuffer.wrap(tables.get("loca"));
        byte[] glyf = tables.get("glyf");
        GlyphVariations variations = new GlyphVariations(tables.get("gvar"), count, coordinates);
        GlyphVariations.Glyph[] glyphs = new GlyphVariations.Glyph[count];
        int start = location(original, 0, wide);
        for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException();
            }
            int end = location(original, i + 1, wide);
            glyphs[i] = variations.read(i, new VariationData(glyf, start, end));
            start = end;
        }
        ByteBuffer loca = ByteBuffer.allocate((count + 1) * 4);
        result.put("glyf", variations.encode(glyphs, loca));
        result.put("loca", loca.array());
        updateMetrics(result, glyphs, coordinates, metrics);
        if (result.containsKey("OS/2") && values.containsKey("wght")) {
            ByteBuffer.wrap(result.get("OS/2")).putShort(4, (short) Math.max(1, Math.min(1000, round(values.get("wght")))));
        }
        return assemble(result);
    }

    private void updateMetrics(Map<String, byte[]> result, GlyphVariations.Glyph[] glyphs, double[] coordinates, int metrics) {
        ByteBuffer head = ByteBuffer.wrap(result.get("head"));
        ByteBuffer hhea = ByteBuffer.wrap(result.get("hhea"));
        ByteBuffer base = ByteBuffer.wrap(tables.get("hmtx"));
        ByteBuffer widths = ByteBuffer.allocate(glyphs.length * 4);
        VariationData.Store store = null;
        int advanceMap = 0;
        int bearingMap = 0;
        if (tables.containsKey("HVAR")) {
            VariationData hvar = new VariationData(tables.get("HVAR"));
            store = new VariationData.Store(hvar, hvar.offset(0, 4), coordinates);
            advanceMap = hvar.offset(0, 8);
            bearingMap = hvar.offset(0, 12);
        }
        int[] box = {32767, 32767, -32768, -32768};
        int maxAdvance = 0;
        int left = 32767;
        int right = 32767;
        int extent = -32768;
        for (int i = 0; i < glyphs.length; i++) {
            GlyphVariations.Glyph glyph = glyphs[i];
            int n = glyph.size;
            int advance = base.getChar(Math.min(i, metrics - 1) * 4);
            int bearing = base.getShort(i < metrics ? i * 4 + 2 : 4 * metrics + 2 * (i - metrics));
            advance += store == null ? glyph.x[n + 1] - glyph.x[n] : round(store.mapped(advanceMap, i));
            bearing += bearingMap == 0 ? glyph.bounds[0] - glyph.oldMin - glyph.x[n] : round(store.mapped(bearingMap, i));
            advance = Math.max(0, Math.min(65535, advance));
            widths.putChar((char) advance);
            widths.putShort((short) bearing);
            maxAdvance = Math.max(maxAdvance, advance);
            if (n > 0) {
                int end = bearing + glyph.bounds[2] - glyph.bounds[0];
                left = Math.min(left, bearing);
                right = Math.min(right, advance - end);
                extent = Math.max(extent, end);
                for (int k = 0; k < 4; k++) {
                    box[k] = k < 2 ? Math.min(box[k], glyph.bounds[k]) : Math.max(box[k], glyph.bounds[k]);
                }
            }
        }
        result.put("hmtx", widths.array());
        hhea.putChar(10, (char) maxAdvance);
        if (box[0] <= box[2]) {
            hhea.putShort(12, (short) left);
            hhea.putShort(14, (short) right);
            hhea.putShort(16, (short) extent);
            for (int i = 0; i < 4; i++) {
                head.putShort(36 + i * 2, (short) box[i]);
            }
        }
        if (tables.containsKey("MVAR")) {
            VariationData mvar = new VariationData(tables.get("MVAR"));
            int stride = mvar.ushort(6);
            int count = mvar.ushort(8);
            VariationData.Store deltas = new VariationData.Store(mvar, mvar.ushort(10), coordinates);
            for (int i = 0; i < count; i++) {
                int at = 12 + i * stride;
                String tag = new String(mvar.data, at, 4, StandardCharsets.ISO_8859_1);
                int field = Arrays.asList("hasc", "hdsc", "hlgp", "hcla", "hcld").indexOf(tag);
                if (field >= 0 && result.containsKey("OS/2")) {
                    int adjustment = round(deltas.delta(mvar.ushort(at + 4), mvar.ushort(at + 6)));
                    ByteBuffer os = ByteBuffer.wrap(result.get("OS/2"));
                    int offset = 68 + field * 2;
                    if (field < 3 && hhea.getShort(4 + 2 * field) == os.getShort(offset)) {
                        hhea.putShort(4 + 2 * field, (short) (os.getShort(offset) + adjustment));
                    }
                    os.putShort(offset, (short) (os.getShort(offset) + adjustment));
                }
            }
        }
    }

    private static int sum(ByteBuffer buffer, int start, int end) {
        int value = 0;
        for (int i = start; i < end; i += 4) {
            value += buffer.getInt(i);
        }
        return value;
    }

    private static byte[] assemble(Map<String, byte[]> tables) {
        int n = tables.size();
        int size = 12 + n * 16;
        for (byte[] data : tables.values()) {
            size += (data.length + 3) & ~3;
        }
        ByteBuffer out = ByteBuffer.allocate(size);
        int range = Integer.highestOneBit(n);
        out.putInt(65536).putChar((char) n).putChar((char) (range * 16));
        out.putChar((char) Integer.numberOfTrailingZeros(range)).putChar((char) ((n - range) * 16));
        int at = 12 + n * 16;
        int head = 0;
        for (Map.Entry<String, byte[]> entry : tables.entrySet()) {
            byte[] data = entry.getValue();
            System.arraycopy(data, 0, out.array(), at, data.length);
            int end = (at + data.length + 3) & ~3;
            out.put(entry.getKey().getBytes(StandardCharsets.ISO_8859_1));
            out.putInt(sum(out, at, end)).putInt(at).putInt(data.length);
            if (entry.getKey().equals("head")) {
                head = at;
            }
            at = end;
        }
        out.putInt(head + 8, 0xb1b0afba - sum(out, 0, size));
        return out.array();
    }
}
