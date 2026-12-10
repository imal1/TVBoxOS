/* ==========================================================================
   TVBoxOS_O Interactive Prototype Data Layer
   Strict Data Contract Compliance:
   - Only reliable/common TVBoxOS_O fields: vod_pic (2:3 vertical), vod_name,
     vod_remarks, vod_year, vod_area, vod_lang, vod_class, vod_director,
     vod_actor (plain text), vod_content, siteName, playLines, episodes.
   - NO ratings, NO 16:9 stills, NO trailers, NO actor avatars, NO EPG, NO logos.
   ========================================================================== */

window.TVBOX_DATA = {
  appName: "TVBoxOS",
  lanUrl: "http://192.168.1.108:9978/",
  categories: [
    { id: "home", label: "推荐" },
    { id: "movie", label: "电影" },
    { id: "series", label: "剧集" },
    { id: "anime", label: "动漫" },
    { id: "doc", label: "纪录片" },
    { id: "variety", label: "综艺" }
  ],

  sources: [
    "极速影视源",
    "量子资源站",
    "非凡高清库",
    "蓝光专线"
  ],

  parses: [
    "默认官解",
    "极速云解析",
    "高清线路A",
    "备用通用解"
  ],

  dynamicFilters: {
    movie: {
      "类型": ["全部", "科幻", "动作", "剧情", "悬疑", "动画"],
      "地区": ["全部", "美国", "中国大陆", "日本", "韩国", "英国"],
      "年份": ["全部", "2024", "2023", "2022", "2020之前"],
      "排序": ["最新", "人气"]
    },
    series: {
      "类型": ["全部", "科幻", "悬疑", "历史", "剧情", "喜剧"],
      "地区": ["全部", "美国", "英国", "德国", "日本"],
      "年份": ["全部", "2025", "2024", "2023", "2022"],
      "排序": ["最新", "人气"]
    },
    anime: {
      "类型": ["全部", "奇幻", "动作", "日常", "治愈"],
      "地区": ["全部", "日本", "美国"],
      "年份": ["全部", "2024", "2023", "2022"],
      "排序": ["最新", "人气"]
    },
    doc: {
      "类型": ["全部", "自然", "历史", "人文"],
      "地区": ["全部", "英国", "美国"],
      "年份": ["全部", "2024", "2023", "2022"],
      "排序": ["最新", "人气"]
    },
    variety: {
      "类型": ["全部", "纪实", "脱口秀", "真人秀"],
      "地区": ["全部", "英国", "美国", "中国大陆"],
      "年份": ["全部", "2025", "2024", "2023"],
      "排序": ["最新", "人气"]
    }
  },

  catalog: [
    {
      id: "dune2",
      category: "movie",
      vod_name: "沙丘2",
      vod_pic: "assets/posters/dune2.jpg",
      vod_year: "2024",
      vod_remarks: "4K HDR",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 动作 / 冒险",
      vod_director: "丹尼斯·维伦纽瓦",
      vod_actor: "提莫西·查拉梅 / 赞达亚 / 丽贝卡·弗格森 / 哈维尔·巴登",
      vod_content: "保罗·厄崔迪与契妮及弗雷曼人联手，踏上对毁灭其家族阴谋者的复仇之路，并在挚爱与已知宇宙的命运之间做出抉择。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: ["正片 4K HDR", "正片 1080P 原盘", "导演访谈花絮"] },
        { name: "蓝光备用", episodes: ["4K 杜比视界", "1080P 高码率"] }
      ]
    },
    {
      id: "three_body",
      category: "series",
      vod_name: "三体",
      vod_pic: "assets/posters/three_body.jpg",
      vod_year: "2024",
      vod_remarks: "全8集 4K",
      vod_area: "美国",
      vod_lang: "英语 / 汉语普通话",
      vod_class: "科幻 / 悬疑 / 剧情",
      vod_director: "曾国祥 / 敏基·斯皮罗",
      vod_actor: "杰丝·洪 / 利亚姆·坎宁安 / 本尼迪克特·王 / 艾莎·冈萨雷斯",
      vod_content: "1960年代的一个重大决定跨越时空影响至今，五位才华横溢的科学家面对自然规律的崩塌与人类历史上前所未有的威胁。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 8 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) },
        { name: "量子线路", episodes: Array.from({ length: 8 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集 蓝光`) }
      ]
    },
    {
      id: "oppenheimer",
      category: "movie",
      vod_name: "奥本海默",
      vod_pic: "assets/posters/oppenheimer.jpg",
      vod_year: "2023",
      vod_remarks: "4K IMAX",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "剧情 / 传记 / 历史",
      vod_director: "克里斯托弗·诺兰",
      vod_actor: "基里安·墨菲 / 艾米莉·布朗特 / 马特·达蒙 / 小罗伯特·唐尼",
      vod_content: "讲述理论物理学家罗伯特·奥本海默领导曼哈顿计划研发原子弹的历程，以及战后围绕个人与时代命运展开的听证风暴。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: ["正片 IMAX 4K", "正片 1080P"] },
        { name: "非凡专线", episodes: ["正片 蓝光国英双语"] }
      ]
    },
    {
      id: "shogun",
      category: "series",
      vod_name: "幕府将军",
      vod_pic: "assets/posters/shogun.jpg",
      vod_year: "2024",
      vod_remarks: "全10集",
      vod_area: "美国",
      vod_lang: "日语 / 英语",
      vod_class: "历史 / 剧情 / 战争",
      vod_director: "乔纳森·范塔勒肯 / 夏洛特·布伦斯特伦",
      vod_actor: "真田广之 / 柯斯莫·贾维斯 / 泽井杏奈 / 浅野忠信",
      vod_content: "1600年日本战国末期，英格兰领航员漂流至渔村，卷入吉井虎永将军在摄政议会危机中的权谋博弈与乱世风云。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 10 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) },
        { name: "备用线路", episodes: Array.from({ length: 10 }, (_, i) => `EP${String(i + 1).padStart(2, "0")} 超清`) }
      ]
    },
    {
      id: "severance",
      category: "series",
      vod_name: "人生切割术",
      vod_pic: "assets/posters/severance.jpg",
      vod_year: "2025",
      vod_remarks: "更新至第10集",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 悬疑 / 惊悚",
      vod_director: "本·斯蒂勒",
      vod_actor: "亚当·斯科特 / 布丽特·洛薇尔 / 扎克·切利 / 约翰·特托罗",
      vod_content: "卢蒙工业的员工接受了记忆分离手术，工作与生活记忆彻底隔绝。当旧日谜团浮现，马克开始追寻高墙背后的真相。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 10 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) },
        { name: "云播蓝光", episodes: Array.from({ length: 10 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集 4K`) }
      ]
    },
    {
      id: "wandering_earth2",
      category: "movie",
      vod_name: "流浪地球2",
      vod_pic: "assets/posters/wandering_earth2.jpg",
      vod_year: "2023",
      vod_remarks: "4K 60帧",
      vod_area: "中国大陆",
      vod_lang: "汉语普通话",
      vod_class: "科幻 / 灾难 / 冒险",
      vod_director: "郭帆",
      vod_actor: "吴京 / 刘德华 / 李雪健 / 沙溢 / 宁理",
      vod_content: "太阳危机来临之际，人类开启移山计划建造行星发动机与太空电梯，在数字生命与地球流浪的抉择中直面生死考验。",
      siteName: "极速影视源",
      recommendBucket: "douban",
      lines: [
        { name: "极速主线", episodes: ["正片 4K 高帧率", "正片 1080P"] },
        { name: "量子线路", episodes: ["蓝光原盘"] }
      ]
    },
    {
      id: "interstellar",
      category: "movie",
      vod_name: "星际穿越",
      vod_pic: "assets/posters/interstellar.jpg",
      vod_year: "2014",
      vod_remarks: "4K 重制",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 剧情 / 冒险",
      vod_director: "克里斯托弗·诺兰",
      vod_actor: "马修·麦康纳 / 安妮·海瑟薇 / 杰西卡·查斯坦 / 迈克尔·凯恩",
      vod_content: "地球沙尘肆虐、农作物接连枯萎，前宇航员库珀穿越土星附近的虫洞，在未知星系中为人类寻找新的宜居家园。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: ["正片 4K HDR", "正片 1080P"] }
      ]
    },
    {
      id: "frieren",
      category: "anime",
      vod_name: "葬送的芙莉莲",
      vod_pic: "assets/posters/frieren.jpg",
      vod_year: "2024",
      vod_remarks: "全28集",
      vod_area: "日本",
      vod_lang: "日语",
      vod_class: "奇幻 / 冒险 / 治愈",
      vod_director: "斋藤圭一郎",
      vod_actor: "种崎敦美 / 市之濑加那 / 小林千晃",
      vod_content: "打倒魔王后，拥有漫长生命的精灵魔法使芙莉莲踏上重新认识人类与追寻昔日战友回忆的平静旅途。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 28 }, (_, i) => `第${String(i + 1).padStart(2, "0")}话`) },
        { name: "动漫专线", episodes: Array.from({ length: 28 }, (_, i) => `第${String(i + 1).padStart(2, "0")}话 简繁`) }
      ]
    },
    {
      id: "arcane",
      category: "anime",
      vod_name: "双城之战",
      vod_pic: "assets/posters/arcane.jpg",
      vod_year: "2024",
      vod_remarks: "第二季全9集",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "动作 / 科幻 / 奇幻",
      vod_director: "帕斯卡尔·查鲁 / 阿诺德·德洛德",
      vod_actor: "海莉·斯坦菲尔德 / 艾拉·珀内尔 / 凯文·阿历詹卓",
      vod_content: "皮尔特沃夫与祖安的矛盾全面升级，蔚与金克丝在海克斯科技与命运裂痕中迎来终局对决。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 9 }, (_, i) => `S02E${String(i + 1).padStart(2, "0")}`) },
        { name: "备用线路", episodes: Array.from({ length: 9 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集 4K`) }
      ]
    },
    {
      id: "silo",
      category: "series",
      vod_name: "羊毛战记",
      vod_pic: "assets/posters/silo.jpg",
      vod_year: "2024",
      vod_remarks: "第二季全10集",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 悬疑 / 剧情",
      vod_director: "莫滕·泰杜姆",
      vod_actor: "丽贝卡·弗格森 / 蒂姆·罗宾斯 / 拉什达·琼斯",
      vod_content: "在荒芜有毒的未来世界，上万名幸存者居住在深达百层的地下筒仓之中，机械师朱丽叶决意揭开筒仓建造的秘密。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 10 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) }
      ]
    },
    {
      id: "blade_runner",
      category: "movie",
      vod_name: "银翼杀手2049",
      vod_pic: "assets/posters/blade_runner.jpg",
      vod_year: "2017",
      vod_remarks: "4K 蓝光",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 悬疑 / 剧情",
      vod_director: "丹尼斯·维伦纽瓦",
      vod_actor: "瑞恩·高斯林 / 哈里森·福特 / 安娜·德·阿玛斯",
      vod_content: "2049年，新一代银翼杀手K在执行任务时发现尘封三十年的秘密，线索指向失踪已久的前银翼杀手戴克。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: ["正片 4K HDR", "正片 1080P"] }
      ]
    },
    {
      id: "planet_earth",
      category: "doc",
      vod_name: "地球脉动 第三季",
      vod_pic: "assets/posters/planet_earth.jpg",
      vod_year: "2023",
      vod_remarks: "全8集 4K",
      vod_area: "英国",
      vod_lang: "英语",
      vod_class: "纪录片 / 自然",
      vod_director: "迈克·冈顿",
      vod_actor: "大卫·爱登堡",
      vod_content: "跨越全球数十个极端栖息地，以超高清影像记录海岸、海洋、沙漠与森林中野生动物适应剧变星球的壮丽篇章。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: ["第01集 海岸", "第02集 海洋", "第03集 沙漠与草原", "第04集 淡水", "第05集 森林", "第06集 极端之地", "第07集 人类", "第08集 英雄"] }
      ]
    },
    {
      id: "inception",
      category: "movie",
      vod_name: "盗梦空间",
      vod_pic: "assets/posters/inception.jpg",
      vod_year: "2010",
      vod_remarks: "4K HDR",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 悬疑 / 动作",
      vod_director: "克里斯托弗·诺兰",
      vod_actor: "莱昂纳多·迪卡普里奥 / 约瑟夫·高登-莱维特 / 艾利奥特·佩吉",
      vod_content: "造梦师柯布带领团队深入目标潜意识的多层梦境，尝试完成几乎不可能的“植入想法”任务以换取回家机会。",
      siteName: "量子资源站",
      recommendBucket: "site",
      lines: [
        { name: "量子主线", episodes: ["正片 4K", "正片 1080P"] }
      ]
    },
    {
      id: "spirited_away",
      category: "movie",
      vod_name: "千与千寻",
      vod_pic: "assets/posters/spirited_away.jpg",
      vod_year: "2001",
      vod_remarks: "1080P 修复",
      vod_area: "日本",
      vod_lang: "日语 / 国语",
      vod_class: "动画 / 奇幻 / 治愈",
      vod_director: "宫崎骏",
      vod_actor: "柊瑠美 / 入野自由 / 夏木真理",
      vod_content: "十岁少女千寻随父母搬家误入神灵异界，在油屋历练成长，最终找回名字与救回父母的勇气。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: ["正片 日语中字", "正片 国语配音"] }
      ]
    },
    {
      id: "parasite",
      category: "movie",
      vod_name: "寄生虫",
      vod_pic: "assets/posters/parasite.jpg",
      vod_year: "2019",
      vod_remarks: "4K 蓝光",
      vod_area: "韩国",
      vod_lang: "韩语",
      vod_class: "剧情 / 悬疑",
      vod_director: "奉俊昊",
      vod_actor: "宋康昊 / 李善均 / 曹汝贞 / 崔宇植",
      vod_content: "居住在半地下室的金家四口借家教机会步步进入豪宅朴社长一家，却在暴雨夜揭开意想不到的暗房秘密。",
      siteName: "非凡高清库",
      recommendBucket: "site",
      lines: [
        { name: "非凡主线", episodes: ["正片 4K", "黑白特别版"] }
      ]
    },
    {
      id: "spy_x_family",
      category: "anime",
      vod_name: "间谍过家家",
      vod_pic: "assets/posters/spy_x_family.jpg",
      vod_year: "2023",
      vod_remarks: "更新至第37话",
      vod_area: "日本",
      vod_lang: "日语",
      vod_class: "日常 / 喜剧 / 动作",
      vod_director: "古桥一浩",
      vod_actor: "江口拓也 / 种崎敦美 / 早见沙织",
      vod_content: "王牌间谍、职业杀手与读心术少女各自隐瞒真实身份组成临时家庭，在日常乌龙与秘密任务间守护和平。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 12 }, (_, i) => `第${String(i + 1).padStart(2, "0")}话`) }
      ]
    },
    {
      id: "the_last_of_us",
      category: "series",
      vod_name: "最后生还者",
      vod_pic: "assets/posters/the_last_of_us.jpg",
      vod_year: "2023",
      vod_remarks: "全9集 4K",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "剧情 / 科幻 / 冒险",
      vod_director: "克雷格·麦辛",
      vod_actor: "佩德罗·帕斯卡 / 贝拉·拉姆齐",
      vod_content: "现代文明崩塌二十年后，饱经沧桑的幸存者乔尔受托护送十四岁少女艾莉横穿废土美国。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 9 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) }
      ]
    },
    {
      id: "dark",
      category: "series",
      vod_name: "暗黑",
      vod_pic: "assets/posters/dark.jpg",
      vod_year: "2020",
      vod_remarks: "三季完结",
      vod_area: "德国",
      vod_lang: "德语",
      vod_class: "科幻 / 悬疑 / 惊悚",
      vod_director: "巴伦·博·欧达尔",
      vod_actor: "路易斯·霍夫曼 / 丽莎·维卡里",
      vod_content: "德国小镇温登接连发生儿童失踪案，四个家族跨越数个三十三年时间循环的秘密随之浮出水面。",
      siteName: "量子资源站",
      recommendBucket: "site",
      lines: [
        { name: "量子主线", episodes: Array.from({ length: 10 }, (_, i) => `S01E${String(i + 1).padStart(2, "0")}`) }
      ]
    },
    {
      id: "ted_lasso",
      category: "variety",
      vod_name: "足球教练",
      vod_pic: "assets/posters/ted_lasso.jpg",
      vod_year: "2023",
      vod_remarks: "三季全34集",
      vod_area: "英国",
      vod_lang: "英语",
      vod_class: "喜剧 / 剧情 / 运动",
      vod_director: "德克兰·罗内",
      vod_actor: "杰森·苏戴奇斯 / 汉娜·沃丁厄姆",
      vod_content: "美式橄榄球教练泰德受邀远赴英国执教英超俱乐部，以乐观真诚凝聚球队与更衣室人心。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: ["第20261205期 超长幕后特辑与主创对谈回顾", "第01集 启程伦敦", "第02集 饼干外交", "第03集 更衣室风波", "第04集 慈善晚宴", "第05集 逆转时刻"] }
      ]
    },
    {
      id: "slow_horses",
      category: "series",
      vod_name: "流人",
      vod_pic: "assets/posters/slow_horses.jpg",
      vod_year: "2024",
      vod_remarks: "第四季全6集",
      vod_area: "英国",
      vod_lang: "英语",
      vod_class: "悬疑 / 谍战 / 剧情",
      vod_director: "詹姆斯·霍斯",
      vod_actor: "加里·奥德曼 / 杰克·劳登 / 克里斯汀·斯科特·托马斯",
      vod_content: "被军情五处发配至斯劳部门的失意特工们，在毒舌上司兰姆带领下屡次卷入伦敦暗流涌动的谍战事件。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 6 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) }
      ]
    },
    {
      id: "chernobyl",
      category: "doc",
      vod_name: "切尔诺贝利",
      vod_pic: "assets/posters/chernobyl.jpg",
      vod_year: "2019",
      vod_remarks: "全5集 蓝光",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "历史 / 剧情 / 纪实",
      vod_director: "乔韩·瑞克",
      vod_actor: "杰瑞德·哈里斯 / 斯特兰·斯卡斯加德 / 艾米丽·沃森",
      vod_content: "冷静克制地回溯1986年切尔诺贝利核事故发生后的抢险救援、科学调查与历史教训。",
      siteName: "非凡高清库",
      recommendBucket: "site",
      lines: [
        { name: "非凡主线", episodes: Array.from({ length: 5 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) }
      ]
    },
    {
      id: "andor",
      category: "variety",
      vod_name: "安多",
      vod_pic: "assets/posters/andor.jpg",
      vod_year: "2025",
      vod_remarks: "更新至第12集",
      vod_area: "美国",
      vod_lang: "英语",
      vod_class: "科幻 / 动作 / 剧情",
      vod_director: "托尼·吉尔罗伊",
      vod_actor: "迭戈·卢纳 / 斯特兰·斯卡斯加德",
      vod_content: "聚焦卡西安·安多在帝国阴影下觉醒并走向反抗风暴的成长历程。",
      siteName: "极速影视源",
      recommendBucket: "site",
      lines: [
        { name: "极速主线", episodes: Array.from({ length: 12 }, (_, i) => `第${String(i + 1).padStart(2, "0")}集`) }
      ]
    }
  ],

  initialHistory: [
    { id: "three_body", lastEpisode: "第03集", siteName: "极速影视源", progressPct: 64, remainingText: "剩余 21 分钟" },
    { id: "dune2", lastEpisode: "正片 4K HDR", siteName: "极速影视源", progressPct: 48, remainingText: "剩余 1 小时 26 分" },
    { id: "severance", lastEpisode: "第05集", siteName: "极速影视源", progressPct: 82, remainingText: "剩余 9 分钟" },
    { id: "frieren", lastEpisode: "第14话", siteName: "极速影视源", progressPct: 35, remainingText: "剩余 16 分钟" },
    { id: "shogun", lastEpisode: "第04集", siteName: "极速影视源", progressPct: 51, remainingText: "剩余 29 分钟" },
    { id: "planet_earth", lastEpisode: "第02集 海洋", siteName: "极速影视源", progressPct: 74, remainingText: "剩余 14 分钟" }
  ],

  initialFavorites: ["dune2", "oppenheimer", "shogun", "frieren", "interstellar"],

  hotKeywords: [
    "沙丘2",
    "三体",
    "人生切割术",
    "幕府将军",
    "奥本海默",
    "葬送的芙莉莲",
    "流浪地球2",
    "星际穿越",
    "双城之战",
    "地球脉动"
  ],

  liveGroups: [
    {
      id: "cctv",
      name: "央视频道",
      password: null,
      channels: [
        {
          id: "cctv1", num: "001", name: "CCTV-1 综合", logoCode: "CCTV 1", logoAccent: "#E04848",
          epgNow: { title: "焦点访谈 · 科技赋能新质生产力", timeRange: "19:38 - 19:55", progressPct: 62 },
          epgNext: { title: "黄金档剧场：大河之北 第14集", timeRange: "20:05 - 20:55" },
          lines: ["线路1 · 4K组播", "线路2 · 联通高清", "线路3 · 备用HLS"]
        },
        {
          id: "cctv5", num: "002", name: "CCTV-5 体育", logoCode: "CCTV 5", logoAccent: "#2E8BFF",
          epgNow: { title: "天下足球 · 欧洲联赛周末精选集锦", timeRange: "19:30 - 21:00", progressPct: 48 },
          epgNext: { title: "体育世界 · 晚间赛事快报", timeRange: "21:00 - 21:45" },
          lines: ["线路1 · 50帧高清", "线路2 · 移动专线"]
        },
        {
          id: "cctv6", num: "003", name: "CCTV-6 电影", logoCode: "CCTV 6", logoAccent: "#9D7BFF",
          epgNow: { title: "佳片有约：星际穿越（4K修复版）", timeRange: "19:15 - 22:00", progressPct: 37 },
          epgNext: { title: "中国电影报道", timeRange: "22:00 - 22:30" },
          lines: ["线路1 · 1080P", "线路2 · 备用线路"]
        },
        {
          id: "cctv9", num: "004", name: "CCTV-9 纪录", logoCode: "CCTV 9", logoAccent: "#26C6A8",
          epgNow: { title: "航拍中国 · 冬季特别篇", timeRange: "19:20 - 20:10", progressPct: 71 },
          epgNext: { title: "蓝色星球 II：深海奇观", timeRange: "20:10 - 21:00" },
          lines: ["线路1 · 1080P", "线路2 · 备用HLS"]
        },
        {
          id: "cctv13", num: "005", name: "CCTV-13 新闻", logoCode: "CCTV 13", logoAccent: "#4E95FF",
          epgNow: { title: "东方时空 · 晚间深度连线", timeRange: "20:00 - 21:00", progressPct: 24 },
          epgNext: { title: "新闻1+1", timeRange: "21:30 - 22:00" },
          lines: ["线路1 · 高清主线", "线路2 · 低延迟源"]
        }
      ]
    },
    {
      id: "satellite",
      name: "卫视频道",
      password: null,
      channels: [
        {
          id: "hunan", num: "011", name: "湖南卫视", logoCode: "HNTV", logoAccent: "#FF7B3B",
          epgNow: { title: "声生不息 · 港乐季特别舞台", timeRange: "19:30 - 21:15", progressPct: 55 },
          epgNext: { title: "金鹰独播剧场", timeRange: "21:15 - 22:10" },
          lines: ["线路1 · 1080P", "线路2 · 备用源"]
        },
        {
          id: "zhejiang", num: "012", name: "浙江卫视", logoCode: "ZJTV", logoAccent: "#3A9CFF",
          epgNow: { title: "奔跑吧 · 丝路特别季 第06期", timeRange: "20:20 - 21:50", progressPct: 33 },
          epgNext: { title: "今日评说", timeRange: "21:50 - 22:20" },
          lines: ["线路1 · 1080P", "线路2 · 备用源"]
        },
        {
          id: "jiangsu", num: "013", name: "江苏卫视", logoCode: "JSTV", logoAccent: "#E9505C",
          epgNow: { title: "最强大脑 · 国际巅峰挑战赛", timeRange: "20:10 - 21:40", progressPct: 41 },
          epgNext: { title: "非诚勿扰 精选", timeRange: "21:40 - 22:50" },
          lines: ["线路1 · 1080P"]
        },
        {
          id: "dragon", num: "014", name: "东方卫视", logoCode: "DFTV", logoAccent: "#F26544",
          epgNow: { title: "东方看大剧：繁花（高帧率重播）", timeRange: "19:30 - 21:05", progressPct: 68 },
          epgNext: { title: "晚间新闻", timeRange: "21:05 - 21:35" },
          lines: ["线路1 · 1080P", "线路2 · 电信高清"]
        }
      ]
    },
    {
      id: "cinema",
      name: "影院轮播",
      password: null,
      channels: [
        {
          id: "scifi_ch", num: "021", name: "科幻影院 4K", logoCode: "SCI-FI", logoAccent: "#4DD4D0",
          epgNow: { title: "银翼杀手2049（杜比视界轮播）", timeRange: "19:00 - 21:44", progressPct: 45 },
          epgNext: { title: "沙丘2（IMAX 4K版）", timeRange: "21:45 - 00:30" },
          lines: ["线路1 · 4K高码", "线路2 · 1080P"]
        },
        {
          id: "doc_ch", num: "022", name: "自然探索纪录", logoCode: "EARTH", logoAccent: "#45D483",
          epgNow: { title: "地球脉动 III · 海岸线奇迹", timeRange: "19:30 - 20:25", progressPct: 79 },
          epgNext: { title: "冰冻星球 II · 极地之巅", timeRange: "20:25 - 21:20" },
          lines: ["线路1 · 1080P"]
        }
      ]
    },
    {
      id: "private",
      name: "私密测试组",
      password: "1234",
      channels: [
        {
          id: "test_uhd", num: "091", name: "4K HDR 码率测试流", logoCode: "UHD", logoAccent: "#F5B841",
          epgNow: { title: "HEVC 10bit 60fps 演示片（35Mbps）", timeRange: "24H 循环", progressPct: 50 },
          epgNext: { title: "HLG HDR 色域校准测试卡", timeRange: "循环切播" },
          lines: ["线路1 · Media3直连", "线路2 · 系统播放器"]
        },
        {
          id: "test_rtsp", num: "092", name: "局域网 RTSP 调试台", logoCode: "RTSP", logoAccent: "#8E98A8",
          epgNow: { title: "局域网低延迟推流测试画面", timeRange: "实时流", progressPct: 100 },
          epgNext: { title: "持续在线", timeRange: "—" },
          lines: ["线路1 · RTSP内网"]
        }
      ]
    }
  ],

  initialApiHistory: [
    { url: "https://config.example.net/tvbox/main.json", note: "当前主力配置" },
    { url: "clan://localhost/tvbox_local/custom.json", note: "局域网私有源" },
    { url: "https://mirror.example.net/vod/lite.json", note: "精简点播备份" }
  ],

  initialBackups: [
    { id: "bk-1", name: "2026-12-08_21-15", detail: "SQLite + Hawk 配置 · no_backup/tvbox_backup" },
    { id: "bk-2", name: "2026-11-29_10-40", detail: "SQLite + Hawk 配置 · no_backup/tvbox_backup" }
  ],

  designTokens: [
    {
      group: "基础色彩 (ColorScheme)",
      items: [
        { name: "tvBackground", val: "#07090D", swatch: "#07090D" },
        { name: "tvSurface1", val: "#11151E", swatch: "#11151E" },
        { name: "tvTextPrimary", val: "#F5F7FA (≥16:1)", swatch: "#F5F7FA" },
        { name: "tvTextSecondary", val: "rgba(235,240,248,0.76)", swatch: "rgba(235,240,248,0.76)" },
        { name: "tvAccentBlue", val: "#5EA6FF", swatch: "#5EA6FF" },
        { name: "tvAccentCyan", val: "#4DD4D0", swatch: "#4DD4D0" },
        { name: "tvDanger", val: "#FF5D6C", swatch: "#FF5D6C" }
      ]
    },
    {
      group: "液态玻璃 vs 低端机降级 (Haze 2.2.0)",
      items: [
        { name: "glassDockBg", val: "White 13%→6% + blur(28dp)" },
        { name: "glassDockBorder", val: "White 22% (1dp specular)" },
        { name: "fallbackDockBg", val: "#181D28 93% (0dp blur)" },
        { name: "videoScrimBottom", val: "#05070B 94%→0% (禁模糊)" },
        { name: "videoDrawerBg", val: "#0B0E15 92% (禁模糊)" }
      ]
    },
    {
      group: "10-Foot 排版与安全区 (960×540dp)",
      items: [
        { name: "overscanSafeMargin", val: "H: 48dp / V: 27dp" },
        { name: "heroTitle", val: "32sp Bold · Line 1.16" },
        { name: "tabLabel", val: "13sp Medium · 下划线 18×2dp" },
        { name: "cardTitle", val: "11sp Medium · 单行省略" },
        { name: "posterRatio", val: "2:3 · ContentScale.Crop" }
      ]
    },
    {
      group: "遥控器焦点与动效 (Focus & Motion)",
      items: [
        { name: "focusScaleCard", val: "1.075× (Spring 190ms)" },
        { name: "focusBorder", val: "2dp #FFFFFF + Ambient Glow" },
        { name: "backdropDebounce", val: "160ms 防抖 + 300ms 渐隐" },
        { name: "modalMaxDepth", val: "≤ 1 层 (不叠加弹窗)" }
      ]
    }
  ]
};

/* Enrich catalog with realistic demo metadata (ratings, duration, tech badges, cast, trailer) */
(function enrichCatalogMockData() {
  const MOCK_META = {
    dune2:            { rating: "8.3", duration: "2小时46分", durationSec: 9960, ageRating: "PG-13", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "厄拉科斯星球的终极救世预言", trailerDur: "2:28" },
    three_body:       { rating: "8.1", duration: "每集 58 分钟", durationSec: 3480, ageRating: "TV-MA", badges: ["4K", "杜比视界", "HDR10+"], tagline: "跨越时空的文明博弈与物理学危机", trailerDur: "2:15" },
    oppenheimer:      { rating: "8.8", duration: "3小时00分", durationSec: 10800, ageRating: "R", badges: ["4K", "IMAX", "DTS:X"], tagline: "改变现代世界命运的普罗米修斯", trailerDur: "3:02" },
    shogun:           { rating: "8.7", duration: "每集 60 分钟", durationSec: 3600, ageRating: "TV-MA", badges: ["4K", "杜比视界", "5.1"], tagline: "战国乱世下的权谋博弈与命运交错", trailerDur: "2:19" },
    severance:        { rating: "9.1", duration: "每集 52 分钟", durationSec: 3120, ageRating: "TV-MA", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "工作与生活记忆被彻底切割之后", trailerDur: "2:06" },
    wandering_earth2: { rating: "8.3", duration: "2小时53分", durationSec: 10380, ageRating: "12+", badges: ["4K", "60FPS", "杜比全景声"], tagline: "危难当前，唯有责任与人类勇气", trailerDur: "2:44" },
    interstellar:     { rating: "9.4", duration: "2小时49分", durationSec: 10140, ageRating: "PG-13", badges: ["4K", "IMAX", "HDR"], tagline: "爱是唯一可以超越时间与空间的事物", trailerDur: "2:33" },
    frieren:          { rating: "9.5", duration: "每集 24 分钟", durationSec: 1440, ageRating: "12+", badges: ["1080P", "高码率", "日英双语"], tagline: "打倒魔王之后，重新认识人类的漫长旅途", trailerDur: "1:52" },
    arcane:           { rating: "9.2", duration: "每集 42 分钟", durationSec: 2520, ageRating: "TV-14", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "皮尔特沃夫与祖安的终局之战", trailerDur: "2:11" },
    silo:             { rating: "8.4", duration: "每集 50 分钟", durationSec: 3000, ageRating: "TV-MA", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "地下百层筒仓隐藏的终极秘密", trailerDur: "2:24" },
    blade_runner:     { rating: "8.5", duration: "2小时44分", durationSec: 9840, ageRating: "R", badges: ["4K", "HDR10", "杜比全景声"], tagline: "赛博废土中追寻灵魂与记忆的真相", trailerDur: "2:18" },
    planet_earth:     { rating: "9.6", duration: "每集 55 分钟", durationSec: 3300, ageRating: "全年龄", badges: ["4K", "HLG HDR", "杜比全景声"], tagline: "自然史诗三部曲的巅峰之作", trailerDur: "2:40" },
    inception:        { rating: "9.4", duration: "2小时28分", durationSec: 8880, ageRating: "PG-13", badges: ["4K", "HDR10", "5.1"], tagline: "潜意识深处的多层盗梦迷宫", trailerDur: "2:26" },
    spirited_away:    { rating: "9.4", duration: "2小时05分", durationSec: 7500, ageRating: "全年龄", badges: ["1080P", "蓝光修复", "国日双语"], tagline: "永远不要忘记自己的名字", trailerDur: "1:58" },
    parasite:         { rating: "8.8", duration: "2小时12分", durationSec: 7920, ageRating: "R", badges: ["4K", "HDR", "杜比全景声"], tagline: "阶层暗涌下的黑色幽默与悬疑张力", trailerDur: "2:14" },
    spy_x_family:     { rating: "8.9", duration: "每集 24 分钟", durationSec: 1440, ageRating: "12+", badges: ["1080P", "高帧率", "日语音轨"], tagline: "各怀秘密的临时家庭与温暖日常", trailerDur: "1:45" },
    the_last_of_us:   { rating: "9.0", duration: "每集 56 分钟", durationSec: 3360, ageRating: "TV-MA", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "废土穿行中的人性羁绊与希望", trailerDur: "2:21" },
    dark:             { rating: "9.3", duration: "每集 54 分钟", durationSec: 3240, ageRating: "TV-MA", badges: ["4K", "HDR", "5.1"], tagline: "一切相连：三十三年的宿命时间闭环", trailerDur: "2:08" },
    ted_lasso:        { rating: "9.1", duration: "每集 45 分钟", durationSec: 2700, ageRating: "TV-MA", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "相信自己，以真诚与乐观逆转球场", trailerDur: "2:02" },
    slow_horses:      { rating: "8.8", duration: "每集 48 分钟", durationSec: 2880, ageRating: "TV-MA", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "伦敦暗影里的反套路谍战群像", trailerDur: "2:12" },
    chernobyl:        { rating: "9.6", duration: "每集 62 分钟", durationSec: 3720, ageRating: "TV-MA", badges: ["4K", "蓝光", "5.1"], tagline: "真相的代价与人类勇气的历史切片", trailerDur: "2:29" },
    andor:            { rating: "9.0", duration: "每集 46 分钟", durationSec: 2760, ageRating: "TV-14", badges: ["4K", "杜比视界", "杜比全景声"], tagline: "帝国阴影下星火燎原的反抗史诗", trailerDur: "2:17" }
  };

  const TINTS = ["#4E8BFF", "#45B9B5", "#8B7BFF", "#E27D5F", "#52B788", "#D99B43"];

  window.TVBOX_DATA.catalog.forEach((v, idx) => {
    const m = MOCK_META[v.id] || { rating: "8.5", duration: "每集 48 分钟", durationSec: 2880, ageRating: "12+", badges: ["4K", "HDR"], tagline: "", trailerDur: "2:00" };
    v.rating = m.rating;
    v.duration = m.duration;
    v.durationSec = m.durationSec;
    v.ageRating = m.ageRating;
    v.qualityBadges = m.badges;
    v.tagline = m.tagline;
    v.trailerDur = m.trailerDur;
    const names = (v.vod_actor || "").split("/").map((s) => s.trim()).filter(Boolean);
    const dirNames = (v.vod_director || "").split("/").map((s) => s.trim()).filter(Boolean);
    v.castList = [
      ...dirNames.slice(0, 1).map((name, i) => ({
        name,
        role: "导演",
        initials: name.slice(0, 1),
        tint: TINTS[(idx + i) % TINTS.length]
      })),
      ...names.slice(0, 4).map((name, i) => ({
        name,
        role: i === 0 ? "领衔主演" : "主演",
        initials: name.slice(0, 1),
        tint: TINTS[(idx + i + 2) % TINTS.length]
      }))
    ];
  });
})();
