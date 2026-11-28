package org.praxisog.spectrum3d;

/**
 * All the geometry, with no Android in it, so it can be unit-tested on a plain JVM.
 *
 * <p>The camera orbits the cube at a fixed elevation. A yaw of 35.264 degrees of elevation is the
 * isometric angle, which is the default: at that angle the three edges running out of the corner
 * nearest the viewer project to three screen vectors of equal length, 120 degrees apart.
 *
 * <p>Screen coordinates are y-down, like {@link android.graphics.Canvas}. Depth is "farther from
 * the camera", larger means more distant; it exists only so the drawing code can sort, since there
 * is no z-buffer here.
 */
public final class IsoProjector {

    /** Cube edge, in cube units. Values 1..10 map straight onto it. */
    public static final float SIZE = 10f;
    private static final float HALF = SIZE / 2f;

    /** The isometric elevation, in degrees. */
    public static final float ISO_ELEV_DEG = 35.264f;

    /**
     * The six faces: {normal axis, normal sign, in-plane axis u, in-plane axis v}.
     * Matches {@link #FACE_COUNT} and {@link #faceCenter}.
     */
    public static final int[][] FACES = {
            {0, -1, 1, 2}, {0, 1, 1, 2},
            {1, -1, 0, 2}, {1, 1, 0, 2},
            {2, -1, 0, 1}, {2, 1, 0, 1},
    };
    public static final int FACE_COUNT = 6;

    private float yaw;
    private float elev = (float) Math.toRadians(ISO_ELEV_DEG);

    private float scale = 1f;
    private float originX;
    private float originY;
    private float viewWidth;
    private float viewHeight;

    public IsoProjector() {
        this((float) Math.toRadians(38f), (float) Math.toRadians(ISO_ELEV_DEG));
    }

    public IsoProjector(float yawRad, float elevRad) {
        yaw = yawRad;
        elev = elevRad;
    }

    /**
     * Where an axis label sits, as a multiple of the axis length: a little beyond the arrow tip, so
     * the name is never confused with the tick marks it passes on the way out.
     */
    public static final float LABEL_OFFSET = 1.22f;

    /**
     * How far a label anchor swings, in cube units per unit of scale, once the cube has turned to its
     * widest and tallest angles. An anchor on the X axis sits at {@code (5(2k-1), -5, -5)} in centred
     * coordinates with k = {@link #LABEL_OFFSET}, so it reaches {@code 5*sqrt((2k-1)^2 + 1) == 8.77}
     * horizontally at some yaw, and the anchor on Z reaches {@code sqrt2*5*se + 5(2k-1)*ce == 9.96}
     * vertically. Both are bigger than the cube's own sweep (7.07 and 8.17), because k > 1 puts the
     * label outside the box, which is why fitting the box alone was not enough.
     */
    private static final float LABEL_REACH_ACROSS = 8.77f;
    private static final float LABEL_REACH_UP = 9.96f;

    /** Gap a label keeps from the edge of the view: it may touch nothing and still look broken. */
    private static final float LABEL_EDGE_GAP = 14f;

    /**
     * Fits the turning cube and its labels inside the view, reserving room for the text up front.
     *
     * <p>{@code labelHalfWidth} is half of the widest axis name and {@code labelBlockHeight} is the
     * height of the two-line block hanging under an anchor. Subtracting them from each half-dimension
     * before dividing by the label reach is what makes the cube as large as it can be without a label
     * ever being pushed out of place: at the angles where an anchor is near an edge, the anchor plus
     * its text is exactly what fits. {@link IsoProjectorTest} checks that no rescue is needed, and
     * {@code cubeCornersAlwaysStayInsideTheView} checks the box itself is well inside.
     */
    public void setViewport(float width, float height, float labelHalfWidth,
                           float labelBlockHeight) {
        viewWidth = width;
        viewHeight = height;
        float across = (width * 0.5f - LABEL_EDGE_GAP - labelHalfWidth) / LABEL_REACH_ACROSS;
        float up = (height * 0.5f - LABEL_EDGE_GAP - labelBlockHeight) / LABEL_REACH_UP;
        scale = Math.max(1f, Math.min(across, up));
        originX = width * 0.5f;
        originY = height * 0.5f;
    }

    /** Fit for callers with no labels to place, e.g. a full-screen viewer. */
    public void setViewport(float width, float height) {
        setViewport(width, height, 0f, 0f);
    }

    /**
     * Where to put a label at {@code value} along {@code axis}, nudged back inside the view so the
     * text never hangs off an edge. {@code textHalfWidth} and {@code textHeight} are the measured
     * size of the string about to be drawn.
     */
    public void labelAnchor(int axis, float value, float textHalfWidth, float textHeight,
                           float baselineBelow, float[] out) {
        axisPoint(axis, value, out);
        // A label that technically fits but grazes the screen edge still looks broken, so keep a gap.
        float pad = 14f;
        float minX = pad + textHalfWidth, maxX = viewWidth - pad - textHalfWidth;
        if (minX <= maxX) out[0] = Math.max(minX, Math.min(maxX, out[0]));
        float minY = pad + textHeight;
        float maxY = viewHeight - pad - textHeight - baselineBelow;
        if (minY <= maxY) out[1] = Math.max(minY, Math.min(maxY, out[1]));
    }

