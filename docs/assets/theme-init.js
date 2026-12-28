(function () {
  try {
    var root = document.documentElement;
    var params = new URLSearchParams(window.location.search);
    var urlTheme = (params.get("theme") || "").toLowerCase();
    var stored = null;
    try {
      var s = localStorage.getItem("wystore-color-scheme");
      if (s === "light" || s === "dark") stored = s;
    } catch (e) {}
    var activeTheme = (urlTheme === "light" || urlTheme === "dark") ? urlTheme : stored;
    if (activeTheme === "light" || activeTheme === "dark") {
      var cs = document.querySelector('meta[name="color-scheme"]');
      if (cs) cs.content = activeTheme;
      root.setAttribute("data-theme", activeTheme);
    }
    var isDark = activeTheme
      ? activeTheme === "dark"
      : (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches);
    var tc = document.getElementById("theme-color-meta");
    if (tc) tc.content = isDark ? "#15161a" : "#f4f3ef";

    var rawAccent = (params.get("accent") || "").trim().replace(/^#/, "");
    if (/^[0-9a-f]{6}$/i.test(rawAccent)) {
      var hex = "#" + rawAccent.toLowerCase();
      var r = parseInt(rawAccent.slice(0, 2), 16);
      var g = parseInt(rawAccent.slice(2, 4), 16);
      var b = parseInt(rawAccent.slice(4, 6), 16);
      var mix = function (a, c, t) { return Math.round(a + (c - a) * t); };
      var toHex = function (x, y, z) {
        return "#" + [x, y, z].map(function (n) {
          return Math.max(0, Math.min(255, n)).toString(16).padStart(2, "0");
        }).join("");
      };
      var srgb = function (c) { var v = c / 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); };
      var lum = function (x, y, z) { return 0.2126 * srgb(x) + 0.7152 * srgb(y) + 0.0722 * srgb(z); };
      var ratio = function (l1, l2) { return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05); };
      var aLum = lum(r, g, b);
      var ink = ratio(aLum, 1) >= ratio(aLum, lum(20, 21, 24)) ? "#ffffff" : "#141518";
      var hTarget = isDark ? (aLum > 0.72 ? 0 : 255) : (aLum < 0.06 ? 255 : 0);
      var hover = toHex(mix(r, hTarget, 0.14), mix(g, hTarget, 0.14), mix(b, hTarget, 0.14));
      var surfLum = isDark ? lum(29, 30, 36) : 1;
      var tTarget = isDark ? 255 : 20;
      var tr = r, tg = g, tb = b;
      for (var i = 0; i < 12 && ratio(lum(tr, tg, tb), surfLum) < 4.5; i++) {
        tr = mix(tr, tTarget, 0.18); tg = mix(tg, tTarget, 0.18); tb = mix(tb, tTarget, 0.18);
      }
      var textCol = toHex(tr, tg, tb);
      var soft = "rgba(" + r + ", " + g + ", " + b + ", " + (isDark ? "0.15" : "0.11") + ")";
      var border = "rgba(" + r + ", " + g + ", " + b + ", 0.44)";
      var fbGlow = "rgba(" + r + ", " + g + ", " + b + ", " + (isDark ? "0.16" : "0.14") + ")";
      var dnGlow = "rgba(" + r + ", " + g + ", " + b + ", " + (isDark ? "0.17" : "0.14") + ")";
      var glowB = "rgba(" + r + ", " + g + ", " + b + ", 0.08)";
      var isDonate = /\/donate(?:\/|$)/.test(window.location.pathname);
      var st = root.style;
      st.setProperty("--accent", hex);
      st.setProperty("--accent-hover", hover);
      st.setProperty("--accent-soft", soft);
      st.setProperty("--accent-border", border);
      st.setProperty("--accent-glow", isDonate ? dnGlow : fbGlow);
      st.setProperty("--accent-ink", ink);
      st.setProperty("--fb-accent", hex);
      st.setProperty("--fb-accent-btn", hex);
      st.setProperty("--fb-accent-btn-hover", hover);
      st.setProperty("--fb-accent-btn-ink", ink);
      st.setProperty("--fb-accent-text", textCol);
      st.setProperty("--fb-accent-wash", soft);
      st.setProperty("--fb-accent-border", border);
      st.setProperty("--fb-glow-a", fbGlow);
      st.setProperty("--fb-glow-b", glowB);
      st.setProperty("--dn-accent", hex);
      st.setProperty("--dn-accent-btn", hex);
      st.setProperty("--dn-accent-btn-hover", hover);
      st.setProperty("--dn-accent-btn-ink", ink);
      st.setProperty("--dn-accent-text", textCol);
      st.setProperty("--dn-accent-wash", soft);
      st.setProperty("--dn-accent-border", border);
      st.setProperty("--dn-glow-a", dnGlow);
      st.setProperty("--dn-glow-b", glowB);
    }
  } catch (e) {}
})();
