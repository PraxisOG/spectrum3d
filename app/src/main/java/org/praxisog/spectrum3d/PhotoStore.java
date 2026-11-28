package org.praxisog.spectrum3d;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.DisplayMetrics;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * One JPEG per axis, under filesDir/photos. Photos are copied in rather than referenced, so a
 * picked file can be deleted or moved afterwards and the reading still shows its picture.
 *
 * <p>Everything is downsampled on the way in and on the way out: a phone camera JPEG is several
 * megabytes and this app only ever shows a 54dp chip or a screen-filling preview.
 */
final class PhotoStore {

    static final String[] KEYS = {"autism", "adhd", "ocd"};
    static final String[] NAMES = {"AUTISM", "ADHD", "OCD"};
    static final String[] LETTERS = {"X", "Y", "Z"};

    private static final int STORE_MAX_PX = 1600;

    private final File dir;
    private final DisplayMetrics metrics;

    PhotoStore(Context context) {
        dir = new File(context.getFilesDir(), "photos");
        metrics = context.getResources().getDisplayMetrics();
    }

    File file(int axis) {
        return new File(dir, KEYS[axis] + ".jpg");
    }

    boolean has(int axis) {
        return file(axis).isFile();
    }

    /**
     * Copies {@code src} into the slot, downscaled to {@value #STORE_MAX_PX}px on its long edge.
     *
     * @return false if the URI could not be read or was not a decodable image. The previous photo
     *         is left in place in that case, so a bad pick never destroys a good one.
     */
    boolean importUri(Context context, Uri src, int axis) {
        Bitmap scaled;
        try {
            scaled = decodeScaled(context, src, STORE_MAX_PX);
        } catch (Exception e) {
            return false;
        }
        if (scaled == null) return false;

        File target = file(axis);
        File tmp = new File(dir, target.getName() + ".tmp");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            try (OutputStream out = new FileOutputStream(tmp)) {
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)) return false;
            }
            if (target.isFile() && !target.delete()) return false;
            return tmp.renameTo(target);
        } catch (Exception e) {
            // Fall through: keep whatever was there before.
            return false;
        } finally {
            scaled.recycle();
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    boolean delete(int axis) {
        return !has(axis) || file(axis).delete();
    }

    /** A display bitmap no wider/taller than {@code reqPx}, decoded with a power-of-two sample. */
    Bitmap load(Context context, int axis, int reqPx) {
        File f = file(axis);
        if (!f.isFile()) return null;
        try {
            return decodeScaledFile(f, reqPx);
        } catch (Exception e) {
            return null;
        }
    }

    Bitmap loadForThumb(Context context, int axis) {
        return load(context, axis, (int) (72 * metrics.density));
    }

    Bitmap loadFull(Context context, int axis) {
        return load(context, axis, (int) (Math.max(metrics.widthPixels, metrics.heightPixels) * 1.2f));
    }

    private Bitmap decodeScaled(Context context, Uri src, int reqPx) throws Exception {
        InputStream boundsStream = context.getContentResolver().openInputStream(src);
        if (boundsStream == null) return null;
        int sample;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(boundsStream, null, bounds);
            sample = sampleSize(bounds.outWidth, bounds.outHeight, reqPx);
        } finally {
            boundsStream.close();
        }
        InputStream data = context.getContentResolver().openInputStream(src);
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeStream(data, null, opts);
        } finally {
            data.close();
        }
    }

    private Bitmap decodeScaledFile(File f, int reqPx) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, reqPx);
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
    }

    /** Largest power-of-two sample that still leaves the image at least {@code reqPx} wide/tall. */
    private static int sampleSize(int w, int h, int reqPx) {
        int longest = Math.max(w, h);
        if (longest <= 0) return 1;
        int sample = 1;
        while (longest / (sample * 2) >= reqPx && sample < 32) sample *= 2;
        return sample;
    }
}