    public float scale() {
        return scale;
    }

    /** Screen position of the cube's centre -- the point the camera orbits. */
    public float originX() {
        return originX;
    }

    public float originY() {
        return originY;
    }

    public float yaw() {
        return yaw;
    }

    public void setYaw(float yawRad) {
        yaw = yawRad;
    }

    public void addYaw(float deltaRad) {
        yaw += deltaRad;
        if (yaw > Math.PI * 2f) yaw -= (float) (Math.PI * 2f);
        if (yaw < 0f) yaw += (float) (Math.PI * 2f);
    }

    public float elevation() {
        return elev;
    }

    public void setElevation(float elevRad) {
        elev = elevRad;
    }

    /** Cube coordinates to screen. {@code out} is {screenX, screenY, depth}. */
    public void project(float x, float y, float z, float[] out) {
        float X = x - HALF, Y = y - HALF, Z = z - HALF;
        float cyaw = (float) Math.cos(yaw), syaw = (float) Math.sin(yaw);
        float ce = (float) Math.cos(elev), se = (float) Math.sin(elev);
        float rx = X * cyaw - Y * syaw;
        float ry = X * syaw + Y * cyaw;
        out[0] = originX + rx * scale;
        out[1] = originY - (ry * se + Z * ce) * scale;
        out[2] = ry * ce - Z * se;
    }

    /** True when the given face's outward normal points away from the camera, i.e. it is a far wall. */
    public boolean isFarFace(int normalAxis, int normalSign) {
        return normalDepth(normalAxis, normalSign) > 0f;
    }

    /** Component of a face normal along the camera's viewing direction. Positive points away. */
    public float normalDepth(int normalAxis, int normalSign) {
        float nx = 0f, ny = 0f, nz = 0f;
        if (normalAxis == 0) nx = normalSign;
        else if (normalAxis == 1) ny = normalSign;
        else nz = normalSign;
        float cyaw = (float) Math.cos(yaw), syaw = (float) Math.sin(yaw);
        float ce = (float) Math.cos(elev), se = (float) Math.sin(elev);
        float ry = nx * syaw + ny * cyaw;
        return ry * ce - nz * se;
    }

    /** Depth of a face's centre; larger is farther. Only meaningful together with {@link #isFarFace}. */
    public float faceDepth(int faceIndex) {
        int[] f = FACES[faceIndex];
        float[] out = new float[3];
        project(faceCenterX(f), faceCenterY(f), faceCenterZ(f), out);
        return out[2];
    }

    /**
     * A face centre is the fixed coordinate on its normal axis, with the other two at the middle of
     * the cube. These three helpers pick out that one coordinate.
     */
    private static float faceCenterX(int[] f) {
        return f[0] == 0 ? (f[1] > 0 ? SIZE : 0f) : HALF;
    }

    private static float faceCenterY(int[] f) {
        return f[0] == 1 ? (f[1] > 0 ? SIZE : 0f) : HALF;
    }

    private static float faceCenterZ(int[] f) {
        return f[0] == 2 ? (f[1] > 0 ? SIZE : 0f) : HALF;
    }

    /** Fills {@code out} with face indices that are far walls, farthest first. Returns the count. */
    public int farFacesFarthestFirst(int[] out) {
        int count = 0;
        for (int i = 0; i < FACE_COUNT; i++) {
            if (isFarFace(FACES[i][0], FACES[i][1])) out[count++] = i;
        }
        for (int i = 0; i < count; i++) {
            for (int j = i + 1; j < count; j++) {
                if (faceDepth(out[j]) > faceDepth(out[i])) {
                    int t = out[i]; out[i] = out[j]; out[j] = t;
                }
            }
        }
        return count;
    }

    /**
     * A point on one face, in the face's own plane. {@code u} and {@code v} run from 0 to
     * {@link #SIZE} along the face's two in-plane axes.
     */
    public void facePoint(int[] face, float u, float v, float[] out) {
        float x = HALF, y = HALF, z = HALF;
        float fixed = face[1] > 0 ? SIZE : 0f;
        if (face[0] == 0) x = fixed; else if (face[0] == 1) y = fixed; else z = fixed;
        if (face[2] == 0) x = u; else if (face[2] == 1) y = u; else z = u;
        if (face[3] == 0) x = v; else if (face[3] == 1) y = v; else z = v;
        project(x, y, z, out);
    }

    /** Where a unit tick sits along axis {@code axis} at position {@code value}. */
    public void axisPoint(int axis, float value, float[] out) {
        project(axis == 0 ? value : 0f, axis == 1 ? value : 0f, axis == 2 ? value : 0f, out);
    }
}
