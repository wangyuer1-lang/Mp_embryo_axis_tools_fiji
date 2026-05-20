package org.marchantia.embryoaxis;

import ij.IJ;
import ij.ImagePlus;
import ij.ImageStack;
import ij.WindowManager;
import ij.io.FileSaver;
import ij.measure.Calibration;
import ij.gui.Line;
import ij.gui.Overlay;
import ij.gui.OvalRoi;
import ij.plugin.PlugIn;
import ij.process.ByteProcessor;
import ij.process.FloatProcessor;
import ij.process.ImageProcessor;
import ij.process.ShortProcessor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

public class EmbryoAxisToolsPlugin implements PlugIn {
    private JFrame frame;
    private JComboBox<String> detectImage;
    private JTextField sampleId;
    private AxisResult lastAxisResult;
    private ImagePlus lastDetectImage;
    private Transform lastTransform;
    private JComboBox<String> alignImage;
    private JComboBox<String> alignInterp;
    private JSpinner margin;
    private JComboBox<String> applyImage;
    private JComboBox<String> applyInterp;
    private JTextArea log;

    @Override
    public void run(String arg) {
        SwingUtilities.invokeLater(this::showUi);
    }

    private void showUi() {
        frame = new JFrame("Embryo Axis Tools");
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setMinimumSize(new Dimension(820, 640));

        log = new JTextArea(8, 80);
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("1 Detect Axis", detectPanel());
        tabs.addTab("2 Align Label", alignPanel());
        tabs.addTab("3 Apply Transform", applyPanel());

        JButton refresh = new JButton("Refresh Images");
        refresh.addActionListener(e -> refreshImages());
        JButton useCurrent = new JButton("Use Current Image");
        useCurrent.addActionListener(e -> useCurrentImage());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(useCurrent);
        buttons.add(refresh);
        JPanel top = new JPanel(new BorderLayout());
        JLabel title = new JLabel("Marchantia Embryo Axis Tools");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        JLabel subtitle = new JLabel("Preview-only workflow: open images in Fiji, generate result windows, save with Fiji when needed.");
        JPanel titleBox = new JPanel(new GridLayout(2, 1));
        titleBox.add(title);
        titleBox.add(subtitle);
        top.add(titleBox, BorderLayout.WEST);
        top.add(buttons, BorderLayout.EAST);
        top.setBorder(new EmptyBorder(12, 14, 8, 14));

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.add(top, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(new JScrollPane(log), BorderLayout.SOUTH);
        frame.setContentPane(root);
        refreshImages();
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private JPanel detectPanel() {
        detectImage = new JComboBox<>();
        refreshOnOpen(detectImage);
        sampleId = new JTextField(24);
        JButton run = new JButton("Detect + Preview");
        run.addActionListener(this::runDetect);

        JPanel form = formPanel();
        addRow(form, "Label image", detectImage, null);
        addRow(form, "Sample ID", sampleId, null);
        addWide(form, note("Detect uses the selected open stack and displays previews in Fiji."));
        addWide(form, right(run));
        return padded(form);
    }

    private JPanel alignPanel() {
        alignImage = new JComboBox<>();
        refreshOnOpen(alignImage);
        alignInterp = new JComboBox<>(new String[]{"nearest", "linear"});
        margin = new JSpinner(new SpinnerNumberModel(12, 0, 200, 1));
        JButton run = new JButton("Align Label Preview");
        run.addActionListener(this::runAlign);

        JPanel form = formPanel();
        addRow(form, "Label image", alignImage, null);
        addRow(form, "Interpolation", alignInterp, null);
        addRow(form, "Margin voxels", margin, null);
        addWide(form, note("Uses the axis from Step 1 and opens an aligned label stack in Fiji."));
        addWide(form, right(run));
        return padded(form);
    }

    private JPanel applyPanel() {
        applyImage = new JComboBox<>();
        refreshOnOpen(applyImage);
        applyInterp = new JComboBox<>(new String[]{"linear", "nearest"});
        JButton run = new JButton("Apply Transform Preview");
        run.addActionListener(this::runApply);

        JPanel form = formPanel();
        addRow(form, "Input image", applyImage, null);
        addRow(form, "Interpolation", applyInterp, null);
        addWide(form, note("Uses the in-memory transform from Step 2 and opens a result stack in Fiji."));
        addWide(form, right(run));
        return padded(form);
    }

    private JPanel formPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(new EmptyBorder(12, 12, 12, 12));
        return p;
    }

    private JPanel padded(JPanel inner) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(inner, BorderLayout.NORTH);
        return p;
    }

    private JLabel note(String s) {
        JLabel l = new JLabel(s);
        l.setForeground(new Color(80, 80, 80));
        return l;
    }

