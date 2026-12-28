/* Wy Store — the guided deck: a star field for the arrival, scene navigation, no page scroll. */

(function () {
  "use strict";

  var root = document.documentElement;
  var reduced = window.matchMedia("(prefers-reduced-motion: reduce)");
  var mobileMq = window.matchMedia("(max-width: 900px), (max-height: 520px) and (orientation: landscape)");
  var isMobile = mobileMq.matches;

  /* ---------------------------------------------------------------- stars */

  var canvas = document.getElementById("warp");
  /* Nothing is drawn behind the field, so the context is opaque: the frame is
     painted over, not cleared and blended. */
  var ctx = canvas && canvas.getContext ? canvas.getContext("2d", { alpha: false }) : null;
  var INK = getComputedStyle(root).getPropertyValue("--ink").trim() || "#15161a";
  var stars = [];
  var W = 0;
  var H = 0;
  var dpr = 1;
  var speed = 0;
  var target = 0;
  /* Streak length follows the speed with a lag of its own, so while the field
     brakes the stars are still drawn long: the stretch outlives the motion. */
  var stretch = 0;
  var DRIFT = 0.22;
  /* Ripples: a ring that spreads from a point and pushes stars outward as it
     passes, the way a drop moves the surface of water. Each is {x, y, t0} in
     canvas pixels and milliseconds. */
  var ripples = [];
  /* Rings drawn around the button itself: {x, y, w, h, t0} in canvas pixels,
     two per press, staggered. Drawn on the canvas so nothing can clip them. */
  var rings = [];
  var RING_LIFE = 1300;
  var RING_GAP = 220;
  var RIPPLE_SPEED = 0.85;
  var RIPPLE_WIDTH = 130;
  var RIPPLE_PUSH = 34;
  var RIPPLE_LIFE = 2300;

  var TIERS = 16;
  var tiers = [];
  for (var t = 0; t < TIERS; t++) tiers.push([]);

  function seedStar(anywhere) {
    var z = Math.random() * 0.85 + 0.15;
    return {
      x: Math.random() * W,
      y: anywhere ? Math.random() * H : H + Math.random() * H * 0.3,
      z: z,
      tier: Math.min(TIERS - 1, Math.floor(((z - 0.15) / 0.85) * TIERS))
    };
  }

  var lastW = 0;
  var lastH = 0;

  function sizeCanvas(reseed) {
    /* Cap backing-store DPR at 1.5x to halve pixel fill cost on high-DPI phones. */
    dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    lastW = window.innerWidth;
    lastH = window.innerHeight;
    W = canvas.width = Math.floor(lastW * dpr);
    H = canvas.height = Math.floor(lastH * dpr);
    canvas.style.width = lastW + "px";
    canvas.style.height = lastH + "px";
    ctx.lineCap = "round";
    ctx.fillStyle = INK;
    ctx.fillRect(0, 0, W, H);
    if (!reseed) return;
    var count = Math.round(Math.min(260, Math.max(90, (lastW * lastH) / 5200)));
    stars = [];
    for (var i = 0; i < count; i++) stars.push(seedStar(true));
  }

  function paint(now) {
    ctx.fillStyle = INK;
    ctx.fillRect(0, 0, W, H);
    if (ripples.length) paintStars(now);
    else paintTiers();
    for (var q = 0; q < rings.length; q++) paintRing(rings[q], now);
  }

  function paintTiers() {
    for (var t = 0; t < TIERS; t++) tiers[t].length = 0;
    for (var i = 0; i < stars.length; i++) {
      var s = stars[i];
      tiers[s.tier].push(s);
    }
    for (var k = 0; k < TIERS; k++) {
      var bucket = tiers[k];
      if (!bucket.length) continue;
      var z = 0.15 + ((k + 0.5) / TIERS) * 0.85;
      ctx.strokeStyle = "rgba(242,239,233," + Math.min(1, 0.1 + z * 0.5) + ")";
      ctx.lineWidth = (0.6 + z * 0.9) * dpr;
      ctx.beginPath();
      for (var j = 0; j < bucket.length; j++) {
        var b = bucket[j];
        ctx.moveTo(b.x, b.y);
        ctx.lineTo(b.x, b.y + (1.2 + stretch * b.z * 9) * dpr);
      }
      ctx.stroke();
    }
  }

  function paintStars(now) {
    for (var i = 0; i < stars.length; i++) {
      var s = stars[i];
      var len = (1.2 + stretch * s.z * 9) * dpr;
      var alpha = 0.1 + s.z * 0.5;
      var x = s.x;
      var y = s.y;

      for (var r = 0; r < ripples.length; r++) {
        var rp = ripples[r];
        var age = now - rp.t0;
        var dx = x - rp.x;
        var dy = y - rp.y;
        var d = Math.sqrt(dx * dx + dy * dy) || 1;
        var front = age * RIPPLE_SPEED * dpr;
        var k = (d - front) / (RIPPLE_WIDTH * dpr);
        if (k > 2 || k < -2) continue;
        var rise = Math.min(1, age / 220);
        var g = Math.exp(-k * k * 1.6) * rise * Math.pow(1 - age / RIPPLE_LIFE, 1.4);
        var push = g * RIPPLE_PUSH * dpr * (0.5 + s.z);
        x += (dx / d) * push;
        y += (dy / d) * push;
        alpha += g * 0.45;
      }

      ctx.strokeStyle = "rgba(242,239,233," + Math.min(1, alpha) + ")";
      ctx.lineWidth = (0.6 + s.z * 0.9) * dpr;
      ctx.beginPath();
      ctx.moveTo(x, y);
      ctx.lineTo(x, y + len);
      ctx.stroke();
    }
  }

  function easeOut(t) {
    return 1 - Math.pow(1 - t, 3);
  }

  function paintRing(rg, now) {
    for (var n = 0; n < 2; n++) {
      var p = (now - rg.t0 - n * RING_GAP) / RING_LIFE;
      if (p <= 0 || p >= 1) continue;
      var e = easeOut(p);
      var a = Math.min(1, p / 0.12) * (1 - p) * 0.75;
      var w = rg.w + rg.w * 0.7 * e;
      var h = rg.h + rg.h * 1.3 * e;
      var x = rg.x - w / 2;
      var y = rg.y - h / 2;
      ctx.strokeStyle = "rgba(227,150,122," + a + ")";
      ctx.lineWidth = 1 * dpr;
      ctx.beginPath();
      if (ctx.roundRect) ctx.roundRect(x, y, w, h, h / 2);
      else ctx.rect(x, y, w, h);
      ctx.stroke();
    }
  }

  /* Integrated against real time, paused completely when the tab is hidden. */
  var last = 0;
  var IDLE_FRAME = 1000 / 30;
  var lastPaint = 0;
  var rafId = 0;
  var loopActive = false;

  function stopLoop() {
    if (rafId) {
      window.cancelAnimationFrame(rafId);
      rafId = 0;
    }
    loopActive = false;
    last = 0;
  }

  function startLoop() {
    if (!ctx || reduced.matches || document.hidden || loopActive) return;
    loopActive = true;
    last = 0;
    rafId = window.requestAnimationFrame(step);
  }

  function step(now) {
    rafId = 0;
    if (document.hidden || reduced.matches) {
      stopLoop();
      return;
    }
    var dt = last ? Math.min(96, now - last) / 16.67 : 1;
    last = now;
    speed += (target - speed) * (1 - Math.pow(1 - 0.05, dt));
    stretch += (speed - stretch) * (1 - Math.pow(1 - 0.018, dt));
    var move = speed * dpr * dt;
    for (var i = 0; i < stars.length; i++) {
      var s = stars[i];
      s.y -= move * s.z * 3.2;
      if (s.y < -120) {
        stars[i] = seedStar(false);
        stars[i].y = H + Math.random() * 60;
      }
    }
    for (var r = ripples.length - 1; r >= 0; r--) {
      if (now - ripples[r].t0 > RIPPLE_LIFE) ripples.splice(r, 1);
    }
    for (var q = rings.length - 1; q >= 0; q--) {
      if (now - rings[q].t0 > RING_LIFE + RING_GAP) rings.splice(q, 1);
    }
    var busy = speed > 1 || stretch > 1 || ripples.length || rings.length;
    if (busy || now - lastPaint >= IDLE_FRAME - 4) {
      paint(now);
      lastPaint = now;
    }
    if (loopActive) rafId = window.requestAnimationFrame(step);
  }

  function burst(v) {
    speed = Math.max(speed, v);
  }

  function ripple(box) {
    var now = performance.now();
    var cx = (box.left + box.width / 2) * dpr;
    var cy = (box.top + box.height / 2) * dpr;
    ripples.push({ x: cx, y: cy, t0: now });
    rings.push({ x: cx, y: cy, w: box.width * dpr, h: box.height * dpr, t0: now });
  }

  if (ctx) {
    sizeCanvas(true);
    if (!W || !H) {
      window.requestAnimationFrame(function again() {
        if (!window.innerWidth || !window.innerHeight) return window.requestAnimationFrame(again);
        sizeCanvas(true);
        if (reduced.matches) paint(performance.now());
      });
    }
    var resizeTimer;
    window.addEventListener("resize", function () {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(function () {
        var widthChanged = window.innerWidth !== lastW;
        var bigHeightChanged = Math.abs(window.innerHeight - lastH) > 120;
        if (isMobile && !widthChanged && !bigHeightChanged) return;
        sizeCanvas(widthChanged || bigHeightChanged);
        if (reduced.matches || document.hidden) paint(performance.now());
      }, 180);
    });

    document.addEventListener("visibilitychange", function () {
      if (document.hidden) {
        stopLoop();
      } else if (!reduced.matches) {
        startLoop();
      }
    });

    var onMotionChange = function () {
      if (reduced.matches) {
        stopLoop();
        speed = 0;
        target = 0;
        stretch = 0;
        ripples.length = 0;
        rings.length = 0;
        paint(performance.now());
      } else {
        target = DRIFT;
        startLoop();
      }
    };
    if (reduced.addEventListener) reduced.addEventListener("change", onMotionChange);
    else if (reduced.addListener) reduced.addListener(onMotionChange);

    if (reduced.matches) {
      speed = 0;
      target = 0;
      stretch = 0;
      paint(performance.now());
    } else {
      speed = 38;
      target = 38;
      stretch = 4;
      startLoop();
      setTimeout(function () {
        target = DRIFT;
      }, 560);
    }
  }

  /* -------------------------------------------------------------- scenes */

  var deck = document.getElementById("deck");
  if (!deck) return;

  var scenes = Array.prototype.slice.call(deck.querySelectorAll(".scene"));
  var stagepane = document.querySelector(".stagepane");
  var screens = Array.prototype.slice.call(document.querySelectorAll(".scr"));
  var index = 0;
  var locked = false;

  /* ----------------------------------------------------------- deck nav */

  var NAV_LABELS = {
    ru: "Разделы",
    en: "Slides",
    uk: "Розділи",
    be: "Раздзелы",
    kk: "Бөлімдер",
    uz: "Boʻlimlar",
    lv: "Sadaļas",
    zh: "章节"
  };

  function deckNavLabel() {
    var lang = (root.getAttribute("lang") || "en").toLowerCase().split("-")[0];
    return NAV_LABELS[lang] || NAV_LABELS.en;
  }

  function sceneLabel(scene, i) {
    var explicit = scene.getAttribute("data-label");
    if (explicit) return explicit;
    var heading = scene.querySelector("h2, h1");
    if (heading && heading.textContent) return heading.textContent.trim();
    return String(i + 1);
  }

  var deckNav = document.createElement("nav");
  deckNav.className = "deck-nav";
  deckNav.setAttribute("aria-label", deckNavLabel());

  var dots = [];
  for (var d = 0; d < scenes.length; d++) {
    (function (slideIndex) {
      var label = sceneLabel(scenes[slideIndex], slideIndex);
      var btn = document.createElement("button");
      btn.type = "button";
      btn.className = "deck-dot";
      btn.setAttribute("data-label", label);
      btn.setAttribute("aria-label", label + " (" + (slideIndex + 1) + "/" + scenes.length + ")");

      var pip = document.createElement("span");
      pip.className = "deck-dot-pip";
      pip.setAttribute("aria-hidden", "true");
      btn.appendChild(pip);

      btn.addEventListener("click", function () {
        show(slideIndex);
      });

      deckNav.appendChild(btn);
      dots.push(btn);
    })(d);
  }

  deckNav.addEventListener("keydown", function (e) {
    var current = dots.indexOf(document.activeElement);
    if (current < 0) return;
    var nextFocus = -1;
    if (e.key === "ArrowDown" || e.key === "ArrowRight") {
      nextFocus = (current + 1) % dots.length;
    } else if (e.key === "ArrowUp" || e.key === "ArrowLeft") {
      nextFocus = (current - 1 + dots.length) % dots.length;
    } else if (e.key === "Home") {
      nextFocus = 0;
    } else if (e.key === "End") {
      nextFocus = dots.length - 1;
    }
    if (nextFocus > -1) {
      e.preventDefault();
      e.stopPropagation();
      dots[nextFocus].focus();
    }
  });

  if (deck.parentNode) deck.parentNode.insertBefore(deckNav, deck.nextSibling);

  function syncDeckNav() {
    for (var i = 0; i < dots.length; i++) {
      var active = i === index;
      dots[i].classList.toggle("is-on", active);
      if (active) dots[i].setAttribute("aria-current", "step");
      else dots[i].removeAttribute("aria-current");
    }
  }

  /* ------------------------------------------------------------- pictures */

  function fetchImage(img, then) {
    var src = img.getAttribute("data-src");
    if (!src) return false;
    img.removeAttribute("data-src");
    if (then) {
      img.addEventListener("load", then, { once: true });
      img.addEventListener("error", then, { once: true });
    }
    img.src = src;
    return true;
  }

  function pump() {
    var waiting = document.querySelector("img[data-src]");
    if (waiting) fetchImage(waiting, pump);
  }

  function fetchNow(el) {
    if (!el) return;
    var waiting = el.querySelectorAll ? el.querySelectorAll("img[data-src]") : [];
    for (var i = 0; i < waiting.length; i++) fetchImage(waiting[i]);
  }

  function showScreen(k) {
    var img = screens[k];
    fetchImage(img);
    if (img.complete && img.naturalWidth) {
      for (var i = 0; i < screens.length; i++) screens[i].classList.toggle("is-on", i === k);
      return;
    }
    var at = index;
    var swap = function () {
      if (index !== at) return;
      for (var i = 0; i < screens.length; i++) screens[i].classList.toggle("is-on", i === k);
    };
    img.addEventListener("load", swap, { once: true });
    img.addEventListener("error", swap, { once: true });
  }

  function screenFor(i) {
    var name = scenes[i].getAttribute("data-screen");
    if (!name) return -1;
    for (var k = 0; k < screens.length; k++) {
      if (screens[k].getAttribute("data-name") === name) return k;
    }
    return -1;
  }

  function show(nextIndex, silent) {
    nextIndex = Math.max(0, Math.min(scenes.length - 1, nextIndex));
    if (nextIndex === index && silent !== "force") return;

    if (silent !== "force") root.classList.add("has-navigated");

    index = nextIndex;
    for (var i = 0; i < scenes.length; i++) {
      var active = i === index;
      scenes[i].classList.toggle("is-on", active);
      scenes[i].setAttribute("aria-hidden", active ? "false" : "true");
      scenes[i].inert = !active;
    }
    scenes[index].scrollTop = 0;

    var s = screenFor(index);
    if (s > -1) showScreen(s);
    fetchNow(scenes[index]);

    root.setAttribute("data-scene", scenes[index].id);
    syncDeckNav();

    /* Move focus into the newly revealed scene so screen readers follow navigation. */
    if (!silent && scenes[index].focus) scenes[index].focus({ preventScroll: true });

    if (!reduced.matches && silent !== "force") burst(index === scenes.length - 1 ? 14 : 7);
    if (!silent && history.replaceState) history.replaceState(null, "", "#" + scenes[index].id);

    locked = true;
    setTimeout(function () {
      locked = false;
    }, 420);
  }

  /* A scene tall enough to scroll keeps the gesture until it reaches its edge. */
  function absorbs(down) {
    var s = scenes[index];
    if (s.scrollHeight <= s.clientHeight + 1) return false;
    if (down) return s.scrollTop + s.clientHeight < s.scrollHeight - 1;
    return s.scrollTop > 1;
  }

  function next() {
    show(index + 1);
  }

  function prev() {
    show(index - 1);
  }

  function scrollToScene(el, instant) {
    if (!el || !el.scrollIntoView) return;
    el.scrollIntoView({
      behavior: instant || reduced.matches ? "auto" : "smooth",
      block: "start"
    });
  }

  function syncMode(initial) {
    isMobile = mobileMq.matches;
    root.classList.toggle("is-mobile", isMobile);
    if (stagepane) {
      if (isMobile) stagepane.removeAttribute("aria-hidden");
      else stagepane.setAttribute("aria-hidden", "true");
    }
    if (isMobile) {
      root.classList.add("has-navigated");
      root.removeAttribute("data-scene");
      deckNav.hidden = true;
      deckNav.setAttribute("aria-hidden", "true");
      for (var i = 0; i < scenes.length; i++) {
        scenes[i].classList.add("is-on");
        scenes[i].removeAttribute("aria-hidden");
        scenes[i].inert = false;
      }
      for (var k = 0; k < screens.length; k++) {
        fetchImage(screens[k]);
      }
      fetchNow(deck);
      if (initial && fromHash > 0 && scenes[fromHash]) {
        scrollToScene(scenes[fromHash], true);
      }
    } else {
      deckNav.hidden = false;
      deckNav.removeAttribute("aria-hidden");
      show(index, "force");
    }
  }

  /* Controls */

  deck.addEventListener("click", function (e) {
    var go = e.target.closest("[data-go]");
    if (!go) return;
    var v = go.getAttribute("data-go");
    if (isMobile) {
      var targetIdx = -1;
      var currentScene = go.closest(".scene");
      var currentIdx = currentScene ? scenes.indexOf(currentScene) : 0;
      if (v === "next") targetIdx = Math.min(scenes.length - 1, currentIdx + 1);
      else if (v === "prev") targetIdx = Math.max(0, currentIdx - 1);
      else targetIdx = scenes.findIndex(function (s) { return s.id === v; });
      if (targetIdx > -1) {
        index = targetIdx;
        scrollToScene(scenes[targetIdx], false);
        if (history.replaceState) history.replaceState(null, "", "#" + scenes[targetIdx].id);
      }
      if (go.tagName !== "A") e.preventDefault();
      return;
    }
    if (v === "next") next();
    else if (v === "prev") prev();
    else show(scenes.findIndex(function (s) { return s.id === v; }));
    if (go.tagName !== "A") e.preventDefault();
  });

  document.addEventListener("click", function (e) {
    var dl = e.target.closest("[data-download]");
    if (!dl) return;
    if (!reduced.matches && ctx) ripple(dl.getBoundingClientRect());
    var to = scenes.findIndex(function (s) { return s.id === "install"; });
    if (to < 0) return;
    if (isMobile) {
      index = to;
      var inInstall = dl.closest && dl.closest("#install");
      if (!inInstall && scenes[to]) {
        setTimeout(function () { scrollToScene(scenes[to], false); }, 480);
      }
      return;
    }
    setTimeout(function () { show(to); }, 480);
  });

  document.addEventListener("keydown", function (e) {
    if (isMobile) return;
    if (e.metaKey || e.ctrlKey || e.altKey) return;
    if (e.target && e.target.closest && (e.target.closest(".deck-nav") || e.target.closest(".lang"))) return;
    var tag = (e.target.tagName || "").toLowerCase();
    if (tag === "input" || tag === "textarea" || tag === "select") return;
    if (e.key === "ArrowRight" || e.key === "ArrowDown" || e.key === "PageDown") { next(); e.preventDefault(); }
    else if (e.key === "ArrowLeft" || e.key === "ArrowUp" || e.key === "PageUp") { prev(); e.preventDefault(); }
    else if (e.key === " " && tag !== "a" && tag !== "button" && tag !== "summary") { next(); e.preventDefault(); }
    else if (e.key === "Home") { show(0); e.preventDefault(); }
    else if (e.key === "End") { show(scenes.length - 1); e.preventDefault(); }
  });

  /* Precision touchpad / wheel debounce: consume one gesture per inertia stream
     while allowing a distinct new flick once the previous transition settles. */
  var wheelAt = 0;
  var wheelDelta = 0;
  var wheelConsumed = false;
  var lastAbsDy = 0;
  var wheelIdleTimer = 0;
  var WHEEL_IDLE_MS = 180;
  var WHEEL_THRESHOLD = 36;

  window.addEventListener(
    "wheel",
    function (e) {
      if (isMobile || e.ctrlKey) return;
      var dy = e.deltaY;
      if (e.deltaMode === 1) dy *= 24;
      else if (e.deltaMode === 2) dy *= 240;

      var dx = e.deltaX;
      if (e.deltaMode === 1) dx *= 24;
      else if (e.deltaMode === 2) dx *= 240;

      if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 10) return;

      clearTimeout(wheelIdleTimer);
      wheelIdleTimer = setTimeout(function () {
        wheelConsumed = false;
        wheelDelta = 0;
        lastAbsDy = 0;
      }, WHEEL_IDLE_MS);

      var absDy = Math.abs(dy);
      var prevAbsDy = lastAbsDy;
      lastAbsDy = absDy;

      if (absDy < 4) return;
      if (absorbs(dy > 0)) {
        wheelDelta = 0;
        return;
      }

      var now = Date.now();
      if (wheelConsumed) {
        /* Only break out of a consumed stream on a clear new acceleration spike. */
        var isNewFlick = !locked && now - wheelAt > 480 && prevAbsDy > 0 && absDy > prevAbsDy * 1.65 && absDy >= 24;
        if (!isNewFlick) return;
        wheelConsumed = false;
        wheelDelta = 0;
      }

      if (locked) return;

      /* Reset accumulator if scroll direction reverses mid-gesture. */
      if ((wheelDelta > 0 && dy < 0) || (wheelDelta < 0 && dy > 0)) wheelDelta = 0;
      wheelDelta += dy;

      if (Math.abs(wheelDelta) < WHEEL_THRESHOLD) return;

      var forward = wheelDelta > 0;
      wheelDelta = 0;
      wheelConsumed = true;
      wheelAt = now;

      if (forward) next();
      else prev();
    },
    { passive: true }
  );

  var tx = 0;
  var ty = 0;
  window.addEventListener(
    "touchstart",
    function (e) {
      if (isMobile) return;
      tx = e.changedTouches[0].clientX;
      ty = e.changedTouches[0].clientY;
    },
    { passive: true }
  );

  window.addEventListener(
    "touchend",
    function (e) {
      if (isMobile) return;
      var dx = e.changedTouches[0].clientX - tx;
      var dy = e.changedTouches[0].clientY - ty;
      if (Math.abs(dy) > 56 && Math.abs(dy) > Math.abs(dx)) {
        if (absorbs(dy < 0)) return;
        if (dy < 0) next();
        else prev();
      } else if (Math.abs(dx) > 64 && Math.abs(dx) > Math.abs(dy)) {
        if (dx < 0) next();
        else prev();
      }
    },
    { passive: true }
  );

  /* Start */

  var fromHash = scenes.findIndex(function (s) { return "#" + s.id === location.hash; });
  if (fromHash > -1) index = fromHash;
  syncMode(true);

  var onMobileChange = function () {
    var wasMobile = isMobile;
    syncMode(false);
    if (wasMobile && !isMobile) window.scrollTo(0, 0);
  };
  if (mobileMq.addEventListener) mobileMq.addEventListener("change", onMobileChange);
  else if (mobileMq.addListener) mobileMq.addListener(onMobileChange);

  /* Clear the arrival keyframes once finished so later scene changes fade smoothly. */
  if (!isMobile) {
    setTimeout(function () {
      root.classList.add("has-navigated");
    }, 1400);
  }

  var pumping = false;

  function startQueue() {
    if (pumping) return;
    pumping = true;
    pump();
  }

  if (document.readyState === "complete") startQueue();
  else {
    window.addEventListener("load", startQueue, { once: true });
    setTimeout(startQueue, 2500);
  }

  /* The language menu closes the way a menu is expected to: anywhere else, or Escape. */

  var lang = document.querySelector(".lang");
  if (lang) {
    document.addEventListener("click", function (e) {
      if (lang.open && !lang.contains(e.target)) lang.open = false;
    });
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && lang.open) lang.open = false;
    });
  }

  window.addEventListener("hashchange", function () {
    var n = scenes.findIndex(function (s) { return "#" + s.id === location.hash; });
    if (n < 0) return;
    if (isMobile) {
      index = n;
      scrollToScene(scenes[n], false);
    } else {
      show(n, true);
    }
  });

  /* ------------------------------------------------------------ stat pills */

  function hydrateStats() {
    if (typeof window.fetch !== "function") return;

    var dlVals = document.querySelectorAll('[data-stat="downloads"] .stat-pill-v');
    if (dlVals.length) {
      fetch("/stats/downloads.json")
        .then(function (res) {
          if (!res.ok) throw new Error("HTTP " + res.status);
          return res.json();
        })
        .then(function (data) {
          var msg = data && typeof data.message === "string" ? data.message.trim() : "";
          if (!msg) return;
          for (var i = 0; i < dlVals.length; i++) {
            dlVals[i].textContent = msg;
          }
        })
        .catch(function () {});
    }

    var vtPills = document.querySelectorAll('[data-stat="virustotal"]');
    if (vtPills.length) {
      fetch("https://raw.githubusercontent.com/wyrtensi/wystore/release-reports/virustotal-latest.json")
        .then(function (res) {
          if (!res.ok) throw new Error("HTTP " + res.status);
          return res.json();
        })
        .then(function (data) {
          var msg = data && typeof data.message === "string" ? data.message.trim() : "";
          if (!msg) return;
          var isClean = /(?:^|[^0-9])0\/\d+/.test(msg);
          for (var i = 0; i < vtPills.length; i++) {
            var val = vtPills[i].querySelector(".stat-pill-v");
            if (val) val.textContent = msg;
            vtPills[i].classList.toggle("is-clean", isClean);
          }
        })
        .catch(function () {});
    }
  }

  hydrateStats();
})();
