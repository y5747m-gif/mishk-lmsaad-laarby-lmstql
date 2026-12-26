package ai.handmotion.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Gesture1 then Gesture2 then Gesture3, inside a time window, runs an action. */
public final class GestureSequence {
    public String id;
    public String name;
    public boolean enabled;
    public List<String> gestureIds;
    public long maxGapMs;
    public String requiredHand;
    public float confidenceThreshold;
    public int repetitionCount;
    public String cancelGestureId;
    public ActionSpec action;
    public long createdAt;

    public GestureSequence() {
        this.id = UUID.randomUUID().toString();
        this.enabled = true;
        this.gestureIds = new ArrayList<>();
        this.maxGapMs = 2500;
        this.requiredHand = "any";
        this.confidenceThreshold = 0.72f;
        this.repetitionCount = 1;
        this.action = ActionSpec.none();
        this.createdAt = System.currentTimeMillis();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("enabled", enabled);
        o.put("gestureIds", new JSONArray(gestureIds));
        o.put("maxGapMs", maxGapMs);
        o.put("requiredHand", requiredHand);
        o.put("confidenceThreshold", confidenceThreshold);
        o.put("repetitionCount", repetitionCount);
        o.put("cancelGestureId", cancelGestureId == null ? "" : cancelGestureId);
        o.put("action", action.toJson());
        o.put("createdAt", createdAt);
        return o;
    }

    public static GestureSequence fromJson(JSONObject o) throws JSONException {
        GestureSequence s = new GestureSequence();
        s.id = o.getString("id");
        s.name = o.optString("name", "Sequence");
        s.enabled = o.optBoolean("enabled", true);
        s.gestureIds = new ArrayList<>();
        JSONArray arr = o.optJSONArray("gestureIds");
        if (arr != null) for (int i = 0; i < arr.length(); i++) s.gestureIds.add(arr.getString(i));
        s.maxGapMs = o.optLong("maxGapMs", 2500);
        s.requiredHand = o.optString("requiredHand", "any");
        s.confidenceThreshold = (float) o.optDouble("confidenceThreshold", 0.72);
        s.repetitionCount = o.optInt("repetitionCount", 1);
        s.cancelGestureId = o.optString("cancelGestureId", "");
        s.action = ActionSpec.fromJson(o.optJSONObject("action"));
        s.createdAt = o.optLong("createdAt", 0);
        return s;
    }
}
