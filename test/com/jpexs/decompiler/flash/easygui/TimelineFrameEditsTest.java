/*
 *  Copyright (C) 2026 JPEXS
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  any later version.
 */
package com.jpexs.decompiler.flash.easygui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import com.jpexs.decompiler.flash.SWF;
import com.jpexs.decompiler.flash.configuration.Configuration;
import com.jpexs.decompiler.flash.easygui.TimelineFrameEdits.KeyEdit;
import com.jpexs.decompiler.flash.gui.AppStrings;
import com.jpexs.decompiler.flash.gui.MainFrame;
import com.jpexs.decompiler.flash.gui.TweenCreation;
import com.jpexs.decompiler.flash.tags.DefineButton2Tag;
import com.jpexs.decompiler.flash.tags.DefineShapeTag;
import com.jpexs.decompiler.flash.tags.DefineSpriteTag;
import com.jpexs.decompiler.flash.tags.FrameLabelTag;
import com.jpexs.decompiler.flash.tags.PlaceObject2Tag;
import com.jpexs.decompiler.flash.tags.RemoveObject2Tag;
import com.jpexs.decompiler.flash.tags.ShowFrameTag;
import com.jpexs.decompiler.flash.tags.base.ButtonTag;
import com.jpexs.decompiler.flash.timeline.DepthState;
import com.jpexs.decompiler.flash.timeline.Timelined;
import com.jpexs.decompiler.flash.timeline.TweenRange;
import com.jpexs.decompiler.flash.types.BUTTONRECORD;
import com.jpexs.decompiler.flash.types.MATRIX;
import com.jpexs.decompiler.flash.xfl.XFLConverter;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.testng.annotations.Test;

public class TimelineFrameEditsTest {

