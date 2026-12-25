// SPDX-License-Identifier: LGPL-3.0-or-later
package com.jpexs.decompiler.flash.helpers.fontvar;

import static org.testng.Assert.assertEquals;

import java.nio.ByteBuffer;
import org.testng.annotations.Test;

/** Tiny synthetic TrueType fixtures, independent of installed system fonts. */
public class VariableTrueTypeTest {

    private static byte[] words(int... fields) {
        ByteBuffer buffer = ByteBuffer.allocate(fields.length * 2);
        for (int field : fields) {
            buffer.putShort((short) field);
        }
        return buffer.array();
    }

    private static byte[] tuple() {
        // Single axis, one glyph, embedded peak 1.0. Private point indices 0, 2, 4.
        // Deltas X: 10, 30, 40 (last is the right phantom point), Y: zero.
        return words(1, 0, 1, 0, 0, 0, 1, 0, 0, 24, 0, 10,
                1, 10, 10, 0xa000, 16384, 0x0302, 0x0002, 0x0202, 0x0a1e, 0x2882);
    }

    private static byte[] outline() {
        // Three on-curve points with x = 0, 50, 100 and y = 0, 100, 0.
        return words(1, 0, 0, 100, 100, 2, 0, 0x0101, 0x0100, 0, 0x3200,
                0x3200, 0, 0x64ff, 0x9c00);
    }

    @Test
    public void sparseTupleInterpolatesAndAdjustsAdvance() {
        GlyphVariations variation = new GlyphVariations(tuple(), 1, new double[]{0.5});
        GlyphVariations.Glyph glyph = variation.read(0, new VariationData(outline()));
        assertEquals(glyph.x, new int[]{5, 60, 115, 0, 20, 0, 0});
        assertEquals(glyph.y, new int[]{0, 100, 0, 0, 0, 0, 0});
    }

    @Test
    public void negativeCoordinateIgnoresPositivePeak() {
        GlyphVariations variation = new GlyphVariations(tuple(), 1, new double[]{-0.5});
        assertEquals(variation.read(0, new VariationData(outline())).x, new int[]{0, 50, 100, 0, 0, 0, 0});
    }

    @Test
    public void intermediateSupportAndRegionBoundaries() {
        assertEquals(VariationData.factor(0.25, 0, 0.5, 1), 0.5);
        assertEquals(VariationData.factor(0.75, 0, 0.5, 1), 0.5);
        assertEquals(VariationData.factor(0.5, 0, 0.5, 1), 1.0);
        assertEquals(VariationData.factor(1, 0, 0.5, 1), 0.0);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsOutOfRangePoint() {
        byte[] malformed = tuple();
        malformed[38] = 100;
        new GlyphVariations(malformed, 1, new double[]{1}).read(0, new VariationData(outline()));
    }

    @Test
    public void interpolatesItemStoreAndIgnoresDanglingPositioningIndex() {
        byte[] data = words(1, 0, 12, 1, 0, 22, 1, 1, 0, 16384, 16384, 1, 1, 1, 0, -40);
        VariationData.Store store = new VariationData.Store(new VariationData(data), 0, new double[]{0.5});
        assertEquals(store.mapped(0, 0), -20.0);
        assertEquals(store.positioningDelta(0, 1), 0.0);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsTruncatedTableDirectory() {
        new VariableTrueType(words(1, 0, 1, 0, 0, 0));
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsDecreasingGlyphOffsets() {
        byte[] data = tuple();
        data[21] = 5;
        data[23] = 4;
        new GlyphVariations(data, 1, new double[]{1});
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void rejectsInvalidRegionIndex() {
        byte[] data = words(1, 0, 12, 1, 0, 22, 1, 1, 0, 16384, 16384, 1, 1, 1, 1, -40);
        new VariationData.Store(new VariationData(data), 0, new double[]{0.5}).mapped(0, 0);
    }

    @Test
    public void mapsLastEntryToRemainingGlyphs() {
        // Two rows and a single one-byte map entry pointing to row one.
        byte[] data = words(1, 0, 12, 1, 0, 22, 1, 1, 0, 16384, 16384, 2, 1, 1, 0, 20, -40, 0, 1, 0x0100);
        VariationData.Store store = new VariationData.Store(new VariationData(data), 0, new double[]{0.5});
        assertEquals(store.mapped(0, 0), 10.0);
        assertEquals(store.mapped(34, 0), -20.0);
        assertEquals(store.mapped(34, 10), -20.0);
    }
}
