// SPDX-License-Identifier: GPL-3.0-or-later
package com.jpexs.decompiler.flash.gui;

import com.jpexs.decompiler.flash.helpers.fontvar.VariableTrueType;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.ParsePosition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.text.DefaultFormatterFactory;
import javax.swing.text.NumberFormatter;

/** Only the final Apply action can change the parent dialog's selected font. */
final class FontVariationDialog extends JDialog {
    private final FontEmbedDialog owner;
    private final VariableFontService.Session session;
    private final Map<String, Double> previous;
    private final JPanel axes = new JPanel(new GridBagLayout());
    private final Map<String, JSpinner> editors = new LinkedHashMap<>();
    private final List<JSlider> sliders = new ArrayList<>();
    private final Map<String, Double> defaults = new LinkedHashMap<>();
    private final List<Map<String, Double>> instances = new ArrayList<>();
    private final JComboBox<String> preset = new JComboBox<>();
    private final JTextArea sample = new JTextArea();
    private final JLabel status = new JLabel(" ");
    private final JButton apply = new JButton();
    private final JButton reset = new JButton();
    private final Timer timer = new Timer(28, event -> request(values(), true));
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FFDec variable preview");
        t.setDaemon(true);
        return t;
    });
    private Future<?> running;
    private int revision;
    private boolean changing;
    private VariableFontService.Result result;

    FontVariationDialog(FontEmbedDialog owner, File source, Map<String, Double> previous) {
        super(owner, owner.translate("vf.title"), true);
        this.owner = owner;
        session = new VariableFontService.Session(source);
        this.previous = previous;
        timer.setRepeats(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        View.installEscapeCloseOperation(this);
        JPanel body = new JPanel(new BorderLayout(10, 10));
        body.setBorder(new EmptyBorder(12, 14, 12, 14));
        setContentPane(body);
        JPanel header = new JPanel(new BorderLayout(8, 8));
        JLabel name = new JLabel(source.getName());
        name.setFont(name.getFont().deriveFont(Font.BOLD, 16f));
        header.add(name, BorderLayout.NORTH);
        header.add(label(t("preset")), BorderLayout.WEST);
        header.add(preset, BorderLayout.CENTER);
        body.add(header, BorderLayout.NORTH);
        JScrollPane list = new JScrollPane(axes);
        list.getVerticalScrollBar().setUnitIncrement(24);
        list.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        body.add(list, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(6, 6));
        bottom.add(new JLabel(t("preview")), BorderLayout.NORTH);
        sample.setText(t("sample"));
        sample.setFont(owner.getSelectedFont().deriveFont(31f));
        sample.setLineWrap(true);
        sample.setWrapStyleWord(true);
        sample.setMargin(new Insets(6, 9, 6, 9));
        JScrollPane preview = new JScrollPane(sample);
        // Allow the pangram to wrap onto a third line in wider faces.
        preview.setPreferredSize(new Dimension(520, 146));
        bottom.add(preview, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(4, 4));
        footer.add(status, BorderLayout.NORTH);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 5, 0));
        reset.setText(t("reset"));
        apply.setText(t("apply"));
        reset.addActionListener(event -> populate(defaults, 0));
        apply.addActionListener(event -> commit());
        JButton cancel = new JButton(AppStrings.translate("button.cancel"));
        for (JButton button : new JButton[]{reset, cancel, apply}) {
            Dimension size = button.getPreferredSize();
            button.setPreferredSize(new Dimension(Math.max(100, size.width + 18), size.height + 4));
        }
        cancel.addActionListener(event -> dispose());
        buttons.add(reset);
        buttons.add(cancel);
        buttons.add(apply);
        footer.add(buttons, BorderLayout.SOUTH);
        bottom.add(footer, BorderLayout.SOUTH);
        body.add(bottom, BorderLayout.SOUTH);
        preset.addActionListener(event -> {
            int index = preset.getSelectedIndex();
            if (!changing && index > 0) {
                populate(instances.get(index - 1), index);
            }
        });
        setSize(730, Math.min(610, getGraphicsConfiguration().getBounds().height - 80));
        setLocationRelativeTo(owner);
        getRootPane().setDefaultButton(apply);
        enableControls(false);
    }

    private String t(String key) {
        return owner.translate("vf." + key);
    }

    private JLabel label(String text) {
        JLabel label = new JLabel(text);
        Dimension size = label.getPreferredSize();
        label.setPreferredSize(new Dimension(size.width + 12, size.height));
        return label;
    }

    VariableFontService.Result choose() {
        request(null, false);
        setVisible(true);
        return result;
    }

    static JSpinner createAxisEditor(double min, double def, double max, boolean weight) {
        JSpinner editor = new JSpinner(new SpinnerNumberModel(def, min, max,
                weight || max - min > 2 ? 1.0 : .01) {
            @Override
            public void setValue(Object value) {
                if (weight && value instanceof Number) {
                    double raw = ((Number) value).doubleValue();
                    double rounded = Math.max(min, Math.min(max, (double) Math.round(raw)));
                    if (raw != rounded && rounded == getNumber().doubleValue()) {
                        // Refresh the editor even if the rounded value is unchanged.
                        fireStateChanged();
                        return;
                    }
                    value = rounded;
                }
                super.setValue(value);
            }
        });
        JSpinner.NumberEditor numberEditor = new JSpinner.NumberEditor(editor, weight ? "0" : "0.#####");
        editor.setEditor(numberEditor);
        DecimalFormat format = numberEditor.getFormat();
        // Accept coordinates pasted with either decimal separator. The default
        // formatter silently accepts just the integer prefix in some locales.
        NumberFormatter formatter = new NumberFormatter(format) {
            @Override
            public Object stringToValue(String text) throws ParseException {
                char separator = format.getDecimalFormatSymbols().getDecimalSeparator();
                String normalized = text.trim().replace('.', separator).replace(',', separator);
                ParsePosition position = new ParsePosition(0);
                Number value = format.parse(normalized, position);
                if (value == null || position.getIndex() != normalized.length()
                        || !Double.isFinite(value.doubleValue()) || value.doubleValue() < min || value.doubleValue() > max) {
                    throw new ParseException("Invalid axis coordinate", position.getIndex());
                }
                return value.doubleValue();
            }
        };
        JFormattedTextField field = numberEditor.getTextField();
        field.setFormatterFactory(new DefaultFormatterFactory(formatter));
        field.setFocusLostBehavior(JFormattedTextField.COMMIT);
        return editor;
    }

    private void addAxis(VariableTrueType.Axis axis, int row) {
        String tag = axis.tag;
        double min = axis.min;
        double max = axis.max;
        double def = axis.value;
        defaults.put(tag, def);
        String key = "vf.axis." + tag;
        String label = owner.getResourceBundle().containsKey(key)
                ? owner.translate(key) : axis.name;
        JLabel title = label(label.equals(tag) ? tag : label + "  (" + tag + ")");
        title.setToolTipText(title.getText());
        double span = max - min;
        boolean weight = tag.equals("wght");
        JSpinner editor = createAxisEditor(min, def, max, weight);
        Dimension fieldSize = editor.getPreferredSize();
        int digits = editor.getFontMetrics(editor.getFont()).stringWidth("0000");
        editor.setPreferredSize(new Dimension(Math.max(94, digits + fieldSize.height + 20), fieldSize.height));
        editor.getAccessibleContext().setAccessibleName(title.getText());
        editors.put(tag, editor);
        boolean fine = span <= 2 && !weight;
        int steps = Math.max(1, (int) Math.min(100000, Math.round(span * (fine ? 100 : 1))));
        JSlider slider = new JSlider(0, steps);
        slider.setPreferredSize(new Dimension(140, slider.getPreferredSize().height));
        sliders.add(slider);
        slider.getAccessibleContext().setAccessibleName(title.getText());
        title.setLabelFor(editor);
        Runnable sync = () -> {
            double v = ((Number) editor.getValue()).doubleValue();
            slider.setValue(span == 0 ? 0 : (int) Math.round((v - min) / span * steps));
        };
        sync.run();
        slider.addChangeListener(event -> {
            if (!changing) {
                double raw = min + slider.getValue() * span / steps;
                double rounded = fine ? Math.round(raw * 100.0) / 100.0 : Math.round(raw);
                if (slider.getValue() == 0 || slider.getValue() == steps) {
                    rounded = slider.getValue() == 0 ? min : max;
                }
                editor.setValue(Math.max(min, Math.min(max, rounded)));
            }
        });
        editor.addChangeListener(event -> {
            boolean wasChanging = changing;
            changing = true;
            sync.run();
            if (!wasChanging) {
                preset.setSelectedIndex(0);
                schedulePreview();
            }
            changing = wasChanging;
        });
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(9, 7, 9, 7);
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;
        axes.add(title, c);
        axes.add(label(number(min)), c);
        c.weightx = 1;
        axes.add(slider, c);
        c.weightx = 0;
        axes.add(label(number(max)), c);
        axes.add(editor, c);
    }

    static String number(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private void load(VariableTrueType info) {
        changing = true;
        preset.addItem(t("custom"));
        for (Map.Entry<String, Map<String, Double>> item : info.getPresets().entrySet()) {
            instances.add(item.getValue());
            preset.addItem(item.getKey());
        }
        int row = 0;
        for (VariableTrueType.Axis axis : info.getAxes()) {
            addAxis(axis, row++);
        }
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridy = row;
        filler.weighty = 1;
        axes.add(Box.createVerticalGlue(), filler);
        axes.revalidate();
        // Allow room for localized labels, numeric fields and high-DPI fonts.
        Dimension screen = getGraphicsConfiguration().getBounds().getSize();
        Dimension preferred = getPreferredSize();
        int width = Math.min(screen.width - 40, Math.max(getWidth(), preferred.width + 32));
        int height = Math.min(screen.height - 80, Math.max(350 + Math.min(6, row) * 48,
                Math.min(preferred.height + 24, 800)));
        setSize(width, height);
        setLocationRelativeTo(owner);
        axes.repaint();
        enableControls(true);
        populate(previous == null ? defaults : previous, 0);
        timer.stop();
        request(values(), true);
    }

    private void populate(Map<String, Double> coordinates, int index) {
        changing = true;
        preset.setSelectedIndex(index);
        editors.forEach((tag, editor) ->
            editor.setValue(coordinates.getOrDefault(tag, defaults.get(tag))));
        changing = false;
        schedulePreview();
    }

    private Map<String, Double> values() {
        Map<String, Double> coordinates = new LinkedHashMap<>();
        editors.forEach((tag, editor) ->
            coordinates.put(tag, ((Number) editor.getValue()).doubleValue()));
        return coordinates;
    }

    private void enableControls(boolean enabled) {
        apply.setEnabled(enabled);
        reset.setEnabled(enabled);
        preset.setEnabled(enabled);
        editors.values().forEach(e -> e.setEnabled(enabled));
        sliders.forEach(s -> s.setEnabled(enabled));
    }

    private void commit() {
        for (JSpinner editor : editors.values()) {
            try {
                editor.commitEdit();
            } catch (ParseException ex) {
                status.setText(t("invalid"));
                editor.requestFocusInWindow();
                return;
            }
        }
        timer.stop();
        enableControls(false);
        request(values(), false);
    }

    private void schedulePreview() {
        if (!timer.isRunning()) {
            timer.start();
        }
    }

    // Swing compares Font by logical name, style and size. All instances from
    // the same TTF otherwise compare equal and reuse the first caret metrics.
    // Keep the actual created font handle and distinguish only the UI identity.
    private static final class PreviewFont extends Font {
        PreviewFont(Font font, Map<String, Double> coords) {
            super(font.deriveFont(31f));
            name = font.getName() + " " + coords.toString();
        }
    }

    private void request(Map<String, Double> coords, boolean preview) {
        if (running != null) {
            running.cancel(false);
        }
        int version = ++revision;
        if (!preview) {
            status.setText(t("working"));
        }
        running = worker.submit(() -> {
            try {
                VariableFontService.Result answer = session.render(coords, preview);
                SwingUtilities.invokeLater(() -> {
                    if (!isDisplayable() || version != revision) {
                        return;
                    }
                    if (coords == null) {
                        load(answer.data);
                    } else if (preview) {
                        sample.setFont(new PreviewFont(answer.font, coords));
                        sample.revalidate();
                        sample.repaint();
                        status.setText(" ");
                        status.setToolTipText(null);
                    } else {
                        result = answer;
                        dispose();
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    if (version == revision && isDisplayable()) {
                        status.setText(t("error") + " " + ex.getMessage());
                        status.setToolTipText(status.getText());
                        enableControls(coords != null);
                    }
                });
            }
        });
    }

    @Override
    public void dispose() {
        timer.stop();
        worker.shutdownNow();
        super.dispose();
    }
}
