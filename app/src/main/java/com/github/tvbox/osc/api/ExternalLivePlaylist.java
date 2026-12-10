package com.github.tvbox.osc.api;

import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;

final class ExternalLivePlaylist {
    private static final String DEFAULT_GROUP = "默认分组";
    private static final Pattern ATTRIBUTE = Pattern.compile(
            "\\s+([\\w-]+)\\s*=\\s*(?:\"([^\"]*)\"|([^\\s\"]+))");

    private ExternalLivePlaylist() {}

    static List<LiveChannelGroup> parse(HttpUrl finalPlaylistUrl, Reader reader) throws IOException {
        Map<String, Map<String, LinkedHashSet<String>>> groups = new LinkedHashMap<>();
        BufferedReader lines = new BufferedReader(reader);
        Entry pending = null;
        boolean first = true;
        String line;
        while ((line = lines.readLine()) != null) {
            if (first && line.startsWith("\uFEFF")) line = line.substring(1);
            line = line.trim();
            if (line.isEmpty()) continue;
            if (first && line.startsWith("<")) return Collections.emptyList();
            first = false;
            // An HLS media playlist can also have named EXTINF entries for its segments.
            if (line.startsWith("#EXT-X-")) return Collections.emptyList();
            if (line.startsWith("#EXTINF")) {
                pending = line.startsWith("#EXTINF:") ? Entry.parse(line) : null;
            } else if (pending != null && !line.startsWith("#")) {
                String url = resolve(finalPlaylistUrl, line);
                if (url != null) {
                    groups.computeIfAbsent(pending.group, key -> new LinkedHashMap<>())
                            .computeIfAbsent(pending.name, key -> new LinkedHashSet<>()).add(url);
                }
                pending = null;
            }
        }

        List<LiveChannelGroup> result = new ArrayList<>();
        int channelNum = 0;
        for (Map.Entry<String, Map<String, LinkedHashSet<String>>> group : groups.entrySet()) {
            LiveChannelGroup liveGroup = new LiveChannelGroup();
            liveGroup.setGroupIndex(result.size());
            liveGroup.setGroupName(group.getKey());
            liveGroup.setGroupPassword("");
            ArrayList<LiveChannelItem> channels = new ArrayList<>();
            for (Map.Entry<String, LinkedHashSet<String>> channel : group.getValue().entrySet()) {
                LiveChannelItem item = new LiveChannelItem();
                item.setChannelIndex(channels.size());
                item.setChannelNum(++channelNum);
                item.setChannelName(channel.getKey());
                item.setChannelUrls(new ArrayList<>(channel.getValue()));
                ArrayList<String> names = new ArrayList<>();
                for (int i = 1; i <= item.getSourceNum(); i++) names.add("源" + i);
                item.setChannelSourceNames(names);
                channels.add(item);
            }
            liveGroup.setLiveChannels(channels);
            result.add(liveGroup);
        }
        return result;
    }

    private static String resolve(HttpUrl base, String line) {
        try {
            URI uri = new URI(line);
            String scheme = uri.getScheme();
            if (scheme != null && !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")) {
                if (scheme.equalsIgnoreCase("file") && !uri.isOpaque()) return line;
                return uri.getRawAuthority() != null ? line : null;
            }
            if ((scheme != null || line.startsWith("//")) && uri.getRawAuthority() == null) return null;
            HttpUrl resolved = base.resolve(line);
            return resolved == null ? null : resolved.toString();
        } catch (URISyntaxException malformed) {
            return null;
        }
    }

    private static final class Entry {
        final String group;
        final String name;

        Entry(String group, String name) {
            this.group = group;
            this.name = name;
        }

        static Entry parse(String line) {
            boolean quoted = false;
            for (int i = "#EXTINF:".length(); i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') quoted = !quoted;
                if (c != ',' || quoted) continue;

                String group = DEFAULT_GROUP;
                String name = line.substring(i + 1).trim();
                Matcher attributes = ATTRIBUTE.matcher(line).region(0, i);
                while (attributes.find()) {
                    String value = attributes.group(2) == null ? attributes.group(3) : attributes.group(2);
                    if (value.trim().isEmpty()) continue;
                    if ("group-title".equalsIgnoreCase(attributes.group(1))) group = value.trim();
                    if ("tvg-name".equalsIgnoreCase(attributes.group(1)) && name.isEmpty()) name = value.trim();
                }
                return name.isEmpty() ? null : new Entry(group, name);
            }
            return null;
        }
    }
}
