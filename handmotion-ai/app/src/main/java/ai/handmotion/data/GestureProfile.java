package ai.handmotion.data;

import ai.handmotion.recognition.GestureSample;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One saved gesture and everything needed to recognize and act on it after a
 * restart or an update. This is the row the personal library persists.
 */
public final class GestureProfile {
    public static final int SCHEMA = 1;

    public String id;
    public String name;
    public boolean enabled;
    public long createdAt;
    public long updatedAt;
    public float confidenceThreshold;
    public int sampleCount;
    public String requiredHand;
    public int repetitionCount;
    public String cancelGestureId;
    public ActionSpec action;
    public List<GestureSample> samples;

    public GestureProfile() {
        this.id = UUID.randomUUID().toString();
        this.enabled = true;
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = createdAt;
        this.confidenceThreshold = 0.72f;
        this.requiredHand = "any";
        this.repetitionCount = 1;
        this.samples = new ArrayList<>();
        this.action = ActionSpec.none();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("schema", SCHEMA);
        o.put("id", id);
        o.put("name", name);
        o.put("enabled", enabled);
        o.put("createdAt", createdAt);
        o.put("updatedAt", updatedAt);
        o.put("confidenceThreshold", confidenceThreshold);
        o.put("sampleCount", samples.size());
        o.put("requiredHand", requiredHand);
        o.put("repetitionCount", repetitionCount);
        o.put("cancelGestureId", cancelGestureId == null ? "" : cancelGestureId);
        o.put("action", action.toJson());
        JSONArray arr = new JSONArray();
        for (GestureSample s : samples) arr.put(sampleToJson(s));
        o.put("samples", arr);
        return o;
    }

    public static GestureProfile fromJson(JSONObject o) throws JSONException {
        GestureProfile g = new GestureProfile();
        g.id = o.getString("id");
        g.name = o.optString("name", "Untitled");
        g.enabled = o.optBoolean("enabled", true);
        g.createdAt = o.optLong("createdAt", 0);
        g.updatedAt = o.optLong("updatedAt", g.createdAt);
        g.confidenceThreshold = (float) o.optDouble("confidenceThreshold", 0.72);
        g.requiredHand = o.optString("requiredHand", "any");
        g.repetitionCount = o.optInt("repetitionCount", 1);
        g.cancelGestureId = o.optString("cancelGestureId", "");
        g.action = ActionSpec.fromJson(o.optJSONObject("action"));
        g.samples = new ArrayList<>();
        JSONArray arr = o.optJSONArray("samples");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) g.samples.add(sampleFromJson(arr.getJSONObject(i)));
        }
        g.sampleCount = g.samples.size();
        return g;
    }

    private static JSONObject sampleToJson(GestureSample s) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("durationMs", s.durationMs);
        o.put("pathLength", s.pathLength);
        o.put("meanSpeed", s.meanSpeed);
        o.put("direction", s.directionRadians);
        o.put("features", floats(s.meanFeatures));
        JSONArray frames = new JSONArray();
        for (ai.handmotion.recognition.LandmarkFrame f : s.frames) {
            JSONObject fo = new JSONObject();
            fo.put("t", f.timeMs);
            fo.put("hand", f.handedness);
            fo.put("xyz", floats(f.xyz));
            frames.put(fo);
        }
        o.put("frames", frames);
        return o;
    }

    private static GestureSample sampleFromJson(JSONObject o) throws JSONException {
        JSONArray frames = o.getJSONArray("frames");
        List<ai.handmotion.recognition.LandmarkFrame> list = new ArrayList<>();
        for (int i = 0; i < frames.length(); i++) {
            JSONObject fo = frames.getJSONObject(i);
            list.add(new ai.handmotion.recognition.LandmarkFrame(
                    readFloats(fo.getJSONArray("xyz")), fo.getLong("t"), fo.optInt("hand", 0)));
        }
        return new GestureSample(list, o.getLong("durationMs"),
                (float) o.getDouble("pathLength"), (float) o.getDouble("meanSpeed"),
                (float) o.getDouble("direction"), readFloats(o.getJSONArray("features")));
    }

    private static JSONArray floats(float[] v) {
        JSONArray a = new JSONArray();
        for (float f : v) {
            try { a.put((double) f); } catch (JSONException ignored) {}
        }
        return a;
    }

    private static float[] readFloats(JSONArray a) throws JSONException {
        float[] v = new float[a.length()];
        for (int i = 0; i < a.length(); i++) v[i] = (float) a.getDouble(i);
        return v;
    }
}
