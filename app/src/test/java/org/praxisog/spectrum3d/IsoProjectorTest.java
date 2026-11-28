package org.praxisog.spectrum3d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The geometry contract, tested on a plain JVM because {@link IsoProjector} has no Android in it.
 *
 * <p>These are the properties the drawing code leans on: exactly three walls are ever drawn, they
 * are always the far ones, the isometric angle really is isometric, and nothing -- corners, arrow
 * tips or axis labels -- ever leaves the view as the cube turns.
 */
public class IsoProjectorTest {

    private static final float EPS = 1e-3f;

    private static float[] project(IsoProjector cam, float x, float y, float z) {
        float[] out = new float[3];
        cam.project(x, y, z, out);
        return out;
    }

    @Test
    public void farWallCountTracksTheFacesThatAreActuallyTurnedAway() {
        int[] far = new int[IsoProjector.FACE_COUNT];
        for (int deg = 0; deg < 360; deg++) {
            IsoProjector cam = new IsoProjector((float) Math.toRadians(deg), isoElev());

            // At 0, 90, 180 and 270 degrees a pair of walls is exactly edge-on: neither toward nor
            // away, and drawing one would only produce a line. Anywhere else there are three. The
            // float rounding at an exact right angle is the order of 1e-8, which is why the
            // axis-aligned angles are asserted loosely -- the difference is invisible on screen.
            int count = cam.farFacesFarthestFirst(far);
            if (deg % 90 == 0) {
                assertTrue("at least two walls at yaw " + deg + ", got " + count, count >= 2);
            } else {
                assertEquals("three far walls at yaw " + deg, 3, count);
            }

            // Farthest first, always.
            for (int i = 1; i < count; i++) {
                assertTrue("depths must descend at yaw " + deg,
                        cam.faceDepth(far[i - 1]) >= cam.faceDepth(far[i]) - EPS);
            }
            // Every listed face really does face away, and no listed face is repeated.
            boolean[] seen = new boolean[IsoProjector.FACE_COUNT];
            for (int i = 0; i < count; i++) {
                int[] f = IsoProjector.FACES[far[i]];
                assertTrue(cam.isFarFace(f[0], f[1]));
                assertTrue("face listed twice", !seen[far[i]]);
                seen[far[i]] = true;
            }
            // And nothing facing the camera slipped into the list.
            for (int i = 0; i < IsoProjector.FACE_COUNT; i++) {
                int[] f = IsoProjector.FACES[i];
                boolean listed = false;
                for (int j = 0; j < count; j++) listed |= far[j] == i;
                if (!cam.isFarFace(f[0], f[1])) {
                    assertTrue("near wall listed at yaw " + deg, !listed);
                }
            }
        }
    }

    @Test
    public void farFaceSelectionAgreesWithMeasuredDepth() {
        // normalDepth() is derived from the camera normal; project() is derived from the rotation
        // matrices. Checking that a face is "far" exactly when its centre measures farther than the
        // cube's centre catches a sign slip in either derivation, without trusting either one alone.
        for (int deg = 0; deg < 360; deg += 7) {
            IsoProjector cam = new IsoProjector((float) Math.toRadians(deg), isoElev());
            cam.setViewport(1080f, 1400f);
            for (int i = 0; i < IsoProjector.FACE_COUNT; i++) {
                int[] f = IsoProjector.FACES[i];
                boolean byNormal = cam.isFarFace(f[0], f[1]);
                boolean byDepth = cam.faceDepth(i) > 0f;
                assertEquals("face " + f[0] + "/" + f[1] + " at yaw " + deg, byNormal, byDepth);
            }
        }
    }

