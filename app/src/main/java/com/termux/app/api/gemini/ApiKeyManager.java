package com.termux.app.api.gemini;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

public class ApiKeyManager {

    private static final String PREF_NAME = "gemini_prefs";
    private static final String KEY_API_KEYS_JSON = "api_keys_json";
    private static final String KEY_ACTIVE_INDEX = "active_key_index";
    private static final String KEY_OLD_SINGLE_API_KEY = "api_key";

    public static synchronized List<String> getApiKeys(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        List<String> keys = new ArrayList<>();

        String jsonStr = prefs.getString(KEY_API_KEYS_JSON, null);
        if (jsonStr != null) {
            try {
                JSONArray array = new JSONArray(jsonStr);
                for (int i = 0; i < array.length(); i++) {
                    keys.add(array.getString(i));
                }
            } catch (JSONException ignored) {
            }
        }

        // Migration from old single key if present
        if (keys.isEmpty()) {
            String oldKey = prefs.getString(KEY_OLD_SINGLE_API_KEY, null);
            if (oldKey != null && !oldKey.trim().isEmpty()) {
                keys.add(oldKey.trim());
                saveApiKeys(context, keys);
                prefs.edit().remove(KEY_OLD_SINGLE_API_KEY).apply();
            }
        }

        return keys;
    }

    public static synchronized void saveApiKeys(Context context, List<String> keys) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        JSONArray array = new JSONArray();
        if (keys != null) {
            for (String k : keys) {
                if (k != null && !k.trim().isEmpty()) {
                    array.put(k.trim());
                }
            }
        }
        prefs.edit().putString(KEY_API_KEYS_JSON, array.toString()).apply();
    }

    public static synchronized boolean addApiKey(Context context, String newKey) {
        if (newKey == null || newKey.trim().isEmpty()) return false;
        String trimmed = newKey.trim();
        List<String> keys = getApiKeys(context);
        if (keys.contains(trimmed)) return false;

        keys.add(trimmed);
        saveApiKeys(context, keys);

        // If it's the first key, set active index to 0
        if (keys.size() == 1) {
            setActiveIndex(context, 0);
        }
        return true;
    }

    public static synchronized void removeApiKey(Context context, int index) {
        List<String> keys = getApiKeys(context);
        if (index < 0 || index >= keys.size()) return;

        keys.remove(index);
        saveApiKeys(context, keys);

        int activeIndex = getActiveIndex(context);
        if (activeIndex >= keys.size()) {
            setActiveIndex(context, Math.max(0, keys.size() - 1));
        }
    }

    public static synchronized int getActiveIndex(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        int activeIndex = prefs.getInt(KEY_ACTIVE_INDEX, 0);
        List<String> keys = getApiKeys(context);
        if (keys.isEmpty()) return 0;
        if (activeIndex < 0 || activeIndex >= keys.size()) return 0;
        return activeIndex;
    }

    public static synchronized void setActiveIndex(Context context, int index) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_ACTIVE_INDEX, index).apply();
    }

    public static synchronized String getActiveApiKey(Context context) {
        List<String> keys = getApiKeys(context);
        if (keys.isEmpty()) return null;
        int activeIndex = getActiveIndex(context);
        return keys.get(activeIndex);
    }

    public static synchronized String rotateToNextKey(Context context) {
        List<String> keys = getApiKeys(context);
        if (keys.size() <= 1) return getActiveApiKey(context);

        int activeIndex = getActiveIndex(context);
        int nextIndex = (activeIndex + 1) % keys.size();
        setActiveIndex(context, nextIndex);
        return keys.get(nextIndex);
    }

    public static String maskApiKey(String key) {
        if (key == null || key.length() <= 8) return "••••••••";
        return key.substring(0, 6) + "..." + key.substring(key.length() - 4);
    }

    public static String getKeyProviderTag(String key) {
        if (key == null || key.trim().isEmpty()) return "☁️ Gemini";
        String trimmed = key.trim();
        if (trimmed.startsWith("oc_sk_")) {
            return "⚡ OpenCode";
        }
        if (trimmed.startsWith("tp-")) {
            return "⚡ Mimo";
        }
        if (trimmed.startsWith("sk-")) {
            return "⚡ OpenAI";
        }
        return "☁️ Gemini";
    }
}
