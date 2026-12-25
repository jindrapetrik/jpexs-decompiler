// SPDX-License-Identifier: LGPL-3.0-or-later
package com.jpexs.decompiler.flash.helpers.fontvar;

import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.check;
import static com.jpexs.decompiler.flash.helpers.fontvar.VariationData.round;

import com.jpexs.decompiler.flash.helpers.FontHelper.KerningPair;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** A static face with its own pair metrics, independent of system font names. */
public final class InstancedFont extends Font {

    private final Map<Character, List<KerningPair>> pairs = new HashMap<>();
    private final int units;

    InstancedFont(Font face, Map<String, byte[]> tables, double[] coordinates) {
        super(face.deriveFont(1024f));
        units = new VariationData(tables.get("head")).ushort(18);
        check(units > 0);
        if (!tables.containsKey("GPOS") && !tables.containsKey("kern")) {
            return;
        }
        Map<Integer, List<Character>> codes = new HashMap<>();
        FontRenderContext context = new FontRenderContext(null, true, false);
        for (int i = 0; i < 65535; i++) {
            char c = (char) i;
            if (!Character.isSurrogate(c) && face.canDisplay(c)) {
                int glyph = face.createGlyphVector(context, new char[]{c}).getGlyphCode(0);
                if (glyph != 0) {
                    codes.computeIfAbsent(glyph, k -> new ArrayList<>()).add(c);
                }
            }
        }
        Reader reader = new Reader(codes, tables, coordinates);
        int count = 0;
        for (Map.Entry<Integer, Integer> entry : reader.amounts.entrySet()) {
            int left = entry.getKey() >>> 16;
            int right = entry.getKey() & 65535;
            for (char a : codes.get(left)) {
                for (char b : codes.get(right)) {
                    check(++count <= 500000);
                    KerningPair pair = new KerningPair(a, b, entry.getValue());
                    pairs.computeIfAbsent(a, k -> new ArrayList<>()).add(pair);
                    if (a != b) {
                        pairs.computeIfAbsent(b, k -> new ArrayList<>()).add(pair);
                    }
                }
            }
        }
    }

    /**
     * Returns scaled horizontal kerning for an embedded character.
     * @param ch Character added or replaced
     * @param size Units per em in the target font tag
     * @return Pairs involving the character with a nonzero adjustment
     */
    public List<KerningPair> pairsFor(char ch, int size) {
        List<KerningPair> result = new ArrayList<>();
        for (KerningPair pair : pairs.getOrDefault(ch, Collections.emptyList())) {
            int adjustment = round(pair.kerning * ((double) size / units));
            if (adjustment != 0) {
                result.add(new KerningPair(pair.char1, pair.char2, Math.max(-32768, Math.min(32767, adjustment))));
            }
        }
        return result;
    }

    /** Only horizontal pair advances are representable by a SWF kerning record. */
    private static final class Reader {

        private final Map<Integer, List<Character>> codes;
        private final Map<Integer, Integer> amounts = new HashMap<>();
        private VariationData gpos;
        private VariationData.Store store;
        private int budget = 8000000;

        Reader(Map<Integer, List<Character>> codes, Map<String, byte[]> tables, double[] coordinates) {
            this.codes = codes;
            if (tables.containsKey("GPOS")) {
                gpos = new VariationData(tables.get("GPOS"));
                if (tables.containsKey("GDEF")) {
                    VariationData def = new VariationData(tables.get("GDEF"));
                    if (def.integer() >= 0x10003 && def.offset(0, 14) != 0) {
                        store = new VariationData.Store(def, def.offset(0, 14), coordinates);
                    }
                }
                lookups();
            }
            if (amounts.isEmpty() && tables.containsKey("kern")) {
                VariationData table = new VariationData(tables.get("kern"));
                if (table.word() == 0) {
                    int n = table.word();
                    for (int i = 0; i < n; i++) {
                        int start = table.pos;
                        table.skip(2);
                        int length = table.word();
                        int flags = table.word();
                        if ((flags & 0xff07) == 1) {
                            int count = table.word();
                            table.skip(6);
                            for (int j = 0; j < count; j++) {
                                int left = table.word();
                                int right = table.word();
                                int amount = table.signed();
                                if (codes.containsKey(left) && codes.containsKey(right)) {
                                    add(left, right, amount);
                                }
                            }
                        }
                        check(length >= 6 && start + length >= table.pos);
                        table.pos = start + length;
                    }
                }
            }
        }

