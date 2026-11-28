package org.praxisog.spectrum3d;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

/**
 * The cube. A 10x10x10 positive octant drawn as a wireframe box whose three far walls carry the
 * grid, with the family reading plotted as one glowing point inside it.
 *
 * <p>The geometry lives in {@link IsoProjector}, which is plain Java and therefore unit-testable;
 * this class is only paints, animation and touch. The box is transparent and we draw only the three
 * faces pointing away from the camera, so the "corner of the room" is always behind the point,
 * which is what keeps depth legible while it turns.
 *
 * <p>Drag anywhere to steer: horizontal drags orbit, vertical drags change the elevation, and
 * releasing with a flick leaves a decaying spin. Auto-rotation resumes once the finger is up.
 */
public final class SpectrumView extends View {

    private static final int STEP_MS = 1000 / 30;      // slow spin, so 30 fps is plenty
    private static final float DRAG_YAW = 0.011f;      // rad per px horizontally
    private static final float DRAG_ELEV = 0.008f;     // rad per px vertically
    private static final float MIN_ELEV = (float) Math.toRadians(6f);
    private static final float MAX_ELEV = (float) Math.toRadians(84f);

    private final IsoProjector cam = new IsoProjector();
    private final int[] axisColors = new int[3];

    private final float spinRate = (float) Math.toRadians(11);   // slow, unhurried
    private float flingYaw;
    private boolean autoRotate = true;
    private boolean dragging;

    private int vx = 5, vy = 5, vz = 5;

    /** Names written at the arrow tips; MainActivity supplies the ones from resources. */
    private String[] axisNames = {"AUTISM", "ADHD", "OCD"};

