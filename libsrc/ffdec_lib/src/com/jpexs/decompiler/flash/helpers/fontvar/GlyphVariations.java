// SPDX-License-Identifier: LGPL-3.0-or-later
package com.jpexs.decompiler.flash.helpers.fontvar;

import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.check;
import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.round;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** OpenType gvar tuples, including sparse point interpolation and phantom points. */
final class GlyphVariations {

    private final byte[] data;
    private final double[] axes;
    private final int shared;
    private final int sharedCount;
    private final int[] offsets;
    private int budget = 64000000;

    GlyphVariations(byte[] data, int glyphs, double[] axes) {
        this.data = data;
        this.axes = axes;
        VariationData header = new VariationData(data);
        check(header.integer() == 65536 && header.word() == axes.length);
        sharedCount = header.word();
        shared = header.integer();
        check(shared >= 0 && shared <= data.length - sharedCount * axes.length * 2);
        check(header.word() == glyphs);
        boolean wide = (header.word() & 1) != 0;
        int base = header.integer();
        check(base >= 0 && base <= data.length);
        offsets = new int[glyphs + 1];
        for (int i = 0; i <= glyphs; i++) {
            int offset = wide ? header.integer() : header.word() * 2;
            check(offset >= 0 && offset <= data.length - base && (i == 0 || base + offset >= offsets[i - 1]));
            offsets[i] = base + offset;
        }
    }

    private double scalar(VariationData header, int flags) {
        int size = axes.length * 2;
        int peak;
        if ((flags & 0x8000) != 0) {
            peak = header.pos;
            header.skip(size);
        } else {
            int index = flags & 0xfff;
            check(index < sharedCount);
            peak = shared + size * index;
        }
        boolean intermediate = (flags & 0x4000) != 0;
        int start = header.pos;
        if (intermediate) {
            header.skip(2 * size);
        }
        double result = 1;
        for (int i = 0; i < axes.length; i++) {
            double p = header.fraction(peak + 2 * i);
            double v = axes[i];
            if (p == 0 || p == v) {
                continue;
            }
            if (intermediate) {
                result *= VariationData.factor(v, header.fraction(start + 2 * i), p, header.fraction(start + size + 2 * i));
            } else if (p * v <= 0 || Math.abs(v) > Math.abs(p)) {
                return 0;
            } else {
                result *= v / p;
            }
        }
        return result;
    }

    private static int[] points(VariationData reader, int total) {
        int count = reader.next();
        if (count == 0) {
            return null;
        }
        if ((count & 128) != 0) {
            count = ((count & 127) << 8) | reader.next();
        }
        check(count > 0 && count <= total);
        int[] list = new int[count];
        int point = 0;
        int n = 0;
        while (n < count) {
            int run = reader.next();
            int length = (run & 127) + 1;
            check(length <= count - n);
            for (int j = 0; j < length; j++) {
                point += run < 128 ? reader.next() : reader.word();
                check(point < total);
                list[n++] = point;
            }
        }
        return list;
    }

    private static double[] deltas(VariationData reader, int[] points, int[] original, int[] ends) {
        double[] values = new double[original.length];
        int count = points == null ? values.length : points.length;
        if (points != null) {
            Arrays.fill(values, Double.NaN);
        }
        int n = 0;
        while (n < count) {
            int run = reader.next();
            int length = (run & 63) + 1;
            check(length <= count - n);
            for (int j = 0; j < length; j++) {
                int value = run >= 128 ? 0 : run >= 64 ? reader.signed() : (byte) reader.next();
                values[points == null ? n : points[n]] = value;
                n++;
            }
        }
        if (points != null) {
            int first = 0;
            for (int last : ends) {
                interpolate(values, original, first, last);
                first = last + 1;
            }
            for (int i = 0; i < values.length; i++) {
                if (Double.isNaN(values[i])) {
                    values[i] = 0;
                }
            }
        }
        return values;
    }

    private static void interpolate(double[] d, int[] x, int first, int last) {
        int anchor = first;
        while (anchor <= last && Double.isNaN(d[anchor])) {
            anchor++;
        }
        if (anchor > last) {
            return;
        }
        int a = anchor;
        do {
            int b = a;
            do {
                b = b == last ? first : b + 1;
            } while (Double.isNaN(d[b]));
            int lo = x[a] < x[b] ? a : b;
            int hi = lo == a ? b : a;
            for (int i = a == last ? first : a + 1; i != b; i = i == last ? first : i + 1) {
                if (x[lo] == x[hi]) {
                    d[i] = d[lo] == d[hi] ? d[lo] : 0;
                } else if (x[i] <= x[lo]) {
                    d[i] = d[lo];
                } else if (x[i] >= x[hi]) {
                    d[i] = d[hi];
                } else {
                    d[i] = d[lo] + (d[hi] - d[lo]) * (x[i] - x[lo]) / (x[hi] - x[lo]);
                }
            }
            a = b;
        } while (a != anchor);
    }

