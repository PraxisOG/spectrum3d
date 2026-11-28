package org.praxisog.spectrum3d;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Three sliders, one cube. X is autism, Y is ADHD, Z is OCD, each 1..10, and each axis can carry a
 * photo of its own -- taken on the spot or picked from files. Values persist; so do the photos.
 *
 * <p>Deliberately permission-free: capture writes straight into MediaStore via the camera app, and
 * picking goes through the Storage Access Framework. Nothing here needs to own your gallery.
 */
public final class MainActivity extends Activity {

    private static final String PREFS = "readings";
    private static final String KEY_VALUE = "value_";
    private static final String KEY_SPIN = "spin";

    private static final int REQ_CAMERA = 100;   // + axis index
    private static final int REQ_FILE = 200;     // + axis index
    private static final int DEFAULT = 4;        // slider position for a reading of 5

    private final SeekBar[] seeks = new SeekBar[3];
    private final TextView[] labels = new TextView[3];
    private final ImageView[] photos = new ImageView[3];
    private final Bitmap[] thumbs = new Bitmap[3];

    private SpectrumView graph;
    private PhotoStore store;
    private SharedPreferences prefs;

    private Uri pendingShot;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        setContentView(R.layout.activity_main);

        store = new PhotoStore(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        graph = findViewById(R.id.graph);
        // The view writes these at the arrow tips and reserves their width when fitting the cube, so
        // the captions come from resources here rather than being hardcoded twice.
        graph.setAxisNames(new String[] {
                getString(R.string.axis_autism), getString(R.string.axis_adhd),
                getString(R.string.axis_ocd)});
        seeks[0] = findViewById(R.id.seekAutism);
        seeks[1] = findViewById(R.id.seekAdhd);
        seeks[2] = findViewById(R.id.seekOcd);
        labels[0] = findViewById(R.id.valAutism);
        labels[1] = findViewById(R.id.valAdhd);
        labels[2] = findViewById(R.id.valOcd);
        photos[0] = findViewById(R.id.photoAutism);
        photos[1] = findViewById(R.id.photoAdhd);
        photos[2] = findViewById(R.id.photoOcd);

        for (int i = 0; i < 3; i++) {
            final int axis = i;
            seeks[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    prefs.edit().putInt(KEY_VALUE + PhotoStore.KEYS[axis], progress).apply();
                    pushValues();
                }

                @Override public void onStartTrackingTouch(SeekBar bar) { }

                @Override public void onStopTrackingTouch(SeekBar bar) { }
            });
            photos[i].setOnClickListener(v -> showPhotoMenu(axis));
        }

        findViewById(R.id.btnReset).setOnClickListener(v -> setAll(DEFAULT));
        findViewById(R.id.btnShuffle).setOnClickListener(v -> setAll((int) (Math.random() * 10)));

        TextView spin = findViewById(R.id.btnSpin);
        graph.setAutoRotate(prefs.getBoolean(KEY_SPIN, true));
        spin.setText(graph.isAutoRotate() ? R.string.spin_on : R.string.spin_off);
        spin.setOnClickListener(v -> {
            boolean on = !graph.isAutoRotate();
            graph.setAutoRotate(on);
            prefs.edit().putBoolean(KEY_SPIN, on).apply();
            spin.setText(on ? R.string.spin_on : R.string.spin_off);
        });

        for (int i = 0; i < 3; i++) {
            seeks[i].setProgress(prefs.getInt(KEY_VALUE + PhotoStore.KEYS[i], DEFAULT));
            refreshThumb(i);
        }
        pushValues();
    }

    @Override
    protected void onDestroy() {
        for (int i = 0; i < 3; i++) {
            if (thumbs[i] != null) {
                thumbs[i].recycle();
                thumbs[i] = null;
            }
        }
        super.onDestroy();
    }

    /** Sliders are 0..9; the graph and the labels are 1..10. */
    private void pushValues() {
        graph.setValues(seeks[0].getProgress() + 1, seeks[1].getProgress() + 1, seeks[2].getProgress() + 1);
        for (int i = 0; i < 3; i++) {
            labels[i].setText(getString(R.string.reading_format, PhotoStore.LETTERS[i],
                    seeks[i].getProgress() + 1));
        }
    }

    private void setAll(int progress) {
        for (SeekBar seek : seeks) seek.setProgress(progress);
    }

    // ---------------------------------------------------------------- photos

    private void showPhotoMenu(int axis) {
        boolean has = store.has(axis);
        String[] items = has
                ? new String[] { "Take a photo", "Choose from files", "View photo", "Remove photo" }
                : new String[] { "Take a photo", "Choose from files" };

        new AlertDialog.Builder(this)
                .setTitle(PhotoStore.NAMES[axis] + " photo")
                .setItems(items, (dialog, which) -> {
                    if (!has) {
                        if (which == 0) launchCamera(axis); else launchPicker(axis);
                        return;
                    }
                    switch (which) {
                        case 0: launchCamera(axis); break;
                        case 1: launchPicker(axis); break;
                        case 2: viewPhoto(axis); break;
                        default: removePhoto(axis); break;
                    }
                })
                .show();
    }

    private void launchCamera(int axis) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,
                "spectrum3d_" + PhotoStore.KEYS[axis] + "_" + System.currentTimeMillis() + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Spectrum 3D");

        Uri target;
        try {
            target = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        } catch (Exception e) {
            target = null;
        }
        if (target == null) {
            toast(R.string.photo_failed);
            return;
        }

        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, target);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (intent.resolveActivity(getPackageManager()) == null) {
            getContentResolver().delete(target, null, null);
            toast(R.string.no_camera);
            return;
        }
        pendingShot = target;
        startActivityForResult(intent, REQ_CAMERA + axis);
    }

    private void launchPicker(int axis) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (intent.resolveActivity(getPackageManager()) == null) {
            toast(R.string.photo_failed);
            return;
        }
        startActivityForResult(intent, REQ_FILE + axis);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        boolean camera = requestCode >= REQ_CAMERA && requestCode < REQ_FILE;
        boolean file = requestCode >= REQ_FILE && requestCode < REQ_FILE + 3;
        if (!camera && !file) return;

        int axis = camera ? requestCode - REQ_CAMERA : requestCode - REQ_FILE;
        Uri src = camera ? pendingShot : (data == null ? null : data.getData());
        pendingShot = null;

        if (resultCode != RESULT_OK || src == null) return;
        if (store.importUri(this, src, axis)) {
            refreshThumb(axis);
        } else {
            toast(R.string.photo_failed);
        }
    }

    private void viewPhoto(int axis) {
        startActivity(new Intent(this, PhotoViewerActivity.class)
                .putExtra(PhotoViewerActivity.EXTRA_AXIS, axis));
    }

    private void removePhoto(int axis) {
        if (store.delete(axis)) {
            refreshThumb(axis);
            toast(R.string.photo_removed);
        }
    }

    private void refreshThumb(int axis) {
        if (thumbs[axis] != null) {
            thumbs[axis].recycle();
            thumbs[axis] = null;
        }
        Bitmap bitmap = store.loadForThumb(this, axis);
        if (bitmap != null) {
            thumbs[axis] = bitmap;
            photos[axis].setImageBitmap(bitmap);
        } else {
            photos[axis].setImageResource(R.drawable.ic_add_photo);
        }
    }

    private void toast(int stringRes) {
        Toast.makeText(this, stringRes, Toast.LENGTH_SHORT).show();
    }
}