        private void add(int left, int right, int value) {
            check(--budget >= 0 && amounts.size() < 500000);
            if (value != 0) {
                amounts.merge((left << 16) | right, value, Integer::sum);
            }
        }

        private int u(int offset) {
            return gpos.ushort(offset);
        }

        private void lookups() {
            int features = u(6);
            int list = u(8);
            if (features == 0 || list == 0) {
                return;
            }
            TreeSet<Integer> indices = new TreeSet<>();
            for (int i = 0; i < u(features); i++) {
                int rec = features + 2 + i * 6;
                if (u(rec) == 0x6b65 && u(rec + 2) == 0x726e) {
                    int feature = features + u(rec + 4);
                    for (int j = 0; j < u(feature + 2); j++) {
                        check(--budget >= 0);
                        indices.add(u(feature + 4 + j * 2));
                    }
                }
            }
            for (int i : indices) {
                check(i < u(list));
                int lookup = list + u(list + 2 + i * 2);
                int type = u(lookup);
                if (type != 2 && type != 9) {
                    continue;
                }
                for (int j = 0; j < u(lookup + 4); j++) {
                    int sub = lookup + u(lookup + 6 + j * 2);
                    if (type == 9) {
                        if (u(sub + 2) != 2) {
                            continue;
                        }
                        sub = gpos.offset(sub, sub + 4);
                    }
                    readPairs(sub);
                }
            }
        }

        private int classify(int at, int glyph) {
            if (u(at) == 1) {
                int index = glyph - u(at + 2);
                return index < 0 || index >= u(at + 4) ? 0 : u(at + 6 + 2 * index);
            }
            check(u(at) == 2);
            int lo = 0;
            int hi = u(at + 2);
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                int range = at + 4 + 6 * mid;
                if (glyph < u(range)) {
                    hi = mid;
                } else if (glyph > u(range + 2)) {
                    lo = mid + 1;
                } else {
                    return u(range + 4);
                }
            }
            return 0;
        }

        private int advance(int base, int pos, int format) {
            int value = (format & 4) == 0 ? 0 : (short) u(pos + 2 * Integer.bitCount(format & 3));
            if ((format & 64) != 0 && store != null) {
                int offset = u(pos + 2 * Integer.bitCount(format & 63));
                int device = base + offset;
                if (offset != 0 && u(device + 4) == 0x8000) {
                    value += round(store.positioningDelta(u(device), u(device + 2)));
                }
            }
            return value;
        }

        private void readPairs(int sub) {
            int kind = u(sub);
            int coverage = sub + u(sub + 2);
            int format = u(sub + 4);
            int stride = 2 * (Integer.bitCount(format) + Integer.bitCount(u(sub + 6)));
            if ((format & 68) == 0 || (kind != 1 && kind != 2)) {
                return;
            }
            Map<Integer, List<Integer>> groups = new HashMap<>();
            if (kind == 2) {
                budget -= codes.size();
                check(budget >= 0);
                for (int id : codes.keySet()) {
                    int group = classify(sub + u(sub + 10), id);
                    groups.computeIfAbsent(group, k -> new ArrayList<>()).add(id);
                }
            }
            int mode = u(coverage);
            check(mode == 1 || mode == 2);
            for (int i = 0; i < u(coverage + 2); i++) {
                int at = coverage + 4 + i * (mode == 1 ? 2 : 6);
                int first = u(at);
                int last = mode == 1 ? first : u(at + 2);
                int index = mode == 1 ? i : u(at + 4);
                for (int left = first; left <= last; left++, index++) {
                    check(--budget >= 0);
                    if (!codes.containsKey(left)) {
                        continue;
                    }
                    if (kind == 1) {
                        check(index < u(sub + 8));
                        int set = sub + u(sub + 10 + 2 * index);
                        for (int j = 0; j < u(set); j++) {
                            check(--budget >= 0);
                            int pos = set + 2 + j * (stride + 2);
                            int right = u(pos);
                            if (codes.containsKey(right)) {
                                add(left, right, advance(set, pos + 2, format));
                            }
                        }
                    } else {
                        int row = classify(sub + u(sub + 8), left);
                        int columns = u(sub + 14);
                        check(row < u(sub + 12));
                        long start = sub + 16L + (long) row * columns * stride;
                        check(start + columns * stride <= gpos.data.length);
                        for (int j = 0; j < columns; j++) {
                            check(--budget >= 0);
                            int value = advance(sub, (int) start + stride * j, format);
                            if (value != 0) {
                                for (int right : groups.getOrDefault(j, Collections.emptyList())) {
                                    add(left, right, value);
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