    @Test
    public void isometricAngleKeepsTheThreeVisibleEdgesEqualAndSymmetric() {
        // At the isometric elevation, the corner nearest the camera has three edges that project to
        // equal-length screen vectors 120 degrees apart. That symmetry is the whole reason the cube
        // looks like a cube rather than a leaning box.
        IsoProjector cam = new IsoProjector((float) Math.toRadians(45f), isoElev());
        cam.setViewport(1080f, 1400f);

        // With yaw 45 deg the nearest corner is (0, 0, SIZE): smallest ry and largest z.
        float[] corner = project(cam, 0f, 0f, IsoProjector.SIZE);
        float[][] tips = {
                {IsoProjector.SIZE, 0f, IsoProjector.SIZE},
                {0f, IsoProjector.SIZE, IsoProjector.SIZE},
                {0f, 0f, 0f},
        };

        float[] len = new float[3];
        float[][] dir = new float[3][2];
        for (int i = 0; i < 3; i++) {
            float[] t = project(cam, tips[i][0], tips[i][1], tips[i][2]);
            dir[i][0] = t[0] - corner[0];
            dir[i][1] = t[1] - corner[1];
            len[i] = (float) Math.hypot(dir[i][0], dir[i][1]);
        }
        assertEquals("edge lengths must match", len[0], len[1], len[0] * 1e-3f);
        assertEquals("edge lengths must match", len[0], len[2], len[0] * 1e-3f);

        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            double cos = (dir[i][0] * dir[j][0] + dir[i][1] * dir[j][1]) / (len[i] * len[j]);
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cos))));
            assertEquals("edges " + i + "/" + j, 120.0, angle, 0.5);
        }
    }

    @Test
    public void cubeCornersAlwaysStayInsideTheView() {
        // Both the portrait graph area and a short landscape one.
        float[][] viewports = {{1080f, 1400f}, {1080f, 900f}, {2400f, 1000f}};
        for (float[] vp : viewports) {
            IsoProjector cam = new IsoProjector();
            cam.setViewport(vp[0], vp[1]);
            float margin = 12f;
            for (int deg = 0; deg < 360; deg += 3) {
                cam.setYaw((float) Math.toRadians(deg));
                for (int i = 0; i < 8; i++) {
                    float x = (i & 1) == 0 ? 0f : IsoProjector.SIZE;
                    float y = (i & 2) == 0 ? 0f : IsoProjector.SIZE;
                    float z = (i & 4) == 0 ? 0f : IsoProjector.SIZE;
                    float[] s = project(cam, x, y, z);
                    assertTrue("corner off left at yaw " + deg + " vp " + vp[0] + "x" + vp[1]
                                    + ": " + s[0], s[0] >= margin && s[0] <= vp[0] - margin);
                    assertTrue("corner off vertically at yaw " + deg + " vp " + vp[0] + "x" + vp[1]
                                    + ": " + s[1], s[1] >= margin && s[1] <= vp[1] - margin);
                }
            }
        }
    }

    @Test
    public void axisLabelsStayInsideTheView() {
        // The fit reserves room for the labels, so they should land where the geometry wants them and
        // never need rescuing. Two things are asserted: never off screen, and barely ever moved.
        float[][] viewports = {{1080f, 1400f}, {1080f, 900f}, {2400f, 1000f}};
        float halfText = 80f;      // "AUTISM" in bold at 11sp on a 420dpi phone, roughly
        float textHeight = 30f;
        float secondLine = 40f;
        for (float[] vp : viewports) {
            IsoProjector cam = new IsoProjector();
            cam.setViewport(vp[0], vp[1], halfText, textHeight + secondLine);
            float worst = 0f;
            for (int deg = 0; deg < 360; deg += 3) {
                cam.setYaw((float) Math.toRadians(deg));
                float[] raw = new float[3];
                float[] anchor = new float[3];
                for (int axis = 0; axis < 3; axis++) {
                    cam.axisPoint(axis, IsoProjector.SIZE * IsoProjector.LABEL_OFFSET, raw);
                    float rawX = raw[0], rawY = raw[1];
                    cam.labelAnchor(axis, IsoProjector.SIZE * IsoProjector.LABEL_OFFSET,
                            halfText, textHeight, secondLine, anchor);
                    assertTrue("axis " + axis + " label left the view at yaw " + deg,
                            anchor[0] >= halfText && anchor[0] <= vp[0] - halfText
                                    && anchor[1] >= textHeight
                                    && anchor[1] <= vp[1] - textHeight - secondLine);
                    worst = Math.max(worst, Math.abs(rawX - anchor[0]));
                    worst = Math.max(worst, Math.abs(rawY - anchor[1]));
                }
            }
            assertTrue("labels needed " + worst + "px of rescue in " + vp[0] + "x" + vp[1]
                    + "; the fit is not reserving enough", worst <= 8f);
        }
    }

    @Test
    public void plottedPointIsAlwaysInFrontOfTheWallsBehindIt() {
        int[] far = new int[IsoProjector.FACE_COUNT];
        for (int deg = 0; deg < 360; deg += 5) {
            IsoProjector cam = new IsoProjector((float) Math.toRadians(deg), isoElev());
            cam.setViewport(1080f, 1400f);
            int count = cam.farFacesFarthestFirst(far);
            float centerDepth = project(cam, 5f, 5f, 5f)[2];
            for (int i = 0; i < count; i++) {
                assertTrue("drawn wall must be behind the centre at yaw " + deg,
                        cam.faceDepth(far[i]) > centerDepth);
            }
        }
    }

    @Test
    public void everyReadingProjectsInsideTheBox() {
        // The projection is affine, so a point inside the cube must land inside the silhouette of
        // the projected corners. Any reading, any angle.
        IsoProjector cam = new IsoProjector();
        cam.setViewport(1080f, 1400f);
        for (int x = 1; x <= 10; x++) {
            for (int y = 1; y <= 10; y += 3) {
                for (int z = 1; z <= 10; z += 3) {
                    for (int deg = 0; deg < 360; deg += 30) {
                        cam.setYaw((float) Math.toRadians(deg));
                        float[] point = project(cam, x, y, z);
                        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
                        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                        for (int i = 0; i < 8; i++) {
                            float[] c = project(cam,
                                    (i & 1) == 0 ? 0f : IsoProjector.SIZE,
                                    (i & 2) == 0 ? 0f : IsoProjector.SIZE,
                                    (i & 4) == 0 ? 0f : IsoProjector.SIZE);
                            minX = Math.min(minX, c[0]);
                            maxX = Math.max(maxX, c[0]);
                            minY = Math.min(minY, c[1]);
                            maxY = Math.max(maxY, c[1]);
                        }
                        assertTrue("reading " + x + "/" + y + "/" + z + " at yaw " + deg
                                        + " left the silhouette",
                                point[0] >= minX - EPS && point[0] <= maxX + EPS
                                        && point[1] >= minY - EPS && point[1] <= maxY + EPS);
                    }
                }
            }
        }
    }

    @Test
    public void yawStaysWrappedAcrossTheWholeCircle() {
        IsoProjector cam = new IsoProjector();
        for (int i = 0; i < 5000; i++) cam.addYaw(0.5f);
        assertTrue(cam.yaw() >= 0f && cam.yaw() < (float) (Math.PI * 2));
        for (int i = 0; i < 5000; i++) cam.addYaw(-0.5f);
        assertTrue(cam.yaw() >= 0f && cam.yaw() < (float) (Math.PI * 2));
    }

    @Test
    public void facePointStaysOnItsOwnPlane() {
        IsoProjector cam = new IsoProjector((float) Math.toRadians(20f), isoElev());
        cam.setViewport(1080f, 1400f);
        for (int[] f : IsoProjector.FACES) {
            float[] out = new float[3];
            cam.facePoint(f, 3f, 7f, out);
            // Project the same three coordinates by hand and demand the same screen point.
            float x = 5f, y = 5f, z = 5f;
            float fixed = f[1] > 0 ? IsoProjector.SIZE : 0f;
            if (f[0] == 0) x = fixed; else if (f[0] == 1) y = fixed; else z = fixed;
            if (f[2] == 0) x = 3f; else if (f[2] == 1) y = 3f; else z = 3f;
            if (f[3] == 0) x = 7f; else if (f[3] == 1) y = 7f; else z = 7f;
            float[] manual = project(cam, x, y, z);
            assertEquals(manual[0], out[0], EPS);
            assertEquals(manual[1], out[1], EPS);
        }
    }

    private static float isoElev() {
        return (float) Math.toRadians(IsoProjector.ISO_ELEV_DEG);
    }
}