    /**
     * Half the widest axis name, in px, measured once against the label paint. The viewport fit
     * reserves this much on each side so that a label never has to be shoved out of position.
     */
    private float labelHalfWidth;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridFaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridStrong = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint drop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valueText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointText = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Dark stroke drawn under the point label so it stays readable over the halo and the grid. */
    private final Paint pointOutline = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] p = new float[3];
    private final float[] q = new float[3];
    private final float[] scratch = new float[3];
    private final int[] farFaces = new int[IsoProjector.FACE_COUNT];

    private boolean animating;
    private long lastFrameNs;
    private float pending;

    private VelocityTracker tracker;
    private float lastX, lastY;

    public SpectrumView(Context context) {
        this(context, null);
    }

    public SpectrumView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SpectrumView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = getResources().getDisplayMetrics().density;

        axisColors[0] = 0xFF38BDF8;   // X, autism
        axisColors[1] = 0xFFF472B6;   // Y, ADHD
        axisColors[2] = 0xFFA3E635;   // Z, OCD

        gridFaint.setColor(0x1FFFFFFF);
        gridFaint.setStrokeWidth(0.8f * density);
        gridStrong.setColor(0x5CFFFFFF);
        gridStrong.setStrokeWidth(1.1f * density);
        outline.setColor(0x40FFFFFF);
        outline.setStrokeWidth(1.4f * density);
        axisLine.setStrokeWidth(2.4f * density);
        axisLine.setStrokeCap(Paint.Cap.ROUND);
        drop.setStrokeWidth(1.4f * density);
        drop.setPathEffect(new DashPathEffect(new float[] {5f * density, 4f * density}, 0f));
        dot.setStrokeWidth(2f * density);
        core.setColor(Color.WHITE);
        halo.setStyle(Paint.Style.FILL);

        label.setColor(0xFFE7EDF5);
        label.setTextAlign(Paint.Align.CENTER);
        label.setFakeBoldText(true);
        label.setLetterSpacing(0.10f);
        label.setTextSize(11f * density);
        valueText.setTextAlign(Paint.Align.CENTER);
        valueText.setTextSize(11f * density);
        pointText.setColor(0xFFD6DEE9);
        pointText.setTextAlign(Paint.Align.CENTER);
        pointText.setTextSize(10f * density);
        pointText.setTypeface(Typeface.MONOSPACE);
        pointOutline.set(pointText);
        pointOutline.setStyle(Paint.Style.STROKE);
        pointOutline.setStrokeWidth(4.5f * density);
        pointOutline.setStrokeJoin(Paint.Join.ROUND);
        pointOutline.setColor(0xF0070B11);

        measureLabelWidth();
        setClickable(true);
    }

    /**
     * Names to write at the arrow tips. Re-measured here because the fit in {@link IsoProjector}
     * reserves room for them: a longer name means a slightly smaller cube, and that is the deal.
     */
    public void setAxisNames(String[] names) {
        if (names == null || names.length != 3) return;
        axisNames = names.clone();
        measureLabelWidth();
        invalidate();
    }

    private void measureLabelWidth() {
        float half = 0f;
        for (String name : axisNames) half = Math.max(half, label.measureText(name) / 2f);
        labelHalfWidth = half;
    }

    public void setValues(int x, int y, int z) {
        vx = clampValue(x);
        vy = clampValue(y);
        vz = clampValue(z);
        invalidate();
    }

    public void setAutoRotate(boolean on) {
        autoRotate = on;
        invalidate();
    }

    public boolean isAutoRotate() {
        return autoRotate;
    }

    private static int clampValue(int v) {
        return v < 1 ? 1 : (v > 10 ? 10 : v);
    }

    // ---------------------------------------------------------------- animation

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startLoop();
    }

    @Override
    protected void onDetachedFromWindow() {
        animating = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) startLoop();
        else animating = false;
    }

    private void startLoop() {
        if (animating) return;
        animating = true;
        lastFrameNs = 0L;
        pending = 0f;
        postOnAnimation(ticker);
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!animating) return;
            long now = System.nanoTime();
            float dt = lastFrameNs == 0L ? 0f : (now - lastFrameNs) * 1e-9f;
            lastFrameNs = now;
            if (dt > 0.1f) dt = 0.1f;         // a resumed or throttled loop must not jump
            pending += dt;
            if (pending * 1000f >= STEP_MS) {
                step(pending);
                pending = 0f;
                invalidate();
            }
            postOnAnimation(this);
        }
    };

    private void step(float dt) {
        if (Math.abs(flingYaw) > 0.0004f) {
            cam.addYaw(flingYaw * dt);
            flingYaw *= (float) Math.pow(0.035, dt);   // ~96.5% bled off per second
            if (Math.abs(flingYaw) <= 0.0004f) flingYaw = 0f;
        }
        if (autoRotate && !dragging) cam.addYaw(spinRate * dt);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        // Reserve the labels' own width before fitting, so a label is never pushed aside later.
        cam.setViewport(w, h, labelHalfWidth, label.getTextSize() + 14f * dp());

        // A soft pool of light behind the cube, so it reads as an object rather than a wireframe.
        bg.setShader(new RadialGradient(cam.originX(), cam.originY(), cam.scale() * 8.5f,
                new int[] {0x2A2E4A, 0x14203050, 0x00000000},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, bg);

        drawFarWalls(canvas);
        drawAxes(canvas);
        drawDrops(canvas);
        drawMarker(canvas);
    }

    private void drawFarWalls(Canvas canvas) {
        // Only the faces pointing away from the camera, farthest first, so the grid always sits
        // behind the plotted point however far the box has turned.
        int count = cam.farFacesFarthestFirst(farFaces);
        for (int i = 0; i < count; i++) {
            int[] face = IsoProjector.FACES[farFaces[i]];
            for (int k = 0; k <= (int) IsoProjector.SIZE; k++) {
                Paint paint = (k % 5 == 0) ? gridStrong : gridFaint;
                cam.facePoint(face, k, 0f, p);
                cam.facePoint(face, k, IsoProjector.SIZE, q);
                canvas.drawLine(p[0], p[1], q[0], q[1], paint);
                cam.facePoint(face, 0f, k, p);
                cam.facePoint(face, IsoProjector.SIZE, k, q);
                canvas.drawLine(p[0], p[1], q[0], q[1], paint);
            }
            // Outline: the silhouette plus the edges meeting at the far corner.
            cam.facePoint(face, 0f, 0f, p);
            float sx = p[0], sy = p[1];
            cam.facePoint(face, IsoProjector.SIZE, 0f, q);
            canvas.drawLine(sx, sy, q[0], q[1], outline);
            sx = q[0]; sy = q[1];
            cam.facePoint(face, IsoProjector.SIZE, IsoProjector.SIZE, q);
            canvas.drawLine(sx, sy, q[0], q[1], outline);
            sx = q[0]; sy = q[1];
            cam.facePoint(face, 0f, IsoProjector.SIZE, q);
            canvas.drawLine(sx, sy, q[0], q[1], outline);
            canvas.drawLine(q[0], q[1], p[0], p[1], outline);
        }
    }

    private void drawAxes(Canvas canvas) {
        cam.project(0, 0, 0, p);
        float originX = p[0], originY = p[1];
        String[] letters = {"X", "Y", "Z"};
        int[] vals = {vx, vy, vz};

        for (int i = 0; i < 3; i++) {
            axisLine.setColor(axisColors[i]);
            axisLine.setAlpha(220);
            cam.axisPoint(i, IsoProjector.SIZE, q);
            canvas.drawLine(originX, originY, q[0], q[1], axisLine);

            // Unit ticks, longer every 5, so a reading can be eyeballed off the box.
            for (int k = 1; k <= (int) IsoProjector.SIZE; k++) {
                cam.axisPoint(i, k, scratch);
                float dx = scratch[0] - originX, dy = scratch[1] - originY;
                float len = (float) Math.hypot(dx, dy);
                if (len < 1f) continue;
                float nx = -dy / len, ny = dx / len;
                float half = (k % 5 == 0) ? 8f : 5f;
                Paint tick = (k % 5 == 0) ? gridStrong : gridFaint;
                canvas.drawLine(scratch[0] - nx * half, scratch[1] - ny * half,
                        scratch[0] + nx * half, scratch[1] + ny * half, tick);
            }

            // A filled disc sitting on the axis at the value it is currently set to.
            cam.axisPoint(i, vals[i], scratch);
            dot.setColor(axisColors[i]);
            canvas.drawCircle(scratch[0], scratch[1], 5f * dp(), dot);

            // Name and reading, parked just beyond the arrow tip. The fit already reserved room for
            // this much text; the clamp is only a safety net for a name that outgrows the box.
            String name = axisNames[i];
            cam.labelAnchor(i, IsoProjector.SIZE * IsoProjector.LABEL_OFFSET,
                    label.measureText(name) / 2f,
                    label.getTextSize(), 14f * dp(), scratch);
            label.setColor(axisColors[i]);
            canvas.drawText(name, scratch[0], scratch[1], label);
            valueText.setColor(axisColors[i]);
            valueText.setAlpha(190);
            canvas.drawText(letters[i] + " " + vals[i] + "/10", scratch[0],
                    scratch[1] + 14f * dp(), valueText);
        }
    }

    private void drawDrops(Canvas canvas) {
        cam.project(vx, vy, vz, p);
        float r = 3.2f * dp();

        drop.setColor(axisColors[2]);
        drop.setAlpha(150);               // straight down to the floor, along Z
        cam.project(vx, vy, 0f, q);
        canvas.drawLine(p[0], p[1], q[0], q[1], drop);
        dot.setColor(axisColors[2]);
        canvas.drawCircle(q[0], q[1], r, dot);

        drop.setColor(axisColors[1]);
        drop.setAlpha(150);               // back to the y=0 wall, along Y
        cam.project(vx, 0f, vz, q);
        canvas.drawLine(p[0], p[1], q[0], q[1], drop);
        dot.setColor(axisColors[1]);
        canvas.drawCircle(q[0], q[1], r, dot);

        drop.setColor(axisColors[0]);
        drop.setAlpha(150);               // across to the x=0 wall, along X
        cam.project(0f, vy, vz, q);
        canvas.drawLine(p[0], p[1], q[0], q[1], drop);
        dot.setColor(axisColors[0]);
        canvas.drawCircle(q[0], q[1], r, dot);
    }

    private void drawMarker(Canvas canvas) {
        cam.project(vx, vy, vz, p);
        float haloRadius = 20f * dp();
        halo.setShader(new RadialGradient(p[0], p[1], haloRadius,
                new int[] {0x66FFFFFF, 0x22FFFFFF, 0x00FFFFFF},
                new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(p[0], p[1], haloRadius, halo);

        // drawDrops leaves the shared dot paint at part alpha for the landing points; the marker
        // ring wants to be solid.
        dot.setAlpha(255);
        dot.setStyle(Paint.Style.STROKE);
        dot.setColor(Color.WHITE);
        dot.setStrokeWidth(2f * dp());
        canvas.drawCircle(p[0], p[1], 8f * dp(), dot);
        dot.setStyle(Paint.Style.FILL);
        canvas.drawCircle(p[0], p[1], 5f * dp(), core);

        // Readings under the marker, clear of the halo, stroked dark so the label survives being
        // laid over a wall grid or the glow itself.
        String readings = "P " + vx + "·" + vy + "·" + vz;
        float labelY = p[1] + haloRadius + 13f * dp();
        canvas.drawText(readings, p[0], labelY, pointOutline);
        canvas.drawText(readings, p[0], labelY, pointText);
    }

    private float dp() {
        return getResources().getDisplayMetrics().density;
    }

    // ---------------------------------------------------------------- touch

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                flingYaw = 0f;
                lastX = event.getX();
                lastY = event.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (tracker != null) tracker.recycle();
                tracker = VelocityTracker.obtain();
                tracker.addMovement(event);
                return true;

            case MotionEvent.ACTION_MOVE:
                if (tracker != null) tracker.addMovement(event);
                float dx = event.getX() - lastX;
                float dy = event.getY() - lastY;
                lastX = event.getX();
                lastY = event.getY();
                cam.addYaw(dx * DRAG_YAW);
                float elev = cam.elevation() - dy * DRAG_ELEV;
                cam.setElevation(Math.max(MIN_ELEV, Math.min(MAX_ELEV, elev)));
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (tracker != null) {
                    tracker.addMovement(event);
                    tracker.computeCurrentVelocity(1000);
                    flingYaw = tracker.getXVelocity() * DRAG_YAW;
                    tracker.recycle();
                    tracker = null;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return performClick();

            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
