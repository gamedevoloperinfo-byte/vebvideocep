(function () {
  if (window.__videoCepCaptureInstalled) {
    if (window.__videoCepTelemetry) {
      window.__videoCepTelemetry.scriptInstallAttemptCount++;
      window.__videoCepTelemetry.duplicateInstallPreventedCount++;
    }
    return;
  }
  const bridge = window["__BRIDGE_NAME__"];
  if (!bridge || typeof bridge.reportCandidate !== "function") return;
  window.__videoCepCaptureInstalled = true;

  const IS_DEBUG = __IS_DEBUG__;
  const CAPTURE_DOM_ENABLED = __CAPTURE_DOM__;
  const CAPTURE_FETCH_XHR_ENABLED = __CAPTURE_FETCH_XHR__;
  const FACEBOOK_CONTEXT_ENABLED = __FACEBOOK_CONTEXT__;
  const t = {
    windowMs: 5000,
    scriptInstallAttemptCount: 1,
    scriptInstallSuccessCount: 1,
    duplicateInstallPreventedCount: 0,
    mutationObserverCount: 0,
    mutationCallbackCount: 0,
    mutationNodeCount: 0,
    shadowRootObservedCount: 0,
    intervalTickCount: 0,
    domScanCount: 0,
    domElementsInspected: 0,
    sourceElementReportCount: 0,
    videoElementReportCount: 0,
    activeSessionEventCount: 0,
    bridgeCandidateReportCount: 0,
    bridgeSummaryReportCount: 0,
    
    domScanDurationMsSum: 0,
    maxDomScanDurationMs: 0,
    mutationCallbackDurationMsSum: 0,
    maxMutationCallbackDurationMs: 0,
    
    reportDurationMsSum: 0,
    maxReportDurationMs: 0,
    bridgeCallDurationMsSum: 0,
    maxBridgeCallDurationMs: 0,
    candidateTotalSeen: 0,
    candidateNewSeen: 0,
    
    visibleVideoCount: 0,
    hiddenVideoCount: 0,
    smallVideoCount: 0,
    iframeCount: 0,
    activeObserverCount: 0,
    activeIntervalCount: 0
  };
  window.__videoCepTelemetry = t;

  if (IS_DEBUG) {
    if (window.self !== window.top) t.iframeCount++;
  }

  const now = () => IS_DEBUG && window.performance && window.performance.now ? window.performance.now() : 0;

  let capturePaused = false;
  window.__videoCepSetCapturePaused = function(paused) {
    capturePaused = Boolean(paused);
    return true;
  };

  let currentPlaybackSessionId = "";
  const seen = new Set();
  const absoluteUrl = (value) => {
    if (!value) return "";
    try {
      return new URL(String(value), document.baseURI || location.href).href;
    } catch (_) {
      return "";
    }
  };

  const allowedHeader = (name) => {
    const normalized = String(name || "").toLowerCase();
    return ["accept", "accept-language", "authorization", "origin", "referer"].includes(normalized) ||
      normalized.startsWith("x-");
  };

  const normalizeHeaders = (value) => {
    const result = {};
    if (!value) return result;
    try {
      new Headers(value).forEach((headerValue, name) => {
        if (allowedHeader(name)) result[name] = String(headerValue);
      });
    } catch (_) {}
    return result;
  };

  const reportSubtitle = (value, meta) => {
    if (typeof bridge.reportSubtitle !== "function") return;
    const start = now();
    const url = absoluteUrl(value);
    if (!/^https?:/i.test(url)) return;
    const details = meta || {};
    bridge.reportSubtitle(JSON.stringify({
      url: url,
      pageUrl: String(location.href || ""),
      mime: String(details.mime || ""),
      label: String(details.label || details.language || ""),
      language: String(details.language || ""),
      default: Boolean(details.default),
      headers: normalizeHeaders(details.headers)
    }));
    if (IS_DEBUG) {
      const dur = now() - start;
      t.bridgeCallDurationMsSum += dur;
      if (dur > t.maxBridgeCallDurationMs) t.maxBridgeCallDurationMs = dur;
    }
  };

  const reportGenericCandidate = (value, meta, allowGlobalSession = true) => {
    if (capturePaused) return;
    const start = now();
    const url = absoluteUrl(value);
    if (!/^(https?:|blob:)/i.test(url)) return;
    const details = meta || {};
    let playbackSessionId = String(details.playbackSessionId || "");
    if (!playbackSessionId && allowGlobalSession) {
      playbackSessionId = String(currentPlaybackSessionId || "");
    }
    const mime = String(details.mime || "").split(";", 1)[0].trim().toLowerCase();
    const headers = normalizeHeaders(details.headers);
    if (/\.(?:vtt|srt)(?:$|[?#])/i.test(url) || mime.includes("vtt") || mime.includes("subrip")) {
      reportSubtitle(url, Object.assign({}, details, { mime: mime, headers: headers }));
      return;
    }
    const key = [
      url,
      mime,
      details.source || "",
      details.width || 0,
      details.height || 0,
      playbackSessionId,
      details.mediaContextId || "",
      details.platformMediaId || "",
      details.postId || "",
      details.requestGroupId || "",
      JSON.stringify(headers)
    ].join("|");
    
    if (IS_DEBUG) t.candidateTotalSeen++;

    if (seen.has(key)) {
      if (IS_DEBUG) {
        const dur = now() - start;
        t.reportDurationMsSum += dur;
        if (dur > t.maxReportDurationMs) t.maxReportDurationMs = dur;
      }
      return;
    }
    if (seen.size >= 2000) seen.clear();
    seen.add(key);
    
    if (IS_DEBUG) {
      t.candidateNewSeen++;
      if (details.source === "source" || details.source === "track") t.sourceElementReportCount++;
      else if (details.source === "video" || details.source === "audio") t.videoElementReportCount++;
    }

    const bridgeStart = now();
    bridge.reportCandidate(JSON.stringify({
      playbackSessionId: playbackSessionId,
      url: url,
      pageUrl: String(location.href || ""),
      mime: mime,
      source: String(details.source || ""),
      label: String(details.label || ""),
      width: Number(details.width || 0),
      height: Number(details.height || 0),
      status: Number(details.status || 0),
      headers: headers,
      mediaContextId: String(details.mediaContextId || ""),
      platformMediaId: String(details.platformMediaId || ""),
      domVideoId: String(details.domVideoId || ""),
      postId: String(details.postId || ""),
      permalink: String(details.permalink || ""),
      requestGroupId: String(details.requestGroupId || "")
    }));
    if (IS_DEBUG) {
      t.bridgeCandidateReportCount++;
      const durB = now() - bridgeStart;
      t.bridgeCallDurationMsSum += durB;
      if (durB > t.maxBridgeCallDurationMs) t.maxBridgeCallDurationMs = durB;
      
      const dur = now() - start;
      t.reportDurationMsSum += dur;
      if (dur > t.maxReportDurationMs) t.maxReportDurationMs = dur;
    }
  };

  const reportFacebookContextCandidate = (value, meta) => {
    const details = Object.assign({}, meta || {});
    const matched = details.mediaContextId
      ? fbContextMap.get(String(details.mediaContextId))
      : findFacebookContext(details);
    if (matched) {
      details.mediaContextId = matched.contextId;
      details.playbackSessionId = matched.video.__videoCepPlaybackSessionId || "";
      details.domVideoId = matched.video.__videoCepElementId || ensureElementId(matched.video);
      details.platformMediaId = details.platformMediaId || matched.platformMediaId || "";
      details.postId = details.postId || matched.postId || "";
      details.permalink = details.permalink || matched.permalink || "";
      matched.lastRequestGroupId = details.requestGroupId || matched.lastRequestGroupId || "";
      matched.video.__videoCepFbLastRequestGroupId = matched.lastRequestGroupId;
    }
    details.playbackSessionId = details.playbackSessionId || "";
    reportGenericCandidate(value, details, false);
  };

  const inspectPlayerConfig = (config, inheritedLabel, depth) => {
    if (config == null || depth > 6) return;
    if (typeof config === "string") {
      reportGenericCandidate(config, { source: "player-config", label: inheritedLabel || "" });
      return;
    }
    if (Array.isArray(config)) {
      config.forEach((item) => inspectPlayerConfig(item, inheritedLabel, depth + 1));
      return;
    }
    if (typeof config !== "object") return;

    const rawLabel = String(config.label || config.name || config.resolution || inheritedLabel || "");
    const labelHeight = rawLabel.match(/(?:^|[^0-9])(\d{3,4})p(?:[^0-9]|$)/i);
    const explicitHeight = /^\d{3,4}$/.test(String(config.height || ""))
      ? Number(config.height) : 0;
    const explicitWidth = /^\d{3,4}$/.test(String(config.width || ""))
      ? Number(config.width) : 0;
    const height = explicitHeight || (labelHeight ? Number(labelHeight[1]) : 0);
    const width = explicitWidth;
    const label = rawLabel || (height > 0 ? height + "p" : "");
    const rawType = String(config.type || config.mimeType || "").toLowerCase();
    const rawKind = String(config.kind || "").toLowerCase();
    const mime = rawType.includes("/") ? rawType :
      rawType === "hls" || rawType === "m3u8" ? "application/x-mpegurl" :
      rawType === "dash" || rawType === "mpd" ? "application/dash+xml" :
      rawType === "mp4" ? "video/mp4" : rawType;
    const candidateUrl = config.file || config.src ||
      (config.url && (mime || label || height > 0) ? config.url : "");
    if (candidateUrl) {
      if (rawKind === "captions" || rawKind === "subtitles" ||
          rawType === "vtt" || rawType === "srt" || /\.(?:vtt|srt)(?:$|[?#])/i.test(String(candidateUrl))) {
        reportSubtitle(candidateUrl, {
          source: "player-config",
          label: rawLabel,
          language: config.srclang || config.language || config.lang || "",
          default: config.default,
          mime: rawType
        });
      } else {
        reportGenericCandidate(candidateUrl, {
          source: "player-config",
          label: label,
          mime: mime,
          width: width,
          height: height
        });
      }
    }
    ["sources", "allSources", "levels", "playlist", "tracks", "textTracks"].forEach((key) => {
      if (config[key] != null) inspectPlayerConfig(config[key], label, depth + 1);
    });
  };

  const inspectPlayerInstance = (player) => {
    if (!player || (typeof player !== "object" && typeof player !== "function")) return;
    try {
      if (typeof player.getPlaylist === "function") {
        inspectPlayerConfig(player.getPlaylist(), "", 0);
      }
      if (typeof player.currentSources === "function") {
        inspectPlayerConfig(player.currentSources(), "", 0);
      }
    } catch (_) {}
  };

  const inspectKnownPlayers = () => {
    try {
      const factory = window.jwplayer;
      if (typeof factory === "function") {
        try {
          inspectPlayerInstance(factory());
        } catch (_) {}
      }
    } catch (_) {}

    try {
      if (window.videojs && typeof window.videojs.getPlayers === "function") {
        Object.values(window.videojs.getPlayers()).forEach(inspectPlayerInstance);
      }
    } catch (_) {}
  };

  const inspectRoot = (root) => {
    if (!root || typeof root.querySelectorAll !== "function") return;
    const start = now();
    if (IS_DEBUG) t.domScanCount++;

    const mediaNodes = [];
    if (root.matches && root.matches("video,audio")) mediaNodes.push(root);
    mediaNodes.push(...root.querySelectorAll("video,audio"));
    if (IS_DEBUG) t.domElementsInspected += mediaNodes.length;

    mediaNodes.forEach((media) => {
      if (mediaObserver && !media.__videoCepObserved) {
        media.__videoCepObserved = true;
      }
      const playbackSessionId = ensurePlaybackSession(media);
      const rect = media.getBoundingClientRect();
      if (IS_DEBUG && media.tagName.toLowerCase() === 'video') {
         if (rect.width > 0 && rect.height > 0) {
            if (rect.width < 100 || rect.height < 100) t.smallVideoCount++;
            if (rect.top < window.innerHeight && rect.bottom > 0) t.visibleVideoCount++;
            else t.hiddenVideoCount++;
         } else {
            t.hiddenVideoCount++;
         }
      }

      // Always report measured dimensions. CandidateStore owns the universal
      // threshold and can use late tiny-media evidence to invalidate an earlier
      // dimensionless network candidate for the same URL.
      const vw = media.videoWidth || 0;
      const vh = media.videoHeight || 0;
      
      const mediaContextId = media.__videoCepFbContextId || "";
      const platformMediaId = media.__videoCepFbPlatformMediaId || media.__videoCepFbPostId || "";
      const domVideoId = ensureElementId(media);
      const postId = media.__videoCepFbPostId || "";
      const permalink = media.__videoCepFbPermalink || "";

      reportGenericCandidate(media.currentSrc || media.src, {
        mime: media.getAttribute("type"),
        source: media.tagName.toLowerCase(),
        width: vw || Math.round(rect.width) || 0,
        height: vh || Math.round(rect.height) || 0,
        playbackSessionId: playbackSessionId,
        mediaContextId: mediaContextId,
        platformMediaId: platformMediaId,
        domVideoId: domVideoId,
        postId: postId,
        permalink: permalink,
        requestGroupId: media.__videoCepFbLastRequestGroupId || ""
      });
      media.querySelectorAll("source").forEach((source) => {
        if (IS_DEBUG) t.domElementsInspected++;
        reportGenericCandidate(source.src, {
          mime: source.type,
          source: "source",
          label: source.getAttribute("label"),
          playbackSessionId: playbackSessionId,
          mediaContextId: mediaContextId,
          platformMediaId: platformMediaId,
          domVideoId: domVideoId,
          postId: postId,
          permalink: permalink,
          requestGroupId: media.__videoCepFbLastRequestGroupId || ""
        });
      });
      media.querySelectorAll("track").forEach((track) => {
        if (IS_DEBUG) t.domElementsInspected++;
        const kind = String(track.kind || track.getAttribute("kind") || "").toLowerCase();
        if (kind === "captions" || kind === "subtitles") {
          reportSubtitle(track.src, {
            source: "track",
            label: track.label,
            language: track.srclang,
            default: track.default,
            mime: track.getAttribute("type") || "text/vtt"
          });
        }
      });
    });
    installFacebookDownloadButtons(mediaNodes.filter((media) =>
      media.tagName && media.tagName.toLowerCase() === "video"
    ));
    
    // Wildcard DOM scans are intentionally avoided.
    
    if (IS_DEBUG) {
      const dur = now() - start;
      t.domScanDurationMsSum += dur;
      if (dur > t.maxDomScanDurationMs) t.maxDomScanDurationMs = dur;
    }
  };

  const pendingScanRoots = new Set();
  let scanScheduled = false;
  const scheduleInspect = (root) => {
    if (capturePaused) return;
    if (!root || (typeof root.querySelectorAll !== "function" && !root.matches)) return;
    pendingScanRoots.add(root);
    if (scanScheduled) return;
    scanScheduled = true;
    const flush = () => {
      scanScheduled = false;
      const roots = Array.from(pendingScanRoots);
      pendingScanRoots.clear();
      roots.forEach(inspectRoot);
    };
    if (typeof window.requestAnimationFrame === "function") {
      window.requestAnimationFrame(flush);
    } else {
      window.setTimeout(flush, 16);
    }
  };

  const scheduleMutationScans = (mutations, fallbackRoot) => {
    let scheduled = false;
    mutations.forEach((mutation) => {
      if (mutation.type === "attributes") {
        const target = mutation.target;
        if (target.matches && target.matches("video,audio,source,track")) {
          scheduleInspect(target.closest && target.closest("video,audio") || target);
          scheduled = true;
        }
      } else if (mutation.type === "childList") {
        mutation.addedNodes.forEach((node) => {
          if (node.nodeType !== 1) return;
          if (node.matches && node.matches("video,audio,source,track")) {
            const target = node.matches("source,track") ? node.parentElement : node;
            scheduleInspect(target);
            scheduled = true;
          } else if (typeof node.querySelectorAll === "function") {
            const mediaNodes = node.querySelectorAll("video,audio,source,track");
            if (mediaNodes.length > 0) {
              scheduleInspect(node);
              scheduled = true;
            }
          }
        });
      }
    });
    if (!scheduled && fallbackRoot && fallbackRoot !== document) {
      scheduleInspect(fallbackRoot);
    }
  };

  let mediaObserver = null;
  const installObserver = () => {
    if (!document.documentElement) return;
    mediaObserver = new MutationObserver((mutations) => {
       if (capturePaused) return;
       const start = now();
       if (IS_DEBUG) {
          t.mutationCallbackCount++;
          t.mutationNodeCount += mutations.length;
       }
       scheduleMutationScans(mutations, null);
       sweepDisconnectedFacebookVideos();
       if (IS_DEBUG) {
          const dur = now() - start;
          t.mutationCallbackDurationMsSum += dur;
          if (dur > t.maxMutationCallbackDurationMs) t.maxMutationCallbackDurationMs = dur;
       }
    });
    if (IS_DEBUG) t.mutationObserverCount++;
    mediaObserver.observe(document.documentElement, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["src", "poster", "data-video-id"]
    });
    inspectRoot(document);
  };

  const getVisibility = (el) => {
    if (!el) return false;
    const rect = el.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0 && rect.top < window.innerHeight && rect.bottom > 0;
  };

  const ensureElementId = (el) => {
    if (!el.__videoCepElementId) {
      el.__videoCepElementId = "media-" + Math.random().toString(36).substring(2);
    }
    return el.__videoCepElementId;
  };

  const ensurePlaybackSession = (el) => {
    const source = absoluteUrl(el.currentSrc || el.src || "");
    if (!el.__videoCepPlaybackSessionId || el.__videoCepLastSource !== source) {
      el.__videoCepPlaybackSessionId =
        Math.random().toString(36).substring(2) + Date.now().toString(36);
      el.__videoCepLastSource = source;
    }
    if (isFacebookPage && el.tagName && el.tagName.toLowerCase() === "video") {
      updateFacebookContext(el);
    }
    return el.__videoCepPlaybackSessionId;
  };

  const isFacebookPage = /(^|\.)facebook\.com$/i.test(String(location.hostname || ""));
  const fbContextMap = new Map();
  const fbVideoResources = new WeakMap();
  const activeFacebookResources = new Set();
  let facebookPositionFrame = 0;

  const normalizePermalink = (value) => {
    try {
      const url = new URL(String(value || ""), location.href);
      const stable = new URL(url.origin + url.pathname.replace(/\/+$/, ""));
      ["v", "story_fbid", "fbid"].forEach((key) => {
        if (url.searchParams.has(key)) stable.searchParams.set(key, url.searchParams.get(key));
      });
      return stable.href;
    } catch (_) {
      return String(value || "").split("#", 1)[0];
    }
  };

  const findFacebookContext = (details) => {
    const requested = details || {};
    for (const context of fbContextMap.values()) {
      if (requested.mediaContextId && context.contextId === String(requested.mediaContextId)) return context;
      if (requested.platformMediaId && context.platformMediaId === String(requested.platformMediaId)) return context;
      if (requested.postId && context.postId === String(requested.postId)) return context;
      if (requested.permalink && normalizePermalink(context.permalink) === normalizePermalink(requested.permalink)) return context;
    }
    return null;
  };

  const updateFacebookContext = (video) => {
    const container = video.closest('article, [role="article"], [data-pagelet], [data-video-id]');
    let permalink = "";
    if (container) {
      const links = Array.from(container.querySelectorAll("a[href]"));
      const link = links.find((item) => {
        const href = item.getAttribute("href") || "";
        return /\/reel\//.test(href) || /\/videos\//.test(href) || /\/watch\/?\?v=/.test(href) || /story_fbid=/.test(href) || /fbid=/.test(href);
      });
      if (link) permalink = absoluteUrl(link.getAttribute("href"));
    }

    let postId = "";
    if (permalink) {
      const match = permalink.match(/(?:\/reel\/|\/videos\/(?:[^/]+\/)?|[?&]v=|story_fbid=|fbid=)(\d+)/);
      if (match) postId = match[1];
    }
    if (!postId && container) {
      postId = String(container.getAttribute("data-video-id") || "");
    }

    const containerFingerprint = container
      ? String(container.getAttribute("data-pagelet") || container.getAttribute("data-video-id") || container.id || "")
      : "";
    const fingerprint = [
      postId,
      normalizePermalink(permalink),
      video.poster || "",
      Number.isFinite(video.duration) ? video.duration : 0,
      containerFingerprint
    ].join("|");

    if (!video.__videoCepFbContextId || video.__videoCepFbFingerprint !== fingerprint) {
      const oldContextId = video.__videoCepFbContextId;
      if (oldContextId) fbContextMap.delete(oldContextId);
      video.__videoCepFbFingerprint = fingerprint;
      video.__videoCepFbContextId = "fb_ctx_" + Math.random().toString(36).substring(2) + Date.now().toString(36);
      video.__videoCepFbGeneration = (video.__videoCepFbGeneration || 0) + 1;
      // Facebook reuses <video> nodes. Never carry the previous post's
      // platform id or request group into the new virtual-DOM generation.
      video.__videoCepFbPlatformMediaId = postId || "";
      video.__videoCepFbLastRequestGroupId = "";
    }

    video.__videoCepFbPostId = postId;
    video.__videoCepFbPlatformMediaId = video.__videoCepFbPlatformMediaId || postId;
    video.__videoCepFbPermalink = permalink;
    video.__videoCepFbContainerFingerprint = containerFingerprint;
    video.__videoCepFbSourceFingerprint = String(video.currentSrc || video.src || "").substring(0, 160);

    const context = {
      contextId: video.__videoCepFbContextId,
      video,
      container,
      platformMediaId: video.__videoCepFbPlatformMediaId || postId,
      postId,
      permalink,
      containerFingerprint,
      sourceFingerprint: video.__videoCepFbSourceFingerprint,
      generation: video.__videoCepFbGeneration || 0,
      lastRequestGroupId: video.__videoCepFbLastRequestGroupId || "",
      lastSeenAt: Date.now()
    };
    fbContextMap.set(context.contextId, context);
    return context;
  };

  const updateFacebookButtonPosition = (resources) => {
    const video = resources.video;
    const button = resources.button;
    if (!video || !video.isConnected) {
      cleanupFacebookVideo(resources);
      return;
    }
    resources.lastSeenAt = Date.now();
    const latestContext = updateFacebookContext(video);
    resources.contextId = latestContext.contextId;
    const rect = video.getBoundingClientRect();
    const visible = rect.width >= 200 && rect.height >= 120 && rect.bottom > 0 && rect.top < window.innerHeight;
    button.style.display = visible ? "flex" : "none";
    if (visible) {
      button.style.left = Math.max(8, Math.min(window.innerWidth - 52, rect.right - 54)) + "px";
      button.style.top = Math.max(8, Math.min(window.innerHeight - 52, rect.top + 10)) + "px";
    }
  };

  const scheduleFacebookButtonPositions = () => {
    if (facebookPositionFrame) return;
    const run = () => {
      facebookPositionFrame = 0;
      for (const resources of activeFacebookResources) updateFacebookButtonPosition(resources);
    };
    facebookPositionFrame = typeof requestAnimationFrame === "function"
      ? requestAnimationFrame(run)
      : setTimeout(run, 16);
  };

  const cleanupFacebookVideo = (resources) => {
    if (!resources || resources.cleaned) return;
    resources.cleaned = true;
    try { resources.intersectionObserver && resources.intersectionObserver.disconnect(); } catch (_) {}
    try { resources.resizeObserver && resources.resizeObserver.disconnect(); } catch (_) {}
    try { resources.video.removeEventListener("play", resources.onActivity); } catch (_) {}
    try { resources.video.removeEventListener("playing", resources.onActivity); } catch (_) {}
    try { resources.video.removeEventListener("loadedmetadata", resources.onActivity); } catch (_) {}
    try { resources.button.removeEventListener("click", resources.onClick, true); } catch (_) {}
    try { resources.button.remove(); } catch (_) {}
    if (resources.contextId) fbContextMap.delete(resources.contextId);
    activeFacebookResources.delete(resources);
  };

  const sweepDisconnectedFacebookVideos = () => {
    for (const resources of Array.from(activeFacebookResources)) {
      if (!resources.video.isConnected) cleanupFacebookVideo(resources);
    }
  };

  const installFacebookDownloadButtons = (videos) => {
    if (!isFacebookPage || typeof bridge.requestDownloadForFacebookVideo !== "function") return;
    videos.forEach((video) => {
      const existing = fbVideoResources.get(video);
      if (existing && !existing.cleaned) {
        updateFacebookButtonPosition(existing);
        return;
      }
      const context = updateFacebookContext(video);
      const button = document.createElement("button");
      button.type = "button";
      button.textContent = "\u2193";
      button.setAttribute("aria-label", "Videoyu indir");
      button.style.cssText =
        "position:fixed;display:none;align-items:center;justify-content:center;" +
        "width:44px;height:44px;border:0;border-radius:14px;" +
        "background:#1877f2;color:#fff;font-size:27px;font-weight:700;" +
        "box-shadow:0 3px 12px rgba(0,0,0,.32);z-index:2147483646;" +
        "cursor:pointer;padding:0;line-height:1";

      const resources = {
        video,
        button,
        contextId: context.contextId,
        intersectionObserver: null,
        resizeObserver: null,
        onClick: null,
        onActivity: null,
        lastSeenAt: Date.now(),
        cleaned: false
      };
      resources.onClick = (event) => {
        event.preventDefault();
        event.stopPropagation();
        const latest = updateFacebookContext(video);
        resources.contextId = latest.contextId;
        const playbackSessionId = ensurePlaybackSession(video);
        currentPlaybackSessionId = playbackSessionId;
        bridge.requestDownloadForFacebookVideo(JSON.stringify({
          contextId: latest.contextId,
          playbackSessionId,
          domVideoId: ensureElementId(video),
          platformMediaId: latest.platformMediaId || "",
          postId: latest.postId || "",
          permalink: latest.permalink || "",
          sourceFingerprint: latest.sourceFingerprint || "",
          containerFingerprint: latest.containerFingerprint || "",
          requestGroupId: latest.lastRequestGroupId || "",
          elementGeneration: latest.generation || 0,
          pageUrl: String(location.href || ""),
          clickedAt: Date.now()
        }));
      };
      resources.onActivity = () => updateFacebookButtonPosition(resources);
      button.addEventListener("click", resources.onClick, true);
      document.body.appendChild(button);
      video.__videoCepDownloadButton = button;

      if (window.IntersectionObserver) {
        resources.intersectionObserver = new IntersectionObserver(resources.onActivity);
        resources.intersectionObserver.observe(video);
      }
      if (window.ResizeObserver) {
        resources.resizeObserver = new ResizeObserver(resources.onActivity);
        resources.resizeObserver.observe(video);
      }
      video.addEventListener("play", resources.onActivity);
      video.addEventListener("playing", resources.onActivity);
      video.addEventListener("loadedmetadata", resources.onActivity);
      fbVideoResources.set(video, resources);
      activeFacebookResources.add(resources);
      updateFacebookButtonPosition(resources);
    });
  };

  if (FACEBOOK_CONTEXT_ENABLED && isFacebookPage) {
    window.addEventListener("scroll", scheduleFacebookButtonPositions, { passive: true });
    window.addEventListener("resize", scheduleFacebookButtonPositions, { passive: true });
  }


  const logSession = (e, eventName) => {
    const el = e.target;
    if (el && el.tagName && el.tagName.toLowerCase() === 'video') {
      const playbackSessionId = ensurePlaybackSession(el);
      const rect = el.getBoundingClientRect();
      const sessionData = {
        playbackSessionId: playbackSessionId,
        videoId: ensureElementId(el),
        visible: getVisibility(el),
        rect: { top: rect.top, bottom: rect.bottom, width: rect.width, height: rect.height },
        event: eventName,
        time: Date.now()
      };
      if (IS_DEBUG) t.activeSessionEventCount++;
      if (typeof bridge.reportLog === "function") {
        currentPlaybackSessionId = playbackSessionId;
        bridge.reportLog("ACTIVE_VIDEO_SESSION", JSON.stringify(sessionData));
      }
    }
  };

  document.addEventListener("play", (e) => {
    logSession(e, "play");
    inspectRoot(e.target);
  }, true);
  document.addEventListener("playing", (e) => {
    logSession(e, "playing");
  }, true);
  document.addEventListener("loadedmetadata", (e) => {
    logSession(e, "loadedmetadata");
    inspectRoot(e.target);
  }, true);
  document.addEventListener("loadstart", (e) => {
    logSession(e, "loadstart");
  }, true);

  if (FACEBOOK_CONTEXT_ENABLED && isFacebookPage) {
    const MAX_FACEBOOK_RESPONSE_CHARS = 4000000;
    const MAX_FACEBOOK_RESPONSE_BYTES = 4000000;
    const MAX_GRAPHQL_DEPTH = 20;
    const MAX_GRAPHQL_NODES = 20000;
    const MAX_INLINE_DASH_CHARS = 2000000;
    let requestSequence = 0;

    const generateRequestGroupId = () =>
      "fb_req_" + Date.now().toString(36) + "_" + (++requestSequence).toString(36);

    const isFacebookGraphqlUrl = (url) => {
      const value = String(url || "").toLowerCase();
      return value.includes("/api/graphql") || value.includes("/graphql") || value.includes("graphql");
    };


    const extractFacebookRequestContext = (body) => {
      const text = typeof body === "string" ? body : "";
      if (!text || text.length > 1000000) {
        return { platformMediaId: "", postId: "", permalink: "" };
      }
      const decoded = (() => {
        try { return decodeURIComponent(text.replace(/\+/g, "%20")); }
        catch (_) { return text; }
      })();
      // Generic GraphQL "id" fields may identify a user, page, ad or
      // feedback object. Only explicit media/post keys are safe enough to
      // associate with a per-video context.
      const idPatterns = [
        /(?:video_id|videoID|videoId|target_id|targetID|story_fbid|post_id)["'=:\s%]+(\d{5,})/i
      ];
      let platformMediaId = "";
      for (const pattern of idPatterns) {
        const match = decoded.match(pattern);
        if (match) { platformMediaId = match[1]; break; }
      }
      const postIdMatch = decoded.match(/(?:story_fbid|post_id)["'=:\s%]+(\d{5,})/i);
      return {
        platformMediaId,
        postId: postIdMatch ? postIdMatch[1] : platformMediaId,
        permalink: ""
      };
    };

    const decodeInlineDashManifest = (value) => {
      if (typeof value !== "string") return "";
      const trimmed = value.trim();
      if (trimmed.startsWith("<")) return trimmed;
      if (trimmed.includes("&lt;MPD")) {
        const textarea = document.createElement("textarea");
        textarea.innerHTML = trimmed;
        return String(textarea.value || "").trim();
      }
      return trimmed;
    };

    const shouldInspectFacebookResponse = (url, response) => {
      if (!isFacebookGraphqlUrl(url)) return false;
      const contentType = response && response.headers && response.headers.get
        ? String(response.headers.get("content-type") || "").toLowerCase()
        : "";
      if (contentType && !contentType.includes("json") && !contentType.includes("text")) return false;
      const length = Number(response && response.headers && response.headers.get
        ? response.headers.get("content-length") || 0
        : 0);
      return !length || length <= MAX_FACEBOOK_RESPONSE_BYTES;
    };

    const reportFacebookDashManifest = (manifest, details) => {
      const decodedManifest = decodeInlineDashManifest(manifest);
      if (
        !decodedManifest.includes("<MPD") ||
        decodedManifest.length > MAX_INLINE_DASH_CHARS ||
        typeof bridge.reportFacebookDashManifest !== "function"
      ) return;
      bridge.reportFacebookDashManifest(JSON.stringify({
        manifest: decodedManifest,
        mediaContextId: String(details.mediaContextId || ""),
        platformMediaId: String(details.platformMediaId || ""),
        postId: String(details.postId || ""),
        permalink: String(details.permalink || ""),
        requestGroupId: String(details.requestGroupId || ""),
        pageUrl: String(location.href || ""),
        reportedAt: Date.now()
      }));
    };

    const extractMediaFromObj = (obj, requestContext, depth, counter) => {
      if (!obj || typeof obj !== "object" || depth > MAX_GRAPHQL_DEPTH || counter.value++ > MAX_GRAPHQL_NODES) return;
      if (Array.isArray(obj)) {
        obj.forEach((item) => extractMediaFromObj(item, requestContext, depth + 1, counter));
        return;
      }

      if (obj.playable_url || obj.playable_url_quality_hd || obj.browser_native_hd_url || obj.browser_native_sd_url || obj.dash_manifest) {
        const platformMediaId = String(obj.video_id || obj.id || requestContext.platformMediaId || "");
        const postId = String(obj.story_fbid || obj.post_id || platformMediaId || requestContext.postId || "");
        const permalink = String(obj.permalink_url || obj.permalink || requestContext.permalink || "");
        const matched = findFacebookContext({ platformMediaId, postId, permalink });
        if (matched) {
          matched.platformMediaId = platformMediaId || matched.platformMediaId;
          matched.postId = postId || matched.postId;
          matched.permalink = permalink || matched.permalink;
          matched.lastRequestGroupId = requestContext.requestGroupId;
          matched.video.__videoCepFbPlatformMediaId = matched.platformMediaId;
          matched.video.__videoCepFbPostId = matched.postId;
          matched.video.__videoCepFbPermalink = matched.permalink;
          matched.video.__videoCepFbLastRequestGroupId = requestContext.requestGroupId;
        }
        const details = {
          mediaContextId: matched ? matched.contextId : "",
          platformMediaId,
          postId,
          permalink,
          requestGroupId: requestContext.requestGroupId
        };
        const hd = obj.playable_url_quality_hd || obj.browser_native_hd_url;
        const sd = obj.playable_url || obj.browser_native_sd_url;
        if (hd) reportFacebookContextCandidate(hd, Object.assign({ mime: "video/mp4", source: "facebook-graphql-hd" }, details));
        if (sd) reportFacebookContextCandidate(sd, Object.assign({ mime: "video/mp4", source: "facebook-graphql-sd" }, details));
        if (typeof obj.dash_manifest === "string") {
          if (obj.dash_manifest.trim().startsWith("<")) {
            reportFacebookDashManifest(obj.dash_manifest, details);
          } else {
            reportFacebookContextCandidate(obj.dash_manifest, Object.assign({ mime: "application/dash+xml", source: "facebook-graphql-dash" }, details));
          }
        }
      }

      Object.values(obj).forEach((child) =>
        extractMediaFromObj(child, requestContext, depth + 1, counter));
    };

    const parseGraphqlResponse = (text, requestGroupId, requestUrl, requestMetadata) => {
      try {
        if (!text || typeof text !== "string" || text.length > MAX_FACEBOOK_RESPONSE_CHARS) return;
        if (!text.includes("playable_url") && !text.includes("browser_native") && !text.includes("dash_manifest")) return;
        const metadata = requestMetadata || {};
        const requestContext = {
          requestGroupId,
          requestUrl,
          platformMediaId: String(metadata.platformMediaId || ""),
          postId: String(metadata.postId || ""),
          permalink: String(metadata.permalink || "")
        };
        const lines = text.split("\n");
        for (const line of lines) {
          const cleanLine = line.replace(/^for\s*\(\s*;\s*;\s*\)\s*;\s*/, "").trim();
          if (!cleanLine.startsWith("{") && !cleanLine.startsWith("[")) continue;
          try {
            extractMediaFromObj(JSON.parse(cleanLine), requestContext, 0, { value: 0 });
          } catch (_) {}
        }
      } catch (_) {}
    };

    const originalFetch = window.fetch;
    if (CAPTURE_FETCH_XHR_ENABLED && typeof originalFetch === "function") {
      window.fetch = async function(input, init) {
        if (capturePaused) return originalFetch.apply(this, arguments);
        const requestUrl = typeof input === "string"
          ? input
          : String((input && input.url) || "");
        const requestGroupId = generateRequestGroupId();
        const requestMetadata = extractFacebookRequestContext(
          init && typeof init.body === "string" ? init.body : ""
        );
        const response = await originalFetch.apply(this, arguments);
        if (!shouldInspectFacebookResponse(requestUrl, response)) return response;
        try {
          const clone = response.clone();
          clone.text().then((text) => {
            if (text.length <= MAX_FACEBOOK_RESPONSE_CHARS) {
              parseGraphqlResponse(text, requestGroupId, requestUrl, requestMetadata);
            }
          }).catch(() => {});
        } catch (_) {}
        return response;
      };
    }

    const originalOpen = XMLHttpRequest.prototype.open;
    const originalSend = XMLHttpRequest.prototype.send;
    if (CAPTURE_FETCH_XHR_ENABLED) XMLHttpRequest.prototype.open = function(method, url) {
      this.__videoCepUrl = String(url || "");
      return originalOpen.apply(this, arguments);
    };
    if (CAPTURE_FETCH_XHR_ENABLED) XMLHttpRequest.prototype.send = function(body) {
      if (capturePaused) return originalSend.apply(this, arguments);
      const requestUrl = String(this.__videoCepUrl || "");
      if (!isFacebookGraphqlUrl(requestUrl)) return originalSend.apply(this, arguments);
      const requestGroupId = generateRequestGroupId();
      const requestMetadata = extractFacebookRequestContext(
        typeof body === "string" ? body : ""
      );
      this.addEventListener("load", function onLoad() {
        try {
          const contentType = String(this.getResponseHeader("content-type") || "").toLowerCase();
          if (
            (this.responseType === "" || this.responseType === "text") &&
            (!contentType || contentType.includes("json") || contentType.includes("text")) &&
            String(this.responseText || "").length <= MAX_FACEBOOK_RESPONSE_CHARS
          ) {
            parseGraphqlResponse(
              String(this.responseText || ""),
              requestGroupId,
              requestUrl,
              requestMetadata
            );
          }
        } catch (_) {}
      }, { once: true });
      return originalSend.apply(this, arguments);
    };

    window.__videoCepCaptureFacebookContext = function(contextId) {
      const context = fbContextMap.get(String(contextId || ""));
      if (!context || !context.video || !context.video.isConnected) return false;
      const video = context.video;
      updateFacebookContext(video);
      inspectRoot(video);
      const src = absoluteUrl(video.currentSrc || video.src || "");
      if (src && !src.startsWith("blob:")) {
        reportFacebookContextCandidate(src, {
          mime: video.getAttribute("type") || "video/mp4",
          source: "facebook-targeted-capture",
          mediaContextId: context.contextId,
          platformMediaId: context.platformMediaId,
          postId: context.postId,
          permalink: context.permalink,
          requestGroupId: context.lastRequestGroupId || ""
        });
      }
      return true;
    };
  }

  
  // removed general 1.5s player scan for performance
  if (CAPTURE_DOM_ENABLED) {
    inspectKnownPlayers();
    if (document.documentElement) {
      installObserver();
    } else {
      document.addEventListener("DOMContentLoaded", installObserver, { once: true });
    }
  }
  
  window.addEventListener("pagehide", () => {
    for (const resources of Array.from(activeFacebookResources)) {
      cleanupFacebookVideo(resources);
    }
    if (mediaObserver) mediaObserver.disconnect();
  }, { once: true });

  // Telemetry loop
  if (IS_DEBUG && typeof bridge.reportTelemetry === "function") {
     window.setInterval(() => {
        t.candidateDuplicateRate = t.candidateTotalSeen > 0 ? ((t.candidateTotalSeen - t.candidateNewSeen) / t.candidateTotalSeen) : 0;
        t.averageReportDurationMs = t.candidateTotalSeen > 0 ? (t.reportDurationMsSum / t.candidateTotalSeen) : 0;
        t.averageBridgeCallDurationMs = t.bridgeCandidateReportCount > 0 ? (t.bridgeCallDurationMsSum / t.bridgeCandidateReportCount) : 0;
        t.averageDomScanDurationMs = t.domScanCount > 0 ? (t.domScanDurationMsSum / t.domScanCount) : 0;
        t.averageMutationCallbackDurationMs = t.mutationCallbackCount > 0 ? (t.mutationCallbackDurationMsSum / t.mutationCallbackCount) : 0;
        try {
          t.currentPageUrl = window.location.origin + window.location.pathname;
        } catch (_) {
          t.currentPageUrl = "";
        }
        t.documentReadyState = document.readyState;
        
        t.bridgeSummaryReportCount++;
        bridge.reportTelemetry(JSON.stringify(t));
        
        // Reset sums for next window? The instruction says 5 saniyede bir özet gönder. 
        // No explicit instruction to clear, cumulative is fine.
     }, t.windowMs);
  }
})();
