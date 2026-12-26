package ai.handmotion.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What should happen when a gesture (or a sequence) is recognized.
 * A sequence action is an ordered list of these.
 */
public final class ActionSpec {
    public static final String NONE = "none";
    public static final String LAUNCH_APP = "launch_app";
    public static final String PLAY_PAUSE = "play_pause";
    public static final String VOLUME_UP = "volume_up";
    public static final String VOLUME_DOWN = "volume_down";
    public static final String BRIGHTNESS_UP = "brightness_up";
    public static final String BRIGHTNESS_DOWN = "brightness_down";
    public static final String OPEN_CAMERA = "open_camera";
    public static final String NEXT = "next";
    public static final String PREVIOUS = "previous";
    public static final String HOME = "home";
    public static final String BACK = "back";
    public static final String RECENTS = "recents";
    public static final String NOTIFICATIONS = "notifications";
    public static final String QUICK_SETTINGS = "quick_settings";
    public static final String SCROLL_UP = "scroll_up";
    public static final String SCROLL_DOWN = "scroll_down";
    public static final String OPEN_SETTINGS = "open_settings";
    public static final String OPEN_WIFI = "open_wifi";
    public static final String OPEN_BLUETOOTH = "open_bluetooth";
    public static final String OPEN_ACCESSIBILITY = "open_accessibility";
    public static final String FLASHLIGHT = "flashlight";
    public static final String SEQUENCE = "sequence";

    public final String type;
    public final String packageName;
    public final String label;
    public final List<ActionSpec> steps;

    public ActionSpec(String type, String packageName, String label, List<ActionSpec> steps) {
        this.type = type;
        this.packageName = packageName == null ? "" : packageName;
        this.label = label == null ? "" : label;
        this.steps = steps == null ? new ArrayList<ActionSpec>() : steps;
    }

    public static ActionSpec none() {
        return new ActionSpec(NONE, "", "", null);
    }

    public static ActionSpec of(String type) {
        return new ActionSpec(type, "", "", null);
    }

    public static ActionSpec launch(String packageName, String label) {
        return new ActionSpec(LAUNCH_APP, packageName, label, null);
    }

    public String display() {
        if (LAUNCH_APP.equals(type)) return label.isEmpty() ? packageName : label;
        if (SEQUENCE.equals(type)) return steps.size() + " steps";
        return type.replace('_', ' ');
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", type);
        o.put("packageName", packageName);
        o.put("label", label);
        JSONArray arr = new JSONArray();
        for (ActionSpec s : steps) arr.put(s.toJson());
        o.put("steps", arr);
        return o;
    }

    public static ActionSpec fromJson(JSONObject o) {
        if (o == null) return none();
        List<ActionSpec> steps = new ArrayList<>();
        JSONArray arr = o.optJSONArray("steps");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                try { steps.add(fromJson(arr.getJSONObject(i))); } catch (JSONException ignored) {}
            }
        }
        return new ActionSpec(o.optString("type", NONE), o.optString("packageName", ""),
                o.optString("label", ""), steps);
    }
}