    private void vary(int id, int[] x, int[] y, int[] ends) {
        int from = offsets[id];
        int to = offsets[id + 1];
        if (from == to) {
            return;
        }
        VariationData header = new VariationData(data, from, to);
        int flags = header.word();
        int block = from + header.word();
        VariationData payload = new VariationData(data, block, to);
        int[] common = (flags & 0x8000) == 0 ? null : points(payload, x.length);
        double[] dx = new double[x.length];
        double[] dy = new double[x.length];
        for (int i = 0; i < (flags & 4095); i++) {
            int length = header.word();
            int tuple = header.word();
            double scale = scalar(header, tuple);
            check(header.pos <= block);
            int start = payload.pos;
            payload.skip(length);
            if (scale == 0) {
                continue;
            }
            budget -= x.length;
            check(budget >= 0);
            VariationData input = new VariationData(data, start, payload.pos);
            int[] chosen = (tuple & 8192) != 0 ? points(input, x.length) : common;
            double[] tx = deltas(input, chosen, x, ends);
            double[] ty = deltas(input, chosen, y, ends);
            for (int j = 0; j < x.length; j++) {
                dx[j] += scale * tx[j];
                dy[j] += scale * ty[j];
            }
        }
        for (int i = 0; i < x.length; i++) {
            x[i] += round(dx[i]);
            y[i] += round(dy[i]);
        }
    }

    /** Decoded glyph. Composite coordinates are the placement of each component. */
    static final class Glyph {

        int[] x;
        int[] y;
        int[] ends = new int[0];
        int[] flags;
        int[] children;
        int[] arg1;
        int[] arg2;
        double[][] transforms;
        int[] bounds;
        int oldMin;
        int size;
        int state;

        Glyph(VariationData input) {
            if (input.remaining() == 0) {
                init(0);
                return;
            }
            int contours = input.signed();
            oldMin = input.signed();
            input.skip(6);
            if (contours < 0) {
                composite(input);
            } else if (contours == 0) {
                init(0);
            } else {
                ends = new int[contours];
                for (int i = 0; i < contours; i++) {
                    ends[i] = input.word();
                    check(i == 0 || ends[i] > ends[i - 1]);
                }
                init(ends[contours - 1] + 1);
                input.skip(input.word());
                for (int i = 0; i < size;) {
                    int flag = input.next();
                    int count = (flag & 8) == 0 ? 1 : input.next() + 1;
                    check(count <= size - i);
                    Arrays.fill(flags, i, i + count, flag);
                    i += count;
                }
                readCoordinates(input, x, 2, 16);
                readCoordinates(input, y, 4, 32);
            }
        }

        private void init(int n) {
            size = n;
            flags = new int[n];
            x = new int[n + 4];
            y = new int[n + 4];
        }

        private void readCoordinates(VariationData input, int[] coords, int small, int same) {
            int value = 0;
            for (int i = 0; i < size; i++) {
                boolean positive = (flags[i] & same) != 0;
                if ((flags[i] & small) != 0) {
                    value += positive ? input.next() : -input.next();
                } else if (!positive) {
                    value += input.signed();
                }
                coords[i] = value;
            }
        }

        private void composite(VariationData in) {
            int at = in.pos;
            int n = 0;
            int flag;
            do {
                flag = in.word();
                in.skip(2 + ((flag & 1) == 0 ? 2 : 4) + ((flag & 8) != 0 ? 2 : (flag & 64) != 0 ? 4 : (flag & 128) != 0 ? 8 : 0));
                n++;
                check(n <= 4096);
            } while ((flag & 32) != 0);
            in.pos = at;
            init(n);
            children = new int[n];
            arg1 = new int[n];
            arg2 = new int[n];
            transforms = new double[n][4];
            for (int i = 0; i < n; i++) {
                flag = in.word();
                flags[i] = flag;
                children[i] = in.word();
                boolean words = (flag & 1) != 0;
                if ((flag & 2) != 0) {
                    x[i] = words ? in.signed() : (byte) in.next();
                    y[i] = words ? in.signed() : (byte) in.next();
                } else {
                    arg1[i] = words ? in.word() : in.next();
                    arg2[i] = words ? in.word() : in.next();
                }
                double[] m = transforms[i];
                m[0] = 1;
                m[3] = 1;
                if ((flag & 8) != 0) {
                    m[0] = in.signed() / 16384.0;
                    m[3] = m[0];
                } else if ((flag & 64) != 0) {
                    m[0] = in.signed() / 16384.0;
                    m[3] = in.signed() / 16384.0;
                } else if ((flag & 128) != 0) {
                    for (int j = 0; j < 4; j++) {
                        m[j] = in.signed() / 16384.0;
                    }
                }
            }
        }

