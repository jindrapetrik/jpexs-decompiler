// SPDX-License-Identifier: LGPL-3.0-or-later
package com.jpexs.decompiler.flash.helpers.fontvar;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Checked reads of big-endian OpenType data and common variation formats. */
final class VariationData {

    final byte[] data;
    int pos;
    private final int limit;

    VariationData(byte[] data) {
        this(data, 0, data.length);
    }

    VariationData(byte[] data, int start, int end) {
        check(start >= 0 && end >= start && end <= data.length);
        this.data = data;
        pos = start;
        limit = end;
    }

    static void check(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException("Invalid or unsupported variable TrueType data");
        }
    }

    int remaining() {
        return limit - pos;
    }

    int next() {
        check(pos >= 0 && pos < limit);
        return data[pos++] & 255;
    }

    int word() {
        return (next() << 8) | next();
    }

    int signed() {
        return (short) word();
    }

    int integer() {
        return (word() << 16) | word();
    }

    void skip(int count) {
        check(count >= 0 && count <= remaining());
        pos += count;
    }

    int ushort(int offset) {
        check(offset >= 0 && offset <= limit - 2);
        return ((data[offset] & 255) << 8) | (data[offset + 1] & 255);
    }

    int offset(int base, int field) {
        check(base >= 0 && field >= 0 && field <= limit - 4);
        int delta = ByteBuffer.wrap(data).getInt(field);
        check(delta >= 0 && delta <= limit - base);
        return base + delta;
    }

    double fraction(int offset) {
        return (short) ushort(offset) / 16384.0;
    }

    static int round(double value) {
        return (int) Math.floor(value + 0.5);
    }

    static double factor(double coordinate, double start, double peak, double end) {
        if (peak == 0 || coordinate == peak || start > peak || peak > end || (start < 0 && end > 0)) {
            return 1;
        }
        if (coordinate <= start || coordinate >= end) {
            return 0;
        }
        return coordinate < peak ? (coordinate - start) / (peak - start) : (end - coordinate) / (end - peak);
    }

    /** Evaluates an OpenType ItemVariationStore for HVAR, MVAR and GPOS. */
    static final class Store {

        private final VariationData table;
        private final int base;
        private final double[] scalars;
        private int budget = 16000000;

        Store(VariationData table, int base, double[] coordinates) {
            this.table = table;
            this.base = base;
            check(table.ushort(base) == 1);
            int regions = table.offset(base, base + 2);
            check(table.ushort(regions) == coordinates.length);
            scalars = new double[table.ushort(regions + 2)];
            int at = regions + 4;
            Arrays.fill(scalars, 1.0);
            for (int i = 0; i < scalars.length; i++) {
                for (double coordinate : coordinates) {
                    scalars[i] *= factor(coordinate, table.fraction(at), table.fraction(at + 2), table.fraction(at + 4));
                    at += 6;
                }
            }
        }

        double mapped(int map, int glyph) {
            if (map == 0) {
                return delta(0, glyph);
            }
            VariationData reader = new VariationData(table.data, map, table.limit);
            int format = reader.next();
            int entry = reader.next();
            int count = format == 0 ? reader.word() : reader.integer();
            check(format <= 1 && count > 0);
            int size = ((entry >> 4) & 3) + 1;
            int bits = (entry & 15) + 1;
            reader.skip(Math.min(glyph, count - 1) * size);
            int index = 0;
            for (int i = 0; i < size; i++) {
                index = (index << 8) | reader.next();
            }
            return delta(index >>> bits, index & ((1 << bits) - 1));
        }

        double positioningDelta(int outer, int inner) {
            // Some shipped fonts have dangling GPOS variation indices. Retain
            // the base kerning for that pair instead of rejecting the whole face.
            if (outer >= table.ushort(base + 6)) {
                return 0;
            }
            int block = table.offset(base, base + 8 + outer * 4);
            return inner < table.ushort(block) ? delta(outer, inner) : 0;
        }

        double delta(int outer, int inner) {
            if (outer == 65535 && inner == 65535) {
                return 0;
            }
            check(outer < table.ushort(base + 6));
            int block = table.offset(base, base + 8 + outer * 4);
            check(inner < table.ushort(block));
            int count = table.ushort(block + 4);
            int flags = table.ushort(block + 2);
            int wide = flags & 32767;
            boolean longs = (flags & 32768) != 0;
            budget -= count;
            check(wide <= count && budget >= 0);
            long row = block + 6L + count * 2 + (long) inner * (wide + count) * (longs ? 2 : 1);
            check(row <= table.limit);
            VariationData input = new VariationData(table.data, (int) row, table.limit);
            double result = 0;
            for (int i = 0; i < count; i++) {
                int index = table.ushort(block + 6 + i * 2);
                check(index < scalars.length);
                int amount = longs ? (i < wide ? input.integer() : input.signed())
                        : (i < wide ? input.signed() : (byte) input.next());
                result += amount * scalars[index];
            }
            return result;
        }
    }
}
