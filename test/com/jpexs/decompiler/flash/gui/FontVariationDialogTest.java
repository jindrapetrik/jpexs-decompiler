// SPDX-License-Identifier: GPL-3.0-or-later
package com.jpexs.decompiler.flash.gui;

import java.text.ParseException;
import javax.swing.JFormattedTextField;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.fail;
import org.testng.annotations.Test;

public class FontVariationDialogTest {

    private static JFormattedTextField field(JSpinner editor) {
        return ((JSpinner.NumberEditor) editor.getEditor()).getTextField();
    }

    @Test
    public void weightRoundsEvenWhenTheRoundedValueIsUnchanged() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JSpinner editor = FontVariationDialog.createAxisEditor(1, 400, 1000, true);
            for (String text : new String[]{"899.9", "900.1", "899,9", "900,1"}) {
                field(editor).setText(text);
                try {
                    editor.commitEdit();
                } catch (ParseException ex) {
                    fail(text, ex);
                }
                assertEquals(editor.getValue(), Double.valueOf(900));
                assertEquals(field(editor).getText(), "900");
            }
        });
    }

    @Test
    public void widthKeepsDecimalsAndRejectsPartialInput() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JSpinner editor = FontVariationDialog.createAxisEditor(25, 100, 151, false);
            field(editor).setText("93,5");
            try {
                editor.commitEdit();
            } catch (ParseException ex) {
                fail("Expected a fractional width", ex);
            }
            assertEquals(editor.getValue(), Double.valueOf(93.5));
            for (String text : new String[]{"93.5x", "101,2.3", "152", "NaN"}) {
                field(editor).setText(text);
                try {
                    editor.commitEdit();
                    fail("Accepted " + text);
                } catch (ParseException expected) {
                    assertEquals(editor.getValue(), Double.valueOf(93.5));
                }
            }
        });
    }
}