        private void write(DataOutputStream out) throws IOException {
            if (size == 0) {
                return;
            }
            out.writeShort(children == null ? ends.length : -1);
            for (int v : bounds) {
                check(v >= Short.MIN_VALUE && v <= Short.MAX_VALUE);
                out.writeShort(v);
            }
            if (children == null) {
                for (int end : ends) {
                    out.writeShort(end);
                }
                out.writeShort(0);
                for (int flag : flags) {
                    out.writeByte(flag & 65);
                }
                for (int i = 0; i < size; i++) {
                    out.writeShort(x[i] - (i == 0 ? 0 : x[i - 1]));
                }
                for (int i = 0; i < size; i++) {
                    out.writeShort(y[i] - (i == 0 ? 0 : y[i - 1]));
                }
            } else {
                for (int i = 0; i < size; i++) {
                    int flag = (flags[i] | 1) & ~256;
                    out.writeShort(flag);
                    out.writeShort(children[i]);
                    out.writeShort((flag & 2) != 0 ? x[i] : arg1[i]);
                    out.writeShort((flag & 2) != 0 ? y[i] : arg2[i]);
                    double[] m = transforms[i];
                    if ((flag & 8) != 0) {
                        out.writeShort(round(m[0] * 16384));
                    } else if ((flag & 64) != 0) {
                        out.writeShort(round(m[0] * 16384));
                        out.writeShort(round(m[3] * 16384));
                    } else if ((flag & 128) != 0) {
                        for (double v : m) {
                            out.writeShort(round(v * 16384));
                        }
                    }
                }
            }
            if ((out.size() & 1) != 0) {
                out.writeByte(0);
            }
        }

        private int[] px;
        private int[] py;

        private void resolve(Glyph[] glyphs, int depth, GlyphVariations variation) {
            if (state == 2) {
                return;
            }
            check(state == 0 && depth < 48);
            state = 1;
            int count = size;
            if (children == null) {
                px = x;
                py = y;
            } else {
                count = 0;
                for (int id : children) {
                    check(id < glyphs.length);
                    Glyph child = glyphs[id];
                    child.resolve(glyphs, depth + 1, variation);
                    count += child.children == null ? child.size : child.px.length;
                    check(count <= 65535);
                }
                variation.budget -= count;
                check(variation.budget >= 0);
                px = new int[count];
                py = new int[count];
                int at = 0;
                for (int i = 0; i < size; i++) {
                    Glyph child = glyphs[children[i]];
                    int n = child.children == null ? child.size : child.px.length;
                    double[] m = transforms[i];
                    for (int j = 0; j < n; j++) {
                        px[at + j] = round(m[0] * child.px[j] + m[2] * child.py[j]);
                        py[at + j] = round(m[1] * child.px[j] + m[3] * child.py[j]);
                    }
                    int dx = x[i];
                    int dy = y[i];
                    if ((flags[i] & 2) == 0) {
                        check(arg1[i] < at && arg2[i] < n);
                        dx = px[arg1[i]] - px[at + arg2[i]];
                        dy = py[arg1[i]] - py[at + arg2[i]];
                    } else if ((flags[i] & 2048) != 0) {
                        dx = round(m[0] * x[i] + m[2] * y[i]);
                        dy = round(m[1] * x[i] + m[3] * y[i]);
                    }
                    for (int j = 0; j < n; j++) {
                        px[at] += dx;
                        py[at] += dy;
                        at++;
                    }
                }
            }
            bounds = new int[4];
            if (count > 0) {
                bounds[0] = px[0];
                bounds[1] = py[0];
                bounds[2] = px[0];
                bounds[3] = py[0];
                for (int j = 1; j < count; j++) {
                    bounds[0] = Math.min(bounds[0], px[j]);
                    bounds[1] = Math.min(bounds[1], py[j]);
                    bounds[2] = Math.max(bounds[2], px[j]);
                    bounds[3] = Math.max(bounds[3], py[j]);
                }
            }
            state = 2;
        }
    }

    Glyph read(int id, VariationData input) {
        Glyph glyph = new Glyph(input);
        budget -= glyph.size * 4;
        check(budget >= 0);
        vary(id, glyph.x, glyph.y, glyph.ends);
        return glyph;
    }

    byte[] encode(Glyph[] glyphs, ByteBuffer loca) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        for (Glyph glyph : glyphs) {
            if (Thread.currentThread().isInterrupted()) {
                throw new java.io.InterruptedIOException();
            }
            glyph.resolve(glyphs, 0, this);
            loca.putInt(bytes.size());
            glyph.write(out);
        }
        loca.putInt(bytes.size());
        return bytes.toByteArray();
    }
}
