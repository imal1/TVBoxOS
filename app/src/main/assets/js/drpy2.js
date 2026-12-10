// Compatibility layer for drpy2 var-rule sites with js: hooks. Loaded only in the isolated worker.
var HOST, MY_URL, MY_CATE, MY_PAGE, MY_FL, MY_FLAG, KEY, TYPE;
var VODS, VOD, fetch_params;
// CryptoJS is preloaded from the APK. Older rules call eval(getCryptoJS) before using it.
var getCryptoJS = '';

function urljoin(base, path) {
    path = String(path || '').trim();
    if (/^https?:\/\//i.test(path)) return path;
    var match = /^(https?:)\/\/([^/?#]+)([^?#]*)/i.exec(base);
    if (!match) return path;
    if (!path) return base;
    if (path.slice(0, 2) === '//') return match[1] + path;
    if (path[0] === '?') return match[0] + path;
    if (path[0] === '#') return base.split('#')[0] + path;
    var fullPath = path[0] === '/' ? path : match[3].replace(/[^/]*$/, '') + path;
    var suffix = /[?#].*$/.exec(fullPath);
    var parts = fullPath.split(/[?#]/)[0].split('/');
    var normalized = [];
    parts.forEach(function (part) {
        if (part === '..') normalized.pop();
        else if (part && part !== '.') normalized.push(part);
    });
    return match[1] + '//' + match[2] + '/' + normalized.join('/') +
        (normalized.length && parts[parts.length - 1] === '' ? '/' : '') + (suffix ? suffix[0] : '');
}

function request(url, options) {
    options = options || {};
    if (String(options.method || 'GET').toUpperCase() !== 'GET' || options.body != null) {
        throw new Error('drpy2 仅支持 GET 请求');
    }
    var headers = Object.assign({}, fetch_params.headers, options.headers);
    return drpyGet(urljoin(MY_URL || HOST, url), JSON.stringify(headers));
}

function setResult(items) {
    VODS = items.map(function (item) {
        var vod = {vod_id: String(item.url), vod_name: item.title || '', vod_pic: item.pic_url || item.img || '',
            vod_remarks: item.desc || '', vod_content: item.content || ''};
        var fields = {tname: 'type_name', tid: 'type_id', year: 'vod_year', actor: 'vod_actor',
            director: 'vod_director', area: 'vod_area'};
        Object.keys(fields).forEach(function (key) {
            if (item[key] != null) vod[fields[key]] = item[key];
        });
        return vod;
    });
    return VODS;
}

function drpyHook(code, input) {
    if (typeof code !== 'string' || !/^\s*js:/.test(code)) {
        throw new Error('当前 drpy2 运行器需要 js: 钩子 (' + TYPE + ')');
    }
    var flag = MY_FLAG;
    // drpy2 hooks use input both as an argument and as the result slot for class_parse / lazy.
    // Both xgg 金牌 rules ship this malformed episodeList callback.
    code = code.replace('kjson.episodeList.map(function(it) => {', 'kjson.episodeList.map(function(it) {');
    eval(code.replace(/^\s*js:/, ''));
    return input;
}

function drpyListUrl(template, keyword) {
    if (!template) throw new Error('drpy2 缺少列表地址 (' + TYPE + ')');
    var firstPage = /^(.*?)\[([^\]]+)\]$/.exec(template);
    if (firstPage) template = firstPage[MY_PAGE === 1 ? 2 : 1];
    var path = template.split('fyclass').join(encodeURIComponent(MY_CATE))
        .split('fypage').join(String(MY_PAGE)).split('**').join(encodeURIComponent(keyword));
    return urljoin(HOST, path);
}

function drpyCall(rule, args) {
    if (!rule || typeof rule !== 'object') throw new Error('drpy2 缺少 rule 对象');
    HOST = String(rule.host || '').trim().replace(/\/+$/, '');
    MY_URL = urljoin(HOST, rule.homeUrl);
    MY_CATE = args.id;
    MY_PAGE = parseInt(args.page, 10) || 1;
    MY_FL = args.extend || {};
    MY_FLAG = args.flag;
    KEY = args.id;
    TYPE = args.op;
    fetch_params = {headers: rule.headers || {}};
    VODS = [];
    VOD = null;

    switch (args.op) {
        case 'home':
            var names = (rule.class_name || '').split('&');
            var ids = (rule.class_url || '').split('&');
            var classes = [];
            for (var i = 0; i < Math.min(names.length, ids.length); i++) {
                if (names[i] && ids[i]) classes.push({type_id: ids[i], type_name: names[i]});
            }
            if (rule.class_parse) classes = drpyHook(rule.class_parse, MY_URL);
            if (!Array.isArray(classes)) throw new Error('drpy2 分类格式错误');
            var home = {class: classes};
            if (args.filter && rule.filter) home.filters = rule.filter;
            return JSON.stringify(home);
        case 'recommend':
        case 'homeVod':
            TYPE = 'home';
            if (rule.推荐) drpyHook(rule.推荐 === '*' ? rule.一级 : rule.推荐, MY_URL);
            return JSON.stringify({list: VODS});
        case 'category':
        case 'search':
            var category = args.op === 'category';
            TYPE = category ? 'cate' : 'search';
            MY_URL = drpyListUrl(category ? rule.url : rule.searchUrl, KEY);
            var hook = category || rule.搜索 === '*' ? rule.一级 : rule.搜索;
            drpyHook(hook, MY_URL);
            if (!Array.isArray(VODS)) throw new Error('drpy2 列表格式错误');
            var count = category && rule.pagecount && Number(rule.pagecount[MY_CATE]);
            return JSON.stringify({page: MY_PAGE, pagecount: count || (VODS.length ? 999 : MY_PAGE),
                limit: VODS.length, list: VODS});
        case 'detail':
            // Some rules deliberately use opaque ids beginning with "http", e.g. http148703.
            var id = args.id;
            if (rule.detailUrl && !/^https?:\/\//i.test(id) && id.indexOf('/') < 0) {
                var parts = id.split('$');
                id = rule.detailUrl.replace(/fyclass/g, function () { return parts.length > 1 ? parts[0] : ''; })
                    .replace(/fyid/g, function () { return encodeURIComponent(parts[parts.length - 1]); });
            }
            MY_URL = id.indexOf('/') >= 0 ? urljoin(MY_URL, id) : id;
            drpyHook(rule.二级, MY_URL);
            if (!VOD || typeof VOD !== 'object') throw new Error('drpy2 详情缺少 VOD');
            // The detail hook returns a single record for this list id. Keep the navigation id
            // even when the site's detail response contains its underlying numeric id.
            VOD.vod_id = args.id;
            return JSON.stringify({list: [VOD]});
        case 'play':
            MY_URL = args.id;
            var play = rule.play_parse && rule.lazy ? drpyHook(rule.lazy, MY_URL) : MY_URL;
            if (typeof play === 'string') play = {url: play, parse: 1, jx: 0};
            if (!play || !play.url) throw new Error('drpy2 未返回播放地址');
            return JSON.stringify(play);
        default:
            throw new Error('未知 drpy2 操作 ' + args.op);
    }
}
