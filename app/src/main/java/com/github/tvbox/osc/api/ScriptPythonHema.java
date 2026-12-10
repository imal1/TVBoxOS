package com.github.tvbox.osc.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ScriptPythonHema extends ScriptPythonSite {
    private static final String HOST = "https://www.kuaikaw.cn";
    private final Map<String, String> headers = Map.of("Referer", HOST, "Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8",
            "Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8",
            "User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0");

    ScriptPythonHema(ScriptPython.Http http) { super(http); }

    private JsonObject props(String path) throws Exception {
        Element data = Jsoup.parse(get(siteUrl(HOST, path), headers)).getElementById("__NEXT_DATA__");
        if (data == null) throw new IOException("河马页面缺少 __NEXT_DATA__");
        return json(data.data()).getAsJsonObject("props").getAsJsonObject("pageProps");
    }

    private void addBooks(JsonArray cards, JsonArray books) {
        for (JsonElement row : books) {
            JsonObject book = row.getAsJsonObject();
            String id = str(book, "bookId"), name = str(book, "bookName");
            if (id.isEmpty() || name.isEmpty()) continue;
            String count = str(book, "totalChapterNum");
            String remarks = (str(book, "statusDesc") + (count.isEmpty() ? "" : " " + count + "集")).trim();
            cards.add(vod("/drama/" + id, name, str(book, "coverWap", "wapUrl"), remarks));
        }
    }

    @Override JsonObject recommend() throws Exception {
        JsonObject data = props("/");
        JsonArray cards = new JsonArray();
        addBooks(cards, array(data, "bannerList"));
        for (JsonElement row : array(data, "seoColumnVos")) addBooks(cards, array(row.getAsJsonObject(), "bookInfos"));
        return list(cards);
    }

    @Override JsonObject home(boolean filter) throws Exception {
        JsonObject result = recommend();
        result.add("class", types("462", "甜宠", "1102", "古装仙侠", "1145", "现代言情", "1170", "青春", "585", "豪门恩怨",
                "417-464", "逆袭", "439-465", "重生", "1159", "系统", "1147", "总裁", "943", "职场商战"));
        return result;
    }

    @Override JsonObject category(String id, String page, Map<String, String> extend) throws Exception {
        String path = "/browse/" + segment(id);
        boolean firstPage = "1".equals(page);
        JsonObject data = props(firstPage ? path : path + "/" + page);
        if (firstPage && array(data, "bookList").size() == 0 && "0".equals(str(data, "pages"))) {
            data = props(path + "?page=1");
        }
        JsonArray cards = new JsonArray();
        addBooks(cards, array(data, "bookList"));
        JsonObject result = list(cards);
        result.add("page", data.get("page"));
        int pages = data.get("pages").getAsInt();
        result.addProperty("pagecount", pages);
        result.addProperty("limit", cards.size());
        result.addProperty("total", pages * cards.size());
        return result;
    }

    @Override JsonObject search(String key, String page) throws Exception {
        JsonObject query = new JsonObject();
        query.addProperty("sourceType", 1);
        query.addProperty("keyword", key);
        query.addProperty("index", Integer.parseInt(page));
        Map<String, String> requestHeaders = new HashMap<>(headers);
        requestHeaders.put("Referer", HOST + "/");
        requestHeaders.put("Accept", "application/json");
        requestHeaders.put("Content-Type", "application/json");
        requestHeaders.put("pname", "www.kuaikaw.cn");
        JsonObject data = json(post(HOST + "/seo/video/6007", requestHeaders, query.toString())).getAsJsonObject("data");
        JsonArray cards = new JsonArray();
        addBooks(cards, array(data, "bookList"));
        JsonObject result = list(cards);
        result.addProperty("page", page);
        result.add("total", data.get("totalSize"));
        return result;
    }

    private String names(JsonObject book, String key, String separator) {
        List<String> names = new ArrayList<>();
        if (book.has(key) && book.get(key).isJsonArray()) {
            for (JsonElement row : book.getAsJsonArray(key)) names.add(str(row.getAsJsonObject(), "name"));
        }
        return String.join(separator, names);
    }

    private String media(JsonObject chapter) {
        JsonElement video = chapter.get("chapterVideoVo");
        return video != null && video.isJsonObject() ? str(video.getAsJsonObject(), "mp4", "mp4720p", "vodMp4Url", "m3u8") : "";
    }

    @Override JsonObject detail(String id) throws Exception {
        String bookId = id.replaceFirst("^/(?:drama|episode)/", "").split("/", 2)[0];
        String path = "/drama/" + segment(bookId);
        JsonObject data = props(path), book = data.getAsJsonObject("bookInfoVo");
        JsonObject item = vod(path, str(book, "bookName", "title"), str(book, "coverWap"), str(book, "totalChapterNum") + "集");
        item.addProperty("type_name", names(book, book.has("bookTypeThree") ? "bookTypeThree" : "categoryList", ","));
        String actors = names(book, "performerList", ", ");
        if (actors.isEmpty()) {
            List<String> cast = new ArrayList<>();
            for (String role : new String[]{"actor", "actress"}) if (!str(book, role).isEmpty()) cast.add(str(book, role));
            actors = String.join(", ", cast);
        }
        item.addProperty("vod_actor", actors);
        item.addProperty("vod_area", str(book, "countryName"));
        item.addProperty("vod_content", str(book, "introduction"));
        List<String> episodes = new ArrayList<>();
        for (JsonElement row : array(data, "chapterList")) {
            JsonObject chapter = row.getAsJsonObject();
            String chapterId = str(chapter, "chapterId");
            if (!chapterId.isEmpty()) episodes.add(str(chapter, "chapterName") + "$/episode/" + segment(bookId) + "/" + segment(chapterId));
        }
        item.addProperty("vod_play_from", "河马剧场");
        item.addProperty("vod_play_url", String.join("#", episodes));
        return single(item);
    }

    @Override JsonObject play(String id) throws Exception {
        if (id.startsWith("https://") || id.startsWith("http://")) return player(id, 0, headers);
        String[] legacy = id.split("\\$", 3);
        if (legacy.length >= 2 && legacy[0].startsWith("/drama/")) {
            id = "/episode/" + segment(legacy[0].substring(7)) + "/" + segment(legacy[1]);
        }
        if (!id.matches("/episode/[0-9]+/[0-9]+")) throw new IOException("河马分集编号无效");
        JsonObject data = props(id);
        String chapterId = id.substring(id.lastIndexOf('/') + 1);
        for (JsonElement row : array(data, "chapterList")) {
            JsonObject chapter = row.getAsJsonObject();
            if (chapterId.equals(str(chapter, "chapterId")) && !media(chapter).isEmpty()) return player(media(chapter), 0, headers);
        }
        JsonElement current = data.get("chapterInfo");
        if (current != null && current.isJsonObject() && !media(current.getAsJsonObject()).isEmpty()) {
            return player(media(current.getAsJsonObject()), 0, headers);
        }
        return player(siteUrl(HOST, id), 1, headers);
    }
}