    @Test
    public void removingAnAppendedKeyShortensTheTimeline() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);

        TimelineFrameEdits append = new TimelineFrameEdits(swf.getTimeline());
        append.editKeyframes(cells(1), KeyEdit.INSERT);
        append.apply();
        assertTrue(swf.getTimeline().getDepthState(1, 1).key);

        TimelineFrameEdits remove = new TimelineFrameEdits(swf.getTimeline());
        remove.removeFrames(cells(1));
        remove.apply();
        assertEquals(swf.getTimeline().getFrameCount(), 1);
        assertEquals(swf.getTimeline().getDepthState(0, 1).characterId, character);
        assertEquals(reopen(swf).getTimeline().getFrameCount(), 1);
    }

    @Test
    public void removingALastLayerKeyKeepsTheSharedFrameWithoutAnExtraLayerKey() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        place(swf, 2, character, 0, false);
        endFrame(swf);
        place(swf, 1, character, 100, true);
        endFrame(swf);

        TimelineFrameEdits remove = new TimelineFrameEdits(swf.getTimeline());
        remove.removeFrames(cells(1));
        remove.apply();
        assertEquals(swf.getTimeline().getFrameCount(), 2);
        assertEquals(swf.getTimeline().getDepthState(1, 2).characterId, character);
        assertNull(swf.getTimeline().getDepthState(1, 1));

        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
            body.setTimeline(swf.getTimeline());
            body.frameSelect(1, 1, false);
            JPopupMenu menu = body.createFrameMenu(new Point(1, 1));
            assertFalse(menu.getComponent(1).isEnabled(), "No layer frame remains to remove");
            assertFalse(menu.getComponent(5).isEnabled(), "The layer termination is not an editable key");
        });
    }

    @Test
    public void removingTheLastKeyPreservesATrailingFrameLabel() {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);
        FrameLabelTag label = new FrameLabelTag(swf);
        swf.addTag(label);
        place(swf, 1, character, 100, true);
        endFrame(swf);

        TimelineFrameEdits remove = new TimelineFrameEdits(swf.getTimeline());
        remove.removeFrames(cells(1));
        remove.apply();
        assertEquals(swf.getTimeline().getFrameCount(), 2);
        assertTrue(swf.getTimeline().getFrame(1).labels.contains(label.name));
        assertNull(swf.getTimeline().getDepthState(1, 1));
    }

    @Test
    public void removingReplacementKeyPreservesBlankFramesAndImplicitFrameLabel() {
        SWF swf = new SWF();
        int first = shape(swf);
        int replacement = shape(swf);
        place(swf, 1, first, 0, false);
        endFrame(swf);
        place(swf, 1, replacement, 100, true);
        endFrame(swf);
        remove(swf, 1);
        endFrame(swf);
        swf.addTag(new FrameLabelTag(swf));

        TimelineFrameEdits edits = new TimelineFrameEdits(swf.getTimeline());
        edits.removeFrames(new HashSet<>(Arrays.asList(new Point(1, 1), new Point(4, 1))));
        edits.apply();

        assertEquals(swf.getFrameCount(), 4);
        assertEquals(swf.getTimeline().getDepthState(0, 1).characterId, first);
        for (int frame = 1; frame < 4; frame++) {
            assertNull(swf.getTimeline().getDepthState(frame, 1));
        }
        assertEquals(swf.getTimeline().getFrame(3).labels.size(), 1);
    }

    @Test
    public void extendingPastTimelineHoldsEachLayerUntilItsSelectedEnd() {
        SWF swf = new SWF();
        int first = shape(swf);
        int second = shape(swf);
        for (int frame = 1; frame < 66; frame++) {
            endFrame(swf);
        }
        place(swf, 1, second, 0, false);
        place(swf, 2, second, 0, false);
        place(swf, 3, first, 50, false);
        endFrame(swf);
        remove(swf, 3);
        endFrame(swf);

        TimelineFrameEdits edits = new TimelineFrameEdits(swf.getTimeline());
        edits.insertFrames(new HashSet<>(Arrays.asList(new Point(79, 3), new Point(74, 2))));
        edits.apply();

        assertEquals(swf.getFrameCount(), 80);
        assertTrue(swf.getTimeline().getDepthState(65, 3).key);
        for (int frame = 66; frame < 80; frame++) {
            DepthState held = swf.getTimeline().getDepthState(frame, 3);
            assertEquals(held.characterId, first);
            assertEquals(held.matrix.translateX, 50);
            assertFalse(held.key);
        }
        assertEquals(swf.getTimeline().getDepthState(66, 1).characterId, second);
        assertNull(swf.getTimeline().getDepthState(67, 1));
        assertEquals(swf.getTimeline().getDepthState(74, 2).characterId, second);
        assertNull(swf.getTimeline().getDepthState(75, 2));
    }

    @Test
    public void keyPlacementUsesTheCompleteStateAfterAMove() {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);
        place(swf, 1, -1, 100, true);
        endFrame(swf);
        endFrame(swf);
        remove(swf, 1);
        endFrame(swf);
        endFrame(swf);

        DepthState moved = swf.getTimeline().getDepthState(2, 1);
        TimelineFrameEdits edits = new TimelineFrameEdits(swf.getTimeline());
        edits.addToFrame(2, TimelineFrameEdits.makePlacement(swf, moved, 1, true));
        edits.addToFrame(4, TimelineFrameEdits.makePlacement(swf, moved, 1, false));
        edits.apply();

        for (int frame : new int[]{2, 4}) {
            DepthState key = swf.getTimeline().getDepthState(frame, 1);
            assertTrue(key.key);
            assertEquals(key.characterId, character);
            assertEquals(key.matrix.translateX, 100);
        }
        assertNull(swf.getTimeline().getDepthState(3, 1));
    }

    @Test
    public void blankKeyClearsItsSpanAndClearKeyRestoresThePreviousContent() throws Exception {
        SWF swf = new SWF();
        int first = shape(swf);
        int next = shape(swf);
        place(swf, 1, first, 0, false);
        place(swf, 2, first, 0, false);
        endFrame(swf);
        place(swf, 1, -1, 100, true);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, next, 200, true);
        endFrame(swf);

        TimelineFrameEdits blank = new TimelineFrameEdits(swf.getTimeline());
        blank.editKeyframes(cells(1), KeyEdit.INSERT_BLANK);
        blank.apply();
        assertEquals(swf.getTimeline().getDepthState(0, 1).characterId, first);
        assertNull(swf.getTimeline().getDepthState(1, 1));
        assertNull(swf.getTimeline().getDepthState(2, 1));
        assertEquals(swf.getTimeline().getDepthState(3, 1).characterId, next);
        assertEquals(swf.getTimeline().getDepthState(2, 2).characterId, first);
        SWF reopened = reopen(swf);
        assertNull(reopened.getTimeline().getDepthState(1, 1));
        assertEquals(reopened.getTimeline().getDepthState(3, 1).characterId, next);

        TimelineFrameEdits clear = new TimelineFrameEdits(swf.getTimeline(), blank.getBlankFrames());
        clear.editKeyframes(cells(1), KeyEdit.CLEAR);
        clear.apply();
        assertEquals(swf.getTimeline().getDepthState(2, 1).characterId, first);
        assertEquals(swf.getTimeline().getDepthState(2, 1).matrix.translateX, 0);
        assertFalse(swf.getTimeline().getDepthState(1, 1).key);
        assertEquals(swf.getTimeline().getDepthState(3, 1).characterId, next);
        assertFalse(clear.getBlankFrames().hasKey(1, 1));
    }

    @Test
    public void clearingFramesPreservesTheUnselectedFramesAndFrameCount() throws Exception {
        SWF swf = new SWF();
        int original = shape(swf);
        int next = shape(swf);
        place(swf, 1, original, 0, false);
        place(swf, 2, original, 0, false);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, -1, 75, true);
        FrameLabelTag label = new FrameLabelTag(swf);
        label.name = "kept";
        swf.addTag(label);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, next, 120, true);
        endFrame(swf);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(cells(1, 2, 4), KeyEdit.CLEAR_FRAMES);
        edit.apply();

        SWF saved = reopen(swf);
        assertEquals(saved.getTimeline().getFrameCount(), 6);
        assertEquals(saved.getTimeline().getDepthState(0, 1).characterId, original);
        assertNull(saved.getTimeline().getDepthState(1, 1));
        assertNull(saved.getTimeline().getDepthState(2, 1));
        assertEquals(saved.getTimeline().getDepthState(3, 1).characterId, original);
        assertEquals(saved.getTimeline().getDepthState(3, 1).matrix.translateX, 75);
        assertNull(saved.getTimeline().getDepthState(4, 1));
        assertEquals(saved.getTimeline().getDepthState(5, 1).characterId, next);
        assertEquals(saved.getTimeline().getDepthState(5, 1).matrix.translateX, 120);
        assertEquals(saved.getTimeline().getDepthState(2, 2).characterId, original);
        assertTrue(saved.getTimeline().getFrame(2).labels.contains("kept"));
        assertTrue(edit.getBlankFrames().hasKey(1, 1));
        assertFalse(edit.getBlankFrames().hasKey(1, 2));
        assertTrue(edit.getBlankFrames().hasKey(1, 4));
    }

    @Test
    public void clearingButtonFramesPreservesTheUnselectedStates() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();
        record.buttonStateOver = true;
        record.buttonStateDown = true;
        record.buttonStateHitTest = true;

        TimelineButtonFrameEdits edit = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        edit.editKeyframes(cells(ButtonTag.FRAME_OVER, ButtonTag.FRAME_DOWN), KeyEdit.CLEAR_FRAMES);
        assertEquals(edit.getRecords().size(), 1);
        BUTTONRECORD remaining = edit.getRecords().get(0);
        assertTrue(remaining.buttonStateUp);
        assertFalse(remaining.buttonStateOver);
        assertFalse(remaining.buttonStateDown);
        assertTrue(remaining.buttonStateHitTest);
        assertEquals(edit.getBlankFrames().end(1), ButtonTag.FRAME_DOWN);
        assertTrue(edit.getBlankFrames().hasKey(1, ButtonTag.FRAME_OVER));
        assertFalse(edit.getBlankFrames().hasKey(1, ButtonTag.FRAME_DOWN));
    }

    @Test
    public void convertingABlankKeyStopsAtTheNextOriginalKey() {
        SWF swf = new SWF();
        int character = shape(swf);
        int next = shape(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);
        place(swf, 1, -1, 75, true);
        endFrame(swf);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, next, 120, true);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(cells(1), KeyEdit.CONVERT_BLANK);
        edit.apply();
        assertEquals(swf.getTimeline().getDepthState(0, 1).characterId, character);
        assertNull(swf.getTimeline().getDepthState(1, 1));
        assertNull(swf.getTimeline().getDepthState(2, 1));
        assertNull(swf.getTimeline().getDepthState(3, 1));
        DepthState nextKey = swf.getTimeline().getDepthState(4, 1);
        assertEquals(nextKey.characterId, next);
        assertEquals(nextKey.matrix.translateX, 120);
        assertTrue(nextKey.key);
        assertTrue(edit.getBlankFrames().hasKey(1, 1));
        assertFalse(edit.getBlankFrames().hasKey(1, 2));
        assertFalse(edit.getBlankFrames().hasKey(1, 3));
    }

    @Test
    public void convertingTheLastSpanDoesNotAddAKeyAtTheLayerTermination() {
        SWF swf = new SWF();
        place(swf, 1, shape(swf), 0, false);
        endFrame(swf);
        endFrame(swf);
        endFrame(swf);
        remove(swf, 1);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(cells(1), KeyEdit.CONVERT_BLANK);
        edit.apply();
        assertNull(swf.getTimeline().getDepthState(2, 1));
        assertEquals(edit.getBlankFrames().end(1), 2);
        assertTrue(edit.getBlankFrames().hasKey(1, 1));
        assertFalse(edit.getBlankFrames().hasKey(1, 3));
    }

    @Test
    public void insertionStartsAKeySpanAndConversionCreatesAKeyOnEachSelectedFrame() {
        for (KeyEdit action : Arrays.asList(KeyEdit.INSERT, KeyEdit.CONVERT)) {
            SWF swf = new SWF();
            place(swf, 1, shape(swf), 0, false);
            endFrame(swf);
            endFrame(swf);
            endFrame(swf);
            endFrame(swf);

            TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
            edit.editKeyframes(cells(1, 2), action);
            edit.apply();
            assertTrue(swf.getTimeline().getDepthState(1, 1).key);
            assertEquals(swf.getTimeline().getDepthState(2, 1).key, action == KeyEdit.CONVERT);
            assertFalse(swf.getTimeline().getDepthState(3, 1).key);
        }
    }

    @Test
    public void fillingABlankFrameKeepsTheFollowingPlacement() {
        SWF swf = new SWF();
        int newCharacter = shape(swf);
        int existing = shape(swf);
        endFrame(swf);
        place(swf, 1, existing, 120, false);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.addToFrame(0, new PlaceObject2Tag(swf, false, 1, newCharacter, new MATRIX(), null, -1, null, -1, null));
        RemoveObject2Tag remove = new RemoveObject2Tag(swf);
        remove.depth = 1;
        edit.endPlacementBeforeFrame(1, remove);
        edit.apply();
        assertEquals(swf.getTimeline().getDepthState(0, 1).characterId, newCharacter);
        assertEquals(swf.getTimeline().getDepthState(1, 1).characterId, existing);
        assertEquals(swf.getTimeline().getDepthState(1, 1).matrix.translateX, 120);
    }

    @Test
    public void deleteExpandsEachSelectedCellToItsOwnLayerBlock() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        place(swf, 2, character, 0, false);
        endFrame(swf);
        place(swf, 2, character, 100, true);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, character, 200, true);
        endFrame(swf);
        place(swf, 2, character, 300, true);
        endFrame(swf);

        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
            body.setTimeline(swf.getTimeline());
            body.frameSelect(2, Arrays.asList(1, 2), false);
            Set<Point> expected = new HashSet<>(Arrays.asList(new Point(0, 1), new Point(1, 1), new Point(2, 1),
                    new Point(1, 2), new Point(2, 2), new Point(3, 2)));
            assertEquals(body.getSelectedBlockCells(), expected);
        });
    }

    @Test
    public void stagePlacementFollowsTheSelectedBlockOrFrameRange() throws Exception {
        SWF swf = new SWF();
        int first = shape(swf);
        int next = shape(swf);
        place(swf, 1, first, 0, false);
        endFrame(swf);
        endFrame(swf);
        remove(swf, 1);
        endFrame(swf);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, next, 0, false);
        endFrame(swf);
        endFrame(swf);

        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
            body.setTimeline(swf.getTimeline());
            body.frameSelect(1, 1, false);
            TimelineBodyPanel.FrameSpan occupied = body.getSelectedFrameSpan(1, 1);
            assertEquals(occupied.first, 0);
            assertEquals(occupied.last, 1);

            body.frameSelect(3, 1, false);
            TimelineBodyPanel.FrameSpan blank = body.getSelectedFrameSpan(3, 1);
            assertEquals(blank.first, 2);
            assertEquals(blank.last, 4);

            TimelineBodyPanel.FrameSpan beyondLayer = body.getSelectedFrameSpan(8, 1);
            assertEquals(beyondLayer.first, 8);
            assertEquals(beyondLayer.last, 8);

            body.frameSelect(1, 1, false);
            body.selectLayerFrames(1, false, false);
            TimelineBodyPanel.FrameSpan selection = body.getSelectedFrameSpan(1, 1);
            assertEquals(selection.first, 0);
            assertEquals(selection.last, 6);
        });
    }

    @Test
    public void trailingBlankKeyAndFramesCanBeEditedWithoutAddingSwfFrames() throws Exception {
        SWF swf = new SWF();
        place(swf, 1, shape(swf), 0, false);
        endFrame(swf);
        TimelineFrameEdits firstBlank = new TimelineFrameEdits(swf.getTimeline());
        firstBlank.editKeyframes(cells(1), KeyEdit.INSERT_BLANK);
        TimelineFrameEdits key = new TimelineFrameEdits(swf.getTimeline(), firstBlank.getBlankFrames());
        key.editKeyframes(cells(2), KeyEdit.INSERT_BLANK);
        assertTrue(key.isEmpty());
        assertTrue(key.getBlankFrames().hasKey(1, 2));

        TimelineFrameEdits hold = new TimelineFrameEdits(swf.getTimeline(), key.getBlankFrames());
        hold.insertFrames(cells(2));
        assertTrue(hold.isEmpty());
        assertEquals(hold.getBlankFrames().end(1), 3);

        TimelineFrameEdits extend = new TimelineFrameEdits(swf.getTimeline(), hold.getBlankFrames());
        extend.insertFrames(cells(5));
        assertTrue(extend.isEmpty());
        assertEquals(extend.getBlankFrames().end(1), 5);
        assertFalse(extend.getBlankFrames().hasKey(1, 5));

        TimelineFrameEdits insertKey = new TimelineFrameEdits(swf.getTimeline(), extend.getBlankFrames());
        insertKey.editKeyframes(cells(7), KeyEdit.INSERT);
        assertTrue(insertKey.isEmpty());
        assertEquals(insertKey.getBlankFrames().end(1), 7);
        assertTrue(insertKey.getBlankFrames().hasKey(1, 2));
        assertTrue(insertKey.getBlankFrames().hasKey(1, 7));

        TimelineFrameEdits remove = new TimelineFrameEdits(swf.getTimeline(), hold.getBlankFrames());
        remove.removeFrames(cells(1));
        assertTrue(remove.isEmpty());
        assertEquals(remove.getBlankFrames().end(1), 2);
        assertTrue(remove.getBlankFrames().hasKey(1, 1));
        assertEquals(swf.getTimeline().getFrameCount(), 1);
        assertEquals(reopen(swf).getTimeline().getFrameCount(), 1);
    }

    @Test
    public void insertingKeysExtendsOccupiedTailsThroughTheSelectedFrames() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 75, false);
        place(swf, 2, character, 0, false);
        place(swf, 3, character, 0, false);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(new HashSet<>(Arrays.asList(new Point(4, 1), new Point(9, 1), new Point(12, 2))), KeyEdit.INSERT);
        edit.apply();

        SWF saved = reopen(swf);
        assertEquals(saved.getTimeline().getFrameCount(), 13);
        for (int frame = 0; frame <= 9; frame++) {
            DepthState state = saved.getTimeline().getDepthState(frame, 1);
            assertEquals(state.characterId, character);
            assertEquals(state.matrix.translateX, 75);
            assertEquals(state.key, frame == 0 || frame == 4 || frame == 9);
        }
        assertNull(saved.getTimeline().getDepthState(10, 1));
        assertEquals(saved.getTimeline().getDepthState(11, 2).characterId, character);
        assertTrue(saved.getTimeline().getDepthState(12, 2).key);
        assertNull(saved.getTimeline().getDepthState(1, 3));
    }

    @Test
    public void insertingAKeyAfterALayerEndMovesTheRemovalPastTheNewKey() {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);
        remove(swf, 1);
        for (int frame = 1; frame <= 10; frame++) {
            endFrame(swf);
        }

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(cells(9), KeyEdit.INSERT);
        edit.apply();
        assertEquals(swf.getTimeline().getFrameCount(), 11);
        assertEquals(swf.getTimeline().getDepthState(8, 1).characterId, character);
        assertTrue(swf.getTimeline().getDepthState(9, 1).key);
        assertNull(swf.getTimeline().getDepthState(10, 1));
    }

    @Test
    public void insertingBlankKeysExtendsOnlyTheSelectedOccupiedTails() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 75, false);
        place(swf, 2, character, 0, false);
        place(swf, 3, character, 0, false);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editKeyframes(new HashSet<>(Arrays.asList(new Point(9, 1), new Point(12, 2))), KeyEdit.INSERT_BLANK);
        edit.apply();

        SWF saved = reopen(swf);
        assertEquals(saved.getTimeline().getFrameCount(), 12);
        for (int frame = 0; frame < 9; frame++) {
            DepthState state = saved.getTimeline().getDepthState(frame, 1);
            assertEquals(state.characterId, character);
            assertEquals(state.matrix.translateX, 75);
            assertEquals(state.key, frame == 0);
        }
        assertNull(saved.getTimeline().getDepthState(9, 1));
        assertEquals(saved.getTimeline().getDepthState(11, 2).characterId, character);
        assertNull(saved.getTimeline().getDepthState(1, 3));
        assertTrue(edit.getBlankFrames().hasKey(1, 9));
        assertTrue(edit.getBlankFrames().hasKey(2, 12));
    }

    @Test
    public void insertingAButtonKeyExtendsThePreviousRecordBeforeCreatingTheNewKey() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();

        TimelineButtonFrameEdits edit = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        edit.editKeyframes(cells(ButtonTag.FRAME_HITTEST), KeyEdit.INSERT);
        assertEquals(edit.getRecords().size(), 2);
        BUTTONRECORD extended = edit.getRecords().get(0);
        assertTrue(extended.buttonStateUp);
        assertTrue(extended.buttonStateOver);
        assertTrue(extended.buttonStateDown);
        assertFalse(extended.buttonStateHitTest);
        assertTrue(edit.getRecords().get(1).buttonStateHitTest);
        assertEquals(edit.getRecords().get(1).characterId, record.characterId);
    }

    @Test
    public void insertingABlankButtonKeyExtendsThePreviousRecord() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();

        TimelineButtonFrameEdits edit = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        edit.editKeyframes(cells(ButtonTag.FRAME_HITTEST), KeyEdit.INSERT_BLANK);
        assertEquals(edit.getRecords().size(), 1);
        BUTTONRECORD extended = edit.getRecords().get(0);
        assertTrue(extended.buttonStateUp);
        assertTrue(extended.buttonStateOver);
        assertTrue(extended.buttonStateDown);
        assertFalse(extended.buttonStateHitTest);
        assertTrue(edit.getBlankFrames().hasKey(1, ButtonTag.FRAME_HITTEST));
    }

    @Test
    public void buttonConversionAndClearUseTheFourFixedStates() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();
        record.buttonStateOver = true;
        record.buttonStateDown = true;
        TimelineButtonFrameEdits split = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        split.editKeyframes(cells(ButtonTag.FRAME_OVER, ButtonTag.FRAME_DOWN), KeyEdit.CONVERT);
        assertEquals(split.getRecords().size(), 3);
        button.getRecords().clear();
        button.getRecords().addAll(split.getRecords());

        TimelineButtonFrameEdits clear = new TimelineButtonFrameEdits(button, split.getBlankFrames());
        clear.editKeyframes(cells(ButtonTag.FRAME_OVER), KeyEdit.CLEAR);
        assertEquals(clear.getRecords().size(), 2);
        assertTrue(clear.getRecords().get(0).buttonStateOver);
        assertFalse(clear.getRecords().get(0).buttonStateDown);

        TimelineButtonFrameEdits blank = new TimelineButtonFrameEdits(button, split.getBlankFrames());
        blank.editKeyframes(cells(ButtonTag.FRAME_HITTEST), KeyEdit.INSERT_BLANK);
        assertFalse(blank.changesRecords());
        assertTrue(blank.getBlankFrames().hasKey(1, ButtonTag.FRAME_HITTEST));
    }

    @Test
    public void convertingABlankButtonKeyClearsTheRestOfItsStateSpan() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();
        record.buttonStateOver = true;
        record.buttonStateDown = true;
        BUTTONRECORD next = button.getButtonRecordAt(ButtonTag.FRAME_HITTEST, 1, true);
        next.characterId = shape(swf);
        next.placeMatrix = new MATRIX();

        TimelineButtonFrameEdits edit = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        edit.editKeyframes(cells(ButtonTag.FRAME_OVER), KeyEdit.CONVERT_BLANK);
        assertEquals(edit.getRecords().size(), 2);
        assertTrue(edit.getRecords().get(0).buttonStateUp);
        assertFalse(edit.getRecords().get(0).buttonStateOver);
        assertFalse(edit.getRecords().get(0).buttonStateDown);
        assertTrue(edit.getRecords().get(1).buttonStateHitTest);
        assertEquals(edit.getRecords().get(1).characterId, next.characterId);
        assertTrue(edit.getBlankFrames().hasKey(1, ButtonTag.FRAME_OVER));
        assertFalse(edit.getBlankFrames().hasKey(1, ButtonTag.FRAME_DOWN));
    }

    @Test
    public void insertingButtonStatesAfterAVirtualBlankKeepsTheLayerBlank() {
        SWF swf = new SWF();
        ButtonTag button = new DefineButton2Tag(swf);
        BUTTONRECORD record = button.getButtonRecordAt(ButtonTag.FRAME_UP, 1, true);
        record.characterId = shape(swf);
        record.placeMatrix = new MATRIX();

        TimelineButtonFrameEdits blank = new TimelineButtonFrameEdits(button, new TimelineBlankFrames());
        blank.editKeyframes(cells(ButtonTag.FRAME_OVER), KeyEdit.INSERT_BLANK);
        TimelineButtonFrameEdits hold = new TimelineButtonFrameEdits(button, blank.getBlankFrames());
        hold.editFrames(cells(ButtonTag.FRAME_DOWN), true);
        assertFalse(hold.changesRecords());
        assertEquals(hold.getBlankFrames().end(1), ButtonTag.FRAME_DOWN);
        assertFalse(hold.getBlankFrames().hasKey(1, ButtonTag.FRAME_DOWN));

        TimelineButtonFrameEdits key = new TimelineButtonFrameEdits(button, hold.getBlankFrames());
        key.editKeyframes(cells(ButtonTag.FRAME_HITTEST), KeyEdit.INSERT);
        assertFalse(key.changesRecords());
        assertTrue(key.getBlankFrames().hasKey(1, ButtonTag.FRAME_OVER));
        assertTrue(key.getBlankFrames().hasKey(1, ButtonTag.FRAME_HITTEST));
    }

    @Test
    public void menuContainsAllFrameCommandsAndEnablesClearOnAKey() throws Exception {
        SWF swf = new SWF();
        place(swf, 1, shape(swf), 0, false);
        endFrame(swf);
        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
            body.setTimeline(swf.getTimeline());
            body.frameSelect(0, 1, false);
            JPopupMenu menu = body.createFrameMenu(new Point(0, 1));
            List<String> keys = Arrays.asList("insertFrame", "removeFrames", "insertKeyframe", "insertBlankKeyframe",
                    "clearKeyframe", "convertToKeyframes", "convertToBlankKeyframes", "clearFrames");
            for (int i = 0; i < keys.size(); i++) {
                JMenuItem item = (JMenuItem) menu.getComponent(i < 2 ? i : i + 1);
                assertEquals(item.getText(), EasyStrings.translate("action." + keys.get(i)));
                assertTrue(item.isEnabled());
            }
            body.frameSelect(1, 1, false);
            assertFalse(body.createFrameMenu(new Point(1, 1)).getComponent(8).isEnabled());
        });
    }

    @Test
    public void clearingMiddleKeyframeAllowsTweenToNextSpriteKey() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        DefineSpriteTag sprite = new DefineSpriteTag(swf);
        swf.addTag(sprite);
        place(sprite, 1, character, 0, false);
        endFrame(sprite);
        place(sprite, 1, -1, 100, true);
        endFrame(sprite);
        place(sprite, 1, -1, 200, true);
        endFrame(sprite);

        TimelineFrameEdits edit = new TimelineFrameEdits(sprite.getTimeline());
        edit.editKeyframes(cells(1), KeyEdit.CLEAR);
        edit.apply();

        DepthState held = sprite.getTimeline().getDepthState(1, 1);
        assertEquals(held.placeFrame.frame, 0);
        assertEquals(sprite.getTimeline().getDepthState(2, 1).matrix.translateX, 200);
        assertNotNull(TweenCreation.find(sprite.getTimeline(), held.placeFrame.frame, held.placeObjectTag));
    }

    @Test
    public void tweenMenuUsesTheClickedSpanAndTheNextPlacementOnThatDepth() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        int otherCharacter = shape(swf);
        DefineSpriteTag sprite = new DefineSpriteTag(swf);
        swf.addTag(sprite);
        for (Timelined timeline : Arrays.asList(swf, sprite)) {
            for (int depth = 1; depth <= 6; depth++) {
                place(timeline, depth, character, 0, false);
            }
            endFrame(timeline);
            place(timeline, 5, character, 100, true);
            endFrame(timeline);
            place(timeline, 1, character, 200, true);
            place(timeline, 2, -1, 200, true);
            place(timeline, 3, otherCharacter, 200, true);
            remove(timeline, 4);
            remove(timeline, 6);
            place(timeline, 6, otherCharacter, 200, false);
            endFrame(timeline);
            place(timeline, 4, character, 300, false);
            endFrame(timeline);
        }

        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
            String tweenLabel = AppStrings.translate(MainFrame.class, "contextmenu.createTween");
            for (Timelined timeline : Arrays.asList(swf, sprite)) {
                body.setTimeline(timeline.getTimeline());
                body.refreshAfterEdit(timeline, new LinkedHashSet<>(Arrays.asList(
                        new Point(0, 3), new Point(0, 1), new Point(1, 1), new Point(1, 3))));
                assertTrue(hasMenuItem(body.createFrameMenu(new Point(0, 1)), tweenLabel));
                assertTrue(hasMenuItem(body.createFrameMenu(new Point(1, 1)), tweenLabel));
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(1, 3)), tweenLabel));
                body.frameSelect(1, 2, false);
                assertTrue(hasMenuItem(body.createFrameMenu(new Point(1, 2)), tweenLabel));
                body.frameSelect(0, 4, false);
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(0, 4)), tweenLabel));
                body.frameSelect(0, 5, false);
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(0, 5)), tweenLabel));
                body.frameSelect(0, 6, false);
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(0, 6)), tweenLabel));
                body.frameSelect(2, 1, false);
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(2, 1)), tweenLabel));
            }
        });
    }

    private static boolean hasMenuItem(JPopupMenu menu, String label) {
        return Arrays.stream(menu.getComponents()).anyMatch(component ->
                component instanceof JMenuItem && label.equals(((JMenuItem) component).getText()));
    }

    private static Set<Point> cells(int... frames) {
        Set<Point> cells = new HashSet<>();
        for (int frame : frames) {
            cells.add(new Point(frame, 1));
        }
        return cells;
    }

    private static SWF reopen(SWF swf) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        swf.saveTo(bytes);
        return new SWF(new ByteArrayInputStream(bytes.toByteArray()), false);
    }

    @Test
    public void frameMenuOpensAboveTheCursorOrShiftsInsideTheMonitorWorkArea() {
        Rectangle workArea = new Rectangle(-1600, 40, 1600, 860);
        Dimension menu = new Dimension(280, 450);
        assertEquals(TimelineBodyPanel.getFrameMenuLocation(new Point(-1500, 120), menu, workArea), new Point(-1500, 120));
        assertEquals(TimelineBodyPanel.getFrameMenuLocation(new Point(-200, 700), menu, workArea), new Point(-280, 250));
        assertEquals(TimelineBodyPanel.getFrameMenuLocation(new Point(-1500, 470), menu, workArea), new Point(-1500, 450));
        assertEquals(TimelineBodyPanel.getFrameMenuLocation(new Point(-1500, 700), new Dimension(1700, 900), workArea), new Point(-1600, 40));
    }

    @Test
    public void blankBlocksHaveAHollowMarkerOnlyAtTheirStart() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        endFrame(swf);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);
        remove(swf, 1);
        endFrame(swf);
        endFrame(swf);
        endFrame(swf);
        place(swf, 1, character, 0, false);
        endFrame(swf);

        SwingUtilities.invokeAndWait(() -> {
            boolean ribbon = Configuration.useRibbonInterface.get();
            Configuration.useRibbonInterface.set(false);
            try {
                TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
                body.setTimeline(swf.getTimeline());
                BufferedImage image = paintTimeline(body);

                int background = TimelineBodyPanel.getEmptyFrameColor().getRGB();
                for (int frame : new int[]{0, 4}) {
                    Rectangle cell = body.getFrameBounds(frame, 1);
                    int x = cell.x + cell.width / 2;
                    int y = cell.y + cell.height * 3 / 4;
                    assertNotEquals(image.getRGB(x, y - 2), background, "Blank block should begin with a marker");
                    assertEquals(image.getRGB(x, y), background, "The marker should be hollow");
                    assertEquals(image.getRGB(x + cell.width, y - 2), background, "A held blank frame should have no marker");
                }
            } finally {
                Configuration.useRibbonInterface.set(ribbon);
            }
        });
    }

    @Test
    public void maskStripesAndHoverFollowTheClipDepthInEachFrame() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 2, character, 0, false);
        place(swf, 4, character, 0, false);
        place(swf, 6, character, 0, false);
        endFrame(swf);
        swf.addTag(new PlaceObject2Tag(swf, true, 2, -1, null, null, -1, null, 5, null));
        endFrame(swf);
        endFrame(swf);
        swf.addTag(new PlaceObject2Tag(swf, true, 2, -1, null, null, -1, null, 4, null));
        endFrame(swf);
        remove(swf, 2);
        place(swf, 2, character, 0, false);
        endFrame(swf);

        SwingUtilities.invokeAndWait(() -> {
            boolean ribbon = Configuration.useRibbonInterface.get();
            Configuration.useRibbonInterface.set(false);
            try {
                TimelineBodyPanel body = new TimelineBodyPanel(null, new UndoManager());
                body.setTimeline(swf.getTimeline());
                Rectangle normal = body.getFrameBounds(0, 2);
                Rectangle start = body.getFrameBounds(1, 2);
                Rectangle held = body.getFrameBounds(2, 2);
                Rectangle changed = body.getFrameBounds(3, 2);
                Rectangle after = body.getFrameBounds(4, 2);
                BufferedImage idle = paintTimeline(body);
                int stripe = idle.getRGB(start.x + 3, start.y + 2);
                assertNotEquals(stripe, idle.getRGB(normal.x + 3, normal.y + 2));
                assertEquals(idle.getRGB(held.x + 3, held.y + 2), stripe);
                assertEquals(idle.getRGB(changed.x + 3, changed.y + 2), stripe);
                assertNotEquals(idle.getRGB(changed.x, changed.y + 2), stripe, "A changed mask range begins a separate stripe");
                assertEquals(idle.getRGB(after.x + 3, after.y + 2), idle.getRGB(normal.x + 3, normal.y + 2));

                MouseEvent onMask = moveOver(body, held, 2);
                String tooltip = body.getToolTipText(onMask);
                assertTrue(tooltip.contains("3\u20135") && tooltip.contains("2\u20133"), tooltip);
                Rectangle covered = body.getFrameBounds(1, 5);
                Rectangle outsideDepths = body.getFrameBounds(1, 6);
                Rectangle outsideFrames = body.getFrameBounds(3, 5);
                BufferedImage hover = paintTimeline(body);
                assertNotEquals(hover.getRGB(covered.x + 3, covered.y + 7), idle.getRGB(covered.x + 3, covered.y + 7));
                assertEquals(hover.getRGB(outsideDepths.x + 3, outsideDepths.y + 7), idle.getRGB(outsideDepths.x + 3, outsideDepths.y + 7));
                assertEquals(hover.getRGB(outsideFrames.x + 3, outsideFrames.y + 7), idle.getRGB(outsideFrames.x + 3, outsideFrames.y + 7));

                assertNull(body.getToolTipText(moveOver(body, held, 7)));
                assertEquals(paintTimeline(body).getRGB(covered.x + 3, covered.y + 7), idle.getRGB(covered.x + 3, covered.y + 7));
                assertNull(body.getToolTipText(moveOver(body, after, 2)));

                body.frameSelect(0, 2, false);
                assertEquals(body.getMaskEditSpan(0, 2).last, 0, "The normal span stops before the mask-only move");
                body.frameSelect(2, 2, false);
                TimelineBodyPanel.FrameSpan mask = body.getMaskEditSpan(2, 2);
                assertEquals(mask.first, 1);
                assertEquals(mask.last, 2);
                assertFalse(hasMenuItem(body.createFrameMenu(new Point(2, 2)), EasyStrings.translate("action.editMask")),
                        "Masking is edited in Properties");
                body.refreshAfterEdit(swf, new LinkedHashSet<>(Arrays.asList(new Point(2, 2), new Point(3, 2))));
                TimelineBodyPanel.FrameSpan selected = body.getMaskEditSpan(2, 2);
                assertEquals(selected.first, 2);
                assertEquals(selected.last, 3);
            } finally {
                Configuration.useRibbonInterface.set(ribbon);
            }
        });
    }

    @Test
    public void settingAndRemovingMasksPreservesMotionAndRestoresTheFollowingState() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 2, character, 0, false);
        place(swf, 4, character, 50, false);
        endFrame(swf);
        endFrame(swf);
        place(swf, 2, -1, 100, true);
        endFrame(swf);
        endFrame(swf);
        place(swf, 2, -1, 200, true);
        endFrame(swf);
        endFrame(swf);

        TimelineFrameEdits set = new TimelineFrameEdits(swf.getTimeline());
        set.editMask(2, 1, 3, 4);
        set.apply();
        SWF saved = reopen(swf);
        assertMaskStates(saved, new int[]{-1, 4, 4, 4, -1, -1}, new int[]{0, 0, 100, 100, 200, 200});
        assertEquals(saved.getTimeline().getDepthState(0, 2).instanceId, saved.getTimeline().getDepthState(3, 2).instanceId);
        assertEquals(saved.getTimeline().getDepthState(3, 4).matrix.translateX, 50);

        TimelineFrameEdits remove = new TimelineFrameEdits(saved.getTimeline());
        remove.editMask(2, 2, 2, -1);
        remove.apply();
        assertMaskStates(reopen(saved), new int[]{-1, 4, -1, 4, -1, -1}, new int[]{0, 0, 100, 100, 200, 200});
    }

    @Test
    public void editingAMaskUpdatesAnExistingPlacementAndSkipsBlankFrames() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        swf.addTag(new PlaceObject2Tag(swf, false, 2, character, new MATRIX(), null, -1, "mask", 4, null));
        endFrame(swf);
        endFrame(swf);
        remove(swf, 2);
        endFrame(swf);
        place(swf, 2, character, 25, false);
        endFrame(swf);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editMask(2, 0, 3, 5);
        edit.apply();
        SWF saved = reopen(swf);
        assertEquals(saved.getTimeline().getDepthState(0, 2).instanceName, "mask");
        assertTrue(saved.getTimeline().getDepthState(0, 2).key);
        assertEquals(saved.getTimeline().getDepthState(0, 2).clipDepth, 5);
        assertEquals(saved.getTimeline().getDepthState(1, 2).clipDepth, 5);
        assertNull(saved.getTimeline().getDepthState(2, 2));
        assertEquals(saved.getTimeline().getDepthState(3, 2).clipDepth, 5);
        assertEquals(saved.getTimeline().getDepthState(4, 2).clipDepth, -1);
    }

    @Test
    public void removingRepeatedMaskCommandsDoesNotRestartThePlacementOnEveryFrame() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        swf.addTag(new PlaceObject2Tag(swf, false, 2, character, new MATRIX(), null, -1, null, 4, null));
        endFrame(swf);
        MATRIX moved = new MATRIX();
        moved.translateX = 100;
        swf.addTag(new PlaceObject2Tag(swf, true, 2, -1, moved, null, -1, null, 4, null));
        endFrame(swf);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        edit.editMask(2, 0, 1, -1);
        edit.apply();
        SWF saved = reopen(swf);
        assertMaskStates(saved, new int[]{-1, -1, 4}, new int[]{0, 100, 100});
        assertEquals(saved.getTimeline().getDepthState(0, 2).instanceId, saved.getTimeline().getDepthState(2, 2).instanceId);
    }

    private static void assertMaskStates(SWF swf, int[] clips, int[] positions) {
        assertEquals(swf.getTimeline().getFrameCount(), clips.length);
        for (int frame = 0; frame < clips.length; frame++) {
            DepthState state = swf.getTimeline().getDepthState(frame, 2);
            assertEquals(state.clipDepth, clips[frame], "Mask at frame " + (frame + 1));
            assertEquals(state.matrix.translateX, positions[frame], "Position at frame " + (frame + 1));
        }
    }

    private static MouseEvent moveOver(TimelineBodyPanel body, Rectangle cell, int offsetY) {
        MouseEvent event = new MouseEvent(body, MouseEvent.MOUSE_MOVED, 0, 0, cell.x + 3, cell.y + offsetY, 0, false);
        body.dispatchEvent(event);
        return event;
    }

    private static BufferedImage paintTimeline(TimelineBodyPanel body) {
        BufferedImage image = new BufferedImage(body.getWidth(), body.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            body.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    @Test
    public void graphicsShapeTweensDrawAnArrowAndKeepTheEndpointKey() throws Exception {
        SWF swf;
        try (java.io.FileInputStream input = new java.io.FileInputStream("libsrc/ffdec_lib/testdata/graphics/graphics.swf")) {
            swf = new SWF(input, false);
        }
        Map<Integer, List<TweenRange>> ranges = new XFLConverter().detectTimelineTweens(swf.getTimeline().getFrames(), swf);
        int[] starts = {17, 21, 25, 29, 33, 37, 61};
        assertEquals(ranges.get(2).size(), starts.length);
        for (int i = 0; i < starts.length; i++) {
            TweenRange range = ranges.get(2).get(i);
            assertEquals(range.startPosition, starts[i]);
            assertEquals(range.endPosition, starts[i] + 2);
            assertEquals(range.shapeTween, starts[i] != 21);
        }
        assertEquals(ranges.get(3).size(), 1);
        TweenRange gradient = ranges.get(3).get(0);
        assertTrue(gradient.shapeTween);
        assertEquals(gradient.startPosition, 61);
        assertEquals(gradient.endPosition, 63);

        TimelineBodyPanel body = paintWithDetectedTweens(swf);
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage image = paintTimelineWithoutRibbon(body);
            Rectangle middle = body.getFrameBounds(18, 2);
            Rectangle last = body.getFrameBounds(19, 2);
            Rectangle endpoint = body.getFrameBounds(20, 2);
            int arrowY = middle.y + TimelineBodyPanel.FRAME_HEIGHT * 3 / 4;
            assertEquals(image.getRGB(middle.x + 4, middle.y + 6), TimelineBodyPanel.SHAPE_TWEEN_COLOR.getRGB());
            assertEquals(image.getRGB(middle.x + 4, arrowY), TimelineBodyPanel.KEY_COLOR.getRGB());
            assertNotEquals(image.getRGB(last.x + 2, arrowY - 2), TimelineBodyPanel.SHAPE_TWEEN_COLOR.getRGB());
            assertEquals(image.getRGB(endpoint.x + 4, arrowY), TimelineBodyPanel.KEY_COLOR.getRGB());
            assertNotEquals(image.getRGB(endpoint.x + 4, endpoint.y + 6), TimelineBodyPanel.SHAPE_TWEEN_COLOR.getRGB());
        });
    }

    @Test
    public void timelineDrawsDetectedTweensAcrossSampledKeyframes() throws Exception {
        SWF swf = new SWF();
        swf.frameRate = 30;
        int character = shape(swf);
        DefineSpriteTag sprite = new DefineSpriteTag(swf);
        swf.addTag(sprite);
        for (int frame = 0; frame <= 20; frame++) {
            place(swf, 1, frame == 0 ? character : -1, frame * 400, frame != 0);
            MATRIX matrix = new MATRIX();
            double t = frame / 20.0;
            matrix.hasScale = true;
            matrix.scaleX = (float) (Math.round((1 + t * t * t) * 65536) / 65536.0);
            matrix.scaleY = (float) (Math.round((1 + 0.5 * t * t) * 65536) / 65536.0);
            sprite.addTag(new PlaceObject2Tag(swf, frame != 0, 1, frame == 0 ? character : -1,
                    matrix, null, -1, null, -1, null));
            endFrame(swf);
            endFrame(sprite);
        }
        Map<Integer, List<TweenRange>> motion = new XFLConverter().detectTimelineTweens(sprite.getTimeline().getFrames(), swf);
        assertEquals(motion.get(1).size(), 1);
        assertEquals(motion.get(1).get(0).startPosition, 0);
        assertEquals(motion.get(1).get(0).endPosition, 20);

        TimelineBodyPanel body = paintWithDetectedTweens(swf);
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage image = paintTimelineWithoutRibbon(body);
            Rectangle middle = body.getFrameBounds(10, 1);
            Rectangle beforeEnd = body.getFrameBounds(19, 1);
            Rectangle endpoint = body.getFrameBounds(20, 1);
            int arrowY = middle.y + TimelineBodyPanel.FRAME_HEIGHT * 3 / 4;
            assertEquals(image.getRGB(middle.x + 4, middle.y + 6), TimelineBodyPanel.MOTION_TWEEN_COLOR.getRGB());
            assertEquals(image.getRGB(middle.x + 4, arrowY), TimelineBodyPanel.KEY_COLOR.getRGB());
            assertNotEquals(image.getRGB(beforeEnd.x + 2, arrowY - 2), TimelineBodyPanel.MOTION_TWEEN_COLOR.getRGB());
            assertEquals(image.getRGB(endpoint.x + 4, arrowY), TimelineBodyPanel.KEY_COLOR.getRGB());
            assertNotEquals(image.getRGB(endpoint.x + 4, endpoint.y + 6), TimelineBodyPanel.MOTION_TWEEN_COLOR.getRGB());
            String removeTween = EasyStrings.translate("action.removeTween");
            body.frameSelect(10, 1, false);
            assertTrue(hasMenuItem(body.createFrameMenu(new Point(10, 1)), removeTween));
            body.frameSelect(20, 1, false);
            assertFalse(hasMenuItem(body.createFrameMenu(new Point(20, 1)), removeTween));
        });
    }

    private static TimelineBodyPanel paintWithDetectedTweens(SWF swf) throws Exception {
        CountDownLatch detected = new CountDownLatch(1);
        TimelineBodyPanel[] panel = new TimelineBodyPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new TimelineBodyPanel(null, new UndoManager()) {
                @Override
                public void repaint() {
                    if (panel[0] == this) {
                        detected.countDown();
                    }
                    super.repaint();
                }
            };
            panel[0].setTimeline(swf.getTimeline());
            paintTimelineWithoutRibbon(panel[0]);
        });
        assertTrue(detected.await(10, TimeUnit.SECONDS), "The detected tween should trigger a repaint");
        return panel[0];
    }

    @Test
    public void removingTweenHoldsItsFirstPlacementAndPreservesTheFollowingState() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        for (int frame = 0; frame <= 4; frame++) {
            place(swf, 1, frame == 0 ? character : -1, 200 + frame * 400, frame != 0);
            place(swf, 2, frame == 0 ? character : -1, frame * 800, frame != 0);
            endFrame(swf);
        }
        FrameLabelTag label = new FrameLabelTag(swf);
        label.name = "after";
        swf.addTag(label);
        endFrame(swf);

        TimelineFrameEdits edit = new TimelineFrameEdits(swf.getTimeline());
        PlaceObject2Tag start = (PlaceObject2Tag) swf.getTimeline().getDepthState(0, 1).placeObjectTag;
        edit.removeTween(1, new TweenRange(1, 3));
        edit.apply();

        assertEquals(swf.getTimeline().getFrameCount(), 6);
        assertTrue(swf.getTimeline().getDepthState(0, 1).placeObjectTag == start);
        for (int frame = 1; frame <= 3; frame++) {
            assertEquals(swf.getTimeline().getDepthState(frame, 1).matrix.translateX, 600);
            assertEquals(swf.getTimeline().getDepthState(frame, 2).matrix.translateX, frame * 800);
        }
        assertEquals(swf.getTimeline().getDepthState(4, 1).matrix.translateX, 1800);
        assertTrue(swf.getTimeline().getFrame(5).labels.contains("after"));

        edit = new TimelineFrameEdits(swf.getTimeline());
        edit.removeTween(1, new TweenRange(1, 4));
        edit.apply();
        SWF saved = reopen(swf);
        assertEquals(saved.getTimeline().getFrameCount(), 6);
        assertEquals(saved.getTimeline().getDepthState(4, 1).matrix.translateX, 600);
        assertEquals(saved.getTimeline().getDepthState(5, 1).matrix.translateX, 1800);
        assertEquals(saved.getTimeline().getDepthState(5, 1).instanceId, saved.getTimeline().getDepthState(1, 1).instanceId);
    }

    private static BufferedImage paintTimelineWithoutRibbon(TimelineBodyPanel body) {
        boolean ribbon = Configuration.useRibbonInterface.get();
        Configuration.useRibbonInterface.set(false);
        try {
            return paintTimeline(body);
        } finally {
            Configuration.useRibbonInterface.set(ribbon);
        }
    }

    @Test
    public void layerLabelsAndFrameBoundsUseTheSameReversedDepthOrder() throws Exception {
        SWF swf = new SWF();
        int character = shape(swf);
        place(swf, 1, character, 0, false);
        place(swf, 5, character, 0, false);
        endFrame(swf);

        SwingUtilities.invokeAndWait(() -> {
            TimelineBodyPanel frames = new TimelineBodyPanel(null, new UndoManager());
            TimelineDepthPanel labels = new TimelineDepthPanel(null);
            frames.setTimeline(swf.getTimeline());
            labels.setTimeline(swf.getTimeline());

            int height = TimelineBodyPanel.FRAME_HEIGHT;
            assertEquals(frames.getDepthBounds(0).y, 0, "Actions stay above the layers");
            assertEquals(frames.getDepthBounds(5).y, height, "The highest depth is the first layer");
            assertEquals(frames.getDepthBounds(1).y, 5 * height, "Depth 1 is the last layer");
            assertEquals(frames.getDepthBounds(6).y, 6 * height, "Spare rows keep their existing depth indexes");

            labels.scroll(height);
            MouseEvent click = new MouseEvent(labels, MouseEvent.MOUSE_PRESSED, 0, 0, 0, height + 1, 1, false);
            assertEquals(labels.getDepthAt(click), 4, "A scrolled layer control resolves to the same depth as its frame");
            assertEquals(frames.getDepthBounds(4).y, 2 * height);
        });
    }

    private static int shape(SWF swf) {
        DefineShapeTag shape = new DefineShapeTag(swf);
        swf.addTag(shape);
        return shape.getCharacterId();
    }

    private static void place(Timelined timeline, int depth, int character, int x, boolean move) {
        MATRIX matrix = new MATRIX();
        matrix.translateX = x;
        PlaceObject2Tag placement = new PlaceObject2Tag(timeline.getSwf(), move, depth, character, matrix, null, -1, null, -1, null);
        placement.setTimelined(timeline);
        timeline.addTag(placement);
    }

    private static void remove(Timelined timeline, int depth) {
        RemoveObject2Tag remove = new RemoveObject2Tag(timeline.getSwf());
        remove.setDepth(depth);
        timeline.addTag(remove);
    }

    private static void endFrame(Timelined timeline) {
        timeline.addTag(new ShowFrameTag(timeline.getSwf()));
    }
}
