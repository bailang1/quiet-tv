package home.quiet.tv;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/**
 * 在线视频壁纸：Apple TV 航拍短片。
 * 目录来自 assets/aerials.json（Aerial Views，MIT），影片与缩略图来自 Apple 的 sylvan.apple.com。
 * 选中后先下载到电视，再走与本地视频相同的导入管线，成为普通自定义动态壁纸。
 */
public final class AerialWallpaperActivity extends androidx.activity.ComponentActivity {
    private final ExecutorService worker = home.quiet.tv.core.QuietExecutors.serial("quiet-aerial-wallpaper", 30);
    private final ExecutorService thumbs = home.quiet.tv.core.QuietExecutors.pool("quiet-aerial-thumbnails", 4, 30);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> images = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private volatile boolean closed, cancelled, busy;
    private volatile long downloaded, total;
    private volatile String activeLabel = "";
    private List<AerialCatalog.Film> films;
    private GridView grid;
    private LinearLayout root;
    private TextView status;
    private float unit;

    private final Runnable progress = new Runnable() {
        @Override public void run() {
            if (closed || !busy) return;
            long done = downloaded, all = total;
            String text = "正在下载  " + activeLabel + "  " + megabytes(done);
            if (all > 0) text += " / " + megabytes(all);
            status.setText(text);
            main.postDelayed(this, 500);
        }
    };

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        BackNavigation.install(this, this::finish);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        unit = getResources().getDisplayMetrics().widthPixels / 960f;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(32), px(20), px(32), px(20));
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        KeyFeedback.Button back = new KeyFeedback.Button(this);
        back.setText("返回");
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView heading = new TextView(this);
        heading.setText("在线视频壁纸 · Apple 航拍");
        heading.setTextColor(UiPalette.TEXT);
        heading.setTextSize(24);
        heading.setPadding(px(16), 0, 0, 0);
        header.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(header);

        status = new TextView(this);
        status.setTextColor(UiPalette.SECONDARY);
        status.setTextSize(17);
        status.setPadding(0, px(8), 0, px(8));
        status.setText("缩略图目录来自 Aerial Views（MIT），影片与缩略图来自 Apple。选择后先下载到电视，再设为动态壁纸。");
        root.addView(status);

        films = AerialCatalog.films(this);
        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(px(12));
        grid.setVerticalSpacing(px(12));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(new ColorDrawable(0x55333333));
        grid.setFocusable(true);
        grid.setAdapter(new FilmsAdapter());
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        grid.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < films.size()) download(films.get(position));
        });
        if (films.isEmpty()) status.setText("航拍目录为空。");
        else { grid.requestFocus(); }
    }

    private int px(float value) { return Math.round(value * unit); }

    private static String megabytes(long bytes) { return String.format(Locale.US, "%.1f MB", bytes / 1048576.0); }

    private static String label(AerialCatalog.Film film) { return film.captionAt(0); }

    private static String safeName(String text) {
        String name = text.replaceAll("[\\\\/:*?\"<>|\\r\\n]", " ").trim();
        return name.isEmpty() ? "aerial" : (name.length() > 60 ? name.substring(0, 60) : name);
    }

    private final class FilmsAdapter extends BaseAdapter {
        @Override public int getCount() { return films.size(); }
        @Override public Object getItem(int position) { return films.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convert, ViewGroup parent) {
            Cell cell;
            if (convert instanceof Cell) cell = (Cell) convert;
            else cell = new Cell();
            AerialCatalog.Film film = films.get(position);
            cell.label.setText(label(film));
            String url = film.preview;
            cell.image.setTag(url);
            Bitmap bitmap = url.isEmpty() ? null : images.get(url);
            if (bitmap != null) cell.image.setImageBitmap(bitmap);
            else {
                cell.image.setImageDrawable(new ColorDrawable(0xff15171c));
                if (!url.isEmpty()) submitThumb(url, cell.image);
            }
            return cell;
        }
    }

    private final class Cell extends LinearLayout {
        final ImageView image;
        final TextView label;
        Cell() {
            super(AerialWallpaperActivity.this);
            setOrientation(VERTICAL);
            image = new ImageView(AerialWallpaperActivity.this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(image, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(132)));
            label = new TextView(AerialWallpaperActivity.this);
            label.setTextColor(UiPalette.TEXT);
            label.setTextSize(17);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPadding(px(4), px(4), px(4), px(2));
            addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void submitThumb(String url, ImageView target) {
        thumbs.execute(() -> {
            Bitmap bitmap = fetchBitmap(url);
            if (bitmap == null || closed) return;
            images.put(url, bitmap);
            main.post(() -> { if (!closed && url.equals(target.getTag())) target.setImageBitmap(bitmap); });
        });
    }

    private static Bitmap fetchBitmap(String address) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(true);
            try (InputStream in = connection.getInputStream()) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private final class Counting extends FilterInputStream {
        Counting(InputStream in) { super(in); }
        @Override public int read() throws IOException {
            int value = super.read();
            if (value >= 0) downloaded++;
            return value;
        }
        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = super.read(buffer, offset, length);
            if (count > 0) downloaded += count;
            return count;
        }
    }

    private void download(AerialCatalog.Film film) {
        if (busy) return;
        busy = true;
        cancelled = false;
        downloaded = 0;
        total = -1;
        activeLabel = label(film);
        status.setText("正在连接 sylvan.apple.com …");
        main.postDelayed(progress, 500);
        worker.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(film.url).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "QuietTV");
                int code = connection.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) throw new IOException("服务器返回 " + code);
                long length = connection.getContentLengthLong();
                total = length;
                try (InputStream input = new Counting(connection.getInputStream())) {
                    WallpaperCatalog.Entry entry = WallpaperImport.accept(this, input, length,
                            safeName(film.label) + ".mov", true, () -> !closed && !cancelled, "source=aerial");
                    runOnUiThread(() -> {
                        if (!closed) {
                            setResult(RESULT_OK, new Intent().putExtra("wallpaper", entry.id).putExtra("apply", true));
                            finish();
                        }
                    });
                }
            } catch (Throwable failure) {
                final String detail = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                runOnUiThread(() -> {
                    if (closed) return;
                    busy = false;
                    main.removeCallbacks(progress);
                    status.setText("下载失败：" + detail + "。可再选一部重试。");
                    if (grid != null) grid.requestFocus();
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        return KeyFeedback.dispatch(getWindow().getDecorView(), event, () -> super.dispatchKeyEvent(event));
    }

    @Override public void finish() { closed = true; super.finish(); }

    @Override protected void onDestroy() {
        closed = true;
        cancelled = true;
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        thumbs.shutdownNow();
        super.onDestroy();
    }
}