    private JPanel right(Component... components) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        for (Component c : components) p.add(c);
        return p;
    }

    private void addRow(JPanel p, String label, Component field, Component button) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = p.getComponentCount() / 3;
        gc.insets = new Insets(6, 6, 6, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        p.add(new JLabel(label), gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        p.add(field, gc);
        gc.gridx = 2;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        p.add(button == null ? new JLabel("") : button, gc);
    }

    private void addWide(JPanel p, Component c) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = p.getComponentCount() / 3;
        gc.gridx = 0;
        gc.gridwidth = 3;
        gc.insets = new Insets(8, 6, 8, 6);
        gc.fill = GridBagConstraints.HORIZONTAL;
        p.add(c, gc);
    }

    private JButton browseDirectoryButton(JTextField target) {
        JButton b = new JButton("Browse...");
        b.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) target.setText(fc.getSelectedFile().getAbsolutePath());
        });
        return b;
    }

    private JButton browseFileButton(JTextField target, boolean save) {
        JButton b = new JButton("Browse...");
        b.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            int ok = save ? fc.showSaveDialog(frame) : fc.showOpenDialog(frame);
            if (ok == JFileChooser.APPROVE_OPTION) target.setText(fc.getSelectedFile().getAbsolutePath());
        });
        return b;
    }

    private void refreshImages() {
        String[] titles = WindowManager.getImageTitles();
        JComboBox<?>[] boxes = {detectImage, alignImage, applyImage};
        for (JComboBox<?> box0 : boxes) {
            @SuppressWarnings("unchecked")
            JComboBox<String> box = (JComboBox<String>) box0;
            Object sel = box.getSelectedItem();
            box.removeAllItems();
            for (String t : titles) box.addItem(t);
            if (sel != null) box.setSelectedItem(sel);
        }
        ImagePlus current = WindowManager.getCurrentImage();
        if (current != null) {
            selectImageTitle(detectImage, current.getTitle());
            if (sampleId.getText().trim().isEmpty()) sampleId.setText(cleanStem(current.getTitle()));
        }
    }

    private void refreshOnOpen(JComboBox<String> box) {
        box.addPopupMenuListener(new PopupMenuListener() {
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) { refreshImages(); }
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {}
            public void popupMenuCanceled(PopupMenuEvent e) {}
        });
    }

    private void useCurrentImage() {
        refreshImages();
        ImagePlus current = WindowManager.getCurrentImage();
        if (current == null) {
            log("No current image is open.");
            return;
        }
        selectImageTitle(detectImage, current.getTitle());
        selectImageTitle(alignImage, current.getTitle());
        selectImageTitle(applyImage, current.getTitle());
        if (sampleId.getText().trim().isEmpty()) sampleId.setText(cleanStem(current.getTitle()));
        log("Using current image: " + current.getTitle());
    }

    private void selectImageTitle(JComboBox<String> box, String title) {
        if (box == null || title == null) return;
        for (int i = 0; i < box.getItemCount(); i++) {
            if (title.equals(box.getItemAt(i))) {
                box.setSelectedIndex(i);
                return;
            }
        }
    }

    private File defaultOutputDir(ImagePlus imp) {
        File parent = null;
        if (imp != null && imp.getOriginalFileInfo() != null && imp.getOriginalFileInfo().directory != null) {
            parent = new File(imp.getOriginalFileInfo().directory);
        }
        if (parent == null || !parent.isDirectory()) parent = new File(System.getProperty("user.home"));
        return new File(parent, "axis_results");
    }

    private ImagePlus selectedImage(JComboBox<String> box) {
        Object title = box.getSelectedItem();
        if (title == null) throw new IllegalArgumentException("No open image selected.");
        ImagePlus imp = WindowManager.getImage((String) title);
        if (imp == null) throw new IllegalArgumentException("Selected image is no longer open.");
        return imp;
    }

    private void runDetect(ActionEvent event) {
        try {
            ImagePlus imp = selectedImage(detectImage);
            String id = sampleId.getText().trim().isEmpty() ? cleanStem(imp.getTitle()) : sampleId.getText().trim();
            AxisResult result = detectAxis(imp, id);
            lastAxisResult = result;
            lastDetectImage = imp;
            lastTransform = null;
            showAxisOverlay(imp, result);
            showPreviews(imp, result);
            log("Detection done for " + imp.getTitle() + ". Axis previews are open in Fiji.");
        } catch (Exception ex) {
            error(ex);
        }
    }

    private void runAlign(ActionEvent event) {
        try {
            ImagePlus imp = selectedImage(alignImage);
            if (lastAxisResult == null) throw new IllegalArgumentException("Run Step 1 Detect + Preview before aligning.");
            AxisResult axis = lastAxisResult;
            int marginVoxels = (Integer) margin.getValue();
            String interp = (String) alignInterp.getSelectedItem();
            log("Step 2 running in background for " + imp.getTitle() + "...");
            new SwingWorker<ImagePlus, Void>() {
                private Transform transform;
                protected ImagePlus doInBackground() {
                    transform = buildTransform(imp, axis, marginVoxels, interp);
                    ImagePlus aligned = resample(imp, transform, interp);
                    aligned.setTitle(imp.getShortTitle() + "_aligned_label_preview");
                    return aligned;
                }
                protected void done() {
                    try {
                        ImagePlus aligned = get();
                        aligned.show();
                        lastTransform = transform;
                        log("Step 2 preview opened: " + aligned.getTitle() + ".");
                    } catch (Exception ex) {
                        error(ex instanceof java.util.concurrent.ExecutionException && ex.getCause() instanceof Exception ? (Exception) ex.getCause() : ex);
                    }
                }
            }.execute();
        } catch (Exception ex) {
            error(ex);
        }
    }

    private void runApply(ActionEvent event) {
        try {
            ImagePlus imp = selectedImage(applyImage);
            if (lastTransform == null) throw new IllegalArgumentException("Run Step 2 Align Label Preview before applying the transform.");
            Transform transform = lastTransform;
            if (imp.getNSlices() != transform.inputShape[0] || imp.getHeight() != transform.inputShape[1] || imp.getWidth() != transform.inputShape[2]) {
                throw new IllegalArgumentException("Input shape mismatch. Got [" + imp.getNSlices() + "," + imp.getHeight() + "," + imp.getWidth() + "], expected " + Arrays.toString(transform.inputShape));
            }
            String interp = (String) applyInterp.getSelectedItem();
            log("Step 3 running in background for " + imp.getTitle() + "...");
            new SwingWorker<ImagePlus, Void>() {
                protected ImagePlus doInBackground() {
                    ImagePlus aligned = resample(imp, transform, interp);
                    aligned.setTitle(imp.getShortTitle() + "_aligned_preview");
                    return aligned;
                }
                protected void done() {
                    try {
                        ImagePlus aligned = get();
                        aligned.show();
                        log("Step 3 preview opened: " + aligned.getTitle() + ".");
                    } catch (Exception ex) {
                        error(ex instanceof java.util.concurrent.ExecutionException && ex.getCause() instanceof Exception ? (Exception) ex.getCause() : ex);
                    }
                }
            }.execute();
        } catch (Exception ex) {
            error(ex);
        }
    }

    private void log(String s) {
        log.append(s + "\n");
        log.setCaretPosition(log.getDocument().getLength());
        IJ.log("[Embryo Axis Tools] " + s);
    }

    private void error(Exception ex) {
        log("ERROR: " + ex.getMessage());
        IJ.handleException(ex);
    }

    private File requiredDir(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("Output folder is required.");
        File f = new File(path);
        if (!f.exists() && !f.mkdirs()) throw new IllegalArgumentException("Could not create folder: " + path);
        if (!f.isDirectory()) throw new IllegalArgumentException("Not a folder: " + path);
        return f;
    }

    private File requiredFile(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("Output file is required.");
        File f = new File(path);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IllegalArgumentException("Could not create folder: " + parent);
        return f;
    }

    private File sibling(File out, String suffix) {
        String name = out.getName();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return new File(out.getParentFile(), stem + suffix);
    }

    private String cleanStem(String title) {
        int dot = title.lastIndexOf('.');
        String s = dot > 0 ? title.substring(0, dot) : title;
        return s.replaceAll("[^A-Za-z0-9_.-]+", "_");
    }

    private static void writeText(File f, String s) throws IOException {
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
    }

    private static String readText(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private void saveTiff(ImagePlus imp, File out) {
        FileSaver fs = new FileSaver(imp);
        boolean ok = imp.getStackSize() > 1 ? fs.saveAsTiffStack(out.getAbsolutePath()) : fs.saveAsTiff(out.getAbsolutePath());
        if (!ok) throw new IllegalArgumentException("Could not save TIFF: " + out);
    }

    private double voxel(ImagePlus imp, int x, int y, int z) {
        return imp.getStack().getProcessor(z + 1).getf(x, y);
    }

    private AxisResult detectAxis(ImagePlus imp, String sample) {
        int w = imp.getWidth(), h = imp.getHeight(), d = imp.getNSlices();
        List<double[]> pts = new ArrayList<>();
        for (int z = 0; z < d; z++) {
            ImageProcessor ip = imp.getStack().getProcessor(z + 1);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (ip.getf(x, y) != 0) pts.add(new double[]{x, y, z});
        }
        if (pts.size() < 20) throw new IllegalArgumentException("Label image has fewer than 20 foreground voxels.");
        double[] c = mean(pts);
        double[][] cov = covariance(pts, c);
        double[] pc1 = powerEigenVector(cov);
        normalize(pc1);
        double tMin = Double.POSITIVE_INFINITY, tMax = Double.NEGATIVE_INFINITY;
        for (double[] p : pts) {
            double t = dot(sub(p, c), pc1);
            tMin = Math.min(tMin, t);
            tMax = Math.max(tMax, t);
        }
        double[] endNeg = add(c, mul(pc1, tMin));
        double[] endPos = add(c, mul(pc1, tMax));
        double axisLen = tMax - tMin;
        List<double[]> boundary = boundaryPoints(imp);
        double cap = Math.max(axisLen * 0.10, 1.0);
        double[] radii = capRadii(boundary, c, pc1, tMin, tMax, cap);
        if (Double.isNaN(radii[0]) || Double.isNaN(radii[1])) radii = capRadii(boundary, c, pc1, tMin, tMax, Math.max(axisLen * 0.15, 1.0));
        double[] base = radii[0] <= radii[1] ? endNeg : endPos;
        double[] top = radii[0] <= radii[1] ? endPos : endNeg;
        double rBase = Math.min(radii[0], radii[1]);
        double rTop = Math.max(radii[0], radii[1]);
        double[] vec = sub(top, base);
        normalize(vec);
        double baseScalar = dot(sub(base, c), vec);
        double topScalar = dot(sub(top, c), vec);
        if (baseScalar > topScalar) {
            double[] tmp = base; base = top; top = tmp;
            vec = sub(top, base); normalize(vec);
            baseScalar = dot(sub(base, c), vec);
            topScalar = dot(sub(top, c), vec);
        }
        double ratio = rTop > 0 ? rBase / rTop : Double.NaN;
        double axisConf = elongationConfidence(cov, pc1);
        String pol = Double.isNaN(ratio) ? "failed" : ratio < 0.85 ? "clear" : ratio < 0.95 ? "weak" : "ambiguous";
        return new AxisResult(sample, base, top, c, vec, axisLen, rBase, rTop, ratio, axisConf, pol, new int[]{d, h, w});
    }

    private List<double[]> boundaryPoints(ImagePlus imp) {
        int w = imp.getWidth(), h = imp.getHeight(), d = imp.getNSlices();
        List<double[]> out = new ArrayList<>();
        for (int z = 0; z < d; z++) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (voxel(imp, x, y, z) == 0) continue;
            boolean boundary = x == 0 || y == 0 || z == 0 || x == w - 1 || y == h - 1 || z == d - 1
                    || voxel(imp, x - 1, y, z) == 0 || voxel(imp, x + 1, y, z) == 0
                    || voxel(imp, x, y - 1, z) == 0 || voxel(imp, x, y + 1, z) == 0
                    || voxel(imp, x, y, z - 1) == 0 || voxel(imp, x, y, z + 1) == 0;
            if (boundary) out.add(new double[]{x, y, z});
        }
        return out;
    }

    private double[] capRadii(List<double[]> boundary, double[] c, double[] u, double tMin, double tMax, double capLen) {
        List<Double> neg = new ArrayList<>(), pos = new ArrayList<>();
        for (double[] p : boundary) {
            double[] q = sub(p, c);
            double t = dot(q, u);
            double[] perp = sub(q, mul(u, t));
            double r = norm(perp);
            if (t <= tMin + capLen) neg.add(r);
            if (t >= tMax - capLen) pos.add(r);
        }
        return new double[]{median(neg), median(pos)};
    }

    private Transform buildTransform(ImagePlus imp, AxisResult axis, int margin, String interp) {
        double[] ey = mul(axis.vector, -1.0);
        double[] globalZ = new double[]{0, 0, 1};
        double[] ez = sub(globalZ, mul(ey, dot(globalZ, ey)));
        if (norm(ez) < 1e-8) {
            double[] fallback = new double[]{1, 0, 0};
            ez = sub(fallback, mul(ey, dot(fallback, ey)));
        }
        normalize(ez);
        double[] ex = cross(ey, ez);
        normalize(ex);
        ez = cross(ex, ey);
        normalize(ez);
        double[][] r = new double[][]{ex, ey, ez};
        int[] shape = new int[]{imp.getNSlices(), imp.getHeight(), imp.getWidth()};
        double[][] corners = corners(shape);
        double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double[] p : corners) {
            double[] t = matVec(r, sub(p, axis.midpoint));
            for (int i = 0; i < 3; i++) { min[i] = Math.min(min[i], t[i]); max[i] = Math.max(max[i], t[i]); }
        }
        double[] minM = {Math.floor(min[0] - margin), Math.floor(min[1] - margin), Math.floor(min[2] - margin)};
        double[] maxM = {Math.ceil(max[0] + margin), Math.ceil(max[1] + margin), Math.ceil(max[2] + margin)};
        int nx = Math.max(8, (int) (maxM[0] - minM[0] + 1));
        int ny = Math.max(8, (int) (maxM[1] - minM[1] + 1));
        int nz = Math.max(8, (int) (maxM[2] - minM[2] + 1));
        double[] shift = {-minM[0], -minM[1], -minM[2]};
        return new Transform(r, axis.midpoint, shift, shape, new int[]{nz, ny, nx}, margin, interp);
    }

    private ImagePlus resample(ImagePlus imp, Transform t, String interp) {
        int nz = t.outputShape[0], ny = t.outputShape[1], nx = t.outputShape[2];
        ImageStack stack = new ImageStack(nx, ny);
        boolean nearest = "nearest".equals(interp);
        int bitDepth = imp.getBitDepth();
        CachedVolume volume = new CachedVolume(imp);
        ImageProcessor[] slices = new ImageProcessor[nz];
        IntStream.range(0, nz).parallel().forEach(z -> {
            ImageProcessor ip = createOutputProcessor(nx, ny, bitDepth);
            double pz = z - t.outputOriginShift[2];
            for (int y = 0; y < ny; y++) {
                double py = y - t.outputOriginShift[1];
                for (int x = 0; x < nx; x++) {
                    double px = x - t.outputOriginShift[0];
                    double sx = t.R[0][0] * px + t.R[1][0] * py + t.R[2][0] * pz + t.center[0];
                    double sy = t.R[0][1] * px + t.R[1][1] * py + t.R[2][1] * pz + t.center[1];
                    double sz = t.R[0][2] * px + t.R[1][2] * py + t.R[2][2] * pz + t.center[2];
                    double value = nearest ? volume.nearest(sx, sy, sz) : volume.linear(sx, sy, sz);
                    setOutputValue(ip, x, y, value, bitDepth);
                }
            }
            slices[z] = ip;
        });
        for (ImageProcessor ip : slices) {
            stack.addSlice(ip);
        }
        ImagePlus out = new ImagePlus(imp.getShortTitle() + "_axis_aligned", stack);
        out.setCalibration((Calibration) imp.getCalibration().clone());
        out.setDisplayRange(imp.getDisplayRangeMin(), imp.getDisplayRangeMax());
        return out;
    }

    private ImageProcessor createOutputProcessor(int width, int height, int bitDepth) {
        if (bitDepth == 8) return new ByteProcessor(width, height);
        if (bitDepth == 16) return new ShortProcessor(width, height);
        return new FloatProcessor(width, height);
    }

    private void setOutputValue(ImageProcessor ip, int x, int y, double value, int bitDepth) {
        if (bitDepth == 8) {
            ip.set(x, y, clampInt(Math.round(value), 0, 255));
        } else if (bitDepth == 16) {
            ip.set(x, y, clampInt(Math.round(value), 0, 65535));
        } else {
            ip.setf(x, y, (float) value);
        }
    }

    private int clampInt(long value, int min, int max) {
        if (value < min) return min;
        if (value > max) return max;
        return (int) value;
    }

    private double sampleNearest(ImagePlus imp, double[] p) {
        int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]), z = (int) Math.round(p[2]);
        if (z < 0 || z >= imp.getNSlices() || y < 0 || y >= imp.getHeight() || x < 0 || x >= imp.getWidth()) return 0;
        return voxel(imp, x, y, z);
    }

    private double sampleLinear(ImagePlus imp, double[] p) {
        int x0 = (int) Math.floor(p[0]), y0 = (int) Math.floor(p[1]), z0 = (int) Math.floor(p[2]);
        double dx = p[0] - x0, dy = p[1] - y0, dz = p[2] - z0;
        double sum = 0;
        for (int oz = 0; oz <= 1; oz++) for (int oy = 0; oy <= 1; oy++) for (int ox = 0; ox <= 1; ox++) {
            int x = x0 + ox, y = y0 + oy, z = z0 + oz;
            if (z < 0 || z >= imp.getNSlices() || y < 0 || y >= imp.getHeight() || x < 0 || x >= imp.getWidth()) continue;
            double w = (ox == 0 ? 1 - dx : dx) * (oy == 0 ? 1 - dy : dy) * (oz == 0 ? 1 - dz : dz);
            sum += w * voxel(imp, x, y, z);
        }
        return sum;
    }

    private static class CachedVolume {
        private final ImageProcessor[] processors;
        private final int width, height, depth;

        CachedVolume(ImagePlus imp) {
            width = imp.getWidth();
            height = imp.getHeight();
            depth = imp.getNSlices();
            processors = new ImageProcessor[depth];
            for (int z = 0; z < depth; z++) {
                processors[z] = imp.getStack().getProcessor(z + 1);
            }
        }

        double nearest(double sx, double sy, double sz) {
            int x = (int) Math.round(sx);
            int y = (int) Math.round(sy);
            int z = (int) Math.round(sz);
            if (z < 0 || z >= depth || y < 0 || y >= height || x < 0 || x >= width) return 0;
            return processors[z].getf(x, y);
        }

        double linear(double sx, double sy, double sz) {
            int x0 = (int) Math.floor(sx);
            int y0 = (int) Math.floor(sy);
            int z0 = (int) Math.floor(sz);
            double dx = sx - x0, dy = sy - y0, dz = sz - z0;
            double wx0 = 1 - dx, wy0 = 1 - dy, wz0 = 1 - dz;
            double sum = 0;
            for (int oz = 0; oz <= 1; oz++) {
                int z = z0 + oz;
                if (z < 0 || z >= depth) continue;
                double wz = oz == 0 ? wz0 : dz;
                ImageProcessor zp = processors[z];
                for (int oy = 0; oy <= 1; oy++) {
                    int y = y0 + oy;
                    if (y < 0 || y >= height) continue;
                    double wy = oy == 0 ? wy0 : dy;
                    for (int ox = 0; ox <= 1; ox++) {
                        int x = x0 + ox;
                        if (x < 0 || x >= width) continue;
                        double wx = ox == 0 ? wx0 : dx;
                        sum += wx * wy * wz * zp.getf(x, y);
                    }
                }
            }
            return sum;
        }
    }

    private void showAxisOverlay(ImagePlus imp, AxisResult a) {
        Overlay overlay = new Overlay();
        addAxisLine(overlay, a, "xy", 1);
        addPoint(overlay, a.base, "xy", 1, Color.CYAN);
        addPoint(overlay, a.midpoint, "xy", 1, Color.YELLOW);
        addPoint(overlay, a.top, "xy", 1, Color.MAGENTA);
        imp.setOverlay(overlay);
        imp.updateAndDraw();
    }

    private void addAxisLine(Overlay overlay, AxisResult a, String plane, int slice) {
        int[] p0 = project(a.base, plane);
        int[] p1 = project(a.top, plane);
        Line line = new Line(p0[0], p0[1], p1[0], p1[1]);
        line.setStrokeColor(Color.GREEN);
        line.setStrokeWidth(2);
        overlay.add(line);
    }

    private void addPoint(Overlay overlay, double[] p, String plane, int slice, Color color) {
        int[] q = project(p, plane);
        OvalRoi roi = new OvalRoi(q[0] - 4, q[1] - 4, 9, 9);
        roi.setStrokeColor(color);
        roi.setStrokeWidth(2);
        overlay.add(roi);
    }

    private void showPreviews(ImagePlus imp, AxisResult a) {
        showProjection(imp, a, "xy");
        showProjection(imp, a, "xz");
        showProjection(imp, a, "yz");
    }

    private void showProjection(ImagePlus imp, AxisResult a, String plane) {
        ImagePlus preview = makeProjection(imp, a, plane);
        preview.show();
    }

    private void savePreviewsBestEffort(ImagePlus imp, AxisResult a, File dir, String id) {
        saveProjectionBestEffort(imp, a, new File(dir, id + "_axis_preview_xy.tif"), "xy");
        saveProjectionBestEffort(imp, a, new File(dir, id + "_axis_preview_xz.tif"), "xz");
        saveProjectionBestEffort(imp, a, new File(dir, id + "_axis_preview_yz.tif"), "yz");
    }

    private void saveProjectionBestEffort(ImagePlus imp, AxisResult a, File out, String plane) {
        saveTiffBestEffort(makeProjection(imp, a, plane), out);
    }

    private void saveTiffBestEffort(ImagePlus imp, File out) {
        try {
            saveTiff(imp, out);
        } catch (Exception ex) {
            log("WARNING: " + ex.getMessage());
        }
    }

    private ImagePlus makeProjection(ImagePlus imp, AxisResult a, String plane) {
        int w = "yz".equals(plane) ? imp.getHeight() : imp.getWidth();
        int h = "xy".equals(plane) ? imp.getHeight() : imp.getNSlices();
        ShortProcessor sp = new ShortProcessor(w, h);
        for (int z = 0; z < imp.getNSlices(); z++) for (int y = 0; y < imp.getHeight(); y++) for (int x = 0; x < imp.getWidth(); x++) {
            if (voxel(imp, x, y, z) == 0) continue;
            int px = "yz".equals(plane) ? y : x;
            int py = "xy".equals(plane) ? y : z;
            sp.set(px, py, 8000);
        }
        drawPoint(sp, project(a.base, plane), 20000);
        drawPoint(sp, project(a.midpoint, plane), 35000);
        drawPoint(sp, project(a.top, plane), 60000);
        return new ImagePlus(a.sample + "_axis_preview_" + plane, sp);
    }

    private ImageStack makeOverlayStack(ImagePlus imp, AxisResult a) {
        int w = imp.getWidth(), h = imp.getHeight(), d = imp.getNSlices();
        ImageStack stack = new ImageStack(w, h);
        for (int z = 0; z < d; z++) stack.addSlice(new ShortProcessor(w, h));
        for (int i = 0; i <= 200; i++) {
            double u = i / 200.0;
            double[] p = add(mul(a.base, 1 - u), mul(a.top, u));
            int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]), z = (int) Math.round(p[2]);
            if (z >= 0 && z < d && y >= 0 && y < h && x >= 0 && x < w) stack.getProcessor(z + 1).set(x, y, 30000);
        }
        return stack;
    }

    private int[] project(double[] p, String plane) {
        if ("xy".equals(plane)) return new int[]{(int)Math.round(p[0]), (int)Math.round(p[1])};
        if ("xz".equals(plane)) return new int[]{(int)Math.round(p[0]), (int)Math.round(p[2])};
        return new int[]{(int)Math.round(p[1]), (int)Math.round(p[2])};
    }

    private void drawPoint(ImageProcessor ip, int[] p, int v) {
        for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
            int x = p[0] + dx, y = p[1] + dy;
            if (x >= 0 && y >= 0 && x < ip.getWidth() && y < ip.getHeight()) ip.set(x, y, v);
        }
    }

    private static double[] mean(List<double[]> pts) {
        double[] c = new double[3];
        for (double[] p : pts) for (int i = 0; i < 3; i++) c[i] += p[i];
        for (int i = 0; i < 3; i++) c[i] /= pts.size();
        return c;
    }

    private static double[][] covariance(List<double[]> pts, double[] c) {
        double[][] m = new double[3][3];
        for (double[] p : pts) {
            double[] q = sub(p, c);
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) m[i][j] += q[i] * q[j];
        }
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) m[i][j] /= Math.max(1, pts.size() - 1);
        return m;
    }

    private static double[] powerEigenVector(double[][] m) {
        double[] v = {1, 0.37, 0.19};
        normalize(v);
        for (int k = 0; k < 80; k++) {
            v = matVec(m, v);
            normalize(v);
        }
        return v;
    }

    private static double elongationConfidence(double[][] cov, double[] pc1) {
        double ev1 = dot(pc1, matVec(cov, pc1));
        double trace = cov[0][0] + cov[1][1] + cov[2][2];
        double rest = Math.max(1e-12, (trace - ev1) / 2.0);
        return Math.max(0, Math.min(1, 1.0 - rest / Math.max(ev1, 1e-12)));
    }

    private static double median(List<Double> v) {
        if (v.size() < 2) return Double.NaN;
        Collections.sort(v);
        int n = v.size();
        return n % 2 == 1 ? v.get(n / 2) : 0.5 * (v.get(n / 2 - 1) + v.get(n / 2));
    }

    private static double[][] corners(int[] shape) {
        int z = shape[0], y = shape[1], x = shape[2];
        return new double[][]{{0,0,0},{x-1,0,0},{0,y-1,0},{0,0,z-1},{x-1,y-1,0},{x-1,0,z-1},{0,y-1,z-1},{x-1,y-1,z-1}};
    }

    private static double[] matVec(double[][] m, double[] v) {
        return new double[]{m[0][0]*v[0]+m[0][1]*v[1]+m[0][2]*v[2], m[1][0]*v[0]+m[1][1]*v[1]+m[1][2]*v[2], m[2][0]*v[0]+m[2][1]*v[1]+m[2][2]*v[2]};
    }

    private static double[] transposeMatVec(double[][] m, double[] v) {
        return new double[]{m[0][0]*v[0]+m[1][0]*v[1]+m[2][0]*v[2], m[0][1]*v[0]+m[1][1]*v[1]+m[2][1]*v[2], m[0][2]*v[0]+m[1][2]*v[1]+m[2][2]*v[2]};
    }

    private static double[] add(double[] a, double[] b) { return new double[]{a[0]+b[0], a[1]+b[1], a[2]+b[2]}; }
    private static double[] sub(double[] a, double[] b) { return new double[]{a[0]-b[0], a[1]-b[1], a[2]-b[2]}; }
    private static double[] mul(double[] a, double s) { return new double[]{a[0]*s, a[1]*s, a[2]*s}; }
    private static double dot(double[] a, double[] b) { return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]; }
    private static double norm(double[] a) { return Math.sqrt(dot(a, a)); }
    private static void normalize(double[] a) { double n = norm(a); if (n > 1e-12) { a[0]/=n; a[1]/=n; a[2]/=n; } }
    private static double[] cross(double[] a, double[] b) { return new double[]{a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]}; }

    static class AxisResult {
        final String sample; final double[] base, top, midpoint, vector; final double axisLen, rBase, rTop, ratio, axisConfidence; final String polarity; final int[] inputShape;
        AxisResult(String sample, double[] base, double[] top, double[] midpoint, double[] vector, double axisLen, double rBase, double rTop, double ratio, double axisConfidence, String polarity, int[] inputShape) {
            this.sample=sample; this.base=base; this.top=top; this.midpoint=midpoint; this.vector=vector; this.axisLen=axisLen; this.rBase=rBase; this.rTop=rTop; this.ratio=ratio; this.axisConfidence=axisConfidence; this.polarity=polarity; this.inputShape=inputShape;
        }
        AxisResult withSample(String sample) {
            return new AxisResult(sample, base, top, midpoint, vector, axisLen, rBase, rTop, ratio, axisConfidence, polarity, inputShape);
        }
        String toJson(ImagePlus imp) {
            Calibration c = imp.getCalibration();
            return "{\n" +
                    q("sample_id")+":"+qs(sample)+",\n" + q("input_title")+":"+qs(imp.getTitle())+",\n" +
                    q("input_shape")+":"+arr(inputShape)+",\n" + q("axis_method")+":"+qs("pca")+",\n" + q("polarity_method")+":"+qs("end_cap_radius_asymmetry")+",\n" +
                    q("input_voxel_size")+":{" + q("x")+":"+num(c.pixelWidth)+","+q("y")+":"+num(c.pixelHeight)+","+q("z")+":"+num(c.pixelDepth)+"},\n" +
                    q("input_unit")+":"+qs(c.getUnit())+",\n" + q("axis_convention")+":{" + q("midpoint_is_zero")+":true,"+q("base_is_negative")+":true,"+q("top_is_positive")+":true,"+q("vector_definition")+":"+qs("base_to_top")+"},\n" +
                    q("pca_axis")+":{" + q("centroid")+":"+arr(midpoint)+","+q("axis_length")+":"+num(axisLen)+","+q("axis_confidence")+":"+num(axisConfidence)+"},\n" +
                    q("polarity")+":{" + q("base_point")+":"+arr(base)+","+q("top_point")+":"+arr(top)+","+q("midpoint")+":"+arr(midpoint)+","+q("oriented_vector")+":"+arr(vector)+","+q("tapered_end_radius")+":"+num(rBase)+","+q("round_end_radius")+":"+num(rTop)+","+q("radius_ratio")+":"+num(ratio)+","+q("polarity_status")+":"+qs(polarity)+"},\n" +
                    q("body_axis")+":{" + q("base_point")+":"+arr(base)+","+q("top_point")+":"+arr(top)+","+q("midpoint")+":"+arr(midpoint)+","+q("vector")+":"+arr(vector)+","+q("axis_length")+":"+num(axisLen)+","+q("endcap_radius_base")+":"+num(rBase)+","+q("endcap_radius_top")+":"+num(rTop)+","+q("radius_ratio")+":"+num(ratio)+"},\n" +
                    q("workflow_semantics")+":{" + q("step1_input_type")+":"+qs("label")+","+q("raw_used_for_axis_detection")+":false}\n}";
        }
        static AxisResult fromJson(String json) {
            double[] base = readArray(json, "base_point");
            double[] top = readArray(json, "top_point");
            double[] mid = readArray(json, "midpoint");
            double[] vec = readArray(json, "vector");
            if (vec == null) vec = readArray(json, "oriented_vector");
            normalize(vec);
            return new AxisResult(readString(json, "sample_id", "sample"), base, top, mid, vec, dist(base, top), Double.NaN, Double.NaN, Double.NaN, Double.NaN, "loaded", new int[]{0,0,0});
        }
    }

    static class Transform {
        final double[][] R; final double[] center, outputOriginShift; final int[] inputShape, outputShape; final int margin; final String interpolation;
        Transform(double[][] R, double[] center, double[] outputOriginShift, int[] inputShape, int[] outputShape, int margin, String interpolation) {
            this.R=R; this.center=center; this.outputOriginShift=outputOriginShift; this.inputShape=inputShape; this.outputShape=outputShape; this.margin=margin; this.interpolation=interpolation;
        }
        String toJson(ImagePlus imp, AxisResult axis) {
            return "{\n"+q("workflow_semantics")+":{" + q("step2_input_type")+":"+qs("label")+","+q("raw_used_for_axis_detection")+":false,"+q("raw_should_be_transformed_in_step3")+":true},\n" +
                    q("input_title")+":"+qs(imp.getTitle())+",\n" + q("input_shape")+":"+arr(inputShape)+",\n" + q("output_shape")+":"+arr(outputShape)+",\n" +
                    q("center_xyz")+":"+arr(center)+",\n" + q("rotation_matrix_R")+":"+matrix(R)+",\n" + q("rotation_matrix_RT")+":"+matrixT(R)+",\n" +
                    q("output_origin_shift")+":"+arr(outputOriginShift)+",\n" + q("interpolation")+":"+qs(interpolation)+",\n" + q("mode")+":"+qs("constant")+",\n" + q("cval")+":0.0,\n" + q("margin")+":"+margin+",\n" +
                    q("body_axis")+":{" + q("base_point")+":"+arr(axis.base)+","+q("top_point")+":"+arr(axis.top)+","+q("midpoint")+":"+arr(axis.midpoint)+","+q("vector")+":"+arr(axis.vector)+"}\n}";
        }
        String applyJson(ImagePlus imp, String interp) {
            return "{\n"+q("input_title")+":"+qs(imp.getTitle())+",\n"+q("input_shape")+":"+arr(inputShape)+",\n"+q("output_shape")+":"+arr(outputShape)+",\n"+q("center_xyz")+":"+arr(center)+",\n"+q("rotation_matrix_R")+":"+matrix(R)+",\n"+q("output_origin_shift")+":"+arr(outputOriginShift)+",\n"+q("interpolation")+":"+qs(interp)+",\n"+q("applied_from_saved_transform")+":true\n}";
        }
        static Transform fromJson(String json) {
            return new Transform(readMatrix(json, "rotation_matrix_R"), readArray(json, "center_xyz"), readArray(json, "output_origin_shift"), readIntArray(json, "input_shape"), readIntArray(json, "output_shape"), (int)readNumber(json, "margin", 0), readString(json, "interpolation", "nearest"));
        }
    }

    private static String q(String s) { return "\"" + s + "\""; }
    private static String qs(String s) { return "\"" + String.valueOf(s).replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }
    private static String num(double d) { return Double.isNaN(d) ? "null" : String.format(Locale.US, "%.10g", d); }
    private static String arr(double[] a) { return "["+num(a[0])+","+num(a[1])+","+num(a[2])+"]"; }
    private static String arr(int[] a) { return "["+a[0]+","+a[1]+","+a[2]+"]"; }
    private static String matrix(double[][] m) { return "["+arr(m[0])+","+arr(m[1])+","+arr(m[2])+"]"; }
    private static String matrixT(double[][] m) { return "["+arr(new double[]{m[0][0],m[1][0],m[2][0]})+","+arr(new double[]{m[0][1],m[1][1],m[2][1]})+","+arr(new double[]{m[0][2],m[1][2],m[2][2]})+"]"; }
    private static double dist(double[] a, double[] b) { return norm(sub(a, b)); }

    private static double[] readArray(String json, String key) {
        Matcher m = Pattern.compile("\""+Pattern.quote(key)+"\"\\s*:\\s*\\[([^\\]]+)\\]").matcher(json);
        double[] last = null;
        while (m.find()) {
            String[] p = m.group(1).split(",");
            if (p.length >= 3) last = new double[]{Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()), Double.parseDouble(p[2].trim())};
        }
        if (last == null) throw new IllegalArgumentException("Missing JSON array: " + key);
        return last;
    }
    private static int[] readIntArray(String json, String key) {
        double[] d = readArray(json, key);
        return new int[]{(int)Math.round(d[0]), (int)Math.round(d[1]), (int)Math.round(d[2])};
    }
    private static double[][] readMatrix(String json, String key) {
        Matcher m = Pattern.compile("\""+Pattern.quote(key)+"\"\\s*:\\s*\\[\\s*\\[([^\\]]+)\\]\\s*,\\s*\\[([^\\]]+)\\]\\s*,\\s*\\[([^\\]]+)\\]\\s*\\]").matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing JSON matrix: " + key);
        return new double[][]{parseTriple(m.group(1)), parseTriple(m.group(2)), parseTriple(m.group(3))};
    }
    private static double[] parseTriple(String s) {
        String[] p = s.split(",");
        return new double[]{Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()), Double.parseDouble(p[2].trim())};
    }
    private static String readString(String json, String key, String fallback) {
        Matcher m = Pattern.compile("\""+Pattern.quote(key)+"\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : fallback;
    }
    private static double readNumber(String json, String key, double fallback) {
        Matcher m = Pattern.compile("\""+Pattern.quote(key)+"\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : fallback;
    }
}
