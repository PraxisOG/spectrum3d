package org.praxisog.spectrum3d;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Not a screenshot: a geometry dump. This is the cube as the shipped {@link IsoProjector} computes
 * it, written as drawing primitives under build/geometry-preview, which
 * {@code tools/render_preview.py} turns into PNGs with the same colours, widths and text sizes the
 * app asks its {@code Canvas} for.
 *
 * <p>It exists because a headless box with no working GPU emulation still needs a way to look at the
 * result: the projection, the far-wall culling, the scale that has to fit a turning cube, and the
 * label placement all get checked by eye through it. The numbers behind those are asserted in
 * {@link IsoProjectorTest}. The device build feeds the same projector to {@link SpectrumView}; only
 * the paint calls differ, and java.awt is not on the unit-test classpath anyway.
 */
public class GeometryPreviewTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 1400;
    private static final float DP = 2.625f;      // the 420dpi phone this is aimed at

    private static final String[] NAMES = {"AUTISM", "ADHD", "OCD"};
    private static final String[] LETTERS = {"X", "Y", "Z"};
    private static final String[] AXIS_COLORS = {"#38BDF8", "#F472B6", "#A3E635"};

    /**
     * Half the width a label takes on screen, for the clamp in {@link IsoProjector#labelAnchor}.
     *
     * <p>A unit test cannot measure glyphs -- there is no text engine on the mockable android.jar --
     * so this is a deliberate over-estimate of the app's own worst case: about 0.72em per character
     * for a bold face at 11sp, which overshoots the real advance a little. Over-estimating is the
     * safe direction, since it pulls a label in sooner than it strictly needs; under-estimating lets
     * one hang off the screen edge. The PNG renderer measures the real glyphs, adds the view's extra
     * tracking and prints the tightest margin, so the estimate is checked rather than trusted.
     */
    private static float halfTextWidth(String text) {
        // One em per capital. That is generous against Roboto Bold and against the DejaVu face the PNG
        // renderer measures, and generous is the correct direction: it pulls a label in a few pixels
        // sooner than it strictly has to, where a tight estimate would let one touch the screen edge.
        // The app does not use this number -- it measures the real string with Paint.measureText -- so
        // what is being traded away here is only preview fidelity at the extremes, and the renderer's
        // margin report is what proves the clamp still holds.
        return text.length() * 11f * DP / 2f;
    }

    @Test
    public void dumpGeometryForThreeTurnsOfTheCube() throws IOException {
        File dir = new File(System.getProperty("spectrum3d.previewDir", "build/geometry-preview"));
        assertTrue(dir.mkdirs() || dir.isDirectory());

        int[] yaws = {40, 130, 250};
        int[][] readings = {{7, 5, 9}, {3, 8, 4}, {9, 2, 6}};
        for (int i = 0; i < yaws.length; i++) {
            File out = new File(dir, "preview-" + yaws[i] + ".json");
            dump(out, yaws[i], readings[i]);
            assertTrue("preview not written", out.isFile() && out.length() > 1000);
        }
    }

    private void dump(File out, int yawDeg, int[] val) throws IOException {
        IsoProjector cam = new IsoProjector((float) Math.toRadians(yawDeg),
                (float) Math.toRadians(IsoProjector.ISO_ELEV_DEG));
        // Same reservation the view makes from Paint.measureText: the widest name, and the two-line
        // block that hangs under an anchor.
        float widestHalf = 0f;
        for (String name : NAMES) widestHalf = Math.max(widestHalf, halfTextWidth(name));
        cam.setViewport(WIDTH, HEIGHT, widestHalf, 11f * DP + 14f * DP);

        List<String> lines = new ArrayList<>();
        List<String> circles = new ArrayList<>();
        List<String> texts = new ArrayList<>();

        // Far walls: grid first, then the outline of each drawn face.
        int[] far = new int[IsoProjector.FACE_COUNT];
        int count = cam.farFacesFarthestFirst(far);
        for (int i = 0; i < count; i++) {
            int[] face = IsoProjector.FACES[far[i]];
            for (int k = 0; k <= (int) IsoProjector.SIZE; k++) {
                String grid = (k % 5 == 0) ? "#59FFFFFF" : "#1FFFFFFF";
                float w = (k % 5 == 0) ? 1.1f * DP : 0.8f * DP;
                add(lines, face, k, 0f, face, k, IsoProjector.SIZE, grid, w, cam);
                add(lines, face, 0f, k, face, IsoProjector.SIZE, k, grid, w, cam);
            }
            String edge = "#40FFFFFF";
            float w = 1.4f * DP;
            linePt(lines, pt(cam, face, 0f, 0f), pt(cam, face, IsoProjector.SIZE, 0f), edge, w);
            linePt(lines, pt(cam, face, IsoProjector.SIZE, 0f),
                    pt(cam, face, IsoProjector.SIZE, IsoProjector.SIZE), edge, w);
            linePt(lines, pt(cam, face, IsoProjector.SIZE, IsoProjector.SIZE),
                    pt(cam, face, 0f, IsoProjector.SIZE), edge, w);
            linePt(lines, pt(cam, face, 0f, IsoProjector.SIZE), pt(cam, face, 0f, 0f), edge, w);
        }

        float[] origin = raw(cam, 0f, 0f, 0f);
        for (int axis = 0; axis < 3; axis++) {
            float[] tip = axisPoint(cam, axis, IsoProjector.SIZE);
            linePt(lines, origin, tip, withAlpha(AXIS_COLORS[axis], "DC"), 2.4f * DP);

            for (int k = 1; k <= (int) IsoProjector.SIZE; k++) {
                float[] t = axisPoint(cam, axis, k);
                float dx = t[0] - origin[0], dy = t[1] - origin[1];
                float len = (float) Math.hypot(dx, dy);
                if (len < 1f) continue;
                float nx = -dy / len, ny = dx / len;
                float half = (k % 5 == 0) ? 8f : 5f;
                String c = (k % 5 == 0) ? "#59FFFFFF" : "#1FFFFFFF";
                lines.add(line(t[0] - nx * half, t[1] - ny * half, t[0] + nx * half,
                        t[1] + ny * half, c, 1.2f));
            }

            float[] on = axisPoint(cam, axis, val[axis]);
            circles.add(circle(on[0], on[1], 5f * DP, AXIS_COLORS[axis], true));

            float[] labelAt = new float[3];
            cam.labelAnchor(axis, IsoProjector.SIZE * 1.22f, halfTextWidth(NAMES[axis]),
                    11f * DP, 14f * DP, labelAt);
            texts.add(text(labelAt[0], labelAt[1], NAMES[axis],
                    AXIS_COLORS[axis], 11f * DP, true));
            texts.add(text(labelAt[0], labelAt[1] + 14f * DP,
                    LETTERS[axis] + " " + val[axis] + "/10",
                    withAlpha(AXIS_COLORS[axis], "BF"), 11f * DP, false));
        }

        float[] point = raw(cam, val[0], val[1], val[2]);
        float[] floor = raw(cam, val[0], val[1], 0f);
        linePt(lines, point, floor, withAlpha(AXIS_COLORS[2], "96"), 1.4f * DP);
        linePt(lines, point, raw(cam, val[0], 0f, val[2]), withAlpha(AXIS_COLORS[1], "96"), 1.4f * DP);
        linePt(lines, point, raw(cam, 0f, val[1], val[2]), withAlpha(AXIS_COLORS[0], "96"), 1.4f * DP);

        circles.add(circle(floor[0], floor[1], 3.2f * DP, AXIS_COLORS[2], true));
        float[] wallY = raw(cam, val[0], 0f, val[2]);
        circles.add(circle(wallY[0], wallY[1], 3.2f * DP, AXIS_COLORS[1], true));
        float[] wallX = raw(cam, 0f, val[1], val[2]);
        circles.add(circle(wallX[0], wallX[1], 3.2f * DP, AXIS_COLORS[0], true));

        // The plotted reading: a halo, a ring, a solid core, and its numbers clear of the glow --
        // the same order and offsets SpectrumView.drawMarker uses. The view fades the halo with a
        // radial gradient; one flat disc at a mid alpha is close enough to judge from.
        float haloRadius = 20f * DP;
        circles.add(circle(point[0], point[1], haloRadius, "#33FFFFFF", true, 0f));
        circles.add(circle(point[0], point[1], 8f * DP, "#FFFFFFFF", false, 2f * DP));
        circles.add(circle(point[0], point[1], 5f * DP, "#FFFFFFFF", true, 0f));
        String readings = "P " + val[0] + "·" + val[1] + "·" + val[2];
        texts.add(text(point[0], point[1] + haloRadius + 13f * DP, readings, "#FFD6DEE9",
                10f * DP, false, "#F0070B11", 4.5f * DP));

        StringBuilder sb = new StringBuilder();
        sb.append("{\"width\":").append(WIDTH)
                .append(",\"height\":").append(HEIGHT)
                .append(",\"yaw\":").append(yawDeg)
                .append(",\"reading\":[" + val[0] + "," + val[1] + "," + val[2] + "]")
                .append(",\"lines\":[").append(String.join(",", lines)).append("]")
                .append(",\"circles\":[").append(String.join(",", circles)).append("]")
                .append(",\"texts\":[").append(String.join(",", texts)).append("]}");
        try (FileWriter w = new FileWriter(out)) {
            w.write(sb.toString());
        }
    }

    private void add(List<String> lines, int[] f1, float u1, float v1, int[] f2, float u2, float v2,
                     String color, float width, IsoProjector cam) {
        linePt(lines, pt(cam, f1, u1, v1), pt(cam, f2, u2, v2), color, width);
    }

    private void linePt(List<String> lines, float[] a, float[] b, String color, float width) {
        lines.add(line(a[0], a[1], b[0], b[1], color, width));
    }

    private static String line(float x1, float y1, float x2, float y2, String color, float width) {
        return "{\"x1\":" + f(x1) + ",\"y1\":" + f(y1) + ",\"x2\":" + f(x2) + ",\"y2\":" + f(y2)
                + ",\"color\":\"" + color + "\",\"width\":" + f(width) + "}";
    }

    private static String circle(float x, float y, float r, String color, boolean filled) {
        return circle(x, y, r, color, filled, 0f);
    }

    /** {@code strokeWidth} only matters for rings (filled == false); it mirrors Paint's stroke width. */
    private static String circle(float x, float y, float r, String color, boolean filled,
                                 float strokeWidth) {
        return "{\"x\":" + f(x) + ",\"y\":" + f(y) + ",\"r\":" + f(r) + ",\"color\":\"" + color
                + "\",\"filled\":" + filled + ",\"width\":" + f(strokeWidth) + "}";
    }

    private static String text(float x, float y, String s, String color, float size, boolean bold) {
        return text(x, y, s, color, size, bold, null, 0f);
    }

    /**
     * {@code x}/{@code y} is the baseline Canvas.drawText would get. A non-null {@code outline} is the
     * dark stroke drawn under the fill, which is how the view keeps the readings legible over the
     * halo and the wall grid.
     */
    private static String text(float x, float y, String s, String color, float size, boolean bold,
                               String outline, float outlineWidth) {
        String tail = outline == null ? ""
                : ",\"outline\":\"" + outline + "\",\"outlineWidth\":" + f(outlineWidth);
        return "{\"x\":" + f(x) + ",\"y\":" + f(y) + ",\"text\":\"" + s + "\",\"color\":\"" + color
                + "\",\"size\":" + f(size) + ",\"bold\":" + bold + tail + "}";
    }

    /** #AARRGGBB with a supplied alpha, mirroring Paint.setAlpha() in the view. */
    private static String withAlpha(String rgbHex, String alphaHex) {
        return "#" + alphaHex + rgbHex.substring(1);
    }

    private static String f(float v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static float[] pt(IsoProjector cam, int[] face, float u, float v) {
        float[] out = new float[3];
        cam.facePoint(face, u, v, out);
        return out;
    }

    private static float[] raw(IsoProjector cam, float x, float y, float z) {
        float[] out = new float[3];
        cam.project(x, y, z, out);
        return out;
    }

    private static float[] axisPoint(IsoProjector cam, int axis, float value) {
        float[] out = new float[3];
        cam.axisPoint(axis, value, out);
        return out;
    }
}
