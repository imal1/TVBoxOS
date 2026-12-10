package com.github.tvbox.osc.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class ScriptPythonSweet extends ScriptPythonSite {
    private static final String API = "https://api.cenguigui.cn/api/duanju/api.php";
    private static final String TYPES = "推荐榜 新剧 逆袭 霸总 现代言情 打脸虐渣 豪门恩怨 神豪 马甲 都市日常 战神归来 小人物 女性成长 大女主 穿越 都市修仙 强者回归 亲情 古装 重生 闪婚 赘婿逆袭 虐恋 追妻 天下无敌 家庭伦理 萌宝 古风权谋 职场 奇幻脑洞 异能 无敌神医 古风言情 传承觉醒 现言甜宠 奇幻爱情 乡村 历史古代 王妃 高手下山 娱乐圈 强强联合 破镜重圆 暗恋成真 民国 欢喜冤家 系统 真假千金 龙王 校园 穿书 女帝 团宠 年代爱情 玄幻仙侠 青梅竹马 悬疑推理 皇后 替身 大叔 喜剧 剧情";
    private final Map<String, String> headers = chromeHeaders();

    ScriptPythonSweet(ScriptPython.Http http) {
        super(http);
        headers.put("Sec-Fetch-Mode", "no-cors");
        headers.put("Sec-Fetch-Dest", "video");
        headers.put("Sec-Fetch-Storage-Access", "active");
    }

    @Override JsonObject home(boolean filter) {
        JsonArray classes = new JsonArray();
        for (String name : TYPES.split(" ")) classes.add(type(name, name));
        JsonObject result = new JsonObject();
        result.add("class", classes);
        return result;
    }

    private JsonObject request(String query) throws Exception {
        return json(get(API + "?" + query, headers));
    }

    @Override JsonObject recommend() throws Exception {
        return category("推荐榜", "1", Collections.emptyMap());
    }

    @Override JsonObject category(String id, String page, Map<String, String> extend) throws Exception {
        JsonObject data = request("classname=" + segment(id) + "&offset=" + (Integer.parseInt(page) - 1));
        JsonArray cards = new JsonArray();
        for (JsonElement row : array(data, "data")) {
            JsonObject book = row.getAsJsonObject();
            JsonObject item = vod(str(book, "book_id"), str(book, "title"), str(book, "cover"),
                    str(book, "sub_title") + "|" + str(book, "episode_cnt"));
            item.addProperty("vod_year", str(book, "score"));
            cards.add(item);
        }
        return paged(cards, page);
    }

    @Override JsonObject search(String key, String page) throws Exception {
        return category(key, page, Collections.emptyMap());
    }

    @Override JsonObject detail(String id) throws Exception {
        JsonObject data = request("book_id=" + segment(id));
        JsonObject item = vod(id, str(data, "title"), str(data, "cover"), str(data, "duration"));
        item.addProperty("type_name", str(data, "category"));
        item.addProperty("vod_year", str(data, "time"));
        item.addProperty("vod_content", str(data, "desc"));
        List<String> episodes = new ArrayList<>();
        for (JsonElement row : array(data, "data")) {
            JsonObject ep = row.getAsJsonObject();
            episodes.add(str(ep, "title") + "$" + str(ep, "video_id"));
        }
        item.addProperty("vod_play_from", "嗷呜爱看短剧");
        item.addProperty("vod_play_url", String.join("#", episodes));
        return single(item);
    }

    @Override JsonObject play(String id) throws Exception {
        JsonObject data = request("video_id=" + segment(id)).getAsJsonObject("data");
        return player(str(data, "url"), 0, headers);
    }
}
