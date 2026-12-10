package com.github.tvbox.osc.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ScriptPythonRed extends ScriptPythonSite {
    private static final String HOST = "https://www.hongguodj.cc";
    private static final Pattern TYPE = Pattern.compile("\\d+");
    private final Map<String, String> headers = chromeHeaders();

    ScriptPythonRed(ScriptPython.Http http) {
        super(http);
        headers.put("Origin", HOST);
        headers.put("Accept", "*/*");
        headers.put("Cache-Control", "no-cache");
        headers.put("Pragma", "no-cache");
        headers.put("Sec-Fetch-Mode", "cors");
        headers.put("Sec-Fetch-Dest", "empty");
    }

    private Document document(String path) throws Exception {
        String url = siteUrl(HOST, path);
        return Jsoup.parse(get(url, headers), url);
    }

    private JsonArray cards(Elements items) {
        JsonArray cards = new JsonArray();
        for (Element item : items) {
            Element link = item.selectFirst("a[href]");
            Element img = item.selectFirst("img[alt]");
            if (link == null || img == null) continue;
            JsonObject card = vod(link.attr("href"), img.attr("alt"), img.absUrl("data-src"), item.select("p").text());
            card.addProperty("vod_year", item.select(".bg").text());
            cards.add(card);
        }
        return cards;
    }

    @Override JsonObject home(boolean filter) throws Exception {
        Document doc = document("/");
        JsonArray classes = new JsonArray();
        Elements items = doc.select(".slip li");
        for (int i = 1; i < items.size(); i++) {
            Element item = items.get(i);
            Matcher match = TYPE.matcher(item.select("a").attr("href"));
            if (match.find()) classes.add(type(match.group(), item.text()));
        }
        JsonArray videos = cards(doc.select(".wrap .rows li"));
        if (classes.size() == 0 && videos.size() == 0) throw new IOException("红果首页缺少分类和推荐：" + doc.title());
        JsonObject result = list(videos);
        result.add("class", classes);
        return result;
    }

    @Override JsonObject category(String id, String page, Map<String, String> extend) throws Exception {
        return paged(cards(document("/type/" + segment(id) + "-" + page + ".html").select(".list ul li")), page);
    }

    @Override JsonObject search(String key, String page) throws Exception {
        JsonObject result = list(cards(document("/search/" + segment(key) + "----------" + page + "---.html").select(".show.rows li")));
        result.addProperty("page", page);
        return result;
    }

    @Override JsonObject detail(String id) throws Exception {
        Document doc = document(id);
        Elements info = doc.select(".info");
        Elements fields = info.select("p");
        JsonObject item = vod(id, info.select("h1").text(), doc.select(".info img").attr("abs:src"), info.select("em").text());
        String[] keys = {"vod_actor", "vod_director", "type_name", "vod_year", "vod_area"};
        for (int i = 0; i < keys.length && i < fields.size(); i++) item.addProperty(keys[i], fields.get(i).text());
        item.addProperty("vod_content", doc.select("#desc .text").text());
        List<String> names = doc.select(".title.slip a").eachText();
        List<String> playlists = new ArrayList<>();
        for (Element group : doc.select(".play-list ul")) {
            List<String> episodes = new ArrayList<>();
            for (Element link : group.select("li a[href]")) episodes.add(link.text() + "$" + link.attr("href"));
            playlists.add(String.join("#", episodes));
        }
        item.addProperty("vod_play_from", String.join("$$$", names));
        item.addProperty("vod_play_url", String.join("$$$", playlists));
        return single(item);
    }

    @Override JsonObject play(String id) throws Exception {
        Document doc = document(id);
        Element video = doc.selectFirst(".video.ratio[data-play]");
        String media = video == null || video.attr("data-play").trim().isEmpty() ? "" : video.absUrl("data-play");
        return player(media.isEmpty() ? doc.location() : media, media.isEmpty() ? 1 : 0, headers);
    }
}
