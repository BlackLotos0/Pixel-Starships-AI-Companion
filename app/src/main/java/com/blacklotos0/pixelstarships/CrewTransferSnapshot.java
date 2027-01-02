package com.blacklotos0.pixelstarships;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Canonical key for the original, unbound layout used to plan a crew transfer. */
final class CrewTransferSnapshot {
    static String signature(JSONObject snapshot) {
        if (snapshot == null) return "";
        StringBuilder out = new StringBuilder();
        append(out, snapshot, true);
        return out.toString();
    }

    private static void append(StringBuilder out, Object value, boolean root) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            List<String> keys = new ArrayList<>();
            Iterator<String> iterator = object.keys();
            while (iterator.hasNext()) {
                String key = iterator.next();
                // Editing/saving can refresh metadata without changing the layout.
                if (!root || !"updated_at".equals(key)) keys.add(key);
            }
            Collections.sort(keys);
            out.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) out.append(',');
                String key = keys.get(i);
                out.append(JSONObject.quote(key)).append(':');
                append(out, object.opt(key), false);
            }
            out.append('}');
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            out.append('[');
            for (int i = 0; i < array.length(); i++) {
                if (i > 0) out.append(',');
                append(out, array.opt(i), false);
            }
            out.append(']');
        } else if (value == null || value == JSONObject.NULL) {
            out.append("null");
        } else if (value instanceof Boolean || value instanceof Number) {
            out.append(value);
        } else {
            out.append(JSONObject.quote(String.valueOf(value)));
        }
    }

    private CrewTransferSnapshot() {}
}
