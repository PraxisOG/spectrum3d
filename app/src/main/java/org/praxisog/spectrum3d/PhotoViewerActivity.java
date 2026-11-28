package org.praxisog.spectrum3d;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Full-screen photo for one axis. Tap anywhere to close; there is nowhere else to be. */
public final class PhotoViewerActivity extends Activity {

    static final String EXTRA_AXIS = "axis";

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);

        final int axis = getIntent().getIntExtra(EXTRA_AXIS, 0);
        PhotoStore store = new PhotoStore(this);
        Bitmap bitmap = store.loadFull(this, axis);

        float density = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setClickable(true);
        root.setOnClickListener(v -> finish());

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
        }
        root.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView caption = new TextView(this);
        caption.setText(tapToClose(axis));
        caption.setTextColor(0xFF9AA7B8);
        caption.setTextSize(12f);
        caption.setLetterSpacing(0.10f);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        caption.setPadding((int) (16 * density), (int) (14 * density), (int) (16 * density), 0);
        FrameLayout.LayoutParams capParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capParams.gravity = Gravity.TOP;
        root.addView(caption, capParams);

        setContentView(root);
    }

    private String tapToClose(int axis) {
        int safe = axis < 0 || axis > 2 ? 0 : axis;
        return PhotoStore.NAMES[safe] + " · " + getString(R.string.tap_to_close);
    }
}
