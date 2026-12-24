package home.quiet.tv;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Apple TV's aerial films. The catalogue (assets/aerials.json, taken from Aerial Views, MIT) only
 * carries addresses and place names; the films themselves stream from Apple's servers.
 */
final class AerialCatalog {
    static final class Film {
        final String id, label, category, url, uhd, dolbyVision, preview;
        final int[] seconds;
        final String[] captions;
        Film(JSONObject o, boolean chinese) throws Exception {
            id = o.getString("id"); label = o.getString("label"); category = o.getString("category");
            url = o.getString("url");
            uhd = o.optString("uhd", "").isEmpty() ? url : o.getString("uhd");
            dolbyVision = o.optString("dv", "").isEmpty() ? url : o.getString("dv");
            preview = o.optString("preview", "");
            JSONArray list = o.optJSONArray("captions");
            int n = list == null ? 0 : list.length();
            seconds = new int[n]; captions = new String[n];
            for (int i = 0; i < n; i++) {
                JSONArray c = list.getJSONArray(i);
                seconds[i] = c.getInt(0);
                captions[i] = c.getString(chinese ? 1 : 2).replace('\u00a0', ' ');
            }
        }
        String captionAt(int second) {
            String text = label;
            for (int i = 0; i < seconds.length; i++) if (seconds[i] <= second) text = captions[i];
            return text;
        }
    }
    private static List<Film> films;
    static synchronized List<Film> films(Context context) {
        if (films != null) return films;
        boolean chinese = Locale.getDefault().getLanguage().equals("zh");
        List<Film> list = new ArrayList<>();
        try (InputStream in = context.getAssets().open("aerials.json")) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192]; int read;
            while ((read = in.read(chunk)) > 0) buffer.write(chunk, 0, read);
            JSONArray array = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("videos");
            for (int i = 0; i < array.length(); i++) {
                try { list.add(new Film(array.getJSONObject(i), chinese)); }
                catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        films = Collections.unmodifiableList(list);
        return films;
    }
}
