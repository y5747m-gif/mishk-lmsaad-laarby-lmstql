package ai.handmotion.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The personal gesture library.
 *
 * <p>Profiles, sequences, and their assigned actions are written as one JSON
 * document in the app's private files directory. That directory is kept
 * across process death and across updates that keep the same application id
 * and signing key, which is how the library survives a restart and a
 * compatible update. Export writes the same document somewhere the user can
 * reach; import reads it back and merges by id.
 */
public final class GestureLibrary {
    public static final int SCHEMA = 1;
    private static final String FILE_NAME = "gesture-library.json";

    final File file;
    private final List<GestureProfile> gestures = new ArrayList<>();
    private final List<GestureSequence> sequences = new ArrayList<>();

    public GestureLibrary(Context context) {
        this.file = new File(context.getFilesDir(), FILE_NAME);
        load();
    }

    public List<GestureProfile> gestures() {
        return gestures;
    }

    public List<GestureSequence> sequences() {
        return sequences;
    }

    public GestureProfile find(String id) {
        for (GestureProfile g : gestures) if (g.id.equals(id)) return g;
        return null;
    }

    public void save(GestureProfile profile) {
        GestureProfile existing = find(profile.id);
        profile.updatedAt = System.currentTimeMillis();
        profile.sampleCount = profile.samples.size();
        if (existing == null) {
            gestures.add(profile);
        } else {
            gestures.set(gestures.indexOf(existing), profile);
        }
        persist();
    }

    public void delete(String id) {
        for (int i = gestures.size() - 1; i >= 0; i--) {
            if (gestures.get(i).id.equals(id)) gestures.remove(i);
        }
        for (GestureSequence s : sequences) s.gestureIds.remove(id);
        persist();
    }

    public GestureProfile duplicate(String id) {
        GestureProfile src = find(id);
        if (src == null) return null;
        try {
            GestureProfile copy = GestureProfile.fromJson(src.toJson());
            copy.id = java.util.UUID.randomUUID().toString();
            copy.name = src.name + " copy";
            copy.createdAt = System.currentTimeMillis();
            save(copy);
            return copy;
        } catch (JSONException e) {
            return null;
        }
    }

    public void saveSequence(GestureSequence sequence) {
        for (int i = 0; i < sequences.size(); i++) {
            if (sequences.get(i).id.equals(sequence.id)) {
                sequences.set(i, sequence);
                persist();
                return;
            }
        }
        sequences.add(sequence);
        persist();
    }

    public void deleteSequence(String id) {
        for (int i = sequences.size() - 1; i >= 0; i--) {
            if (sequences.get(i).id.equals(id)) sequences.remove(i);
        }
        persist();
    }

    public String exportJson() {
        try {
            return document().toString(2);
        } catch (JSONException e) {
            return "{}";
        }
    }

    /** Merge an exported library. Existing ids are replaced by the import. */
    public int importJson(String json) throws JSONException {
        JSONObject doc = new JSONObject(json);
        int added = 0;
        JSONArray gs = doc.optJSONArray("gestures");
        if (gs != null) {
            for (int i = 0; i < gs.length(); i++) {
                GestureProfile g = GestureProfile.fromJson(gs.getJSONObject(i));
                GestureProfile existing = find(g.id);
                if (existing != null) gestures.remove(existing);
                gestures.add(g);
                added++;
            }
        }
        JSONArray ss = doc.optJSONArray("sequences");
        if (ss != null) {
            for (int i = 0; i < ss.length(); i++) {
                GestureSequence s = GestureSequence.fromJson(ss.getJSONObject(i));
                deleteSequence(s.id);
                sequences.add(s);
                added++;
            }
        }
        persist();
        return added;
    }

    private void load() {
        if (!file.exists()) return;
        try {
            byte[] bytes = readAll(file);
            JSONObject doc = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray gs = doc.optJSONArray("gestures");
            if (gs != null) {
                for (int i = 0; i < gs.length(); i++) gestures.add(GestureProfile.fromJson(gs.getJSONObject(i)));
            }
            JSONArray ss = doc.optJSONArray("sequences");
            if (ss != null) {
                for (int i = 0; i < ss.length(); i++) sequences.add(GestureSequence.fromJson(ss.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            // A corrupt library must not crash the app. The user can import a backup.
        }
    }

    private void persist() {
        try {
            byte[] bytes = document().toString().getBytes(StandardCharsets.UTF_8);
            File tmp = new File(file.getParentFile(), FILE_NAME + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(bytes);
            out.getFD().sync();
            out.close();
            if (file.exists() && !file.delete()) {
                // fall through and try the rename anyway
            }
            if (!tmp.renameTo(file)) {
                FileOutputStream direct = new FileOutputStream(file);
                direct.write(bytes);
                direct.getFD().sync();
                direct.close();
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    private JSONObject document() throws JSONException {
        JSONObject doc = new JSONObject();
        doc.put("schema", SCHEMA);
        doc.put("exportedAt", System.currentTimeMillis());
        JSONArray gs = new JSONArray();
        for (GestureProfile g : gestures) gs.put(g.toJson());
        doc.put("gestures", gs);
        JSONArray ss = new JSONArray();
        for (GestureSequence s : sequences) ss.put(s.toJson());
        doc.put("sequences", ss);
        return doc;
    }

    private static byte[] readAll(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        byte[] buf = new byte[(int) f.length()];
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) break;
            off += n;
        }
        in.close();
        return buf;
    }
}
