/* ==========================================================================
   TVBoxOS_O Interactive TV Prototype Application
   - Full 8-module TVBoxOS_O scope (strictly no out-of-scope features)
   - Spatial D-Pad navigation + Focus memory + Back stack
   - Debounced Hero Backdrop crossfade + Single-layer Modals
   - State simulation: normal / loading / empty / error / broken-poster
   - Material mode toggle: Liquid Glass (Haze) vs Low-end Solid Fallback
   ========================================================================== */

(function () {
  "use strict";

  const DATA = window.TVBOX_DATA;

  /* ---------- Unified Stroke SVG Icons (All carry .od-icon) ---------- */
  const ICONS = {
    search: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>`,
    live: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="6" width="19" height="13" rx="2.5"/><path d="m8 2.5 4 3.5 4-3.5"/><path d="M9 12.5h6"/></svg>`,
    history: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/></svg>`,
    collect: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20.5 4.6 13.4a4.8 4.8 0 0 1 6.8-6.8L12 7.2l.6-.6a4.8 4.8 0 0 1 6.8 6.8Z"/></svg>`,
    push: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><path d="M14 14h3v3h-3zM18 18h3v3h-3zM18 14h3M14 18v3"/></svg>`,
    settings: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33h.01a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51h.01a1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82v.01a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>`,
    play: `<svg class="od-icon" viewBox="0 0 24 24" fill="currentColor"><path d="M7 5.2v13.6a1 1 0 0 0 1.5.86l11.2-6.8a1 1 0 0 0 0-1.72L8.5 4.34A1 1 0 0 0 7 5.2Z"/></svg>`,
    pause: `<svg class="od-icon" viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4.5" width="4.2" height="15" rx="1.2"/><rect x="13.8" y="4.5" width="4.2" height="15" rx="1.2"/></svg>`,
    back: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6"/></svg>`,
    filter: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 6h16M7 12h10M10 18h4"/></svg>`,
    sort: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m7 15 5 5 5-5M7 9l5-5 5 5"/></svg>`,
    lock: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>`,
    trash: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6"/></svg>`,
    film: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"/></svg>`,
    alert: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 8v4M12 16h.01"/></svg>`,
    check: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="m5 12.5 4.5 4.5L19 7.5"/></svg>`,
    prev: `<svg class="od-icon" viewBox="0 0 24 24" fill="currentColor"><rect x="5" y="5.5" width="2.4" height="13" rx="1"/><path d="M18.2 6.2v11.6a.9.9 0 0 1-1.4.75L9.2 12.75a.9.9 0 0 1 0-1.5l7.6-5.8a.9.9 0 0 1 1.4.75Z"/></svg>`,
    next: `<svg class="od-icon" viewBox="0 0 24 24" fill="currentColor"><rect x="16.6" y="5.5" width="2.4" height="13" rx="1"/><path d="M5.8 6.2v11.6a.9.9 0 0 0 1.4.75l7.6-5.8a.9.9 0 0 0 0-1.5L7.2 5.45a.9.9 0 0 0-1.4.75Z"/></svg>`,
    replay: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/></svg>`,
    chevronRight: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 6 6 6-6 6"/></svg>`,
    info: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 16v-4M12 8h.01"/></svg>`,
    list: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/></svg>`,
    sliders: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6"/></svg>`,
    star: `<svg class="od-icon" viewBox="0 0 24 24" fill="currentColor"><path d="m12 2.8 2.85 5.77 6.37.93-4.61 4.49 1.09 6.34L12 17.34l-5.7 2.99 1.09-6.34-4.61-4.49 6.37-.93L12 2.8Z"/></svg>`,
    globe: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/></svg>`,
    link: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M10 13a5 5 0 0 0 7.07 0l2.83-2.83a5 5 0 0 0-7.07-7.07L11 4.93"/><path d="M14 11a5 5 0 0 0-7.07 0L4.1 13.83a5 5 0 0 0 7.07 7.07L13 19.07"/></svg>`,
    sparkles: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="m12 3 1.8 4.8L18.5 9.5l-4.7 1.7L12 16l-1.8-4.8-4.7-1.7 4.7-1.7L12 3Z"/><path d="m19 15 .9 2.1L22 18l-2.1.9L19 21l-.9-2.1L16 18l2.1-.9L19 15Z"/></svg>`,
    grid: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.5"/></svg>`,
    cpu: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="6" width="12" height="12" rx="2"/><path d="M9 1v3M15 1v3M9 20v3M15 20v3M1 9h3M1 15h3M20 9h3M20 15h3"/></svg>`,
    tv: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="4.5" width="19" height="13" rx="2.5"/><path d="M8 20.5h8M12 17.5v3"/></svg>`,
    shield: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3 4.5 6.2v5.4c0 4.6 3.2 8.7 7.5 9.9 4.3-1.2 7.5-5.3 7.5-9.9V6.2L12 3Z"/><path d="m9.5 12.2 1.8 1.8 3.6-3.8"/></svg>`,
    database: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><ellipse cx="12" cy="5.5" rx="8" ry="3"/><path d="M4 5.5v6.5c0 1.66 3.58 3 8 3s8-1.34 8-3V5.5"/><path d="M4 12v6.5c0 1.66 3.58 3 8 3s8-1.34 8-3V12"/></svg>`,
    bug: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="8" y="6" width="8" height="13" rx="4"/><path d="M9 6V4M15 6V4M4 11h4M16 11h4M4 16h4M16 16h4M5 7l3 2M19 7l-3 2"/></svg>`,
    activity: `<svg class="od-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12h4l2.5-6.5 4 13L16 12h5"/></svg>`
  };

  /* ---------- Crisp Deterministic SVG QR Generator ---------- */
  function buildQrSvg(seedText) {
    const size = 21;
    let hash = 2166136261;
    for (let i = 0; i < seedText.length; i++) {
      hash ^= seedText.charCodeAt(i);
      hash = Math.imul(hash, 16777619);
    }
    const cells = [];
    const isFinder = (r, c) =>
      (r < 7 && c < 7) || (r < 7 && c >= size - 7) || (r >= size - 7 && c < 7);

    for (let r = 0; r < size; r++) {
      for (let c = 0; c < size; c++) {
        let on = false;
        if (isFinder(r, c)) {
          const lr = r < 7 ? r : r - (size - 7);
          const lc = c < 7 ? c : c - (size - 7);
          on = lr === 0 || lr === 6 || lc === 0 || lc === 6 || (lr >= 2 && lr <= 4 && lc >= 2 && lc <= 4);
        } else if (r === 6 || c === 6) {
          on = (r + c) % 2 === 0;
        } else {
          hash = Math.imul(hash ^ (r * 31 + c * 17), 16777619) >>> 0;
          on = (hash & 3) === 0 || ((r * 7 + c * 13 + (hash & 7)) % 5 === 0);
        }
        if (on) cells.push(`<rect x="${c}" y="${r}" width="1" height="1"/>`);
      }
    }
    return `<svg viewBox="0 0 ${size} ${size}" width="100%" height="100%" fill="#0B0E14" aria-label="局域网扫码二维码">${cells.join("")}</svg>`;
  }

  /* ---------- Global Prototype State ---------- */
  const state = {
    route: "home",            // home | category | detail | vod-player | live-player | search | history | collect | push | settings
    activeCategory: "movie",  // movie | series | anime | doc | variety
    routeStack: [],           // Back navigation stack
    focusMemory: {},          // route -> focusId
    currentFocusId: "home-card-0",

    /* Review Controls */
    viewState: "normal",      // normal | loading | empty | error | broken-poster
    materialMode: "glass",    // glass | fallback
    showSafeArea: false,
    showTokenDrawer: false,

    /* Home */
    homeFocusedVodId: "dune2",
    homeShelfRow: 0,          // 0 = Apple TV dock row, 1 = peeking row scrolled up

    /* Category & Dynamic Filters */
    categoryFilters: {},      // { movie: { 类型: '全部', ... } }
    categoryPage: 1,

    /* Detail */
    detailVodId: "dune2",
    detailMetadataOnly: false,
    detailLineIdx: 0,
    detailEpisodeIdx: 0,
    detailReverseOrder: false,

    /* VOD Player */
    vodPlaying: true,
    vodPositionSec: 1842,
    vodDurationSec: 5420,
    vodSpeedIdx: 1,           // [0.5, 1.0, 1.25, 1.5, 2.0, 3.0]
    vodScaleIdx: 0,           // [默认, 16:9, 4:3, 填充, 原始, 裁剪]
    vodKernelIdx: 0,          // [Media3, 系统播放器, MXPlayer, Reex]
    vodParseIdx: 0,
    vodIntroSkip: 90,
    vodOutroSkip: 120,
    vodSkipStep: 5,
    vodStatusMode: "normal",  // normal | fetching | sniffing | parsing | error
    vodSeekHint: null,
    vodActiveTab: null,       // null | info | episodes | parses | controls
    settingsFocusedId: "homeSource",

    /* Live TV */
    liveGroupIdx: 0,
    liveChannelIdx: 0,
    liveLineIdx: 0,
    liveDrawer: "left",       // none | left | right (start with left open for showcase)
    liveUnlockedGroups: {},   // { private: true }
    liveChannelKernelMap: {}, // channelId -> Media3 | 系统
    liveScale: "默认",
    liveTimeoutSec: 10,
    livePrefs: {
      showTime: true,
      showSpeed: true,
      reverseSwitch: false,
      crossGroup: true
    },

    /* Search */
    searchQuery: "",
    searchActiveQuery: "",

    /* History & Collect */
    history: DATA.initialHistory.map((h) => ({ ...h })),
    favorites: [...DATA.initialFavorites],
    historyDeleteMode: false,
    collectDeleteMode: false,

    /* Settings (11 Official Items) */
    settings: {
      homeSource: "极速影视源",
      apiUrl: "https://config.example.net/tvbox/main.json",
      homeRecommend: "豆瓣热播",  // 豆瓣热播 | 站点推荐 | 观看历史
      searchDisplay: "缩略图",    // 缩略图 | 文字列表
      playerKernel: "Media3（默认）",
      renderMode: "TextureView",
      scaleMode: "默认",
      safeDns: "关闭",
      debugModeUnlocked: false,
      debugModeEnabled: false
    },
    apiHistory: DATA.initialApiHistory.map((x) => ({ ...x })),
    backups: DATA.initialBackups.map((x) => ({ ...x })),
    aboutTapCount: 0,

    /* Single-Layer Active Modal */
    modal: null // null | { type, ...payload }
  };

  const SPEEDS = ["0.5x", "1.0x", "1.25x", "1.5x", "2.0x", "3.0x"];
  const SCALES = ["默认", "16:9", "4:3", "填充", "原始", "裁剪"];
  const VOD_KERNELS = ["Media3", "系统播放器", "MXPlayer", "Reex"];
  const VOD_STATUS_LABELS = {
    normal: "正常播放",
    fetching: "正在获取播放信息...",
    sniffing: "正在嗅探播放地址...",
    parsing: "正在解析播放地址...",
    error: "视频播放出错，请切换线路或内核"
  };

  /* ---------- DOM References ---------- */
  const elStage = document.getElementById("tvStage");
  const elBezel = document.getElementById("tvBezel");
  const elViewport = document.getElementById("stageViewport");
  const elSafeArea = document.getElementById("safeAreaGuide");
  const elToast = document.getElementById("tvToast");
  const elStatusRoute = document.getElementById("statusRoute");
  const elStatusFocus = document.getElementById("statusFocus");
  const elReviewModules = document.getElementById("reviewModules");
  const elStateSelect = document.getElementById("stateSelect");
  const elMaterialToggle = document.getElementById("materialToggle");
  const elSafeAreaToggle = document.getElementById("safeAreaToggle");
  const elTokenToggle = document.getElementById("tokenToggle");
  const elTokenDrawer = document.getElementById("tokenDrawer");
  const elTokenClose = document.getElementById("tokenClose");
  const elTokenBody = document.getElementById("tokenDrawerBody");

  let toastTimer = null;
  let backdropDebounceTimer = null;
  let seekHintTimer = null;

  /* ---------- Helpers ---------- */
  function escapeHtml(str) {
    return String(str == null ? "" : str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function getVodById(id) {
    return DATA.catalog.find((v) => v.id === id) || DATA.catalog[0];
  }

  function formatTime(sec) {
    const s = Math.max(0, Math.floor(sec));
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    const r = s % 60;
    const mm = String(m).padStart(2, "0");
    const rr = String(r).padStart(2, "0");
    return h > 0 ? `${String(h).padStart(2, "0")}:${mm}:${rr}` : `${mm}:${rr}`;
  }

  function getClockString() {
    const now = new Date();
    return `${String(now.getHours()).padStart(2, "0")}:${String(now.getMinutes()).padStart(2, "0")}`;
  }

  function showToast(msg) {
    if (!elToast) return;
    elToast.textContent = msg;
    elToast.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      elToast.hidden = true;
    }, 2400);
  }

  function getHomeListItems() {
    if (state.settings.homeRecommend === "观看历史") {
      return state.history.map((h) => {
        const v = getVodById(h.id);
        return { ...v, badgeBottom: `上次看到 ${h.lastEpisode}` };
      });
    }
    if (state.settings.homeRecommend === "站点推荐") {
      return DATA.catalog.filter((v) => v.recommendBucket === "site").slice(0, 12);
    }
    // 默认：豆瓣热播
    return [
      ...DATA.catalog.filter((v) => v.recommendBucket === "douban"),
      ...DATA.catalog.filter((v) => v.recommendBucket !== "douban")
    ];
  }

  function getActiveCategoryFilters(catId) {
    const schema = DATA.dynamicFilters[catId] || {};
    if (!state.categoryFilters[catId]) {
      const init = {};
      Object.keys(schema).forEach((k) => {
        init[k] = schema[k][0];
      });
      state.categoryFilters[catId] = init;
    }
    return state.categoryFilters[catId];
  }

  function getFilteredCategoryItems(catId) {
    const filters = getActiveCategoryFilters(catId);
    let list = DATA.catalog.filter((v) => v.category === catId);
    if (list.length < 5) {
      // Supplement category catalog cleanly for multi-row pagination demonstration
      const extra = DATA.catalog.filter((v) => v.category !== catId);
      list = [...list, ...extra.slice(0, Math.max(0, 10 - list.length))];
    }
    if (filters["类型"] && filters["类型"] !== "全部") {
      list = list.filter((v) => v.vod_class.includes(filters["类型"]));
    }
    if (filters["地区"] && filters["地区"] !== "全部") {
      list = list.filter((v) => v.vod_area.includes(filters["地区"]));
    }
    if (filters["年份"] && filters["年份"] !== "全部") {
      if (filters["年份"] === "2020之前") {
        list = list.filter((v) => parseInt(v.vod_year, 10) <= 2020);
      } else {
        list = list.filter((v) => v.vod_year === filters["年份"]);
      }
    }
    if (filters["排序"] === "最新") {
      list = [...list].sort((a, b) => parseInt(b.vod_year, 10) - parseInt(a.vod_year, 10));
    }
    return list;
  }

  /* ---------- Poster Card Renderer (2:3 Vertical + Broken Fallback + Optional Progress) ---------- */
  function renderPosterCard(vod, opts = {}) {
    const focusId = opts.focusId || `card-${vod.id}`;
    const action = opts.action || "open-vod";
    const isBroken = state.viewState === "broken-poster";
    const hasProgress = Number.isFinite(vod.progressPct);
    const topLeftHtml = opts.badgeTop
      ? `<span class="poster-badge-tl" style="color:#E8EEF7;">${escapeHtml(opts.badgeTop)}</span>`
      : vod.rating
      ? `<span class="poster-badge-tl">${ICONS.star}<span>${escapeHtml(vod.rating)}</span></span>`
      : vod.vod_year
      ? `<span class="poster-badge-tl" style="color:#E8EEF7;">${escapeHtml(vod.vod_year)}</span>`
      : "";
    const bottomRight = opts.badgeBottom || vod.vod_remarks || "";
    const deleteMode = !!opts.deleteMode;

    return `
      <button
        type="button"
        class="poster-card"
        data-focusable="true"
        data-focus-id="${escapeHtml(focusId)}"
        data-focus-label="${escapeHtml(vod.vod_name)}"
        data-action="${escapeHtml(action)}"
        data-vod-id="${escapeHtml(vod.id)}"
        ${opts.row != null ? `data-shelf-row="${opts.row}"` : ""}
      >
        <div class="poster-frame ${hasProgress ? "has-progress" : ""}">
          ${
            isBroken
              ? `<div class="poster-fallback">
                   ${ICONS.film}
                   <div class="poster-fallback-title od-clamp-2">${escapeHtml(vod.vod_name)}</div>
                   <div class="poster-fallback-sub">海报加载失败 · 兜底态</div>
                 </div>`
              : `<img src="${escapeHtml(vod.vod_pic)}" alt="${escapeHtml(vod.vod_name)}" loading="lazy" />`
          }
          ${topLeftHtml}
          ${hasProgress ? `<div class="poster-progress-bar" aria-label="观看进度 ${vod.progressPct}%"><div class="poster-progress-fill" style="width:${vod.progressPct}%"></div></div>` : ""}
          ${deleteMode ? `<span class="poster-delete-badge">确认删除</span>` : ""}
          ${bottomRight ? `<span class="poster-badge-br od-truncate">${escapeHtml(bottomRight)}</span>` : ""}
        </div>
        <span class="poster-title od-truncate">${escapeHtml(vod.vod_name)}</span>
        ${opts.subText ? `<span class="poster-meta-sub od-truncate">${escapeHtml(opts.subText)}</span>` : ""}
      </button>
    `;
  }

  /* ---------- Shared Android TV Top Bar (Reference: image-1.png) ---------- */
  function renderAndroidTopBar(activeTabId) {
    const tabsHtml = DATA.categories
      .map((cat) => {
        const isActive = cat.id === activeTabId;
        return `
          <button
            type="button"
            class="topbar-tab ${isActive ? "is-active" : ""}"
            data-focusable="true"
            data-focus-id="tab-${cat.id}"
            data-focus-label="分类：${cat.label}"
            data-action="switch-tab"
            data-tab="${cat.id}"
          >${escapeHtml(cat.label)}</button>
        `;
      })
      .join("");

    const rightBtns = [
      { id: "live-player", label: "直播", icon: ICONS.live },
      { id: "history", label: "历史", icon: ICONS.history },
      { id: "collect", label: "收藏", icon: ICONS.collect },
      { id: "push", label: "推送", icon: ICONS.push },
      { id: "settings", label: "设置", icon: ICONS.settings }
    ]
      .map(
        (btn) => `
        <button
          type="button"
          class="topbar-icon-btn"
          data-focusable="true"
          data-focus-id="topbtn-${btn.id}"
          data-focus-label="${btn.label}"
          data-action="nav-route"
          data-route="${btn.id}"
          aria-label="${btn.label}"
        >
          ${btn.icon}
          <span class="btn-tip">${btn.label}</span>
        </button>
      `
      )
      .join("");

    return `
      <header class="tv-topbar">
        <div class="topbar-left">
          <button
            type="button"
            class="topbar-search-btn"
            data-focusable="true"
            data-focus-id="topbtn-search"
            data-focus-label="搜索"
            data-action="nav-route"
            data-route="search"
          >
            ${ICONS.search}
            <span>搜索</span>
          </button>
          <nav class="topbar-tabs" aria-label="顶部分类导航">
            ${tabsHtml}
          </nav>
        </div>

        <div class="topbar-right">
          <div class="source-picker"><button type="button" class="topbar-app-tag source-trigger" data-focusable="true" data-focus-id="top-source" data-action="open-source-menu" data-focus-label="选择数据源" aria-haspopup="menu" aria-expanded="${state.modal?.type === 'top-source'}">${escapeHtml(state.settings.homeSource)} ▾</button>
          ${state.modal?.type === 'top-source' ? `<div class="source-menu" role="menu" aria-label="选择数据源">${DATA.sources.map((src,i) => `<button type="button" role="menuitemradio" aria-checked="${src === state.settings.homeSource}" data-focusable="true" data-action="apply-setting-select" data-key="homeSource" data-val="${escapeHtml(src)}" data-focus-id="source-option-${i}" data-focus-label="${escapeHtml(src)}">${escapeHtml(src)}<span>${src === state.settings.homeSource ? '✓' : ''}</span></button>`).join('')}</div>` : ''}</div>
          ${rightBtns}
          <span class="topbar-clock" id="tvClock">${getClockString()}</span>
        </div>
      </header>
    `;
  }

  /* ---------- Global State Views (Loading / Empty / Error) ---------- */
  function renderAbnormalState(kind, contextLabel) {
    if (kind === "loading") {
      return `
        <div class="apple-glass-dock" style="margin: 12px var(--safe-x);">
          <div class="dock-header">
            <span class="dock-title">正在加载${escapeHtml(contextLabel)}...</span>
          </div>
          <div class="skeleton-grid">
            ${Array.from({ length: 6 }, () => `<div class="skeleton-card"></div>`).join("")}
          </div>
        </div>
      `;
    }
    if (kind === "empty") {
      return `
        <div class="state-panel">
          ${ICONS.film}
          <div style="font-size:30px;font-weight:600;color:#FFF;">暂无${escapeHtml(contextLabel)}内容</div>
          <div style="font-size:24px;color:var(--tv-text-muted);">当前数据源或筛选条件下没有可展示的条目</div>
          <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="state-reset-btn" data-focus-label="恢复正常态" data-action="recover-state">
            恢复示例数据
          </button>
        </div>
      `;
    }
    return `
      <div class="state-panel">
        ${ICONS.alert}
        <div style="font-size:30px;font-weight:600;color:#FFF;">${escapeHtml(contextLabel)}加载失败</div>
        <div style="font-size:24px;color:var(--tv-text-muted);">接口超时或当前数据源不可达，请检查网络或切换数据源</div>
        <div class="od-row" style="--od-gap:12px;">
          <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="state-retry-btn" data-focus-label="重试加载" data-action="recover-state">
            重试加载
          </button>
          <button type="button" class="tv-btn" data-focusable="true" data-focus-id="state-source-btn" data-focus-label="切换数据源" data-action="nav-route" data-route="settings">
            前往设置切换源
          </button>
        </div>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 1: HOME (Android TV TopBar & Hero Backdrop + Apple TV Vertical Dock)
     ========================================================================== */
  function renderHomeView() {
    const items = getHomeListItems();
    const focusedVod = items.find((v) => v.id === state.homeFocusedVodId) || items[0] || DATA.catalog[0];
    const columns = 5;
    const isBroken = state.viewState === "broken-poster";
    const modeLabel = state.settings.homeRecommend;
    const shelfBody =
      state.viewState === "loading" || state.viewState === "empty" || state.viewState === "error"
        ? renderAbnormalState(state.viewState, `首页「${modeLabel}」`)
        : `
          <div class="home-shelf-area">
              <section class="apple-glass-dock" aria-label="推荐片单">
                <header class="dock-header">
                  <div class="dock-title">
                    <span>${escapeHtml(modeLabel)}</span>
                    <span class="dock-row-pill">${items.length} 部 · 共 ${Math.max(1, Math.ceil(items.length / columns))} 行</span>
                  </div>
                  <span class="dock-hint">方向键 ↓ 展开更多行 · 确认进入</span>
                </header>
                <div class="dock-scroll-viewport"><div class="dock-row-grid" style="--shelf-columns:${columns}">
                  ${items.map((vod, i) => renderPosterCard(vod, {focusId: `home-card-${i}`, action: modeLabel === "豆瓣热播" ? "open-douban-detail" : "open-vod", badgeBottom: vod.badgeBottom || vod.vod_remarks, subText: vod.remainingText || "", row: Math.floor(i / columns)})).join("")}
                </div></div>
              </section>
          </div>
        `;

    return `
      <div class="view-home ${state.homeShelfRow > 0 ? "is-dock-scrolled" : ""}">
        <!-- Android TV Upper-Right Large Hero Poster Backdrop -->
        <div class="hero-backdrop-layer">
          <img
            id="heroBackdropImg"
            class="hero-backdrop-img ${isBroken ? "is-broken" : ""}"
            src="${escapeHtml(focusedVod.vod_pic)}"
            alt=""
          />
          <div class="hero-backdrop-scrim"></div>
        </div>

        ${renderAndroidTopBar("home")}

        <!-- Android TV Left Hero Information Block -->
        <section class="home-hero-info" id="homeHeroInfo">
          <div class="hero-eyebrow-row" role="group" aria-label="推荐片单">
            ${["豆瓣热播", "站点推荐", "观看历史"].map((mode, i) => `
              <button type="button" class="hero-mode-badge" aria-pressed="${mode === modeLabel}"
                data-focusable="true" data-focus-id="home-mode-${i}" data-focus-label="${mode}"
                data-action="select-home-recommend" data-mode="${mode}">${mode}</button>
            `).join("")}
          </div>
          <h1 class="hero-title od-truncate" id="heroTitle">${escapeHtml(focusedVod.vod_name)}</h1>
          <div class="hero-meta-line" id="heroMeta">
            <span class="hero-rating-badge">${ICONS.star}<span>${escapeHtml(focusedVod.rating)}</span></span>
            <span>${escapeHtml(focusedVod.duration)}</span>
            ${focusedVod.vod_year ? `<span>${escapeHtml(focusedVod.vod_year)}</span>` : ""}
            ${focusedVod.vod_remarks ? `<span class="hero-remark-pill">${escapeHtml(focusedVod.vod_remarks)}</span>` : ""}
            ${(focusedVod.qualityBadges || []).slice(0, 2).map((b) => `<span class="tech-spec-badge">${escapeHtml(b)}</span>`).join("")}
            ${focusedVod.vod_class ? `<span>${escapeHtml(focusedVod.vod_class)}</span>` : ""}
          </div>
          ${
            focusedVod.vod_content
              ? `<p class="hero-synopsis od-clamp-2" id="heroSynopsis">${escapeHtml(focusedVod.vod_content)}</p>`
              : ""
          }
        </section>

        ${shelfBody}
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 2: CATEGORY GRID & DYNAMIC FILTER (Module 2)
     ========================================================================== */
  function renderCategoryView() {
    const cat = DATA.categories.find((c) => c.id === state.activeCategory) || DATA.categories[1];
    const filters = getActiveCategoryFilters(cat.id);
    const allFiltered = getFilteredCategoryItems(cat.id);
    const visibleItems = allFiltered.slice(0, state.categoryPage * 10);
    const activeFilterEntries = Object.entries(filters).filter(([, v]) => v !== "全部");

    const gridContent =
      state.viewState === "loading" || state.viewState === "empty" || state.viewState === "error"
        ? renderAbnormalState(state.viewState, `「${cat.label}」分类`)
        : visibleItems.length === 0
        ? renderAbnormalState("empty", "筛选结果")
        : `
          <div class="category-scroll">
            <div class="category-grid-5">
              ${visibleItems
                .map((vod, idx) =>
                  renderPosterCard(vod, {
                    focusId: `cat-card-${idx}`,
                    action: "open-vod"
                  })
                )
                .join("")}
            </div>
            <div class="load-more-row">
              <button
                type="button"
                class="tv-btn"
                data-focusable="true"
                data-focus-id="cat-load-more"
                data-focus-label="分页加载更多"
                data-action="category-load-more"
              >
                ${visibleItems.length < allFiltered.length ? "加载更多影片" : `已展示全部 ${visibleItems.length} 部影片`}
              </button>
            </div>
          </div>
        `;

    return `
      <div class="view-category">
        ${renderAndroidTopBar(cat.id)}
        <div class="category-subbar">
          <div class="category-active-filters">
            <span style="font-weight:600;color:#FFF;">${escapeHtml(cat.label)}频道</span>
            ${activeFilterEntries
              .map(([k, v]) => `<span class="filter-tag">${escapeHtml(k)}：${escapeHtml(v)}</span>`)
              .join("")}
            ${activeFilterEntries.length === 0 ? `<span class="filter-tag">全部影片</span>` : ""}
          </div>
          <button
            type="button"
            class="tv-btn is-primary"
            data-focusable="true"
            data-focus-id="cat-open-filter"
            data-focus-label="打开动态筛选弹窗"
            data-action="open-filter-modal"
          >
            ${ICONS.filter}
            <span>动态筛选 (M)</span>
          </button>
        </div>
        ${gridContent}
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 3: VIDEO DETAIL & CROSS-SOURCE QUICK SEARCH (Module 3)
     ========================================================================== */
  function renderDetailView() {
    const vod = getVodById(state.detailVodId);
    const isFav = state.favorites.includes(vod.id);
    const isBroken = state.viewState === "broken-poster";
    const lines = state.detailMetadataOnly ? [] : vod.lines || [];
    const curLine = lines[state.detailLineIdx] || lines[0] || { name: "暂无线路", episodes: [] };
    const eps = curLine.episodes || [];
    const displayEps = state.detailReverseOrder
      ? eps.map((name, origIdx) => ({ name, origIdx })).reverse()
      : eps.map((name, origIdx) => ({ name, origIdx }));

    return `
      <div class="view-detail">
        <div class="detail-ambient">
          ${!isBroken ? `<img src="${escapeHtml(vod.vod_pic)}" alt="" />` : ""}
        </div>

        <div class="detail-topbar">
          <button
            type="button"
            class="tv-btn"
            data-focusable="true"
            data-focus-id="detail-back"
            data-focus-label="返回上一页"
            data-action="go-back"
          >
            ${ICONS.back}
            <span>返回</span>
          </button>
          <span class="topbar-app-tag">数据源：${state.detailMetadataOnly ? "豆瓣热播" : escapeHtml(vod.siteName)}</span>
        </div>

        <div class="detail-top-grid">
          <div class="detail-poster-wrap">
            ${
              isBroken
                ? `<div class="poster-fallback">${ICONS.film}<div class="poster-fallback-title">${escapeHtml(vod.vod_name)}</div><div class="poster-fallback-sub">海报兜底态</div></div>`
                : `<img src="${escapeHtml(vod.vod_pic)}" alt="${escapeHtml(vod.vod_name)}" />`
            }
          </div>

          <div class="detail-meta-col">
            <h1 class="detail-title">${escapeHtml(vod.vod_name)}</h1>
            <div class="detail-tags">
              <span class="hero-rating-badge">${ICONS.star}<span>${escapeHtml(vod.rating)}</span></span>
              <span>${escapeHtml(vod.duration)}</span>
              ${(vod.qualityBadges || []).map((label) => `<span class="tech-spec-badge">${escapeHtml(label)}</span>`).join("")}
              ${vod.ageRating ? `<span class="tech-spec-badge">${escapeHtml(vod.ageRating)}</span>` : ""}
              ${vod.vod_year ? `<span class="detail-tag-chip">${escapeHtml(vod.vod_year)}</span>` : ""}
              ${vod.vod_area ? `<span class="detail-tag-chip">${escapeHtml(vod.vod_area)}</span>` : ""}
              ${vod.vod_lang ? `<span class="detail-tag-chip">${escapeHtml(vod.vod_lang)}</span>` : ""}
              ${vod.vod_remarks ? `<span class="hero-remark-pill">${escapeHtml(vod.vod_remarks)}</span>` : ""}
            </div>

            ${
              vod.castList && vod.castList.length > 0
                ? `
                  <div class="detail-cast-strip" aria-label="演职员表（示例展示）">
                    ${vod.castList
                      .map(
                        (c) => `
                        <div class="cast-pill">
                          <span class="cast-avatar-disc" style="background:${c.tint};">${escapeHtml(c.initials)}</span>
                          <span>
                            <span class="cast-name">${escapeHtml(c.name)}</span>
                            <span class="cast-role">${escapeHtml(c.role)}</span>
                          </span>
                        </div>
                      `
                      )
                      .join("")}
                  </div>
                `
                : `
                  <div class="detail-credits">
                    ${vod.vod_director ? `<div class="od-truncate"><span class="k">导演</span>${escapeHtml(vod.vod_director)}</div>` : ""}
                    ${vod.vod_actor ? `<div class="od-truncate"><span class="k">主演</span>${escapeHtml(vod.vod_actor)}</div>` : ""}
                  </div>
                `
            }

            ${vod.vod_content ? `<p class="detail-desc od-clamp-3">${escapeHtml(vod.vod_content)}</p>` : ""}

            <!-- Strictly 4 Primary Actions from TVBoxOS_O Detail Spec -->
            <div class="detail-actions">
              <button type="button" class="tv-btn is-primary" ${state.detailMetadataOnly ? 'disabled' : 'data-focusable="true"'} data-focus-id="detail-play" data-focus-label="立即播放" data-action="start-vod-play">
                ${ICONS.play}
                <span>立即播放</span>
              </button>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="detail-quick-search" data-focus-label="跨源快速搜索" data-action="open-quick-search">
                ${ICONS.search}
                <span>快速搜索</span>
              </button>
              <button type="button" class="tv-btn ${state.detailReverseOrder ? "is-active" : ""}" ${state.detailMetadataOnly ? 'disabled' : 'data-focusable="true"'} data-focus-id="detail-reverse" data-focus-label="切换剧集倒序" data-action="toggle-reverse-order">
                ${ICONS.sort}
                <span>${state.detailReverseOrder ? "已倒序" : "倒序"}</span>
              </button>
              <button type="button" class="tv-btn ${isFav ? "is-active" : ""}" ${state.detailMetadataOnly ? 'disabled' : 'data-focusable="true"'} data-focus-id="detail-collect" data-focus-label="收藏影片" data-action="toggle-collect">
                ${ICONS.collect}
                <span>${isFav ? "已收藏" : "收藏"}</span>
              </button>
            </div>
          </div>
        </div>

        <section class="detail-episodes-panel" aria-label="播放线路与剧集列表">
          <div class="source-tabs-row">
            <div class="source-tabs">
              ${lines
                .map(
                  (line, i) => `
                  <button
                    type="button"
                    class="source-pill ${i === state.detailLineIdx ? "is-active" : ""}"
                    data-focusable="true"
                    data-focus-id="detail-line-${i}"
                    data-focus-label="线路：${line.name}"
                    data-action="select-detail-line"
                    data-line-idx="${i}"
                  >${escapeHtml(line.name)} (${line.episodes.length})</button>
                `
                )
                .join("")}
            </div>
            <span style="font-size:23px;color:var(--tv-text-muted);">选集即播 · 支持长集名自动截断</span>
          </div>

          ${
            displayEps.length === 0
              ? `<div style="padding:20px;text-align:center;color:var(--tv-text-muted);">暂无播放数据，可通过「快速搜索」查找片源。</div>`
              : `
                <div class="episode-grid">
                  ${displayEps
                    .map(
                      (ep, idx) => `
                      <button
                        type="button"
                        class="episode-btn od-truncate ${ep.origIdx === state.detailEpisodeIdx ? "is-current" : ""}"
                        data-focusable="true"
                        data-focus-id="detail-ep-${idx}"
                        data-focus-label="剧集：${ep.name}"
                        data-action="play-episode"
                        data-ep-idx="${ep.origIdx}"
                        title="${escapeHtml(ep.name)}"
                      >${escapeHtml(ep.name)}</button>
                    `
                    )
                    .join("")}
                </div>
              `
          }
        </section>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 4: VOD PLAYER OVERLAY (Module 4 — STRICTLY NO BLUR OVER VIDEO!)
     ========================================================================== */
  function renderVodPlayerView() {
    const vod = getVodById(state.detailVodId);
    const curLine = (vod.lines && vod.lines[state.detailLineIdx]) || { name: "极速主线", episodes: ["正片"] };
    const epName = curLine.episodes[state.detailEpisodeIdx] || curLine.episodes[0] || "正片";
    const pct = Math.min(100, Math.max(0, (state.vodPositionSec / state.vodDurationSec) * 100));
    const scaleLabel = SCALES[state.vodScaleIdx];
    const speedLabel = SPEEDS[state.vodSpeedIdx];
    const kernelLabel = VOD_KERNELS[state.vodKernelIdx];

    const showCenterHud = state.vodStatusMode !== "normal" || !state.vodPlaying || state.vodSeekHint;
    const centerTitle = state.vodSeekHint
      ? state.vodSeekHint
      : state.vodStatusMode !== "normal"
      ? VOD_STATUS_LABELS[state.vodStatusMode]
      : "已暂停播放";

    return `
      <div class="view-player">
        <div class="video-hardware-surface" data-scale="${escapeHtml(scaleLabel)}">
          <img src="${escapeHtml(vod.vod_pic)}" alt="" />
        </div>

        <div class="vod-apple-top">
          <button type="button" class="vod-back-pill" data-focusable="true" data-focus-id="vod-back" data-focus-label="返回详情" data-action="go-back">
            ${ICONS.back}
            <span>返回详情</span>
          </button>
          <div class="hw-layer-note" style="position:static;">
            SurfaceView 硬件图层 · 纯渐变遮罩（无视频模糊）· ${escapeHtml(kernelLabel)}
          </div>
        </div>

        ${
          showCenterHud
            ? `
              <div class="player-center-hud">
                <div style="font-size:27px;font-weight:600;color:${state.vodStatusMode === "error" ? "var(--tv-danger)" : "#FFF"};">
                  ${escapeHtml(centerTitle)}
                </div>
                <div style="font-size:22px;color:var(--tv-text-muted);">
                  ${escapeHtml(formatTime(state.vodPositionSec))} / ${escapeHtml(formatTime(state.vodDurationSec))} · ${escapeHtml(curLine.name)}
                </div>
              </div>
            `
            : ""
        }

        <section class="vod-apple-bottom" aria-label="Apple TV 风格点播控制浮层">
          <div class="vod-apple-head-row">
            <div class="vod-apple-title-stack">
              <div class="vod-apple-eyebrow">
                <span>${escapeHtml(curLine.name)}</span>
                <span>·</span>
                <span>${escapeHtml(epName)}</span>
                <span class="hero-rating-badge" style="padding:1px 6px;font-size:21px;">${ICONS.star}<span>${escapeHtml(vod.rating)}</span></span>
                ${(vod.qualityBadges || []).slice(0, 2).map((b) => `<span class="tech-spec-badge">${escapeHtml(b)}</span>`).join("")}
              </div>
              <h1 class="vod-apple-title od-truncate">${escapeHtml(vod.vod_name)}</h1>
            </div>

            <div class="vod-apple-transport">
              <button type="button" class="vod-circle-btn" data-focusable="true" data-focus-id="vod-prev" data-focus-label="上一集" data-action="vod-prev-ep" aria-label="上一集">
                ${ICONS.prev}<span class="btn-tip">上一集</span>
              </button>
              <button type="button" class="vod-circle-btn is-primary-play" data-focusable="true" data-focus-id="vod-toggle" data-focus-label="${state.vodPlaying ? "暂停播放" : "继续播放"}" data-action="vod-toggle-play" aria-label="${state.vodPlaying ? "暂停" : "播放"}">
                ${state.vodPlaying ? ICONS.pause : ICONS.play}<span class="btn-tip">${state.vodPlaying ? "暂停" : "播放"}</span>
              </button>
              <button type="button" class="vod-circle-btn" data-focusable="true" data-focus-id="vod-next" data-focus-label="下一集" data-action="vod-next-ep" aria-label="下一集">
                ${ICONS.next}<span class="btn-tip">下一集</span>
              </button>
              <button type="button" class="vod-circle-btn" data-focusable="true" data-focus-id="vod-replay" data-focus-label="重播本集" data-action="vod-replay" aria-label="重播本集">
                ${ICONS.replay}<span class="btn-tip">重播本集</span>
              </button>
              <button type="button" class="vod-status-pill ${state.vodStatusMode !== "normal" ? "is-warn" : ""}" data-focusable="true" data-focus-id="vod-status-sim" data-focus-label="切换加载/嗅探/出错态" data-action="vod-cycle-status">
                ${ICONS.activity}
                <span>${state.vodStatusMode === "normal" ? "播放态：正常" : escapeHtml(VOD_STATUS_LABELS[state.vodStatusMode])}</span>
              </button>
            </div>
          </div>

          <div class="vod-scrubber-section">
            <button type="button" class="vod-scrubber-track" aria-label="调整播放进度（左右方向键快进快退）" data-focusable="true" data-focus-id="vod-progress" data-focus-label="时间轴（←/→ 快退/快进）" data-action="vod-seek-forward">
              ${
                state.vodIntroSkip > 0
                  ? `<span class="vod-skip-tick" style="left:${Math.min(18, (state.vodIntroSkip / state.vodDurationSec) * 100).toFixed(2)}%;" title="片头跳过 ${state.vodIntroSkip}s"></span>`
                  : ""
              }
              ${
                state.vodOutroSkip > 0
                  ? `<span class="vod-skip-tick" style="left:${Math.max(82, 100 - (state.vodOutroSkip / state.vodDurationSec) * 100).toFixed(2)}%;" title="片尾跳过 ${state.vodOutroSkip}s"></span>`
                  : ""
              }
              <div class="vod-scrubber-fill" style="width:${pct.toFixed(1)}%;">
                <span class="vod-scrubber-playhead"></span>
                <span class="vod-scrubber-bubble">${formatTime(state.vodPositionSec)} · ←/→ 快退快进</span>
              </div>
            </button>
            <div class="vod-scrubber-times">
              <span>${formatTime(state.vodPositionSec)}</span>
              <span>−${formatTime(Math.max(0, state.vodDurationSec - state.vodPositionSec))}</span>
            </div>
          </div>

          <div class="vod-apple-tabbar">
            <div class="vod-apple-tabs">
              ${[
                ["info", "简介", ICONS.info],
                ["episodes", "选集与线路", ICONS.list],
                ["parses", "解析接口", ICONS.link],
                ["controls", "播放设置 (M)", ICONS.sliders]
              ]
                .map(
                  ([tabId, label, icon]) => `
                  <button
                    type="button"
                    class="vod-apple-tab ${state.vodActiveTab === tabId ? "is-active" : ""}"
                    data-focusable="true"
                    data-focus-id="vod-tab-${tabId}"
                    data-focus-label="点播面板：${label}"
                    data-action="vod-toggle-tab"
                    data-tab="${tabId}"
                  >${icon}<span>${label}</span></button>
                `
                )
                .join("")}
            </div>
            <div class="vod-quick-summary">
              <span>倍速 ${escapeHtml(speedLabel)}</span>
              <span>·</span>
              <span>画面 ${escapeHtml(scaleLabel)}</span>
              <span>·</span>
              <span>片头 ${state.vodIntroSkip}s / 片尾 ${state.vodOutroSkip}s</span>
            </div>
          </div>

          ${
            state.vodActiveTab === "info"
              ? `
                <div class="vod-apple-drawer" aria-label="影片简介面板">
                  <div class="vod-drawer-info">
                    <div class="vod-drawer-poster"><img src="${escapeHtml(vod.vod_pic)}" alt="${escapeHtml(vod.vod_name)}" /></div>
                    <div class="od-stack" style="--od-gap:6px;">
                      <div class="od-row" style="--od-gap:8px;">
                        <strong style="font-size:26px;color:#FFF;">${escapeHtml(vod.vod_name)}</strong>
                        <span style="font-size:23px;color:var(--tv-text-secondary);">${escapeHtml(vod.vod_year)} · ${escapeHtml(vod.vod_area)} · ${escapeHtml(vod.vod_class)}</span>
                      </div>
                      <div class="od-clamp-2" style="font-size:23px;line-height:1.5;color:var(--tv-text-secondary);">${escapeHtml(vod.vod_content)}</div>
                      <div class="od-truncate" style="font-size:22px;color:var(--tv-text-muted);">导演：${escapeHtml(vod.vod_director)} ｜ 主演：${escapeHtml(vod.vod_actor)}</div>
                    </div>
                  </div>
                </div>
              `
              : state.vodActiveTab === "episodes"
              ? `
                <div class="vod-apple-drawer" aria-label="选集与线路切换面板">
                  <div class="vod-ctrl-chips">
                    ${(vod.lines || [])
                      .map(
                        (ln, li) => `
                        <button type="button" class="player-chip ${li === state.detailLineIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-line-${li}" data-focus-label="切换线路：${ln.name}" data-action="vod-select-line" data-line-idx="${li}">
                          ${escapeHtml(ln.name)} (${ln.episodes.length})
                        </button>
                      `
                      )
                      .join("")}
                  </div>
                  <div class="vod-ctrl-chips" style="max-height:84px;overflow-y:auto;">
                    ${(curLine.episodes || [])
                      .map(
                        (ep, ei) => `
                        <button type="button" class="player-chip ${ei === state.detailEpisodeIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-ep-${ei}" data-focus-label="播放 ${ep}" data-action="vod-play-ep" data-ep-idx="${ei}">
                          ${escapeHtml(ep)}
                        </button>
                      `
                      )
                      .join("")}
                  </div>
                </div>
              `
              : state.vodActiveTab === "parses"
              ? `
                <div class="vod-apple-drawer" aria-label="解析接口切换面板">
                  <div class="vod-ctrl-label">解析接口（切换后立即重新解析当前播放地址）</div>
                  <div class="vod-ctrl-chips">
                    ${DATA.parses
                      .map(
                        (p, i) => `
                        <button type="button" class="player-chip ${i === state.vodParseIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-parse-${i}" data-focus-label="解析接口：${p}" data-action="vod-select-parse" data-parse-idx="${i}">
                          ${escapeHtml(p)}
                        </button>
                      `
                      )
                      .join("")}
                  </div>
                </div>
              `
              : state.vodActiveTab === "controls"
              ? `
                <div class="vod-apple-drawer" aria-label="播放参数设置面板">
                  <div class="vod-drawer-controls-grid">
                    <div class="vod-ctrl-group">
                      <span class="vod-ctrl-label">倍速播放</span>
                      <div class="vod-ctrl-chips">
                        ${SPEEDS.map(
                          (sp, si) => `
                          <button type="button" class="player-chip ${si === state.vodSpeedIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-speed-${si}" data-focus-label="倍速 ${sp}" data-action="vod-set-speed" data-idx="${si}">${sp}</button>
                        `
                        ).join("")}
                      </div>
                    </div>
                    <div class="vod-ctrl-group">
                      <span class="vod-ctrl-label">画面比例</span>
                      <div class="vod-ctrl-chips">
                        ${SCALES.map(
                          (sc, si) => `
                          <button type="button" class="player-chip ${si === state.vodScaleIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-scale-${si}" data-focus-label="画面比例 ${sc}" data-action="vod-set-scale" data-idx="${si}">${sc}</button>
                        `
                        ).join("")}
                      </div>
                    </div>
                    <div class="vod-ctrl-group">
                      <span class="vod-ctrl-label">播放器内核（无 IJK）</span>
                      <div class="vod-ctrl-chips">
                        ${VOD_KERNELS.map(
                          (kn, ki) => `
                          <button type="button" class="player-chip ${ki === state.vodKernelIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="vod-kernel-${ki}" data-focus-label="内核 ${kn}" data-action="vod-set-kernel" data-idx="${ki}">${kn}</button>
                        `
                        ).join("")}
                      </div>
                    </div>
                    <div class="vod-ctrl-group">
                      <span class="vod-ctrl-label">片头 / 片尾跳过（步长 ${state.vodSkipStep} 秒）</span>
                      <div class="vod-ctrl-chips">
                        <button type="button" class="player-chip" data-focusable="true" data-focus-id="vod-intro-dec" data-focus-label="减少片头跳过" data-action="vod-adjust-intro" data-delta="-5">片头 −5s</button>
                        <button type="button" class="player-chip is-active" data-focusable="true" data-focus-id="vod-intro-inc" data-focus-label="增加片头跳过" data-action="vod-adjust-intro" data-delta="5">片头 ${state.vodIntroSkip}s +5s</button>
                        <button type="button" class="player-chip" data-focusable="true" data-focus-id="vod-outro-dec" data-focus-label="减少片尾跳过" data-action="vod-adjust-outro" data-delta="-5">片尾 −5s</button>
                        <button type="button" class="player-chip is-active" data-focusable="true" data-focus-id="vod-outro-inc" data-focus-label="增加片尾跳过" data-action="vod-adjust-outro" data-delta="5">片尾 ${state.vodOutroSkip}s +5s</button>
                      </div>
                    </div>
                  </div>
                </div>
              `
              : ""
          }
        </section>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 5: LIVE TV & DUAL SIDE DRAWERS (Module 5 — NO LOGOS, NO EPG, NO BLUR)
     ========================================================================== */
  function renderLivePlayerView() {
    const group = DATA.liveGroups[state.liveGroupIdx] || DATA.liveGroups[0];
    const ch = group.channels[state.liveChannelIdx] || group.channels[0];
    const lineName = ch.lines[state.liveLineIdx] || ch.lines[0];
    const chKernel = state.liveChannelKernelMap[ch.id] || "Media3";
    const speedText = chKernel === "Media3" ? "18.4 Mbps" : "网速不可用";

    const leftDrawerHtml =
      state.liveDrawer === "left"
        ? `
          <aside class="live-drawer-left" aria-label="直播分组与频道列表">
            <div class="live-group-col">
              <div class="live-col-title">频道分组</div>
              ${DATA.liveGroups
                .map((g, gi) => {
                  const locked = g.password && !state.liveUnlockedGroups[g.id];
                  return `
                    <button
                      type="button"
                      class="live-list-item ${gi === state.liveGroupIdx ? "is-active" : ""}"
                      data-focusable="true"
                      data-focus-id="live-grp-${gi}"
                      data-focus-label="分组：${g.name}"
                      data-action="live-select-group"
                      data-group-idx="${gi}"
                    >
                      <span class="od-truncate">${escapeHtml(g.name)}</span>
                      ${locked ? ICONS.lock : ""}
                    </button>
                  `;
                })
                .join("")}
            </div>
            <div class="live-channel-col">
              <div class="live-col-title">${escapeHtml(group.name)} (${group.channels.length})</div>
              ${group.channels
                .map(
                  (c, ci) => `
                  <button
                    type="button"
                    class="live-list-item ${ci === state.liveChannelIdx ? "is-active" : ""}"
                    data-focusable="true"
                    data-focus-id="live-ch-${ci}"
                    data-focus-label="频道：${c.num} ${c.name}"
                    data-action="live-select-channel"
                    data-ch-idx="${ci}"
                  >
                    <div class="od-row" style="--od-gap:8px;min-width:0;flex:1;">
                      <span class="live-logo-badge is-sm" style="background:${c.logoAccent};">${escapeHtml(c.logoCode)}</span>
                      <div style="min-width:0;flex:1;">
                        <div class="od-truncate" style="font-weight:600;">${escapeHtml(c.name)}</div>
                        ${c.epgNow ? `<div class="od-truncate" style="font-size:21px;opacity:0.68;">${escapeHtml(c.epgNow.title)}</div>` : ""}
                      </div>
                    </div>
                  </button>
                `
                )
                .join("")}
            </div>
          </aside>
        `
        : "";

    const rightDrawerHtml =
      state.liveDrawer === "right"
        ? `
          <aside class="live-drawer-right" aria-label="直播设置抽屉">
            <div style="font-size:27px;font-weight:700;color:#FFF;">直播设置（5 组）</div>

            <div class="live-setting-group">
              <div class="live-setting-label">1. 线路选择（左右键亦可切换）</div>
              <div class="live-setting-chips">
                ${ch.lines
                  .map(
                    (ln, li) => `
                    <button type="button" class="player-chip ${li === state.liveLineIdx ? "is-active" : ""}" data-focusable="true" data-focus-id="live-line-${li}" data-focus-label="切换线路：${ln}" data-action="live-select-line" data-line-idx="${li}">
                      ${escapeHtml(ln)}
                    </button>
                  `
                  )
                  .join("")}
              </div>
            </div>

            <div class="live-setting-group">
              <div class="live-setting-label">2. 画面比例</div>
              <div class="live-setting-chips">
                ${SCALES.map(
                  (sc, si) => `
                  <button type="button" class="player-chip ${sc === state.liveScale ? "is-active" : ""}" data-focusable="true" data-focus-id="live-scale-${si}" data-focus-label="直播画面比例：${sc}" data-action="live-set-scale" data-val="${escapeHtml(sc)}">
                    ${escapeHtml(sc)}
                  </button>
                `
                ).join("")}
              </div>
            </div>

            <div class="live-setting-group">
              <div class="live-setting-label">3. 播放内核（按频道记忆，无 IJK）</div>
              <div class="live-setting-chips">
                ${["Media3", "系统"]
                  .map(
                    (k, ki) => `
                    <button type="button" class="player-chip ${k === chKernel ? "is-active" : ""}" data-focusable="true" data-focus-id="live-kernel-${ki}" data-focus-label="直播内核：${k}" data-action="live-set-kernel" data-val="${escapeHtml(k)}">
                      ${escapeHtml(k === "Media3" ? "Media3（默认）" : "系统播放器")}
                    </button>
                  `
                  )
                  .join("")}
              </div>
            </div>

            <div class="live-setting-group">
              <div class="live-setting-label">4. 超时换源</div>
              <div class="live-setting-chips">
                ${[5, 10, 15, 20]
                  .map(
                    (sec, ti) => `
                    <button type="button" class="player-chip ${sec === state.liveTimeoutSec ? "is-active" : ""}" data-focusable="true" data-focus-id="live-timeout-${ti}" data-focus-label="超时换源：${sec}秒" data-action="live-set-timeout" data-val="${sec}">
                      ${sec} 秒
                    </button>
                  `
                  )
                  .join("")}
              </div>
            </div>

            <div class="live-setting-group">
              <div class="live-setting-label">5. 偏好设置</div>
              <div class="live-setting-chips">
                ${[
                  ["showTime", "显示时间"],
                  ["showSpeed", "显示网速"],
                  ["reverseSwitch", "换台反转"],
                  ["crossGroup", "跨选分类"]
                ]
                  .map(
                    ([key, label]) => `
                    <button type="button" class="player-chip ${state.livePrefs[key] ? "is-active" : ""}" data-focusable="true" data-focus-id="live-pref-${key}" data-focus-label="偏好：${label}" data-action="live-toggle-pref" data-pref="${key}">
                      ${label}：${state.livePrefs[key] ? "开" : "关"}
                    </button>
                  `
                  )
                  .join("")}
              </div>
            </div>
          </aside>
        `
        : "";

    return `
      <div class="view-player">
        <div class="live-broadcast-bg">
          <div class="live-signal-badge"><span class="live-dot"></span>正在直播 · ${escapeHtml(ch.num)} ${escapeHtml(ch.name)}</div>
          <div style="font-size:25px;color:var(--tv-text-secondary);">${escapeHtml(lineName)} · 画面比例 ${escapeHtml(state.liveScale)} · 内核 ${escapeHtml(chKernel)}</div>
          <div style="font-size:22px;color:var(--tv-text-muted);">节目单示例 · ${escapeHtml(ch.epgNow.timeRange)} ${escapeHtml(ch.epgNow.title)}<br>接下来 · ${escapeHtml(ch.epgNext.title)}</div>
        </div>

        ${
          state.liveDrawer !== "left"
            ? `
              <div class="live-info-bar">
                <span class="live-logo-badge" style="background:${ch.logoAccent}">${escapeHtml(ch.logoCode)}</span>
                <div>
                  <div style="font-size:27px;font-weight:700;color:#FFF;">${escapeHtml(ch.num)} ${escapeHtml(ch.name)}</div>
                  <div style="font-size:22px;color:var(--tv-text-muted);">${escapeHtml(lineName)} (${state.liveLineIdx + 1}/${ch.lines.length})</div>
                </div>
                ${
                  ch.epgNow
                    ? `
                      <div class="live-epg-block">
                        <div class="od-truncate" style="font-size:23px;font-weight:600;color:#EAF2FF;">正在播出：${escapeHtml(ch.epgNow.title)}</div>
                        <div class="live-epg-progress"><div style="width:${ch.epgNow.progressPct || 40}%;"></div></div>
                        <div class="od-truncate" style="font-size:21px;color:var(--tv-text-muted);">${escapeHtml(ch.epgNow.timeRange)} ｜ 即将：${escapeHtml(ch.epgNext ? ch.epgNext.title : "—")}</div>
                      </div>
                    `
                    : ""
                }
              </div>
            `
            : ""
        }

        ${
          state.livePrefs.showTime || state.livePrefs.showSpeed
            ? `
              <div class="hw-layer-note" style="display:flex;gap:12px;align-items:center;">
                ${state.livePrefs.showSpeed ? `<span style="color:${chKernel === "Media3" ? "var(--tv-accent-cyan)" : "var(--tv-text-muted)"};">${escapeHtml(speedText)}</span>` : ""}
                ${state.livePrefs.showTime ? `<span id="tvClock">${getClockString()}</span>` : ""}
              </div>
            `
            : ""
        }

        ${leftDrawerHtml}
        ${rightDrawerHtml}

        <div class="live-quick-footer">
          <button type="button" class="player-chip" data-focusable="true" data-focus-id="live-back-btn" data-focus-label="返回首页" data-action="go-back">
            ${ICONS.back}
            <span>退出直播</span>
          </button>
          <button type="button" class="player-chip ${state.liveDrawer === "left" ? "is-active" : ""}" data-focusable="true" data-focus-id="live-toggle-left" data-focus-label="开关左侧频道抽屉" data-action="live-toggle-drawer" data-drawer="left">
            频道列表 (OK)
          </button>
          <button type="button" class="player-chip ${state.liveDrawer === "right" ? "is-active" : ""}" data-focusable="true" data-focus-id="live-toggle-right" data-focus-label="开关右侧直播设置抽屉" data-action="live-toggle-drawer" data-drawer="right">
            直播设置 (M)
          </button>
        </div>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 6: SEARCH (Module 6 — 3-Column Soft Keyboard / Suggestions / Results)
     ========================================================================== */
  function renderSearchView() {
    const keys = [
      ..."ABCDEFGHIJKLMNOPQRSTUVWXYZ",
      "1", "2", "3", "4", "5", "6", "7", "8", "9", "0"
    ];

    const q = state.searchQuery.trim();
    const suggestions = q
      ? DATA.catalog
          .filter(
            (v) =>
              v.vod_name.toLowerCase().includes(q.toLowerCase()) ||
              v.id.toLowerCase().includes(q.toLowerCase()) ||
              v.vod_class.includes(q)
          )
          .map((v) => v.vod_name)
          .slice(0, 10)
      : DATA.hotKeywords;

    const activeQ = state.searchActiveQuery.trim();
    let results = [];
    if (activeQ) {
      const matched = DATA.catalog.filter(
        (v) =>
          v.vod_name.toLowerCase().includes(activeQ.toLowerCase()) ||
          v.id.toLowerCase().includes(activeQ.toLowerCase()) ||
          v.vod_class.includes(activeQ) ||
          v.vod_actor.includes(activeQ)
      );
      // Cross-source expansion so user sees multi-source results clearly
      matched.forEach((v) => {
        results.push({ ...v, resultSite: v.siteName });
        const altSite = DATA.sources.find((s) => s !== v.siteName) || "量子资源站";
        results.push({ ...v, resultSite: altSite, vod_remarks: `${v.vod_remarks} · 备源` });
      });
    } else {
      results = DATA.catalog.slice(0, 9).map((v) => ({ ...v, resultSite: v.siteName }));
    }

    const isListMode = state.settings.searchDisplay === "文字列表";

    const resultsBody =
      state.viewState === "loading" || state.viewState === "empty" || state.viewState === "error"
        ? renderAbnormalState(state.viewState, "搜索结果")
        : results.length === 0
        ? renderAbnormalState("empty", `「${activeQ}」搜索结果`)
        : isListMode
        ? `
          <div class="search-text-list">
            ${results
              .map(
                (v, i) => `
                <button
                  type="button"
                  class="search-text-row"
                  data-focusable="true"
                  data-focus-id="search-res-${i}"
                  data-focus-label="搜索结果：${v.vod_name}"
                  data-action="open-vod"
                  data-vod-id="${escapeHtml(v.id)}"
                >
                  <div class="od-truncate" style="font-size:25px;font-weight:600;">${escapeHtml(v.vod_name)}</div>
                  <div class="od-row" style="--od-gap:8px;flex-shrink:0;">
                    <span class="filter-tag">${escapeHtml(v.resultSite)}</span>
                    <span class="hero-remark-pill">${escapeHtml(v.vod_remarks)}</span>
                  </div>
                </button>
              `
              )
              .join("")}
          </div>
        `
        : `
          <div class="search-grid-3">
            ${results
              .map((v, i) =>
                renderPosterCard(v, {
                  focusId: `search-res-${i}`,
                  badgeTop: v.resultSite,
                  badgeBottom: v.vod_remarks
                })
              )
              .join("")}
          </div>
        `;

    return `
      <div class="view-search">
        <div class="subpage-header">
          <div class="subpage-title-wrap">
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="search-back" data-focus-label="返回" data-action="go-back">
              ${ICONS.back}
              <span>返回</span>
            </button>
            <h1 class="subpage-title">跨源搜索</h1>
          </div>
          <div class="od-row" style="--od-gap:10px;">
            <span class="subpage-subtitle">展示视图：${escapeHtml(state.settings.searchDisplay)}</span>
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="search-toggle-display" data-focus-label="切换搜索展示模式" data-action="toggle-search-display">
              切换为${isListMode ? "缩略图" : "文字列表"}
            </button>
          </div>
        </div>

        <div class="search-columns">
          <!-- Column 1: Soft Keyboard + 4 Action Buttons -->
          <section class="glass-panel" aria-label="遥控器软键盘">
            <div class="search-input-box">
              ${
                q
                  ? `<span class="od-truncate">${escapeHtml(q)}</span>`
                  : `<span class="search-input-placeholder">输入片名或首字母 (如 D / S / 三体)</span>`
              }
            </div>
            <div class="search-actions-row">
              <button type="button" class="search-act-btn" data-focusable="true" data-focus-id="kb-act-search" data-focus-label="执行搜索" data-action="search-submit">搜索</button>
              <button type="button" class="search-act-btn" data-focusable="true" data-focus-id="kb-act-clear" data-focus-label="清空输入" data-action="search-clear">清空</button>
              <button type="button" class="search-act-btn" data-focusable="true" data-focus-id="kb-act-remote" data-focus-label="远程扫码搜索" data-action="open-remote-search">远程</button>
              <button type="button" class="search-act-btn" data-focusable="true" data-focus-id="kb-act-del" data-focus-label="退格删除" data-action="search-backspace">删除</button>
            </div>
            <div class="tv-keyboard-grid">
              ${keys
                .map(
                  (k) => `
                  <button
                    type="button"
                    class="kb-key"
                    data-focusable="true"
                    data-focus-id="kb-${k}"
                    data-focus-label="按键 ${k}"
                    data-action="search-type"
                    data-char="${k}"
                  >${k}</button>
                `
                )
                .join("")}
            </div>
          </section>

          <!-- Column 2: Hot Keywords / Real-time Suggestions (NO Search History) -->
          <section class="glass-panel" aria-label="热门搜索与联想词">
            <div style="font-size:24px;font-weight:600;color:#FFF;">${q ? "实时联想词" : "热门搜索"}</div>
            <div class="suggest-list">
              ${
                suggestions.length === 0
                  ? `<div style="font-size:23px;color:var(--tv-text-muted);padding:12px 4px;">无匹配联想词，可直接点击「搜索」</div>`
                  : suggestions
                      .map(
                        (word, idx) => `
                        <button
                          type="button"
                          class="suggest-item"
                          data-focusable="true"
                          data-focus-id="sug-${idx}"
                          data-focus-label="搜索：${word}"
                          data-action="search-pick-word"
                          data-word="${escapeHtml(word)}"
                        >
                          <span class="od-truncate">${escapeHtml(word)}</span>
                        </button>
                      `
                      )
                      .join("")
              }
            </div>
          </section>

          <!-- Column 3: Cross-Source Results -->
          <section class="glass-panel" aria-label="跨源搜索结果">
            <div class="od-row" style="justify-content:space-between;">
              <span style="font-size:24px;font-weight:600;color:#FFF;">
                ${activeQ ? `“${escapeHtml(activeQ)}” 跨源结果 (${results.length})` : "推荐片源预览"}
              </span>
              <span style="font-size:22px;color:var(--tv-text-muted);">并发检索 ${DATA.sources.length} 个已启用数据源</span>
            </div>
            <div class="search-results-scroll">
              ${resultsBody}
            </div>
          </section>
        </div>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 7: HISTORY, COLLECT & LAN PUSH (Module 7 — Per-Item Delete Only!)
     ========================================================================== */
  function renderModule7Tabs(active) {
    return `
      <div class="od-row" style="--od-gap:8px;">
        <button type="button" class="tv-btn ${active === "history" ? "is-active" : ""}" data-focusable="true" data-focus-id="m7-tab-history" data-focus-label="观看历史" data-action="nav-route" data-route="history">观看历史</button>
        <button type="button" class="tv-btn ${active === "collect" ? "is-active" : ""}" data-focusable="true" data-focus-id="m7-tab-collect" data-focus-label="我的收藏" data-action="nav-route" data-route="collect">我的收藏</button>
        <button type="button" class="tv-btn ${active === "push" ? "is-active" : ""}" data-focusable="true" data-focus-id="m7-tab-push" data-focus-label="局域网推送" data-action="nav-route" data-route="push">局域网推送</button>
      </div>
    `;
  }

  function renderHistoryView() {
    const list = state.history.map((h) => ({ ...getVodById(h.id), lastEpisode: h.lastEpisode, histSite: h.siteName, progressPct: h.progressPct }));
    const body =
      state.viewState === "loading" || state.viewState === "empty" || state.viewState === "error"
        ? renderAbnormalState(state.viewState, "观看历史")
        : list.length === 0
        ? renderAbnormalState("empty", "观看历史")
        : `
          <div class="category-scroll" style="padding:8px 2px 24px;">
            <div class="category-grid-5">
              ${list
                .map((v, i) =>
                  renderPosterCard(v, {
                    focusId: `hist-card-${i}`,
                    action: state.historyDeleteMode ? "delete-history-item" : "open-vod",
                    badgeTop: v.histSite,
                    badgeBottom: `上次看到 ${v.lastEpisode}`,
                    deleteMode: state.historyDeleteMode
                  })
                )
                .join("")}
            </div>
          </div>
        `;

    return `
      <div class="view-subpage">
        <div class="subpage-header">
          <div class="subpage-title-wrap">
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="hist-back" data-focus-label="返回" data-action="go-back">
              ${ICONS.back}<span>返回</span>
            </button>
            <h1 class="subpage-title">观看历史</h1>
            ${renderModule7Tabs("history")}
          </div>
          <button
            type="button"
            class="tv-btn ${state.historyDeleteMode ? "is-danger" : ""}"
            data-focusable="true"
            data-focus-id="hist-del-toggle"
            data-focus-label="切换逐项删除记录模式"
            data-action="toggle-history-delete"
          >
            ${ICONS.trash}
            <span>${state.historyDeleteMode ? "退出删除模式（点卡片逐项删）" : "删除记录"}</span>
          </button>
        </div>
        ${body}
      </div>
    `;
  }

  function renderCollectView() {
    const list = state.favorites.map((id) => getVodById(id));
    const body =
      state.viewState === "loading" || state.viewState === "empty" || state.viewState === "error"
        ? renderAbnormalState(state.viewState, "我的收藏")
        : list.length === 0
        ? renderAbnormalState("empty", "我的收藏")
        : `
          <div class="category-scroll" style="padding:8px 2px 24px;">
            <div class="category-grid-5">
              ${list
                .map((v, i) =>
                  renderPosterCard(v, {
                    focusId: `col-card-${i}`,
                    action: state.collectDeleteMode ? "delete-collect-item" : "open-vod",
                    badgeTop: v.siteName,
                    badgeBottom: v.vod_remarks,
                    deleteMode: state.collectDeleteMode
                  })
                )
                .join("")}
            </div>
          </div>
        `;

    return `
      <div class="view-subpage">
        <div class="subpage-header">
          <div class="subpage-title-wrap">
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="col-back" data-focus-label="返回" data-action="go-back">
              ${ICONS.back}<span>返回</span>
            </button>
            <h1 class="subpage-title">我的收藏</h1>
            ${renderModule7Tabs("collect")}
          </div>
          <button
            type="button"
            class="tv-btn ${state.collectDeleteMode ? "is-danger" : ""}"
            data-focusable="true"
            data-focus-id="col-del-toggle"
            data-focus-label="切换逐项删除收藏模式"
            data-action="toggle-collect-delete"
          >
            ${ICONS.trash}
            <span>${state.collectDeleteMode ? "退出删除模式（点卡片逐项删）" : "删除收藏"}</span>
          </button>
        </div>
        ${body}
      </div>
    `;
  }

  function renderPushView() {
    return `
      <div class="view-subpage">
        <div class="subpage-header">
          <div class="subpage-title-wrap">
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="push-back" data-focus-label="返回" data-action="go-back">
              ${ICONS.back}<span>返回</span>
            </button>
            <h1 class="subpage-title">局域网推送</h1>
            ${renderModule7Tabs("push")}
          </div>
        </div>

        <section class="glass-panel push-card-layout" style="padding:34px 40px;">
          <div style="text-align:center;">
            <div class="qr-box">${buildQrSvg(DATA.lanUrl)}</div>
            <div style="margin-top:14px;font-size:23px;color:var(--tv-text-muted);">手机与电视保持同一局域网扫码</div>
          </div>
          <div class="od-stack" style="--od-gap:16px;">
            <div style="font-size:32px;font-weight:700;color:#FFF;">通过手机或电脑推送链接</div>
            <div style="font-size:24px;line-height:1.65;color:var(--tv-text-secondary);">
              在手机或电脑浏览器中打开以下地址，可直接向 TVBoxOS_O 推送直链播放地址或 JSON 配置接口：
            </div>
            <div style="padding:13px 16px;border-radius:12px;background:rgba(0,0,0,0.45);border:1px solid rgba(255,255,255,0.16);font-family:var(--font-mono);font-size:28px;color:#8FC0FF;">
              ${escapeHtml(DATA.lanUrl)}
            </div>
            <div class="od-row" style="--od-gap:12px;margin-top:6px;">
              <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="push-clipboard-btn" data-focus-label="推送剪贴板内容" data-action="push-clipboard">
                ${ICONS.push}
                <span>推送剪贴板内容</span>
              </button>
            </div>
          </div>
        </section>
      </div>
    `;
  }

  /* ==========================================================================
     VIEW 8: SETTINGS (Module 8 — Strictly 11 Official Items, No Legacy Junk)
     ========================================================================== */
  function renderSettingsView() {
    const items = [
      { id: "homeSource", icon: "globe", name: "首页数据源", desc: "切换首页推荐与各频道分类使用的默认点播源站，切换后自动刷新片单。", val: state.settings.homeSource },
      { id: "apiUrl", icon: "link", name: "配置地址", desc: "支持手机扫码局域网推送、手动输入订阅 URL，以及查看和切换历史配置记录。", val: state.settings.apiUrl },
      { id: "homeRecommend", icon: "sparkles", name: "首页推荐", desc: "决定首页下方多行液态玻璃托盘的内容来源：豆瓣热播、站点推荐或观看历史。", val: state.settings.homeRecommend },
      { id: "searchDisplay", icon: "grid", name: "搜索展示", desc: "控制跨源搜索结果的呈现密度，可在高密度文字列表与 3 列竖版海报间切换。", val: state.settings.searchDisplay },
      { id: "playerKernel", icon: "play", name: "播放器", desc: "设置点播默认播放内核：AndroidX Media3（默认）、系统播放器或已安装外部播放器。", val: state.settings.playerKernel },
      { id: "renderMode", icon: "cpu", name: "渲染方式", desc: "在 TextureView 与 SurfaceView 之间切换硬件视频图层，适配不同品牌电视盒子。", val: state.settings.renderMode },
      { id: "scaleMode", icon: "tv", name: "画面缩放", desc: "预设视频画幅适配比例：默认、16:9、4:3、填充、原始或裁剪铺满。", val: state.settings.scaleMode },
      { id: "safeDns", icon: "shield", name: "安全DNS", desc: "启用加密 DoH 域名解析预设，减少公共网络劫持与点播源解析超时。", val: state.settings.safeDns },
      { id: "backup", icon: "database", name: "数据备份还原", desc: "在应用私有 no_backup 目录一键备份与还原 SQLite 及配置，无需申请存储权限。", val: `${state.backups.length} 份备份` },
      { id: "about", icon: "info", name: "关于", desc: "查看 TVBoxOS_O 现代化底座版本与架构信息；在关于弹窗连按版本号 3 次可解锁调试模式。", val: "v2.4.0-O" }
    ];

    if (state.settings.debugModeUnlocked) {
      items.push({
        id: "debugMode",
        icon: "bug",
        name: "调试模式",
        desc: "默认隐藏项 · 开启后在播放解析过程显示 WebView 嗅探调试窗口。",
        val: state.settings.debugModeEnabled ? "已开启" : "已关闭"
      });
    }

    const activeItem = items.find((x) => x.id === state.settingsFocusedId) || items[0];
    const groups = [
      ["内容与数据源", items.slice(0, 4)],
      ["播放与画面", items.slice(4, 7)],
      ["网络与系统", items.slice(7)]
    ];

    return `
      <div class="view-settings-tvos">
        <header class="tvos-settings-topbar">
          <div class="subpage-title-wrap">
            <button type="button" class="tv-btn" data-focusable="true" data-focus-id="set-back" data-focus-label="返回" data-action="go-back">
              ${ICONS.back}<span>返回</span>
            </button>
            <h1 class="subpage-title">系统设置</h1>
          </div>
          <button type="button" class="tv-btn" data-focusable="true" data-focus-id="set-toggle-debug-vis" data-focus-label="切换预览隐藏项：调试模式" data-action="toggle-debug-visibility">
            ${ICONS.bug}
            <span>${state.settings.debugModeUnlocked ? "隐藏调试模式项" : "预览隐藏项：调试模式"}</span>
          </button>
        </header>

        <div class="tvos-settings-split">
          <section class="tvos-preview-pane" id="tvosSettingsPreview" aria-live="polite">
            <div class="tvos-preview-emblem" id="tvosPreviewEmblem">${ICONS[activeItem.icon] || ICONS.settings}</div>
            <h2 class="tvos-preview-title" id="tvosPreviewTitle">${escapeHtml(activeItem.name)}</h2>
            <span class="tvos-preview-val-pill od-truncate" id="tvosPreviewVal">${escapeHtml(activeItem.val)}</span>
            <p class="tvos-preview-desc" id="tvosPreviewDesc">${escapeHtml(activeItem.desc)}</p>
            <div class="tvos-preview-hint">方向键 ↑↓ 选择 · 确认键修改 · 返回键退出</div>
          </section>

          <div class="tvos-list-pane">
            ${groups
              .map(
                ([name, rows]) => `
                <section class="tvos-section-block">
                  <h2 class="tvos-section-label">${escapeHtml(name)}</h2>
                  <div class="tvos-group-card">
                    ${rows
                      .map(
                        (it) => `
                        <button
                          type="button"
                          class="tvos-setting-row"
                          data-focusable="true"
                          data-focus-id="setting-${it.id}"
                          data-focus-label="${escapeHtml(it.name)}"
                          data-setting-id="${it.id}"
                          data-icon="${it.icon}"
                          data-val="${escapeHtml(it.val)}"
                          data-desc="${escapeHtml(it.desc)}"
                          data-action="open-setting-item"
                        >
                          <span class="tvos-row-left">
                            <span class="tvos-row-icon">${ICONS[it.icon] || ICONS.settings}</span>
                            <span class="tvos-row-name">${escapeHtml(it.name)}</span>
                          </span>
                          <span class="tvos-row-right">
                            <span class="tvos-row-val od-truncate">${escapeHtml(it.val)}</span>
                            ${ICONS.chevronRight}
                          </span>
                        </button>
                      `
                      )
                      .join("")}
                  </div>
                </section>
              `
              )
              .join("")}
          </div>
        </div>
      </div>
    `;
  }

  /* ==========================================================================
     SINGLE-LAYER MODALS (Never Stacked > 1 Level)
     ========================================================================== */
  function renderModal() {
    if (!state.modal) return "";
    const m = state.modal;
    if (m.type === "top-source") return "";

    if (m.type === "filter") {
      const catId = state.activeCategory;
      const schema = DATA.dynamicFilters[catId] || {};
      const current = getActiveCategoryFilters(catId);
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" role="dialog" aria-label="动态多维筛选">
            <div class="modal-header">
              <h2 class="modal-title">动态筛选</h2>
              <div class="od-row">
                <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-filter-reset" data-focus-label="重置筛选" data-action="filter-reset">重置</button>
                <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="modal-close" data-focus-label="完成筛选" data-action="close-modal">完成</button>
              </div>
            </div>
            ${Object.entries(schema)
              .map(
                ([dim, opts]) => `
                <div class="od-stack" style="--od-gap:8px;">
                  <div style="font-size:23px;color:var(--tv-text-muted);font-weight:600;">${escapeHtml(dim)}</div>
                  <div class="od-cluster" style="--od-gap:8px;">
                    ${opts
                      .map(
                        (opt, oi) => `
                        <button
                          type="button"
                          class="source-pill ${current[dim] === opt ? "is-active" : ""}"
                          data-focusable="true"
                          data-focus-id="flt-${dim}-${oi}"
                          data-focus-label="${dim}：${opt}"
                          data-action="filter-pick"
                          data-dim="${escapeHtml(dim)}"
                          data-val="${escapeHtml(opt)}"
                        >${escapeHtml(opt)}</button>
                      `
                      )
                      .join("")}
                  </div>
                </div>
              `
              )
              .join("")}
          </div>
        </div>
      `;
    }

    if (m.type === "quick-search") {
      const vod = getVodById(state.detailVodId);
      const matches = DATA.sources.map((src, i) => ({
        site: src,
        remark: i === 0 ? vod.vod_remarks : i === 1 ? "4K 蓝光备源" : "1080P 秒播"
      }));
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" role="dialog" aria-label="跨源快速搜索">
            <div class="modal-header">
              <h2 class="modal-title">跨源快速搜索 · ${escapeHtml(vod.vod_name)}</h2>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭弹窗" data-action="close-modal">关闭</button>
            </div>
            <div class="modal-options-list">
              ${matches
                .map(
                  (item, i) => `
                  <button
                    type="button"
                    class="modal-option-btn ${item.site === vod.siteName ? "is-active" : ""}"
                    data-focusable="true"
                    data-focus-id="qsrc-${i}"
                    data-focus-label="切换数据源：${item.site}"
                    data-action="apply-quick-source"
                    data-site="${escapeHtml(item.site)}"
                  >
                    <div>
                      <div style="font-weight:600;">${escapeHtml(vod.vod_name)}</div>
                      <div style="font-size:22px;opacity:0.75;">${escapeHtml(item.site)}</div>
                    </div>
                    <span class="hero-remark-pill">${escapeHtml(item.remark)}</span>
                  </button>
                `
                )
                .join("")}
            </div>
          </div>
        </div>
      `;
    }

    if (m.type === "live-password") {
      const entered = m.pin || "";
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal is-video-modal" style="max-width:440px;" role="dialog" aria-label="加密频道分组密码校验">
            <div class="modal-header">
              <h2 class="modal-title">输入分组密码</h2>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="取消" data-action="close-modal">取消</button>
            </div>
            <div style="font-size:23px;color:var(--tv-text-secondary);">
              分组「${escapeHtml(m.groupName)}」受密码保护（示例密码：<strong style="color:#FFF;">1234</strong>）
            </div>
            <div class="search-input-box" style="justify-content:center;letter-spacing:0.4em;font-size:34px;">
              ${entered ? "•".repeat(entered.length) : `<span class="search-input-placeholder" style="letter-spacing:normal;">请输入 4 位数字密码</span>`}
            </div>
            <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:8px;">
              ${["1", "2", "3", "4", "5", "6", "7", "8", "9", "清空", "0", "确认"]
                .map(
                  (k) => `
                  <button
                    type="button"
                    class="kb-key"
                    style="height:46px;"
                    data-focusable="true"
                    data-focus-id="pin-${k}"
                    data-focus-label="密码键 ${k}"
                    data-action="live-pin-key"
                    data-key-val="${k}"
                  >${k}</button>
                `
                )
                .join("")}
            </div>
          </div>
        </div>
      `;
    }

    if (m.type === "remote-search") {
      const remoteUrl = `${DATA.lanUrl}action?do=search`;
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" style="max-width:560px;" role="dialog" aria-label="远程扫码搜索">
            <div class="modal-header">
              <h2 class="modal-title">手机远程搜索</h2>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭" data-action="close-modal">关闭</button>
            </div>
            <div class="od-row" style="--od-gap:24px;">
              <div class="qr-box" style="width:180px;height:180px;margin:0;flex-shrink:0;">${buildQrSvg(remoteUrl)}</div>
              <div class="od-stack" style="--od-gap:10px;">
                <div style="font-size:25px;font-weight:600;color:#FFF;">扫码输入片名推送到电视</div>
                <div style="font-size:23px;color:var(--tv-text-secondary);line-height:1.5;">
                  接口地址：<code style="font-family:var(--font-mono);color:#8FC0FF;">${escapeHtml(remoteUrl)}</code>
                </div>
                <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="sim-remote-push" data-focus-label="模拟手机推送关键词" data-action="simulate-remote-search">
                  模拟手机推送「星际穿越」
                </button>
              </div>
            </div>
          </div>
        </div>
      `;
    }

    if (m.type === "select") {
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" style="max-width:600px;" role="dialog" aria-label="${escapeHtml(m.title)}">
            <div class="modal-header">
              <h2 class="modal-title">${escapeHtml(m.title)}</h2>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭" data-action="close-modal">关闭</button>
            </div>
            <div class="modal-options-list">
              ${m.options
                .map(
                  (opt, i) => `
                  <button
                    type="button"
                    class="modal-option-btn ${opt === m.current ? "is-active" : ""}"
                    data-focusable="true"
                    data-focus-id="opt-${i}"
                    data-focus-label="${opt}"
                    data-action="apply-setting-select"
                    data-key="${escapeHtml(m.settingKey)}"
                    data-val="${escapeHtml(opt)}"
                  >
                    <span>${escapeHtml(opt)}</span>
                    ${opt === m.current ? ICONS.check : ""}
                  </button>
                `
                )
                .join("")}
            </div>
          </div>
        </div>
      `;
    }

    if (m.type === "api-config") {
      const showHist = !!m.showHistory;
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" role="dialog" aria-label="配置地址管理">
            <div class="modal-header">
              <h2 class="modal-title">${showHist ? "配置历史记录" : "配置地址"}</h2>
              <div class="od-row">
                <button type="button" class="tv-btn" data-focusable="true" data-focus-id="api-toggle-hist" data-focus-label="切换配置历史" data-action="api-toggle-history">
                  ${showHist ? "返回地址配置" : "配置历史"}
                </button>
                <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭" data-action="close-modal">关闭</button>
              </div>
            </div>
            ${
              showHist
                ? `
                  <div class="od-stack" style="--od-gap:8px;">
                    ${state.apiHistory
                      .map(
                        (h, i) => `
                        <div class="od-row" style="--od-gap:8px;">
                          <button type="button" class="modal-option-btn od-fill ${h.url === state.settings.apiUrl ? "is-active" : ""}" data-focusable="true" data-focus-id="apih-use-${i}" data-focus-label="使用配置：${h.url}" data-action="api-use-history" data-idx="${i}">
                            <div style="min-width:0;">
                              <div class="od-truncate" style="font-family:var(--font-mono);font-size:23px;">${escapeHtml(h.url)}</div>
                              <div style="font-size:21px;opacity:0.7;">${escapeHtml(h.note)}</div>
                            </div>
                            ${h.url === state.settings.apiUrl ? ICONS.check : ""}
                          </button>
                          <button type="button" class="tv-btn is-danger" data-focusable="true" data-focus-id="apih-del-${i}" data-focus-label="删除历史记录" data-action="api-del-history" data-idx="${i}">删除</button>
                        </div>
                      `
                      )
                      .join("")}
                  </div>
                `
                : `
                  <div class="od-row" style="--od-gap:22px;align-items:flex-start;">
                    <div class="qr-box" style="width:168px;height:168px;margin:0;flex-shrink:0;">${buildQrSvg(DATA.lanUrl)}</div>
                    <div class="od-stack od-fill" style="--od-gap:12px;">
                      <div style="font-size:23px;color:var(--tv-text-secondary);">支持 <code style="color:#8FC0FF;">http://</code> 与 <code style="color:#8FC0FF;">clan://</code> 接口；或手机扫码打开 <code style="color:#8FC0FF;">${escapeHtml(DATA.lanUrl)}</code> 推送</div>
                      <input id="apiUrlInput" class="modal-input" type="text" value="${escapeHtml(state.settings.apiUrl)}" aria-label="配置接口地址" />
                      <div class="od-row">
                        <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="api-save-btn" data-focus-label="保存配置地址" data-action="api-save">确定应用</button>
                      </div>
                    </div>
                  </div>
                `
            }
          </div>
        </div>
      `;
    }

    if (m.type === "backup") {
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" role="dialog" aria-label="数据备份与还原">
            <div class="modal-header">
              <h2 class="modal-title">数据备份还原</h2>
              <div class="od-row">
                <button type="button" class="tv-btn is-primary" data-focusable="true" data-focus-id="bk-create" data-focus-label="立即备份" data-action="backup-create">立即备份</button>
                <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭" data-action="close-modal">关闭</button>
              </div>
            </div>
            <div style="font-size:23px;color:var(--tv-text-secondary);">
              备份位置：应用私有 <code style="font-family:var(--font-mono);color:#8FC0FF;">no_backup/tvbox_backup</code>（无需外部存储权限）
            </div>
            <div class="od-stack" style="--od-gap:8px;">
              ${state.backups
                .map(
                  (bk, i) => `
                  <button type="button" class="modal-option-btn" data-focusable="true" data-focus-id="bk-item-${i}" data-focus-label="还原备份：${bk.name}" data-action="backup-restore" data-idx="${i}">
                    <div>
                      <div style="font-family:var(--font-mono);font-weight:600;">${escapeHtml(bk.name)}</div>
                      <div style="font-size:22px;opacity:0.7;">${escapeHtml(bk.detail)}</div>
                    </div>
                    <span class="filter-tag">点击还原</span>
                  </button>
                `
                )
                .join("")}
            </div>
          </div>
        </div>
      `;
    }

    if (m.type === "about") {
      return `
        <div class="tv-modal-backdrop">
          <div class="tv-modal" style="max-width:540px;" role="dialog" aria-label="关于 TVBoxOS_O">
            <div class="modal-header">
              <h2 class="modal-title">关于 TVBoxOS_O</h2>
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="modal-close" data-focus-label="关闭" data-action="close-modal">关闭</button>
            </div>
            <div class="od-stack" style="--od-gap:8px;font-size:24px;color:var(--tv-text-secondary);line-height:1.6;">
              <div><strong style="color:#FFF;">架构底座：</strong>纯 arm64-v8a · minSdk 33 / targetSdk 36</div>
              <div><strong style="color:#FFF;">界面技术：</strong>Jetpack Compose for TV 1.1.0 + Haze 2.2.0 + Coil 3.6.3</div>
              <div><strong style="color:#FFF;">媒体内核：</strong>AndroidX Media3 1.11.1 + 系统 / 外部播放器</div>
              <div><strong style="color:#FFF;">数据契约：</strong>标准 XML / JSON 点播源与直播源</div>
            </div>
            <div class="od-row" style="justify-content:space-between;margin-top:6px;">
              <button type="button" class="tv-btn" data-focusable="true" data-focus-id="about-ver-tap" data-focus-label="版本信息（连按3次解锁调试模式）" data-action="about-version-tap">
                版本 v2.4.0-O（已按 ${state.aboutTapCount}/3）
              </button>
            </div>
          </div>
        </div>
      `;
    }

    return "";
  }

  /* ==========================================================================
     MASTER RENDER & FOCUS MANAGEMENT
     ========================================================================== */
  const ROUTE_TITLES = {
    home: "1. 首页 · 推荐",
    category: "2. 分类网格与筛选",
    detail: "3. 影片详情与快搜",
    "vod-player": "4. 点播播放器",
    "live-player": "5. 电视直播",
    search: "6. 跨源搜索",
    history: "7. 观看历史",
    collect: "7. 我的收藏",
    push: "7. 局域网推送",
    settings: "8. 系统设置"
  };

  function render() {
    elStage.dataset.material = state.materialMode;
    elSafeArea.hidden = !state.showSafeArea;

    let viewHtml = "";
    switch (state.route) {
      case "home":
        viewHtml = renderHomeView();
        break;
      case "category":
        viewHtml = renderCategoryView();
        break;
      case "detail":
        viewHtml = renderDetailView();
        break;
      case "vod-player":
        viewHtml = renderVodPlayerView();
        break;
      case "live-player":
        viewHtml = renderLivePlayerView();
        break;
      case "search":
        viewHtml = renderSearchView();
        break;
      case "history":
        viewHtml = renderHistoryView();
        break;
      case "collect":
        viewHtml = renderCollectView();
        break;
      case "push":
        viewHtml = renderPushView();
        break;
      case "settings":
        viewHtml = renderSettingsView();
        break;
      default:
        viewHtml = renderHomeView();
    }

    elStage.innerHTML = viewHtml + renderModal();

    // Update external review pills & status bar
    elStatusRoute.textContent = ROUTE_TITLES[state.route] || state.route;
    elReviewModules.querySelectorAll(".rv-pill").forEach((pill) => {
      const target = pill.dataset.goto;
      const isMatch =
        target === state.route ||
        (target === "history" && (state.route === "collect" || state.route === "push"));
      pill.classList.toggle("is-active", isMatch);
    });

    // Apply focus cleanly within active scope (modal takes precedence)
    applyFocus(state.currentFocusId);
  }

  function getActiveFocusScope() {
    const modal = elStage.querySelector(".tv-modal");
    return modal || elStage.querySelector(".source-menu") || elStage;
  }

  function getFocusables() {
    const scope = getActiveFocusScope();
    return Array.from(scope.querySelectorAll('[data-focusable="true"]')).filter((el) => {
      const rect = el.getBoundingClientRect();
      return rect.width > 0 && rect.height > 0;
    });
  }

  function applyFocus(targetId) {
    const focusables = getFocusables();
    if (focusables.length === 0) {
      elStatusFocus.textContent = "—";
      return;
    }

    let el = focusables.find((n) => n.dataset.focusId === targetId);
    if (!el) {
      el = focusables[0];
    }

    elStage.querySelectorAll(".is-focused").forEach((n) => n.classList.remove("is-focused"));
    el.classList.add("is-focused");
    state.currentFocusId = el.dataset.focusId;
    if (!state.modal) {
      state.focusMemory[state.route] = state.currentFocusId;
    }

    elStatusFocus.textContent = el.dataset.focusLabel || el.dataset.focusId;

    // Scroll ONLY within nearest internal scrollable container (never scroll outer preview page)
    const scroller = el.closest(".dock-scroll-viewport, .category-scroll, .tvos-list-pane, .live-channel-col, .live-group-col, .view-detail, .tv-modal");
    if (scroller) {
      const sRect = scroller.getBoundingClientRect();
      const eRect = el.getBoundingClientRect();
      const pad = 16;
      if (eRect.top < sRect.top + pad) {
        scroller.scrollTop -= sRect.top + pad - eRect.top;
      } else if (eRect.bottom > sRect.bottom - pad) {
        scroller.scrollTop += eRect.bottom - (sRect.bottom - pad);
      }
    }

    if (el.dataset.settingId && !state.modal) {
      state.settingsFocusedId = el.dataset.settingId;
      const emb = document.getElementById("tvosPreviewEmblem");
      const ttl = document.getElementById("tvosPreviewTitle");
      const val = document.getElementById("tvosPreviewVal");
      const dsc = document.getElementById("tvosPreviewDesc");
      if (emb) emb.innerHTML = ICONS[el.dataset.icon] || ICONS.settings;
      if (ttl) ttl.textContent = el.dataset.focusLabel;
      if (val) val.textContent = el.dataset.val || "";
      if (dsc) dsc.textContent = el.dataset.desc || "";
    }

    // Home dynamic linkages: shelf row scroll + debounced Android TV Hero Backdrop
    if (state.route === "home" && !state.modal) {
      state.homeShelfRow = Number(el.dataset.shelfRow || 0);
      const viewHome = elStage.querySelector(".view-home");
      if (viewHome) viewHome.classList.toggle("is-dock-scrolled", state.homeShelfRow > 0);

      if (el.dataset.vodId && el.dataset.vodId !== state.homeFocusedVodId) {
        updateHomeHeroDebounced(el.dataset.vodId);
      }
    }
  }

  /* Debounced Hero Backdrop & Info Crossfade (avoids flashing on fast D-pad holds) */
  function updateHomeHeroDebounced(vodId) {
    state.homeFocusedVodId = vodId;
    const vod = getVodById(vodId);
    const titleEl = document.getElementById("heroTitle");
    const metaEl = document.getElementById("heroMeta");
    const synEl = document.getElementById("heroSynopsis");
    if (titleEl) titleEl.textContent = vod.vod_name;
    if (metaEl) {
      metaEl.innerHTML = [
        `<span class="hero-rating-badge">${ICONS.star}<span>${escapeHtml(vod.rating)}</span></span>`,
        `<span>${escapeHtml(vod.duration)}</span>`,
        vod.vod_year ? `<span>${escapeHtml(vod.vod_year)}</span>` : "",
        vod.vod_remarks ? `<span class="hero-remark-pill">${escapeHtml(vod.vod_remarks)}</span>` : "",
        ...(vod.qualityBadges || []).slice(0, 2).map((b) => `<span class="tech-spec-badge">${escapeHtml(b)}</span>`),
        vod.vod_class ? `<span>${escapeHtml(vod.vod_class)}</span>` : ""
      ].join("");
    }
    if (synEl) synEl.textContent = vod.vod_content || "";

    clearTimeout(backdropDebounceTimer);
    backdropDebounceTimer = setTimeout(() => {
      const img = document.getElementById("heroBackdropImg");
      if (!img || state.viewState === "broken-poster") return;
      img.classList.add("is-fading");
      setTimeout(() => {
        img.src = vod.vod_pic;
        img.classList.remove("is-fading");
      }, 110);
    }, 150);
  }

  /* ---------- Spatial 4-Direction D-Pad Focus Resolver ---------- */
  function moveFocus(direction) {
    // Special player shortcuts when progress bar or live fullscreen is active
    if (state.route === "vod-player" && !state.modal && state.currentFocusId === "vod-progress") {
      if (direction === "ArrowLeft") {
        seekVod(-15);
        return;
      }
      if (direction === "ArrowRight") {
        seekVod(15);
        return;
      }
    }

    if (state.route === "live-player" && !state.modal && state.liveDrawer === "none") {
      if (direction === "ArrowLeft" || direction === "ArrowRight") {
        cycleLiveLine(direction === "ArrowRight" ? 1 : -1);
        return;
      }
      if (direction === "ArrowUp" || direction === "ArrowDown") {
        const delta = (direction === "ArrowDown" ? 1 : -1) * (state.livePrefs.reverseSwitch ? -1 : 1);
        switchLiveChannelByDelta(delta);
        return;
      }
    }

    const focusables = getFocusables();
    if (focusables.length === 0) return;

    const current = focusables.find((n) => n.dataset.focusId === state.currentFocusId) || focusables[0];
    const curRect = current.getBoundingClientRect();
    const cx = curRect.left + curRect.width / 2;
    const cy = curRect.top + curRect.height / 2;

    let best = null;
    let bestScore = Infinity;

    for (const cand of focusables) {
      if (cand === current) continue;
      const r = cand.getBoundingClientRect();
      const tx = r.left + r.width / 2;
      const ty = r.top + r.height / 2;
      const dx = tx - cx;
      const dy = ty - cy;

      let primary = 0;
      let orthogonal = 0;
      if (direction === "ArrowRight") {
        if (dx <= 8) continue;
        primary = dx;
        orthogonal = Math.abs(dy);
      } else if (direction === "ArrowLeft") {
        if (dx >= -8) continue;
        primary = -dx;
        orthogonal = Math.abs(dy);
      } else if (direction === "ArrowDown") {
        if (dy <= 8) continue;
        primary = dy;
        orthogonal = Math.abs(dx);
      } else if (direction === "ArrowUp") {
        if (dy >= -8) continue;
        primary = -dy;
        orthogonal = Math.abs(dx);
      }

      // Strongly favor aligned items along the movement axis
      const score = primary + orthogonal * 2.4;
      if (score < bestScore) {
        bestScore = score;
        best = cand;
      }
    }

    if (best) {
      applyFocus(best.dataset.focusId);
    }
  }

  /* ---------- Navigation & Action Dispatcher ---------- */
  function navigateTo(route, opts = {}) {
    if (!opts.skipStack && state.route !== route) {
      state.routeStack.push({
        route: state.route,
        activeCategory: state.activeCategory,
        focusId: state.currentFocusId
      });
      if (state.routeStack.length > 16) state.routeStack.shift();
    }
    state.modal = null;
    state.vodActiveTab = null;
    state.route = route;
    if (route === "vod-player") {
      state.vodDurationSec = getVodById(state.detailVodId).durationSec || 5420;
      state.vodPositionSec = Math.min(state.vodPositionSec, state.vodDurationSec);
    }
    if (opts.category) state.activeCategory = opts.category;
    if (opts.focusId) {
      state.currentFocusId = opts.focusId;
    } else if (state.focusMemory[route]) {
      state.currentFocusId = state.focusMemory[route];
    } else {
      state.currentFocusId = getDefaultFocusForRoute(route);
    }
    render();
  }

  function getDefaultFocusForRoute(route) {
    switch (route) {
      case "home": return "home-card-0";
      case "category": return "cat-card-0";
      case "detail": return "detail-play";
      case "vod-player": return "vod-toggle";
      case "live-player": return state.liveDrawer === "left" ? `live-ch-${state.liveChannelIdx}` : "live-toggle-left";
      case "search": return "kb-A";
      case "history": return "hist-card-0";
      case "collect": return "col-card-0";
      case "push": return "push-clipboard-btn";
      case "settings": return "setting-homeSource";
      default: return "";
    }
  }

  function toggleVodTab(tabId) {
    state.vodActiveTab = state.vodActiveTab === tabId ? null : tabId;
    state.currentFocusId = `vod-tab-${tabId}`;
    render();
  }

  function handleBack() {
    if (state.route === "vod-player" && state.vodActiveTab) {
      const prevTab = state.vodActiveTab;
      state.vodActiveTab = null;
      state.currentFocusId = `vod-tab-${prevTab}`;
      render();
      return;
    }
    if (state.modal) {
      const returnFocus = state.modal.returnFocusId || state.currentFocusId;
      state.modal = null;
      state.currentFocusId = returnFocus;
      render();
      return;
    }
    if (state.route === "live-player" && state.liveDrawer !== "none") {
      state.liveDrawer = "none";
      state.currentFocusId = "live-toggle-left";
      render();
      return;
    }
    if (state.routeStack.length > 0) {
      const prev = state.routeStack.pop();
      state.route = prev.route;
      state.activeCategory = prev.activeCategory;
      state.currentFocusId = prev.focusId;
      render();
      return;
    }
    if (state.route !== "home") {
      navigateTo("home", { skipStack: true, focusId: "home-card-0" });
      return;
    }
    showToast("已在首页顶部 · 再按一次退出应用");
  }

  function handleMenuKey() {
    if (state.modal) {
      handleBack();
      return;
    }
    if (state.route === "category") {
      state.modal = { type: "filter", returnFocusId: state.currentFocusId };
      state.currentFocusId = "modal-close";
      render();
      return;
    }
    if (state.route === "live-player") {
      state.liveDrawer = state.liveDrawer === "right" ? "none" : "right";
      state.currentFocusId = state.liveDrawer === "right" ? "live-line-0" : "live-toggle-right";
      render();
      return;
    }
    if (state.route === "vod-player") {
      toggleVodTab("controls");
      return;
    }
    showToast("菜单键：在「分类页」打开动态筛选，在「直播页」呼出右侧设置抽屉");
  }

  function seekVod(deltaSec) {
    state.vodPositionSec = Math.max(0, Math.min(state.vodDurationSec, state.vodPositionSec + deltaSec));
    state.vodSeekHint = `${deltaSec > 0 ? "快进" : "快退"} ${Math.abs(deltaSec)} 秒 → ${formatTime(state.vodPositionSec)}`;
    clearTimeout(seekHintTimer);
    seekHintTimer = setTimeout(() => {
      state.vodSeekHint = null;
      if (state.route === "vod-player") render();
    }, 1300);
    render();
  }

  function cycleLiveLine(delta) {
    const group = DATA.liveGroups[state.liveGroupIdx];
    const ch = group.channels[state.liveChannelIdx];
    state.liveLineIdx = (state.liveLineIdx + delta + ch.lines.length) % ch.lines.length;
    showToast(`已切换线路：${ch.lines[state.liveLineIdx]}`);
    render();
  }

  function switchLiveChannelByDelta(delta) {
    const group = DATA.liveGroups[state.liveGroupIdx];
    let nextIdx = state.liveChannelIdx + delta;
    if (nextIdx < 0 || nextIdx >= group.channels.length) {
      if (state.livePrefs.crossGroup) {
        const unlockedGroups = DATA.liveGroups.filter((g) => !g.password || state.liveUnlockedGroups[g.id]);
        const curPos = unlockedGroups.findIndex((g) => g.id === group.id);
        const nextGroup = unlockedGroups[(curPos + (delta > 0 ? 1 : -1) + unlockedGroups.length) % unlockedGroups.length];
        state.liveGroupIdx = DATA.liveGroups.findIndex((g) => g.id === nextGroup.id);
        state.liveChannelIdx = delta > 0 ? 0 : nextGroup.channels.length - 1;
      } else {
        state.liveChannelIdx = (nextIdx + group.channels.length) % group.channels.length;
      }
    } else {
      state.liveChannelIdx = nextIdx;
    }
    state.liveLineIdx = 0;
    render();
  }

  function recordHistory(vodId, epName) {
    const vod = getVodById(vodId);
    state.history = [
      { id: vodId, lastEpisode: epName, siteName: vod.siteName },
      ...state.history.filter((h) => h.id !== vodId)
    ].slice(0, 10);
  }

  function activateElement(el) {
    if (!el) return;
    const action = el.dataset.action;
    switch (action) {
      case "switch-tab": {
        const tab = el.dataset.tab;
        if (tab === "home") {
          navigateTo("home", { skipStack: true, focusId: "tab-home" });
        } else {
          state.activeCategory = tab;
          state.categoryPage = 1;
          navigateTo("category", { skipStack: true, focusId: `tab-${tab}` });
        }
        break;
      }
      case "nav-route": {
        const r = el.dataset.route;
        if (r === "live-player") state.liveDrawer = "left";
        navigateTo(r);
        break;
      }
      case "go-back":
        handleBack();
        break;

      case "recover-state":
        state.viewState = "normal";
        elStateSelect.value = "normal";
        if (state.route === "category") {
          const f = getActiveCategoryFilters(state.activeCategory);
          Object.keys(f).forEach((k) => { f[k] = DATA.dynamicFilters[state.activeCategory][k][0]; });
        }
        render();
        break;

      case "select-home-recommend": {
        const next = el.dataset.mode;
        state.settings.homeRecommend = next;
        state.homeShelfRow = 0;
        const first = getHomeListItems()[0];
        if (first) state.homeFocusedVodId = first.id;
        showToast(`已切换至${next}`);
        render();
        break;
      }

      case "open-douban-detail":
      case "open-vod": {
        state.detailMetadataOnly = el.dataset.action === "open-douban-detail";
        const vodId = el.dataset.vodId;
        state.detailVodId = vodId;
        state.detailLineIdx = 0;
        state.detailEpisodeIdx = 0;
        state.detailReverseOrder = false;
        navigateTo("detail", { focusId: state.detailMetadataOnly ? "detail-quick-search" : "detail-play" });
        break;
      }

      case "open-filter-modal":
        state.modal = { type: "filter", returnFocusId: "cat-open-filter" };
        state.currentFocusId = "modal-close";
        render();
        break;

      case "filter-pick": {
        const f = getActiveCategoryFilters(state.activeCategory);
        f[el.dataset.dim] = el.dataset.val;
        state.categoryPage = 1;
        render();
        break;
      }

      case "filter-reset": {
        const schema = DATA.dynamicFilters[state.activeCategory] || {};
        const f = getActiveCategoryFilters(state.activeCategory);
        Object.keys(schema).forEach((k) => { f[k] = schema[k][0]; });
        state.categoryPage = 1;
        showToast("已重置筛选条件");
        render();
        break;
      }

      case "category-load-more":
        state.categoryPage += 1;
        showToast("已触发分页加载更多");
        render();
        break;

      case "close-modal":
        handleBack();
        break;

      /* Detail Actions */
      case "start-vod-play": {
        const vod = getVodById(state.detailVodId);
        const curLine = vod.lines[state.detailLineIdx] || vod.lines[0];
        const epName = curLine.episodes[state.detailEpisodeIdx] || curLine.episodes[0] || "正片";
        recordHistory(vod.id, epName);
        state.vodPlaying = true;
        state.vodStatusMode = "normal";
        navigateTo("vod-player", { focusId: "vod-toggle" });
        break;
      }

      case "play-episode": {
        state.detailEpisodeIdx = parseInt(el.dataset.epIdx, 10) || 0;
        const vod = getVodById(state.detailVodId);
        const curLine = vod.lines[state.detailLineIdx] || vod.lines[0];
        recordHistory(vod.id, curLine.episodes[state.detailEpisodeIdx] || "正片");
        state.vodPlaying = true;
        state.vodPositionSec = 120;
        state.vodStatusMode = "normal";
        navigateTo("vod-player", { focusId: "vod-toggle" });
        break;
      }

      case "select-detail-line":
        state.detailLineIdx = parseInt(el.dataset.lineIdx, 10) || 0;
        state.detailEpisodeIdx = 0;
        render();
        break;

      case "toggle-reverse-order":
        state.detailReverseOrder = !state.detailReverseOrder;
        render();
        break;

      case "toggle-collect": {
        const id = state.detailVodId;
        if (state.favorites.includes(id)) {
          state.favorites = state.favorites.filter((x) => x !== id);
          showToast("已取消收藏");
        } else {
          state.favorites = [id, ...state.favorites];
          showToast("已加入我的收藏");
        }
        render();
        break;
      }

      case "open-quick-search":
        state.modal = { type: "quick-search", returnFocusId: "detail-quick-search" };
        state.currentFocusId = "qsrc-0";
        render();
        break;

      case "apply-quick-source": {
        const vod = getVodById(state.detailVodId);
        state.detailMetadataOnly = false;
        vod.siteName = el.dataset.site;
        state.modal = null;
        state.currentFocusId = "detail-play";
        showToast(`已切换至「${el.dataset.site}」`);
        render();
        break;
      }

      /* VOD Player Actions */
      case "vod-toggle-tab":
        toggleVodTab(el.dataset.tab);
        break;
      case "vod-set-speed":
        state.vodSpeedIdx = parseInt(el.dataset.idx, 10) || 0;
        showToast(`播放倍速已切换：${SPEEDS[state.vodSpeedIdx]}`);
        render();
        break;
      case "vod-set-scale":
        state.vodScaleIdx = parseInt(el.dataset.idx, 10) || 0;
        showToast(`画面比例已切换：${SCALES[state.vodScaleIdx]}`);
        render();
        break;
      case "vod-set-kernel":
        state.vodKernelIdx = parseInt(el.dataset.idx, 10) || 0;
        showToast(`播放内核已切换：${VOD_KERNELS[state.vodKernelIdx]}`);
        render();
        break;
      case "vod-adjust-intro": {
        const delta = parseInt(el.dataset.delta, 10) || 0;
        state.vodIntroSkip = Math.max(0, Math.min(300, state.vodIntroSkip + delta));
        showToast(`片头跳过已设为 ${state.vodIntroSkip} 秒`);
        render();
        break;
      }
      case "vod-adjust-outro": {
        const delta = parseInt(el.dataset.delta, 10) || 0;
        state.vodOutroSkip = Math.max(0, Math.min(360, state.vodOutroSkip + delta));
        showToast(`片尾跳过已设为 ${state.vodOutroSkip} 秒`);
        render();
        break;
      }
      case "vod-select-line":
        state.detailLineIdx = parseInt(el.dataset.lineIdx, 10) || 0;
        state.detailEpisodeIdx = 0;
        state.vodPositionSec = 0;
        showToast("已切换播放线路");
        render();
        break;
      case "vod-play-ep":
        state.detailEpisodeIdx = parseInt(el.dataset.epIdx, 10) || 0;
        state.vodPositionSec = 0;
        state.vodPlaying = true;
        showToast("已切换至所选剧集");
        render();
        break;
      case "vod-toggle-play":
        state.vodPlaying = !state.vodPlaying;
        render();
        break;
      case "vod-prev-ep": {
        const vod = getVodById(state.detailVodId);
        const eps = (vod.lines[state.detailLineIdx] || vod.lines[0]).episodes;
        if (state.detailEpisodeIdx > 0) {
          state.detailEpisodeIdx -= 1;
          state.vodPositionSec = 0;
          showToast(`已切至 ${eps[state.detailEpisodeIdx]}`);
        } else {
          showToast("已经是第一集");
        }
        render();
        break;
      }
      case "vod-next-ep": {
        const vod = getVodById(state.detailVodId);
        const eps = (vod.lines[state.detailLineIdx] || vod.lines[0]).episodes;
        if (state.detailEpisodeIdx < eps.length - 1) {
          state.detailEpisodeIdx += 1;
          state.vodPositionSec = 0;
          showToast(`已切至 ${eps[state.detailEpisodeIdx]}`);
        } else {
          showToast("已经是最后一集");
        }
        render();
        break;
      }
      case "vod-replay":
        state.vodPositionSec = 0;
        state.vodPlaying = true;
        showToast("已从头重播本集");
        render();
        break;
      case "vod-seek-forward":
        seekVod(30);
        break;
      case "vod-cycle-scale":
        state.vodScaleIdx = (state.vodScaleIdx + 1) % SCALES.length;
        render();
        break;
      case "vod-cycle-speed":
        state.vodSpeedIdx = (state.vodSpeedIdx + 1) % SPEEDS.length;
        render();
        break;
      case "vod-cycle-kernel":
        state.vodKernelIdx = (state.vodKernelIdx + 1) % VOD_KERNELS.length;
        showToast(`播放内核已切换：${VOD_KERNELS[state.vodKernelIdx]}`);
        render();
        break;
      case "vod-bump-intro":
        state.vodIntroSkip = (state.vodIntroSkip + state.vodSkipStep) % 240;
        render();
        break;
      case "vod-bump-outro":
        state.vodOutroSkip = (state.vodOutroSkip + state.vodSkipStep) % 300;
        render();
        break;
      case "vod-select-parse":
        state.vodParseIdx = parseInt(el.dataset.parseIdx, 10) || 0;
        showToast(`已切换解析接口：${DATA.parses[state.vodParseIdx]}`);
        render();
        break;
      case "vod-cycle-status": {
        const modes = ["normal", "fetching", "sniffing", "parsing", "error"];
        state.vodStatusMode = modes[(modes.indexOf(state.vodStatusMode) + 1) % modes.length];
        render();
        break;
      }

      /* Live TV Actions */
      case "live-toggle-drawer": {
        const target = el.dataset.drawer;
        state.liveDrawer = state.liveDrawer === target ? "none" : target;
        state.currentFocusId =
          state.liveDrawer === "left"
            ? `live-ch-${state.liveChannelIdx}`
            : state.liveDrawer === "right"
            ? "live-line-0"
            : `live-toggle-${target}`;
        render();
        break;
      }
      case "live-select-group": {
        const gi = parseInt(el.dataset.groupIdx, 10) || 0;
        const g = DATA.liveGroups[gi];
        if (g.password && !state.liveUnlockedGroups[g.id]) {
          state.modal = {
            type: "live-password",
            groupIdx: gi,
            groupId: g.id,
            groupName: g.name,
            expected: g.password,
            pin: "",
            returnFocusId: `live-grp-${gi}`
          };
          state.currentFocusId = "pin-1";
          render();
          return;
        }
        state.liveGroupIdx = gi;
        state.liveChannelIdx = 0;
        state.liveLineIdx = 0;
        render();
        break;
      }
      case "live-pin-key": {
        const k = el.dataset.keyVal;
        if (!state.modal || state.modal.type !== "live-password") return;
        if (k === "清空") {
          state.modal.pin = "";
        } else if (k === "确认") {
          if (state.modal.pin === state.modal.expected) {
            state.liveUnlockedGroups[state.modal.groupId] = true;
            state.liveGroupIdx = state.modal.groupIdx;
            state.liveChannelIdx = 0;
            state.liveLineIdx = 0;
            state.modal = null;
            state.currentFocusId = "live-ch-0";
            showToast("密码校验通过，已解锁分组");
          } else {
            state.modal.pin = "";
            showToast("密码错误，请重试（示例密码：1234）");
          }
        } else if ((state.modal.pin || "").length < 6) {
          state.modal.pin = (state.modal.pin || "") + k;
        }
        render();
        break;
      }
      case "live-select-channel":
        state.liveChannelIdx = parseInt(el.dataset.chIdx, 10) || 0;
        state.liveLineIdx = 0;
        render();
        break;
      case "live-select-line":
        state.liveLineIdx = parseInt(el.dataset.lineIdx, 10) || 0;
        render();
        break;
      case "live-set-scale":
        state.liveScale = el.dataset.val;
        render();
        break;
      case "live-set-kernel": {
        const ch = DATA.liveGroups[state.liveGroupIdx].channels[state.liveChannelIdx];
        state.liveChannelKernelMap[ch.id] = el.dataset.val;
        showToast(`${ch.name} 已记忆内核：${el.dataset.val}`);
        render();
        break;
      }
      case "live-set-timeout":
        state.liveTimeoutSec = parseInt(el.dataset.val, 10) || 10;
        render();
        break;
      case "live-toggle-pref": {
        const p = el.dataset.pref;
        state.livePrefs[p] = !state.livePrefs[p];
        render();
        break;
      }

      /* Search Actions */
      case "search-type":
        state.searchQuery += el.dataset.char;
        render();
        break;
      case "search-backspace":
        state.searchQuery = state.searchQuery.slice(0, -1);
        render();
        break;
      case "search-clear":
        state.searchQuery = "";
        state.searchActiveQuery = "";
        render();
        break;
      case "search-submit":
        state.searchActiveQuery = state.searchQuery;
        render();
        break;
      case "search-pick-word":
        state.searchQuery = el.dataset.word;
        state.searchActiveQuery = el.dataset.word;
        state.currentFocusId = "search-res-0";
        render();
        break;
      case "toggle-search-display":
        state.settings.searchDisplay = state.settings.searchDisplay === "缩略图" ? "文字列表" : "缩略图";
        render();
        break;
      case "open-remote-search":
        state.modal = { type: "remote-search", returnFocusId: "kb-act-remote" };
        state.currentFocusId = "sim-remote-push";
        render();
        break;
      case "simulate-remote-search":
        state.modal = null;
        state.searchQuery = "星际穿越";
        state.searchActiveQuery = "星际穿越";
        state.currentFocusId = "search-res-0";
        showToast("已接收手机远程搜索关键词「星际穿越」");
        render();
        break;

      /* History, Collect, Push Actions */
      case "toggle-history-delete":
        state.historyDeleteMode = !state.historyDeleteMode;
        render();
        break;
      case "delete-history-item": {
        const id = el.dataset.vodId;
        state.history = state.history.filter((h) => h.id !== id);
        showToast("已删除该条观看记录");
        render();
        break;
      }
      case "toggle-collect-delete":
        state.collectDeleteMode = !state.collectDeleteMode;
        render();
        break;
      case "delete-collect-item": {
        const id = el.dataset.vodId;
        state.favorites = state.favorites.filter((x) => x !== id);
        showToast("已移除该收藏影片");
        render();
        break;
      }
      case "push-clipboard":
        showToast("已读取并推送剪贴板链接至当前播放队列");
        break;

      /* Settings Actions */
      case "toggle-debug-visibility":
        state.settings.debugModeUnlocked = !state.settings.debugModeUnlocked;
        render();
        break;
      case "open-setting-item": {
        const sid = el.dataset.settingId;
        const ret = `setting-${sid}`;
        if (sid === "homeSource") {
          state.modal = { type: "select", title: "选择首页数据源", settingKey: "homeSource", current: state.settings.homeSource, options: DATA.sources, returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "homeRecommend") {
          state.modal = { type: "select", title: "首页推荐内容", settingKey: "homeRecommend", current: state.settings.homeRecommend, options: ["豆瓣热播", "站点推荐", "观看历史"], returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "searchDisplay") {
          state.modal = { type: "select", title: "搜索结果展示方式", settingKey: "searchDisplay", current: state.settings.searchDisplay, options: ["缩略图", "文字列表"], returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "playerKernel") {
          state.modal = { type: "select", title: "默认播放器", settingKey: "playerKernel", current: state.settings.playerKernel, options: ["Media3（默认）", "系统播放器", "MXPlayer", "Reex"], returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "renderMode") {
          state.modal = { type: "select", title: "渲染方式", settingKey: "renderMode", current: state.settings.renderMode, options: ["TextureView", "SurfaceView"], returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "scaleMode") {
          state.modal = { type: "select", title: "默认画面缩放", settingKey: "scaleMode", current: state.settings.scaleMode, options: SCALES, returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "safeDns") {
          state.modal = { type: "select", title: "安全 DNS (DoH)", settingKey: "safeDns", current: state.settings.safeDns, options: ["关闭", "阿里 DoH", "腾讯 DoH", "Cloudflare DoH", "Google DoH"], returnFocusId: ret };
          state.currentFocusId = "opt-0";
        } else if (sid === "apiUrl") {
          state.modal = { type: "api-config", showHistory: false, returnFocusId: ret };
          state.currentFocusId = "api-save-btn";
        } else if (sid === "backup") {
          state.modal = { type: "backup", returnFocusId: ret };
          state.currentFocusId = "bk-create";
        } else if (sid === "about") {
          state.modal = { type: "about", returnFocusId: ret };
          state.currentFocusId = "modal-close";
        } else if (sid === "debugMode") {
          state.settings.debugModeEnabled = !state.settings.debugModeEnabled;
          showToast(`调试模式（WebView 嗅探窗口）已${state.settings.debugModeEnabled ? "开启" : "关闭"}`);
        }
        render();
        break;
      }
      case "open-source-menu":
        if (state.modal?.type === "top-source") { handleBack(); break; }
        state.modal = { type: "top-source", returnFocusId: "top-source" };
        state.currentFocusId = "source-option-" + Math.max(0, DATA.sources.indexOf(state.settings.homeSource));
        render();
        break;
      case "apply-setting-select": {
        state.settings[el.dataset.key] = el.dataset.val;
        const ret = state.modal ? state.modal.returnFocusId : state.currentFocusId;
        state.modal = null;
        state.currentFocusId = ret;
        showToast(`已更新设置：${el.dataset.val}`);
        render();
        break;
      }
      case "api-toggle-history":
        if (state.modal && state.modal.type === "api-config") {
          state.modal.showHistory = !state.modal.showHistory;
          state.currentFocusId = state.modal.showHistory ? "apih-use-0" : "api-save-btn";
          render();
        }
        break;
      case "api-save": {
        const inp = document.getElementById("apiUrlInput");
        const val = inp ? inp.value.trim() : state.settings.apiUrl;
        if (val) {
          state.settings.apiUrl = val;
          if (!state.apiHistory.some((h) => h.url === val)) {
            state.apiHistory.unshift({ url: val, note: "手动更新配置" });
          }
          showToast("配置地址已保存并重新加载源");
        }
        handleBack();
        break;
      }
      case "api-use-history": {
        const idx = parseInt(el.dataset.idx, 10) || 0;
        const entry = state.apiHistory[idx];
        if (entry) {
          state.settings.apiUrl = entry.url;
          showToast(`已切换历史配置：${entry.note}`);
          handleBack();
        }
        break;
      }
      case "api-del-history": {
        const idx = parseInt(el.dataset.idx, 10) || 0;
        state.apiHistory.splice(idx, 1);
        showToast("已删除该配置历史");
        render();
        break;
      }
      case "backup-create": {
        const now = new Date();
        const stamp = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}_${String(now.getHours()).padStart(2, "0")}-${String(now.getMinutes()).padStart(2, "0")}`;
        state.backups.unshift({ id: `bk-${Date.now()}`, name: stamp, detail: "SQLite + Hawk 配置 · no_backup/tvbox_backup" });
        showToast(`已创建备份：${stamp}`);
        render();
        break;
      }
      case "backup-restore": {
        const bk = state.backups[parseInt(el.dataset.idx, 10) || 0];
        if (bk) showToast(`已从 ${bk.name} 还原本地配置与记录`);
        handleBack();
        break;
      }
      case "about-version-tap":
        state.aboutTapCount = Math.min(3, state.aboutTapCount + 1);
        if (state.aboutTapCount >= 3) {
          state.settings.debugModeUnlocked = true;
          showToast("已解锁隐藏设置项：调试模式");
        }
        render();
        break;
    }
  }

  /* ==========================================================================
     EVENT BINDINGS (Delegated Once — Zero Duplicate Listeners)
     ========================================================================== */
  elStage.addEventListener("click", (e) => {
    const target = e.target.closest('[data-focusable="true"]');
    if (state.modal?.type === "top-source" && !e.target.closest(".source-picker")) { handleBack(); return; }
    if (!target) return;
    applyFocus(target.dataset.focusId);
    activateElement(target);
  });

  elStage.addEventListener("mouseover", (e) => {
    const target = e.target.closest('[data-focusable="true"]');
    if (!target || target.dataset.focusId === state.currentFocusId) return;
    // Only follow pointer cleanly within current focus scope (modal or view)
    if (!getActiveFocusScope().contains(target)) return;
    applyFocus(target.dataset.focusId);
  });

  document.addEventListener("keydown", (e) => {
    // Allow typing inside API URL input field
    if (document.activeElement && document.activeElement.tagName === "INPUT") {
      if (e.key === "Escape") {
        document.activeElement.blur();
        handleBack();
      }
      return;
    }

    if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) {
      e.preventDefault();
      moveFocus(e.key);
    } else if (e.key === "Enter" || e.key === " ") {
      e.preventDefault();
      const cur = getFocusables().find((n) => n.dataset.focusId === state.currentFocusId);
      activateElement(cur);
    } else if (e.key === "Escape" || e.key === "Backspace") {
      e.preventDefault();
      handleBack();
    } else if (e.key === "m" || e.key === "M") {
      e.preventDefault();
      handleMenuKey();
    }
  });

  /* External Review Toolbar & Virtual Remote Bindings */
  elReviewModules.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-goto]");
    if (!btn) return;
    const target = btn.dataset.goto;
    if (target === "live-player") state.liveDrawer = "left";
    navigateTo(target, { skipStack: true });
  });

  elStateSelect.addEventListener("change", () => {
    state.viewState = elStateSelect.value;
    render();
  });

  elMaterialToggle.addEventListener("click", () => {
    state.materialMode = state.materialMode === "glass" ? "fallback" : "glass";
    elMaterialToggle.textContent = state.materialMode === "glass" ? "材质：液态玻璃" : "材质：低端机降级";
    elMaterialToggle.classList.toggle("is-warn", state.materialMode === "fallback");
    showToast(state.materialMode === "glass" ? "已切换：Haze 2.2.0 液态玻璃材质" : "已切换：低端盒子纯色半透明降级 Token");
    render();
  });

  elSafeAreaToggle.addEventListener("click", () => {
    state.showSafeArea = !state.showSafeArea;
    elSafeAreaToggle.classList.toggle("is-on", state.showSafeArea);
    elSafeArea.hidden = !state.showSafeArea;
  });

  function renderTokenDrawer() {
    elTokenBody.innerHTML = DATA.designTokens
      .map(
        (grp) => `
        <div>
          <div class="token-group-title">${escapeHtml(grp.group)}</div>
          ${grp.items
            .map(
              (t) => `
              <div class="token-item">
                <div class="od-row" style="--od-gap:8px;">
                  ${t.swatch ? `<span class="token-swatch" style="background:${t.swatch};"></span>` : ""}
                  <span class="token-name">${escapeHtml(t.name)}</span>
                </div>
                <span class="token-val">${escapeHtml(t.val)}</span>
              </div>
            `
            )
            .join("")}
        </div>
      `
      )
      .join("");
  }

  elTokenToggle.addEventListener("click", () => {
    state.showTokenDrawer = !state.showTokenDrawer;
    elTokenDrawer.hidden = !state.showTokenDrawer;
    elTokenToggle.classList.toggle("is-on", state.showTokenDrawer);
  });

  elTokenClose.addEventListener("click", () => {
    state.showTokenDrawer = false;
    elTokenDrawer.hidden = true;
    elTokenToggle.classList.remove("is-on");
  });

  document.querySelectorAll("[data-key]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const k = btn.dataset.key;
      if (k === "KeyM") {
        handleMenuKey();
      } else if (k === "Escape") {
        handleBack();
      } else if (k === "Enter") {
        const cur = getFocusables().find((n) => n.dataset.focusId === state.currentFocusId);
        activateElement(cur);
      } else {
        moveFocus(k);
      }
    });
  });

  /* ---------- Proportional 16:9 TV Canvas Scaler ---------- */
  function fitTvCanvas() {
    if (!elViewport || !elBezel) return;
    const padX = 36;
    const padY = 24;
    const availW = Math.max(320, elViewport.clientWidth - padX);
    const availH = Math.max(180, elViewport.clientHeight - padY);
    const scale = Math.min(availW / 1280, availH / 720, 1.35);
    elBezel.style.transform = `scale(${scale.toFixed(4)})`;
  }

  window.addEventListener("resize", fitTvCanvas);
  if (typeof ResizeObserver !== "undefined") {
    new ResizeObserver(fitTvCanvas).observe(elViewport);
  }

  /* Live Clock Ticker */
  setInterval(() => {
    const clockEl = document.getElementById("tvClock");
    if (clockEl) clockEl.textContent = getClockString();
  }, 15000);

  /* Boot */
  renderTokenDrawer();
  fitTvCanvas();
  render();
})();
