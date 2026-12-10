// Offline drpy2 smoke fixture. No hook performs I/O.
var rule = {
    title: '离线演示',
    host: 'https://fixture.invalid',
    class_name: '电影&剧集',
    class_url: '1&2',
    filter: {'1': [{key: 'area', name: '地区', value: [{n: '全部', v: ''}]}]},
    url: '/category/fyclass/fypage',
    searchUrl: '/search?wd=**&page=fypage',
    推荐: `js: setResult([{url: 'http101', title: '离线推荐'}]);`,
    一级: `js:
        if (input !== HOST + '/category/' + MY_CATE + '/' + MY_PAGE) throw new Error('分类地址错误');
        setResult([{url: 'http101', title: '离线电影', desc: MY_FL.area || '全部'}]);`,
    搜索: `js:
        if (input !== HOST + '/search?wd=' + encodeURIComponent(KEY) + '&page=' + MY_PAGE) throw new Error('搜索地址错误');
        setResult([{url: 'http101', title: KEY}]);`,
    二级: `js:
        if (input !== 'http101') throw new Error('详情 ID 错误');
        VOD = {vod_id: input, vod_name: '离线电影', vod_play_from: '离线线路', vod_play_url: '第一集$episode-1'};`,
    play_parse: true,
    lazy: `js:
        if (input !== 'episode-1' || flag !== '离线线路') throw new Error('播放参数错误');
        eval(getCryptoJS);
        if (CryptoJS.SHA1(CryptoJS.MD5('abc').toString()).toString() !== 'b349e67445488ae1fad84633400057e759a46fb3') throw new Error('签名错误');
        input = {url: 'https://fixture.invalid/sample.m3u8', parse: 0, jx: 0};`
};
