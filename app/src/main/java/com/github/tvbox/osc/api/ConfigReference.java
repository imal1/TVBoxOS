package com.github.tvbox.osc.api;

import com.google.gson.JsonElement;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.regex.Pattern;

final class ConfigReference {
    private static final Pattern HOST_PATH = Pattern.compile("^[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+(?::\\d+)?/.*");
    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.\\-]*:.*");

    private ConfigReference() {}

    static String url(String base, String value) {
        if (value.isEmpty() || SCHEME.matcher(value).matches()) return value;
        if (HOST_PATH.matcher(value).matches()) return "https://" + value;
        try {
            return new URL(new URL(base), value).toExternalForm();
        } catch (MalformedURLException ignored) {
            return value;
        }
    }

    static String ext(String base, JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        if (!value.isJsonPrimitive()) return value.toString();
        String text = value.getAsString().trim();
        if (text.startsWith("/") || text.startsWith("./") || text.startsWith("../") ||
                text.matches("[^\\s{}\\[\\]]+\\.(?:js|mjs|json|py|txt)(?:[?#].*)?")) {
            return url(base, text);
        }
        return text;
    }
}
