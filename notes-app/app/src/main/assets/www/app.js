/* Screens and navigation: splash, sign-in, notes (all / pinned / reminders / folders / labels /
   archive / trash), the editor, search, settings & account, image viewer and app lock. */
(function () {
  "use strict";
  const $ = (s, el) => (el || document).querySelector(s);
  const $$ = (s, el) => Array.from((el || document).querySelectorAll(s));
  const { esc, icon } = U;
  const appEl = document.getElementById("app");
  const layersEl = document.getElementById("layers");
  const DAY = 86400000;
  const GRID_LINES = 8;

  const NOTE_COLORS = [
    { id: "", name: "Default", dot: "transparent" },
    { id: "plum", name: "Plum", dot: "#7B4BD0" }, { id: "rose", name: "Rose", dot: "#D9468F" },
    { id: "coral", name: "Coral", dot: "#E2703A" }, { id: "amber", name: "Amber", dot: "#D9A21B" },
    { id: "sage", name: "Sage", dot: "#4E9A63" }, { id: "teal", name: "Teal", dot: "#1E9E95" },
    { id: "ocean", name: "Ocean", dot: "#3D7FE0" }, { id: "slate", name: "Slate", dot: "#6E7080" }
  ];
  const TEXT_COLORS = ["", "#E0484E", "#E2702B", "#C9940A", "#2FA85A", "#1E9E95", "#3D7FE0", "#9A5CF0", "#D9468F", "#8C8496"];

  const S = {
    info: {}, user: null, view: { type: "all", id: null }, prefs: {}, stack: [], sel: new Set(),
    ed: null, previews: new Map(), started: false, pendingOpen: null, authError: null, signingIn: false
  };
  window.App = S;

  // ================================================================ utilities

  function h(html) { const t = document.createElement("template"); t.innerHTML = html.trim(); return t.content.firstElementChild; }

  function initials(u) {
    const s = (u && (u.name || u.email)) || "?";
    return s.trim().charAt(0).toUpperCase();
  }

  function avatar(u, cls) {
    if (u && u.guest) return `<span class="avatar guest ${cls || ""}">${icon("user")}</span>`;
    const ini = esc(initials(u));
    const img = u && u.photo ? `<img class="av-img" src="${esc(u.photo)}" alt="" referrerpolicy="no-referrer" data-i="${ini}">` : "";
    return `<span class="avatar ${cls || ""}">${img || ini}</span>`;
  }

  // Images that fail to load (no inline handlers: the page's security policy blocks them).
  document.addEventListener("error", e => {
    const t = e.target;
    if (!t || t.tagName !== "IMG") return;
    if (t.classList.contains("av-img")) { const p = t.parentNode; if (p) p.textContent = t.dataset.i || "?"; }
    else if (t.classList.contains("cimg")) {
      t.classList.add("ph");
      t.removeAttribute("src");
      const id = t.dataset.mid;
      if (id) Native.send("mediaEnsure", [id]);
    }
  }, true);

  const fmtTime = d => d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  function dayName(ms) {
    const d = new Date(ms), t = new Date();
    const start = x => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
    const diff = Math.round((start(d) - start(t)) / DAY);
    if (diff === 0) return "Today";
    if (diff === 1) return "Tomorrow";
    if (diff === -1) return "Yesterday";
    if (diff > 1 && diff < 7) return d.toLocaleDateString([], { weekday: "short" });
    return d.toLocaleDateString([], { month: "short", day: "numeric", year: d.getFullYear() === t.getFullYear() ? undefined : "numeric" });
  }
  function whenText(ms) { return dayName(ms) + ", " + fmtTime(new Date(ms)); }
  function ago(ms) {
    if (!ms) return "never";
    const s = (Date.now() - ms) / 1000;
    if (s < 45) return "just now";
    if (s < 3600) return Math.round(s / 60) + " min ago";
    if (s < 86400) return Math.round(s / 3600) + " h ago";
    return dayName(ms).toLowerCase() === "yesterday" ? "yesterday" : "on " + dayName(ms);
  }
  function stamp(ms) {
    const s = (Date.now() - ms) / 1000;
    if (s < 60) return "now";
    if (s < 3600) return Math.round(s / 60) + "m";
    if (s < 86400) return Math.round(s / 3600) + "h";
    return dayName(ms);
  }
  function fullDate(ms) { return new Date(ms).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }); }

  let toastTimer = 0;
  function toast(msg, opts) {
    opts = opts || {};
    const t = $("#toast");
    t.innerHTML = `<span>${esc(msg)}</span>` + (opts.action ? `<button type="button">${esc(opts.action)}</button>` : "");
    if (opts.action) $("button", t).onclick = () => { t.classList.remove("show"); opts.onAction && opts.onAction(); };
    t.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.remove("show"), opts.ms || (opts.action ? 5000 : 2600));
  }

  function haptic() { Native.send("haptic"); }

  // ================================================================ back stack (sheets, drawer, layers)

  function pushBack(close) { const entry = { close }; S.stack.push(entry); return entry; }
  function dropBack(entry) { const i = S.stack.indexOf(entry); if (i >= 0) S.stack.splice(i, 1); }
  function back() {
    const top = S.stack.pop();
    if (top) { top.close(true); return true; }
    if (S.sel.size) { clearSelection(); return true; }
    if (S.user && S.view.type !== "all") { setView({ type: "all" }); return true; }
    return false;
  }

  // ---- bottom sheets
  let sheetEntry = null;
  function openSheet(html, setup, opts) {
    closeSheet(true);
    const scrim = h(`<div class="scrim"></div>`);
    const sheet = h(`<div class="sheet" role="dialog"><div class="grab"></div>${html}</div>`);
    if (opts && opts.top) { scrim.style.zIndex = 97; sheet.style.zIndex = 98; }
    document.body.append(scrim, sheet);
    const close = () => {
      if (!sheet.isConnected) return;
      scrim.classList.add("out"); sheet.classList.add("out");
      setTimeout(() => { scrim.remove(); sheet.remove(); }, 220);
      dropBack(sheetEntry); sheetEntry = null;
    };
    scrim.onclick = close;
    sheetEntry = pushBack(close);
    sheet.close = close;
    if (setup) setup(sheet, close);
    return sheet;
  }
  function closeSheet(instant) {
    if (!sheetEntry) return;
    const e = sheetEntry;
    e.close();
    if (instant) $$(".sheet.out, .scrim.out").forEach(x => x.remove());
  }

  function confirmSheet(o) {
    return new Promise(resolve => {
      let done = false;
      openSheet(`<h3>${esc(o.title)}</h3>${o.text ? `<p class="sub">${esc(o.text)}</p>` : ""}
        <div class="acts"><button class="btn ghost" data-x>${esc(o.cancel || "Cancel")}</button>
        <button class="btn ${o.danger ? "danger" : "primary"}" data-ok>${esc(o.ok || "OK")}</button></div>`, (el, close) => {
        $("[data-x]", el).onclick = () => { done = true; close(); resolve(false); };
        $("[data-ok]", el).onclick = () => { done = true; close(); resolve(true); };
        const mo = new MutationObserver(() => { if (!el.isConnected) { mo.disconnect(); if (!done) resolve(false); } });
        mo.observe(document.body, { childList: true });
      }, { top: o.top });
    });
  }

  function promptSheet(o) {
    return new Promise(resolve => {
      let done = false;
      openSheet(`<h3>${esc(o.title)}</h3>${o.text ? `<p class="sub">${esc(o.text)}</p>` : ""}
        <form>${(o.fields || [{ name: "v", value: o.value || "", placeholder: o.placeholder || "" }]).map(f =>
          `${f.label ? `<label class="flabel">${esc(f.label)}</label>` : ""}<input class="field" name="${f.name}" value="${esc(f.value || "")}" placeholder="${esc(f.placeholder || "")}" autocomplete="off" ${f.type ? `inputmode="${f.type}"` : ""}>`).join("")}
        <div class="acts"><button type="button" class="btn ghost" data-x>Cancel</button><button class="btn primary">${esc(o.ok || "Save")}</button></div></form>`, (el, close) => {
        const form = $("form", el);
        setTimeout(() => { const f = $("input", el); if (f) { f.focus(); f.select(); } }, 250);
        $("[data-x]", el).onclick = () => { done = true; close(); resolve(null); };
        form.onsubmit = e => {
          e.preventDefault();
          done = true;
          const vals = {};
          $$("input", form).forEach(i => { vals[i.name] = i.value.trim(); });
          close();
          resolve(o.fields ? vals : vals.v);
        };
        const mo = new MutationObserver(() => { if (!el.isConnected) { mo.disconnect(); if (!done) resolve(null); } });
        mo.observe(document.body, { childList: true });
      });
    });
  }

  // ---- full-screen layers (editor, search, settings)
  function openLayer(el, opts) {
    opts = opts || {};
    el.classList.add("layer", "enter");
    if (opts.fade) el.classList.add("fade");
    layersEl.appendChild(el);
    let entry = null;
    const close = () => {
      if (!el.isConnected || el.classList.contains("leave")) return;
      if (opts.onClose) opts.onClose();
      dropBack(entry);
      el.classList.remove("enter");
      el.classList.add("leave");
      setTimeout(() => el.remove(), 240);
    };
    entry = pushBack(close);
    el.closeLayer = close;
    return el;
  }

  // ================================================================ theme & preferences

  function loadPrefs() {
    try { S.prefs = JSON.parse(localStorage.getItem("notes:prefs") || "{}"); } catch (e) { S.prefs = {}; }
    S.prefs = Object.assign({ theme: "system", layout: "grid", text: "md", lock: false, lockAfter: 0, lockMethod: "device", lockBio: false, hideRecents: false }, S.prefs);
  }
  /** Sends the app-lock settings to Android, which enforces them. */
  function saveLock() {
    const p = S.prefs;
    savePrefs();
    Native.send("setLock", { enabled: !!p.lock, after: p.lockAfter || 0, hideRecents: !!p.hideRecents, method: p.lockMethod, bio: !!p.lockBio });
  }

  function savePrefs() {
    try { localStorage.setItem("notes:prefs", JSON.stringify(S.prefs)); } catch (e) { /* private mode */ }
  }
  function isDark() {
    if (S.prefs.theme === "dark") return true;
    if (S.prefs.theme === "light") return false;
    if (typeof S.info.night === "boolean") return S.info.night;
    return !window.matchMedia || window.matchMedia("(prefers-color-scheme: dark)").matches;
  }
  function applyTheme() {
    const dark = isDark();
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    document.documentElement.style.setProperty("--text-scale", { sm: .93, md: 1, lg: 1.1, xl: 1.2 }[S.prefs.text] || 1);
    Native.send("setTheme", { dark, bg: dark ? "#0C0911" : "#FAF7FD" });
  }

  // ================================================================ boot

  async function boot() {
    const splash = h(`<div class="splash"><div><svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg>
      <div class="word">${esc(appName())}</div><div class="tag">Private · Synced · Yours</div></div></div>`);
    document.body.appendChild(splash);
    const t0 = Date.now();
    S.info = Native.get("info") || {};
    loadPrefs();
    if (typeof S.info.lockEnabled === "boolean") {
      S.prefs.lock = S.info.lockEnabled;
      S.prefs.lockAfter = S.info.lockAfter || 0;
      S.prefs.lockMethod = S.info.lockMethod === "pin" ? "pin" : "device";
      S.prefs.lockBio = !!S.info.lockBio;
      S.prefs.hideRecents = !!S.info.hideRecents;
    }
    applyTheme();
    Sync.configure(S.info);
    Sync.setOnline(S.info.online !== false);
    wireNative();
    wireStore();
    const user = Native.get("session");
    try {
      if (!Native.available) renderNoNative();
      else if (user && user.id) await enter(user);
      else renderSignin();
    } catch (e) {
      console.error(e);
      renderSignin(e.message);
    }
    if (S.info.locked) showLock();
    setTimeout(() => { splash.classList.add("out"); setTimeout(() => splash.remove(), 400); }, Math.max(0, 650 - (Date.now() - t0)));
    Native.send("ready");
    S.started = true;
    if (S.pendingOpen) { const id = S.pendingOpen; S.pendingOpen = null; openNote(id); }
  }

  function appName() { return S.info.appName || "Notes"; }

  async function enter(user) {
    S.user = user;
    Sync.setGuest(!!user.guest);
    await Store.init(user.id);
    Sync.lastSync = (await DB.meta("lastSync")) || 0;
    S.view = { type: "all" };
    renderHome();
    Store.purgeOldTrash();
    pushReminders();
    Sync.run();
  }

  function wireNative() {
    Native.on("back", () => { if (!back()) Native.send("exit"); });
    Native.on("network", d => Sync.setOnline(d.online));
    Native.on("resume", () => { if (S.user) { Sync.soon(300); refreshList(); } });
    Native.on("lock", () => showLock());
    Native.on("night", d => { S.info.night = !!d.night; applyTheme(); });
    Native.on("media", d => {
      if (!d.id) return;
      if (S.ed) S.ed.editor.refreshMedia(d.id);
      $$(`img[data-mid="${d.id}"]`).forEach(img => { img.src = U.mediaUrl(d.id) + "?t=" + Date.now(); img.classList.remove("ph"); });
    });
    Native.on("open-note", d => { if (!d.id) return; if (!S.started || !S.user) S.pendingOpen = d.id; else openNote(d.id); });
    Native.on("session", d => {
      if (!d.user && S.user) {
        Sync.forgetToken();
        toast("Your sign-in expired. Sign in again to keep syncing.", { action: "Sign in", onAction: () => signIn(true) });
      }
    });
    setInterval(() => { if (S.user && document.visibilityState !== "hidden") Sync.run(); }, 45000);
    window.addEventListener("online", () => Sync.setOnline(true));
    window.addEventListener("offline", () => Sync.setOnline(false));
  }

  const refreshSoon = U.debounce(() => refreshList(), 60);
  const remindersSoon = U.debounce(() => pushReminders(), 800);
  function wireStore() {
    Store.on("change", d => {
      refreshSoon();
      remindersSoon();
      if (S.ed && d && d.remote && d.ids && d.ids.includes(S.ed.note.id)) S.ed.remoteChange();
    });
    Store.on("status", () => updateSyncUI());
    Store.on("conflict", d => toast(d.count === 1 ? "A note was edited on two devices. Both versions were kept." :
      d.count + " notes were edited on two devices. Both versions were kept."));
  }

  // ================================================================ sign-in

  function renderNoNative() {
    appEl.innerHTML = `<div class="signin"><div class="top"><svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg>
      <h1>${esc(appName())}</h1><p class="lead">Open this inside the Android app.</p></div></div>`;
  }

  function renderSignin(error) {
    S.user = null;
    layersEl.innerHTML = "";
    S.stack = [];
    const cfgMissing = !S.info.supabaseUrl || !S.info.supabaseKey || !S.info.googleClientId;
    appEl.innerHTML = `<div class="signin">
      <div class="top">
        <svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg>
        <h1>Every thought,<br><em>beautifully</em> kept.</h1>
        <p class="lead">Rich notes, photos and checklists, privately synced to every phone you sign in on.</p>
        <ul class="features">
          <li>${icon("shield")}Only your account can read your notes</li>
          <li>${icon("cloudok")}Works offline, syncs when you're back</li>
          <li>${icon("lock")}Optional fingerprint lock</li>
        </ul>
      </div>
      <div class="bottom">
        <div id="authMsg"></div>
        <button class="gbtn" id="gsign" type="button"><span>Continue with Google</span>${icon("chev")}</button>
        <button class="btn ghost block guestbtn" id="guest" type="button">${icon("user")}Continue as guest</button>
        <div class="fine">Google is asked only for your name, email and photo. As a guest, notes stay on this phone only and are deleted if the app is uninstalled.</div>
      </div></div>`;
    $("#gsign").onclick = () => signIn();
    $("#guest").onclick = () => startGuest();
    if (cfgMissing) showAuthMessage({ code: "unconfigured" });
    else if (error) showAuthMessage({ message: error });
  }

  function showAuthMessage(e) {
    const box = $("#authMsg");
    if (!box) return;
    const i = S.info;
    let html;
    switch (e.code) {
      case "cancelled": box.innerHTML = ""; return;
      case "unconfigured":
        html = `<b>Google sign-in isn't connected yet.</b> You can still use the app as a guest.<br>To turn it on, add the <code>SUPABASE_URL</code>, <code>SUPABASE_PUBLISHABLE_KEY</code> and <code>GOOGLE_WEB_CLIENT_ID</code> repository variables in GitHub, then build again (see README).`;
        break;
      case "config":
        html = `<b>Google sign-in isn't set up for this app yet.</b><br>In Google Cloud, create an <b>Android</b> OAuth client with package <code>${esc(i.package || "")}</code> and SHA-1 <code>${esc(i.sha1 || "?")}</code>, in the same project as your Web client.`;
        break;
      case "no-account":
        html = `<b>No Google account on this phone.</b><br>Add one in Android Settings › Passwords & accounts, then try again.`;
        break;
      case "network":
        html = `<b>No internet connection.</b><br>Connect to Wi-Fi or mobile data and try again.`;
        break;
      case "supabase":
        html = `<b>The cloud refused the sign-in.</b><br>${esc(e.message)}<br>Check that Google is enabled in Supabase (Authentication › Sign In / Providers) and that your Web client ID is listed under Client IDs.`;
        break;
      case "play":
        html = `<b>Google Play services is missing or out of date.</b><br>Update it from the Play Store, then try again.`;
        break;
      default:
        html = `<b>Couldn't sign in.</b><br>${esc(e.message || "Something went wrong.")}`;
    }
    box.innerHTML = `<div class="banner ${e.code === "unconfigured" ? "" : "err"}">${icon("warn")}<div>${html}</div></div>`;
  }

  async function startGuest() {
    if (S.signingIn) return;
    S.signingIn = true;
    const btn = $("#guest");
    if (btn) btn.disabled = true;
    try {
      const r = await Native.call("guestStart");
      await enter(r.user);
      toast("You're using the app as a guest");
    } catch (e) {
      renderSignin();
      showAuthMessage({ message: e.message });
    } finally {
      S.signingIn = false;
    }
  }

  /** A guest signs in with Google: offer to move their notes into the account. */
  async function upgradeGuest() {
    if (S.signingIn) return;
    S.signingIn = true;
    try {
      const guest = S.user;
      let r;
      try {
        r = await Native.call("signIn");
      } catch (e) {
        if (e.code !== "cancelled") toast(e.message || "Couldn't sign in");
        return;
      }
      if (!r.user) return;
      const notes = [...Store.notes.values()].filter(n => !n.deleted);
      const labels = [...Store.labels.values()].filter(l => !l.deleted);
      const has = notes.length > 0 || labels.length > 0;
      let move = !has;
      if (has) {
        move = await confirmSheet({
          title: "Move your " + notes.length + " guest note" + (notes.length === 1 ? "" : "s") + " to " + (r.user.email || "your account") + "?",
          text: "They'll be backed up to your private cloud and appear on every phone you sign in on. If you keep them separate, they stay on this phone for when you continue as a guest.",
          ok: "Move notes", cancel: "Keep separate"
        });
      }
      $$(".layer").forEach(l => l.remove());
      S.stack = [];
      S.ed = null;
      await Store.close();
      if (move) {
        const media = {};
        notes.forEach(n => Object.entries(n.media || {}).forEach(([id, m]) => { media[id] = (m && m.mime) || ""; }));
        try { await Native.call("adoptGuest", { media }); } catch (e) { toast(e.message || "Some files couldn't be moved"); }
        await DB.destroy(guest.id);
      }
      await enter(r.user);
      Sync.forgetToken();
      if (move && has) {
        await Store.importBackup({ notes, labels });
        toast("Moved " + notes.length + " note" + (notes.length === 1 ? "" : "s") + " to your account");
      } else {
        toast("Welcome, " + (r.user.name || r.user.email || "there").split(" ")[0]);
      }
    } finally {
      S.signingIn = false;
    }
  }

  async function leaveGuestMode() {
    const ok = await confirmSheet({ title: "Leave guest mode?", text: "Your guest notes stay on this phone. Choose Continue as guest on the sign-in screen to get back to them.", ok: "Leave" });
    if (!ok) return;
    $$(".layer").forEach(l => l.remove());
    S.stack = [];
    S.ed = null;
    await Store.close();
    try { await Native.call("leaveGuest"); } catch (e) { /* nothing to undo */ }
    renderSignin();
  }

  async function deleteGuestData() {
    const ok = await confirmSheet({ title: "Delete all guest notes?", text: "Every note, image and file you made as a guest will be erased from this phone. This can't be undone.", ok: "Continue", danger: true });
    if (!ok) return;
    const typed = await promptSheet({ title: "Type DELETE to confirm", placeholder: "DELETE", ok: "Delete everything" });
    if (!typed || typed.toUpperCase() !== "DELETE") { if (typed !== null) toast("Nothing was deleted"); return; }
    await wipeGuest();
    toast("Guest notes deleted");
  }

  async function wipeGuest() {
    const uid = S.user && S.user.guest ? S.user.id : null;
    $$(".layer").forEach(l => l.remove());
    S.stack = [];
    S.ed = null;
    await Store.close();
    if (uid) await DB.destroy(uid);
    try { await Native.call("deleteGuest"); } catch (e) { /* already gone */ }
    renderSignin();
  }

  async function signIn(again) {
    if (S.user && S.user.guest) return upgradeGuest();
    if (S.signingIn) return;
    S.signingIn = true;
    const btn = $("#gsign");
    if (btn) { btn.classList.add("busy"); btn.innerHTML = `<span class="spinner"></span><span>Signing in…</span>`; }
    try {
      const r = await Native.call("signIn");
      if (!r.user) throw Object.assign(new Error(""), { code: "cancelled" });
      Sync.forgetToken();
      if (S.user && S.user.id === r.user.id) {
        S.user = r.user;
        toast("Signed in again");
        Sync.run();
        renderHome();
      } else {
        if (S.user) await Store.close();
        await enter(r.user);
        toast("Welcome, " + (r.user.name || r.user.email || "there").split(" ")[0]);
      }
    } catch (e) {
      if (!S.user) {
        renderSignin();
        showAuthMessage(e);
      } else if (e.code !== "cancelled") {
        toast(e.message || "Couldn't sign in");
      }
    } finally {
      S.signingIn = false;
    }
  }

  async function signOut(thenSwitch) {
    const pending = Store.unsynced;
    if (pending) {
      toast("Saving your changes to the cloud…");
      await Sync.run();
      if (Store.unsynced) {
        const ok = await confirmSheet({
          title: "Some changes haven't synced",
          text: Store.unsynced + " change(s) couldn't reach the cloud (" + (Sync.status.message || "offline") + "). If you sign out now they'll be lost.",
          ok: "Sign out anyway", danger: true
        });
        if (!ok) return;
      }
    }
    const uid = S.user.id;
    $$(".layer").forEach(l => l.remove());
    S.stack = [];
    S.ed = null;
    await Store.close();
    await DB.destroy(uid);
    try { await Native.call("signOut"); } catch (e) { console.warn(e); }
    Sync.forgetToken();
    renderSignin();
    if (thenSwitch) setTimeout(() => signIn(), 200);
  }

  // ================================================================ home

  function viewTitle(v) {
    switch (v.type) {
      case "pinned": return "Pinned";
      case "reminders": return "Reminders";
      case "archive": return "Archive";
      case "trash": return "Trash";
      case "label": case "folder": { const l = Store.labels.get(v.id); return l ? l.name : "Notes"; }
      default: return "Notes";
    }
  }

  function setView(v) {
    S.view = v;
    S.sel.clear();
    renderHome();
  }

  function renderHome() {
    if (!S.user) return;
    const v = S.view;
    const isAll = v.type === "all";
    const canCreate = !["archive", "trash"].includes(v.type);
    const layoutIcon = S.prefs.layout === "grid" ? "list" : "grid";
    appEl.innerHTML = `<div class="scroll hero-bg" id="homeScroll">
        <div class="bar sticky" id="homeBar">
          ${isAll
            ? `<div class="pill"><button class="ib" data-a="menu" aria-label="Menu">${icon("menu")}</button>
                <button class="ph" data-a="search">Search your notes</button>
                <button class="ib sm" data-a="layout" aria-label="Change layout">${icon(layoutIcon)}</button>
                <button class="avbtn" data-a="settings" aria-label="Account and settings">${avatar(S.user)}<span class="dot" id="syncDot"></span></button></div>`
            : `<button class="ib" data-a="menu" aria-label="Menu">${icon("menu")}</button><div class="title">${esc(viewTitle(v))}</div>
               <button class="ib" data-a="search" aria-label="Search">${icon("search")}</button>
               <button class="ib" data-a="layout" aria-label="Change layout">${icon(layoutIcon)}</button>
               ${v.type === "label" || v.type === "folder" ? `<button class="ib" data-a="editlabel" aria-label="Rename or delete">${icon("more")}</button>` : ""}`}
        </div>
        <div class="ptr" id="ptr"><span class="spinner"></span></div>
        ${v.type === "trash" ? `<div style="padding:0 16px 6px"><div class="banner">${icon("info")}<div>Notes in Trash are deleted for good after 30 days.
           <div class="act"><button class="link" data-a="emptytrash">Empty Trash</button></div></div></div></div>` : ""}
        <div class="notes" id="notes"></div>
      </div>
      ${canCreate ? `<div class="dock"><button class="ib" data-a="newcheck" aria-label="New checklist">${icon("checklist")}</button>
        <button class="new" data-a="new">${icon("plus")}<span>New note</span></button>
        <button class="ib" data-a="newimage" aria-label="New note with image">${icon("image")}</button></div>` : ""}`;
    appEl.onclick = onHomeClick;
    wireHomeScroll();
    refreshList();
    updateSyncUI();
  }

  function onHomeClick(e) {
    const b = e.target.closest("[data-a]");
    if (!b) return;
    const a = b.dataset.a;
    if (a === "menu") openDrawer();
    else if (a === "search") openSearch();
    else if (a === "layout") { S.prefs.layout = S.prefs.layout === "grid" ? "list" : "grid"; savePrefs(); renderHome(); }
    else if (a === "settings") openSettings();
    else if (a === "new") newNote();
    else if (a === "newcheck") newNote({ checklist: true });
    else if (a === "newimage") newNote({ image: true });
    else if (a === "emptytrash") emptyTrash();
    else if (a === "editlabel") labelOptions(S.view.id);
    else if (a.startsWith("sel-")) selectionAction(a.slice(4));
  }

  function wireHomeScroll() {
    const sc = $("#homeScroll"), bar = $("#homeBar"), ptr = $("#ptr");
    if (!sc) return;
    sc.addEventListener("scroll", () => bar.classList.toggle("raised", sc.scrollTop > 4), { passive: true });
    let y0 = null, pulled = 0, busy = false;
    sc.addEventListener("touchstart", e => { y0 = sc.scrollTop <= 0 && !busy ? e.touches[0].clientY : null; }, { passive: true });
    sc.addEventListener("touchmove", e => {
      if (y0 == null) return;
      pulled = Math.max(0, Math.min(80, (e.touches[0].clientY - y0) / 2.2));
      ptr.style.transition = "none";
      ptr.style.height = pulled + "px";
    }, { passive: true });
    sc.addEventListener("touchend", async () => {
      if (y0 == null) return;
      y0 = null;
      ptr.style.transition = "";
      if (pulled > 54 && !busy) {
        busy = true;
        ptr.style.height = "52px";
        haptic();
        const ok = await Sync.run();
        busy = false;
        if (!ok && Sync.status.message) toast(Sync.status.message);
      }
      ptr.style.height = "0";
      pulled = 0;
    });
  }

  function visibleNotes(v) {
    const all = [...Store.notes.values()].filter(n => !n.deleted);
    let list;
    switch (v.type) {
      case "pinned": list = all.filter(n => !n.trashedAt && n.pinned && !n.archived); break;
      case "reminders": list = all.filter(n => !n.trashedAt && n.reminderAt).sort((a, b) => a.reminderAt - b.reminderAt); return list;
      case "archive": list = all.filter(n => !n.trashedAt && n.archived); break;
      case "trash": return all.filter(n => n.trashedAt).sort((a, b) => b.trashedAt - a.trashedAt);
      case "label": list = all.filter(n => !n.trashedAt && (n.labels || []).includes(v.id)); break;
      case "folder": list = all.filter(n => !n.trashedAt && !n.archived && n.folder === v.id); break;
      default: list = all.filter(n => !n.trashedAt && !n.archived);
    }
    return list.sort((a, b) => b.updatedAt - a.updatedAt);
  }

  function refreshList() {
    const box = $("#notes");
    if (!box || !S.user) return;
    const v = S.view;
    const list = visibleNotes(v);
    if (!list.length) { box.innerHTML = emptyState(v); return; }
    const split = ["all", "label", "folder"].includes(v.type) && list.some(n => n.pinned) && list.some(n => !n.pinned);
    let html = "";
    if (split) {
      html += `<div class="sect">Pinned</div>` + layout(list.filter(n => n.pinned));
      html += `<div class="sect">Others</div>` + layout(list.filter(n => !n.pinned));
    } else {
      html += layout(list);
    }
    box.innerHTML = html;
    wireCards(box);
    updateSelBar();
  }

  function emptyState(v) {
    const m = {
      all: ["note", "A blank page awaits", "Tap New note to capture your first idea."],
      pinned: ["pin", "Nothing pinned", "Pin important notes to keep them at the top."],
      reminders: ["bell", "No reminders", "Add a reminder from any note's bell icon."],
      archive: ["archive", "Archive is empty", "Archived notes rest here, out of the way."],
      trash: ["trash", "Trash is empty", "Deleted notes stay here for 30 days."],
      label: ["label", "No notes with this label", "Add labels from a note's menu."],
      folder: ["folder", "This folder is empty", "Create a note here, or move notes in from their menu."]
    }[v.type] || ["note", "Nothing here", ""];
    return `<div class="empty"><div class="art">${icon(m[0])}</div><h2>${esc(m[1])}</h2><p>${esc(m[2])}</p></div>`;
  }

  function layout(list) {
    if (S.prefs.layout === "list") return `<div class="listv">${list.map(cardHTML).join("")}</div>`;
    const cols = [[], []], heights = [0, 0];
    const colW = (Math.min(window.innerWidth, 900) - 34) / 2;
    for (const n of list) {
      const k = heights[0] <= heights[1] ? 0 : 1;
      cols[k].push(n);
      heights[k] += estimate(n, colW);
    }
    return `<div class="masonry">${cols.map(c => `<div class="col">${c.map(cardHTML).join("")}</div>`).join("")}</div>`;
  }

  function preview(n) {
    const key = n.id + ":" + n.updatedAt + ":" + (n.rev || 0) + ":" + (n.ver || 0);
    const cached = S.previews.get(n.id);
    if (cached && cached.key === key) return cached;
    const body = n.body || "";
    const imgMatch = /<figure[^>]*data-id="([0-9a-f-]{36})"/i.exec(body);
    const all = (n.plain || "").split("\n").filter(l => l.trim());
    const lines = all.slice(0, 40).map(l => /^[☐☑] /.test(l) ? { check: true, done: l[0] === "☑", text: l.slice(2) } : { text: l.slice(0, 300) });
    const files = Object.values(n.media || {}).filter(m => m && m.kind === "file").length;
    const p = { key, img: imgMatch ? imgMatch[1] : null, lines, total: all.length, files };
    S.previews.set(n.id, p);
    return p;
  }

  function estimate(n, colW) {
    const p = preview(n);
    let hgt = 40;
    if (p.img) {
      const m = (n.media || {})[p.img] || {};
      hgt += m.w && m.h ? Math.min(220, colW * m.h / m.w) : 140;
    }
    if (n.title) hgt += Math.ceil(n.title.length / 17) * 21 + 6;
    for (const l of p.lines.slice(0, GRID_LINES)) hgt += l.check ? 25 : Math.min(3, Math.ceil((l.text.length || 1) / 21)) * 21 + 2;
    if (p.total > GRID_LINES) hgt += 20;
    if (n.reminderAt || (n.labels || []).length || p.files) hgt += 34;
    return hgt;
  }

  function cardHTML(n) {
    const p = preview(n);
    const v = S.view;
    const chips = [];
    if (n.reminderAt) chips.push(`<span class="chip ${n.reminderAt < Date.now() ? "past" : "acc"}">${icon("bell")}${esc(whenText(n.reminderAt))}</span>`);
    (n.labels || []).forEach(id => { const l = Store.labels.get(id); if (l && !l.deleted) chips.push(`<span class="chip">${esc(l.name)}</span>`); });
    if (v.type === "all" && n.folder) { const f = Store.labels.get(n.folder); if (f && !f.deleted) chips.push(`<span class="chip">${icon("folder")}${esc(f.name)}</span>`); }
    if (p.files) chips.push(`<span class="chip">${icon("attach")}${p.files}</span>`);
    if (n.archived && v.type !== "archive") chips.push(`<span class="chip">${icon("archive")}Archived</span>`);
    const max = S.prefs.layout === "list" ? 4 : GRID_LINES;
    const shown = p.lines.slice(0, max);
    const empty = !n.title && !p.lines.length && !p.img;
    return `<article class="card${n.color ? " c-" + n.color : ""}${S.sel.has(n.id) ? " sel" : ""}" data-id="${n.id}">
      ${p.img ? `<img class="cimg" data-mid="${p.img}" src="${U.mediaUrl(p.img)}" alt="" loading="lazy">` : ""}
      <div class="cb">
        ${n.pinned && v.type !== "all" && v.type !== "pinned" ? `<span class="pinmark">${icon("pinfill")}</span>` : ""}
        ${n.title ? `<h3>${esc(n.title)}</h3>` : ""}
        ${shown.length ? `<div class="lines">${shown.map(l => l.check
          ? `<div class="ck${l.done ? " done" : ""}">${esc(l.text) || "&nbsp;"}</div>`
          : `<div class="tx">${esc(l.text)}</div>`).join("")}</div>${p.total > max ? `<div class="more">…</div>` : ""}` : ""}
        ${empty ? `<p class="snip" style="color:var(--ink-4)">Empty note</p>` : ""}
        <div class="meta">${chips.join("")}<span class="stamp">${esc(stamp(n.updatedAt))}</span></div>
      </div></article>`;
  }

  function wireCards(box, noSelect) {
    let timer = 0, startX = 0, startY = 0, longPressed = false;
    box.querySelectorAll(".card").forEach(card => {
      card.addEventListener("pointerdown", e => {
        longPressed = false;
        startX = e.clientX; startY = e.clientY;
        clearTimeout(timer);
        if (!noSelect) timer = setTimeout(() => { longPressed = true; haptic(); toggleSelect(card.dataset.id); }, 430);
      });
      card.addEventListener("pointermove", e => { if (Math.abs(e.clientX - startX) > 10 || Math.abs(e.clientY - startY) > 10) clearTimeout(timer); });
      ["pointerup", "pointercancel", "pointerleave"].forEach(t => card.addEventListener(t, () => clearTimeout(timer)));
      card.addEventListener("contextmenu", e => e.preventDefault());
      card.addEventListener("click", () => {
        if (longPressed) { longPressed = false; return; }
        if (S.sel.size && !noSelect) toggleSelect(card.dataset.id);
        else openNote(card.dataset.id);
      });
    });
  }

  // ---- multi-select
  let selEntry = null;
  function toggleSelect(id) {
    if (S.sel.has(id)) S.sel.delete(id); else S.sel.add(id);
    $$(`.card[data-id="${id}"]`).forEach(c => c.classList.toggle("sel", S.sel.has(id)));
    updateSelBar();
  }
  function clearSelection() {
    S.sel.clear();
    $$(".card.sel").forEach(c => c.classList.remove("sel"));
    updateSelBar();
  }
  function updateSelBar() {
    let bar = $("#selbar");
    if (!S.sel.size) {
      if (bar) bar.remove();
      if (selEntry) { dropBack(selEntry); selEntry = null; }
      return;
    }
    if (!selEntry) selEntry = pushBack(() => { selEntry = null; clearSelection(); });
    const v = S.view.type;
    const notes = [...S.sel].map(id => Store.notes.get(id)).filter(Boolean);
    const allPinned = notes.length && notes.every(n => n.pinned);
    const acts = v === "trash"
      ? [["restore", "restore", "Restore"], ["purge", "trash", "Delete forever"]]
      : [["pin", allPinned ? "pinfill" : "pin", allPinned ? "Unpin" : "Pin"], ["color", "palette", "Colour"], ["labels", "label", "Labels"],
         [v === "archive" ? "unarchive" : "archive", v === "archive" ? "unarchive" : "archive", v === "archive" ? "Unarchive" : "Archive"],
         ["trash", "trash", "Delete"]];
    const html = `<div class="selbar" id="selbar"><button class="ib" data-a="sel-clear" aria-label="Clear selection">${icon("close")}</button>
      <div class="title">${S.sel.size} selected</div>${acts.map(([a, ic, label]) => `<button class="ib" data-a="sel-${a}" aria-label="${label}">${icon(ic)}</button>`).join("")}</div>`;
    if (bar) bar.replaceWith(h(html)); else appEl.appendChild(h(html));
  }

  async function selectionAction(a) {
    const ids = [...S.sel];
    if (a === "clear") { back(); return; }
    if (!ids.length) return;
    if (a === "pin") { const all = ids.every(id => (Store.notes.get(id) || {}).pinned); await Store.patch(ids, { pinned: !all }); }
    else if (a === "color") { colorSheet(null, c => Store.patch(ids, { color: c })); return; }
    else if (a === "labels") { labelSheet(ids); return; }
    else if (a === "archive") { await Store.patch(ids, { archived: true, pinned: false }); toast(ids.length + " archived", { action: "Undo", onAction: () => Store.patch(ids, { archived: false }) }); }
    else if (a === "unarchive") { await Store.patch(ids, { archived: false }); toast(ids.length + " unarchived"); }
    else if (a === "trash") { await Store.trash(ids); toast(ids.length === 1 ? "Moved to Trash" : ids.length + " notes moved to Trash", { action: "Undo", onAction: () => Store.restore(ids) }); }
    else if (a === "restore") { await Store.restore(ids); toast(ids.length + " restored"); }
    else if (a === "purge") {
      if (!(await confirmSheet({ title: "Delete forever?", text: "These notes and their images will be removed from every device. This can't be undone.", ok: "Delete forever", danger: true }))) return;
      await Store.purge(ids);
    }
    clearSelection();
  }

  async function emptyTrash() {
    const n = visibleNotes({ type: "trash" }).length;
    if (!n) { toast("Trash is already empty"); return; }
    if (!(await confirmSheet({ title: "Empty Trash?", text: n + " note(s) and their images will be deleted from every device. This can't be undone.", ok: "Empty Trash", danger: true }))) return;
    await Store.emptyTrash();
    toast("Trash emptied");
  }

  // ================================================================ drawer

  function openDrawer() {
    const counts = t => visibleNotes({ type: t }).length;
    const folders = [...Store.labels.values()].filter(l => !l.deleted && l.kind === "folder").sort((a, b) => a.position - b.position || a.name.localeCompare(b.name));
    const labels = [...Store.labels.values()].filter(l => !l.deleted && l.kind === "label").sort((a, b) => a.name.localeCompare(b.name));
    const v = S.view;
    const item = (type, ic, label, id, n) => `<button class="navi${v.type === type && (v.id || null) === (id || null) ? " on" : ""}" data-v="${type}" ${id ? `data-id="${id}"` : ""}>
      ${icon(ic)}<span class="lbl">${esc(label)}</span>${n ? `<span class="n">${n}</span>` : ""}</button>`;
    const scrim = h(`<div class="scrim"></div>`);
    const dr = h(`<aside class="drawer">
      <div class="head"><svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg><div class="word">${esc(appName())}</div></div>
      <nav>
        ${item("all", "note", "All notes", null, counts("all"))}
        ${item("pinned", "pin", "Pinned", null, counts("pinned"))}
        ${item("reminders", "bell", "Reminders", null, counts("reminders"))}
        <div class="navh"><span>Folders</span><button data-new="folder">+ New</button></div>
        ${folders.map(f => item("folder", "folder", f.name, f.id, visibleNotes({ type: "folder", id: f.id }).length)).join("") || `<div class="navi" style="opacity:.6;pointer-events:none">${icon("folder")}<span class="lbl">No folders yet</span></div>`}
        <div class="navh"><span>Labels</span><button data-new="label">+ New</button></div>
        ${labels.map(l => item("label", "label", l.name, l.id, visibleNotes({ type: "label", id: l.id }).length)).join("") || `<div class="navi" style="opacity:.6;pointer-events:none">${icon("label")}<span class="lbl">No labels yet</span></div>`}
        <div class="navh"><span>Library</span></div>
        ${item("archive", "archive", "Archive", null, counts("archive"))}
        ${item("trash", "trash", "Trash", null, counts("trash"))}
        <button class="navi" data-settings>${icon("settings")}<span class="lbl">Settings & account</span></button>
      </nav>
      <div class="foot" id="drawerSync"></div></aside>`);
    document.body.append(scrim, dr);
    const close = () => {
      scrim.classList.add("out"); dr.classList.add("out");
      setTimeout(() => { scrim.remove(); dr.remove(); }, 220);
      dropBack(entry);
    };
    const entry = pushBack(close);
    scrim.onclick = close;
    dr.onclick = async e => {
      const b = e.target.closest("button");
      if (!b) return;
      if (b.dataset.v) { close(); setView({ type: b.dataset.v, id: b.dataset.id || null }); }
      else if (b.dataset.settings !== undefined) { close(); openSettings(); }
      else if (b.dataset.new) {
        close();
        const kind = b.dataset.new;
        const name = await promptSheet({ title: kind === "folder" ? "New folder" : "New label", placeholder: kind === "folder" ? "Folder name" : "Label name", ok: "Create" });
        if (name) { const l = Store.newLabel(name.slice(0, 200), kind); await Store.saveLabel(l); setView({ type: kind, id: l.id }); }
      }
    };
    updateSyncUI();
  }

  async function labelOptions(id) {
    const l = Store.labels.get(id);
    if (!l) return;
    openSheet(`<h3>${esc(l.name)}</h3><p class="sub">${l.kind === "folder" ? "Folder" : "Label"}</p>
      <button class="mi" data-a="rename">${icon("edit")}Rename</button>
      <button class="mi danger" data-a="delete">${icon("trash")}Delete ${l.kind === "folder" ? "folder" : "label"}</button>`, (el, close) => {
      el.onclick = async e => {
        const b = e.target.closest("[data-a]");
        if (!b) return;
        close();
        if (b.dataset.a === "rename") {
          const name = await promptSheet({ title: "Rename", value: l.name });
          if (name) { l.name = name.slice(0, 200); await Store.saveLabel(l); renderHome(); }
        } else {
          const ok = await confirmSheet({ title: "Delete “" + l.name + "”?", text: l.kind === "folder" ? "Notes in this folder are kept and moved back to All notes." : "Notes keep their content; only the label is removed.", ok: "Delete", danger: true });
          if (ok) { await Store.deleteLabel(id); setView({ type: "all" }); }
        }
      };
    });
  }

  function updateSyncUI() {
    const s = Sync.status;
    const dot = $("#syncDot");
    if (dot) dot.className = "dot " + (s.state === "syncing" ? "syncing" : (s.state === "offline" || s.state === "guest") ? "offline" : (s.state === "error" || s.state === "auth") ? "error" : "");
    const foot = $("#drawerSync");
    if (foot) foot.innerHTML = `${icon(s.state === "offline" || s.state === "guest" ? "cloudoff" : s.state === "syncing" ? "sync" : "cloudok")}<span>${esc(syncText())}</span>`;
    const st = $("#setSync");
    if (st) st.innerHTML = `<span class="statusdot ${s.state}"></span>${esc(syncText())}`;
  }

  function syncText() {
    const s = Sync.status;
    const waiting = Store.unsynced;
    const w = waiting ? " · " + waiting + " waiting" : "";
    switch (s.state) {
      case "syncing": return "Syncing…";
      case "offline": return "Offline · changes are saved on this phone" + w;
      case "error": return (s.message || "Sync problem") + w;
      case "auth": return "Sign in again to keep syncing" + w;
      case "guest": return "Guest · notes are saved on this phone only";
      case "off": return "Cloud isn't set up in this build";
      case "ok": return "Synced " + ago(Sync.lastSync) + w;
      default: return (Sync.lastSync ? "Synced " + ago(Sync.lastSync) : "Not synced yet") + w;
    }
  }

  // ================================================================ editor

  function newNote(o) {
    o = o || {};
    const v = S.view;
    const note = Store.blank({
      folder: v.type === "folder" ? v.id : null,
      labels: v.type === "label" ? [v.id] : [],
      pinned: v.type === "pinned",
      body: o.checklist ? `<ul class="checklist"><li data-checked="false"><br></li></ul>` : ""
    });
    openEditor(note, { isNew: true, pickImage: !!o.image, focusBody: !!o.checklist });
  }

  function openNote(id) {
    const n = Store.notes.get(id);
    if (!n || n.deleted) { toast("That note isn't here any more"); return; }
    openEditor(n, {});
  }

  function openEditor(note, o) {
    if (S.ed) { S.ed.flush(); S.ed.layer.closeLayer(); }
    const ro = !!note.trashedAt;
    const el = h(`<div class="ed${note.color ? " c-" + note.color : ""}${ro ? " ro" : ""}">
      <div class="bar">
        <button class="ib" data-a="back" aria-label="Back">${icon("back")}</button>
        ${ro ? "" : `<button class="ib sm" data-a="undo" aria-label="Undo" disabled>${icon("undo")}</button>
        <button class="ib sm" data-a="redo" aria-label="Redo" disabled>${icon("redo")}</button>`}<div style="flex:1"></div>
        ${ro ? "" : `<button class="ib" data-a="pin" aria-label="Pin">${icon(note.pinned ? "pinfill" : "pin")}</button>
        <button class="ib" data-a="remind" aria-label="Reminder">${icon(note.reminderAt ? "bellfill" : "bell")}</button>
        <button class="ib" data-a="archive" aria-label="${note.archived ? "Unarchive" : "Archive"}">${icon(note.archived ? "unarchive" : "archive")}</button>`}
        <button class="ib" data-a="more" aria-label="More">${icon("more")}</button>
      </div>
      <div class="scroll">
        ${ro ? `<div class="trashnote"><div class="banner">${icon("trash")}<div>This note is in Trash, so it can't be edited.<div class="act"><button class="link" data-a="restore">Restore</button><button class="link" data-a="purge" style="color:var(--danger)">Delete forever</button></div></div></div></div>` : ""}
        <textarea class="title-in" rows="1" placeholder="Title" maxlength="2000" ${ro ? "readonly" : ""}></textarea>
        <div class="info" id="edInfo"></div>
        <div class="body"></div>
      </div>
      ${ro ? "" : formatBar()}
    </div>`);
    openLayer(el, { onClose: () => { ctl.flush(); ctl.closed = true; ctl.editor.destroy(); afterClose(); if (S.ed === ctl) S.ed = null; } });
    const titleEl = $(".title-in", el);
    const scrollEl = $(".scroll", el);
    scrollEl.addEventListener("scroll", () => { if (scrollEl.scrollLeft) scrollEl.scrollLeft = 0; }, { passive: true });
    titleEl.value = note.title || "";
    const bodyEl = $(".body", el);

    const ctl = {
      note, layer: el, closed: false, saved: !o.isNew, editor: null,
      flush() { save.flush(); },
      remoteChange() {
        const fresh = Store.notes.get(ctl.note.id);
        if (!fresh || fresh === ctl.note) { if (!fresh) { toast("This note was deleted on another device"); el.closeLayer(); } return; }
        if (ctl.note.dirty) return;
        ctl.note = fresh;
        titleEl.value = fresh.title;
        autoGrow();
        mountEditor();
        renderInfo();
        toast("Updated from another device");
      }
    };
    S.ed = ctl;

    function mountEditor() {
      if (ctl.editor) ctl.editor.destroy();
      bodyEl.innerHTML = "";
      const root = document.createElement("div");
      bodyEl.appendChild(root);
      ctl.editor = Editor.create({
        root, html: ctl.note.body, media: ctl.note.media, readOnly: ro,
        onChange: () => save(),
        onSelect: st => updateFormatBar(el, st),
        onMediaMissing: id => {
          const m = (ctl.note.media || {})[id];
          if (m) Native.send("mediaEnsure", [id]);
        },
        onOpenImage: id => openViewer(ctl.editor, id),
        onOpenFile: id => openFile(id, (ctl.editor.allMedia() || {})[id]),
        onLink: a => linkPopover(a)
      });
    }
    const save = U.debounce(() => commit(), 500);
    mountEditor();

    function commit() {
      if (ro) return;
      const n = ctl.note;
      const title = titleEl.value;
      const body = ctl.editor.html();
      if (title === n.title && body === n.body) return;
      if (!ctl.saved && !title.trim() && ctl.editor.isEmpty()) return;
      n.title = title;
      n.body = body;
      n.plain = Sanitize.plain(body);
      n.media = ctl.editor.media();
      ctl.saved = true;
      Store.save(n, true);
      renderInfo();
    }

    function afterClose() {
      const n = ctl.note;
      if (ro || !ctl.saved) return;
      const empty = !n.title.trim() && !n.plain.trim() && !Object.keys(n.media || {}).length;
      if (empty) {
        if (o.isNew || !n.rev) { Store.purge([n.id]); toast("Empty note discarded"); }
        else { Store.trash([n.id]); toast("Empty note moved to Trash", { action: "Undo", onAction: () => Store.restore([n.id]) }); }
      }
    }

    function metaChange(fields, msg) {
      Object.assign(ctl.note, fields);
      if (ctl.saved) Store.patch([ctl.note.id], fields);
      else if (fields.pinned || fields.archived || fields.reminderAt || fields.color || (fields.labels && fields.labels.length) || fields.folder) {
        ctl.saved = true;
        Store.save(ctl.note, true);
      }
      renderTop();
      renderInfo();
      if (msg) toast(msg);
    }
    ctl.metaChange = metaChange;

    function renderTop() {
      const n = ctl.note;
      const p = $('[data-a="pin"]', el), r = $('[data-a="remind"]', el), a = $('[data-a="archive"]', el);
      if (p) { p.innerHTML = icon(n.pinned ? "pinfill" : "pin"); p.classList.toggle("on", !!n.pinned); }
      if (r) { r.innerHTML = icon(n.reminderAt ? "bellfill" : "bell"); r.classList.toggle("on", !!n.reminderAt); }
      if (a) a.innerHTML = icon(n.archived ? "unarchive" : "archive");
      el.className = el.className.replace(/\bc-\w+/g, "").trim() + (n.color ? " c-" + n.color : "");
    }

    function renderInfo() {
      const n = ctl.note;
      const chips = [];
      if (n.reminderAt) chips.push(`<button class="chip ${n.reminderAt < Date.now() ? "past" : "acc"}" data-a="remind">${icon("bell")}${esc(whenText(n.reminderAt))}</button>`);
      if (n.folder) { const f = Store.labels.get(n.folder); if (f && !f.deleted) chips.push(`<button class="chip" data-a="folder">${icon("folder")}${esc(f.name)}</button>`); }
      (n.labels || []).forEach(id => { const l = Store.labels.get(id); if (l && !l.deleted) chips.push(`<button class="chip" data-a="labels">${esc(l.name)}</button>`); });
      $("#edInfo", el).innerHTML = chips.join("") + `<span>${ctl.saved ? "Edited " + esc(ago(n.updatedAt)) : "New note"}</span>`;
    }

    function autoGrow() { titleEl.style.height = "auto"; titleEl.style.height = titleEl.scrollHeight + "px"; }
    titleEl.addEventListener("input", () => { autoGrow(); save(); });
    titleEl.addEventListener("keydown", e => {
      if (e.key === "Enter") { e.preventDefault(); ctl.editor.ensureRange(); const first = ctl.editor.root.firstElementChild; if (first) { const r = document.createRange(); r.selectNodeContents(first); r.collapse(true); const s = getSelection(); s.removeAllRanges(); s.addRange(r); } }
    });
    requestAnimationFrame(autoGrow);

    renderTop();
    renderInfo();

    el.addEventListener("click", async e => {
      const b = e.target.closest("[data-a], [data-blk], [data-cmd], [data-l], [data-al], [data-tc], [data-t]");
      if (!b || b.closest(".rte")) return;
      const ed = ctl.editor;
      if (b.dataset.blk) { ed.setBlock(b.dataset.blk); return; }
      if (b.dataset.cmd) { ed.exec(b.dataset.cmd); return; }
      if (b.dataset.l) { ed.setList(b.dataset.l); return; }
      if (b.dataset.al) { ed.setAlign(b.dataset.al); return; }
      if (b.dataset.tc !== undefined) { ed.setColor(b.dataset.tc); el.style.setProperty("--tc", b.dataset.tc || "var(--accent)"); togglePanel(el, null); return; }
      if (b.dataset.t) { togglePanel(el, b.dataset.t); return; }
      const a = b.dataset.a;
      if (a === "back") el.closeLayer();
      else if (a === "pin") { metaChange({ pinned: !ctl.note.pinned }); haptic(); }
      else if (a === "archive") {
        const was = ctl.note.archived;
        metaChange({ archived: !was, pinned: was ? ctl.note.pinned : false });
        if (!was) { el.closeLayer(); toast("Note archived", { action: "Undo", onAction: () => Store.patch([ctl.note.id], { archived: false }) }); }
        else toast("Note unarchived");
      }
      else if (a === "remind") reminderSheet(ctl);
      else if (a === "more") moreSheet(ctl);
      else if (a === "labels") labelSheet([ctl.note.id], ctl);
      else if (a === "folder") folderSheet(ctl);
      else if (a === "restore") { await Store.restore([ctl.note.id]); el.closeLayer(); toast("Note restored"); }
      else if (a === "purge") {
        if (await confirmSheet({ title: "Delete forever?", text: "This note will be removed from every device.", ok: "Delete forever", danger: true })) { await Store.purge([ctl.note.id]); el.closeLayer(); }
      }
      else if (a === "image") pickInto(ctl, "pickImages");
      else if (a === "file") pickInto(ctl, "pickFiles");
      else if (a === "link") linkSheet(ctl);
      else if (a === "undo") ed.undo();
      else if (a === "redo") ed.redo();
    });
    const fmt = $(".fmt", el);
    if (fmt) {
      const keep = e => { if (e.target.closest("button")) e.preventDefault(); };
      fmt.addEventListener("pointerdown", keep);
      fmt.addEventListener("mousedown", keep);
    }

    if (o.pickImage) setTimeout(() => pickInto(ctl, "pickImages"), 350);
    else if (o.focusBody) setTimeout(() => { ctl.editor.ensureRange(); }, 350);
    else if (o.isNew) setTimeout(() => titleEl.focus(), 350);
    return ctl;
  }

  function formatBar() {
    const sw = TEXT_COLORS.map(c => `<button class="sw${c ? " t" : " none"}" data-tc="${c}" style="background:${c || "transparent"}" aria-label="${c ? "Colour " + c : "Default colour"}"></button>`).join("");
    return `<div class="fmt">
      <div class="panel hidden" data-p="style">
        <div class="styles">
          <button data-blk="h1" class="s-h1">Title</button><button data-blk="h2" class="s-h2">Heading</button>
          <button data-blk="h3" class="s-h3">Subheading</button><button data-blk="p" class="s-p">Body</button>
        </div>
        <div style="display:flex;justify-content:space-between;gap:10px;flex-wrap:wrap">
          <div class="group">
            <button class="ib" data-cmd="bold" aria-label="Bold">${icon("bold")}</button>
            <button class="ib" data-cmd="italic" aria-label="Italic">${icon("italic")}</button>
            <button class="ib" data-cmd="underline" aria-label="Underline">${icon("underline")}</button>
            <button class="ib" data-cmd="strikeThrough" aria-label="Strikethrough">${icon("strike")}</button>
          </div>
          <div class="group">
            <button class="ib" data-al="left" aria-label="Align left">${icon("alignleft")}</button>
            <button class="ib" data-al="center" aria-label="Align centre">${icon("aligncenter")}</button>
            <button class="ib" data-al="right" aria-label="Align right">${icon("alignright")}</button>
          </div>
        </div>
      </div>
      <div class="panel hidden" data-p="color"><div class="colors">${sw}</div></div>
      <div class="row">
        <button class="ib" data-t="style" aria-label="Text style">${icon("textstyle")}</button>
        <button class="ib" data-l="check" aria-label="Checklist">${icon("checklist")}</button>
        <button class="ib" data-l="ul" aria-label="Bulleted list">${icon("bullets")}</button>
        <button class="ib" data-l="ol" aria-label="Numbered list">${icon("numbers")}</button>
        <span class="vsep"></span>
        <button class="ib" data-a="image" aria-label="Insert photos">${icon("image")}</button>
        <button class="ib" data-a="file" aria-label="Attach files">${icon("attach")}</button>
        <button class="ib" data-a="link" aria-label="Insert link">${icon("link")}</button>
        <button class="ib" data-t="color" aria-label="Text colour">${icon("textcolor")}</button>
      </div></div>`;
  }

  function togglePanel(el, name) {
    $$(".fmt .panel", el).forEach(p => {
      const open = p.dataset.p === name && p.classList.contains("hidden");
      p.classList.toggle("hidden", !open);
    });
    $$(".fmt [data-t]", el).forEach(b => b.classList.toggle("on", !$(`.panel[data-p="${b.dataset.t}"]`, el).classList.contains("hidden")));
  }

  function updateFormatBar(el, st) {
    if (!st) return;
    const set = (sel, on) => { const b = $(sel, el); if (b) b.classList.toggle("on", !!on); };
    set('[data-cmd="bold"]', st.bold); set('[data-cmd="italic"]', st.italic); set('[data-cmd="underline"]', st.underline); set('[data-cmd="strikeThrough"]', st.strike);
    ["h1", "h2", "h3", "p"].forEach(t => set(`[data-blk="${t}"]`, st.inside && (st.block === t || (t === "p" && !/^h[123]$/.test(st.block)))));
    set('[data-l="check"]', st.list === "check"); set('[data-l="ul"]', st.list === "ul"); set('[data-l="ol"]', st.list === "ol");
    ["left", "center", "right"].forEach(a => set(`[data-al="${a}"]`, st.inside && st.align === a));
    const u = $('[data-a="undo"]', el), r = $('[data-a="redo"]', el);
    if (u) u.disabled = !st.canUndo;
    if (r) r.disabled = !st.canRedo;
  }

  async function pickInto(ctl, method) {
    if (ctl.closed) return;
    ctl.editor.keepRange();
    try {
      const r = await Native.call(method);
      if (r.cancelled || !r.items || !r.items.length) return;
      ctl.editor.insertMedia(r.items);
      if (r.skipped) toast(r.skipped);
    } catch (e) {
      toast(e.message || "Couldn't add that");
    }
  }

  async function openFile(id, m) {
    if (!m) return;
    toast("Opening " + (m.name || "file") + "…");
    try { await Native.call("openFile", { id, name: m.name, mime: m.mime }); }
    catch (e) { toast(e.message || "Couldn't open the file"); }
  }

  function linkSheet(ctl) {
    const st = ctl.editor.state();
    ctl.editor.keepRange();
    const cur = st.link;
    const selText = (getSelection().toString() || "").slice(0, 200);
    promptSheet({
      title: cur ? "Edit link" : "Add link",
      fields: [{ name: "url", label: "Link", value: cur ? cur.getAttribute("href") : "", placeholder: "example.com", type: "url" },
               ...(cur || selText ? [] : [{ name: "text", label: "Text to show (optional)", placeholder: "Link text" }])],
      ok: cur ? "Save" : "Add"
    }).then(v => {
      if (!v || !v.url) return;
      let url = v.url;
      if (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(url)) url = "mailto:" + url;
      else if (!/^(https?:|mailto:|tel:)/i.test(url)) url = "https://" + url.replace(/^\/+/, "");
      ctl.editor.insertLink(url, v.text || "");
    });
  }

  let popEntry = null;
  function linkPopover(a) {
    closePop();
    const r = a.getBoundingClientRect();
    const pop = h(`<div class="pop"><span class="url">${esc(a.getAttribute("href"))}</span>
      <button data-p="open">${icon("open")}Open</button>${S.ed && !S.ed.note.trashedAt ? `<button data-p="edit">${icon("edit")}</button><button data-p="unlink">${icon("unlink")}</button>` : ""}</div>`);
    document.body.appendChild(pop);
    const w = pop.offsetWidth;
    pop.style.left = Math.max(12, Math.min(window.innerWidth - w - 12, r.left + r.width / 2 - w / 2)) + "px";
    pop.style.top = (r.top > 70 ? r.top - 56 : r.bottom + 8) + "px";
    popEntry = pushBack(closePop);
    pop.onclick = e => {
      const b = e.target.closest("[data-p]");
      if (!b) return;
      closePop();
      if (b.dataset.p === "open") Native.send("openUrl", a.getAttribute("href"));
      else if (b.dataset.p === "edit") {
        const range = document.createRange(); range.selectNodeContents(a);
        const s = getSelection(); s.removeAllRanges(); s.addRange(range);
        linkSheet(S.ed);
      }
      else if (b.dataset.p === "unlink") S.ed.editor.removeLink(a);
    };
    setTimeout(() => document.addEventListener("pointerdown", function outside(e) {
      if (!pop.contains(e.target)) { closePop(); document.removeEventListener("pointerdown", outside, true); }
    }, true), 0);
  }
  function closePop() { $$(".pop").forEach(p => p.remove()); if (popEntry) { dropBack(popEntry); popEntry = null; } }

  // ---- note sheets
  function colorSheet(current, apply) {
    openSheet(`<h3>Note colour</h3><div class="swatches">${NOTE_COLORS.map(c =>
      `<button class="sw${c.id ? "" : " none"}${current === c.id ? " on" : ""}" data-c="${c.id}" style="background:${c.id ? `var(--c-${c.id})` : "var(--card)"};${c.id ? `border-color:${c.dot}` : ""}" aria-label="${c.name}"></button>`).join("")}</div>`, (el, close) => {
      el.onclick = e => { const b = e.target.closest("[data-c]"); if (!b) return; close(); apply(b.dataset.c); };
    });
  }

  function moreSheet(ctl) {
    const n = ctl.note;
    const ro = !!n.trashedAt;
    openSheet(`${ro ? "" : `<div class="swatches" style="margin-bottom:6px">${NOTE_COLORS.map(c =>
        `<button class="sw${c.id ? "" : " none"}${(n.color || "") === c.id ? " on" : ""}" data-c="${c.id}" style="background:${c.id ? `var(--c-${c.id})` : "var(--card)"};${c.id ? `border-color:${c.dot}` : ""}" aria-label="${c.name}"></button>`).join("")}</div>
      <button class="mi" data-m="labels">${icon("label")}Labels<span class="r">${(n.labels || []).length || ""}</span></button>
      <button class="mi" data-m="folder">${icon("folder")}Move to folder<span class="r">${esc(n.folder && Store.labels.get(n.folder) ? Store.labels.get(n.folder).name : "")}</span></button>`}
      <button class="mi" data-m="share">${icon("share")}Share</button>
      <button class="mi" data-m="pdf">${icon("pdf")}Export as PDF</button>
      ${ro ? "" : `<button class="mi" data-m="copy">${icon("copy")}Make a copy</button>`}
      <button class="mi" data-m="info">${icon("info")}Note info</button>
      ${ro ? "" : `<button class="mi danger" data-m="delete">${icon("trash")}Delete</button>`}`, (el, close) => {
      el.onclick = async e => {
        const c = e.target.closest("[data-c]");
        if (c) { ctl.metaChange({ color: c.dataset.c }); $$(".sw", el).forEach(s => s.classList.toggle("on", s === c)); return; }
        const b = e.target.closest("[data-m]");
        if (!b) return;
        close();
        ctl.flush();
        const m = b.dataset.m;
        if (m === "labels") labelSheet([n.id], ctl);
        else if (m === "folder") folderSheet(ctl);
        else if (m === "share") shareNote(ctl.note);
        else if (m === "pdf") exportPdf(ctl.note);
        else if (m === "copy") {
          const copy = Store.blank({ title: n.title ? n.title + " (copy)" : "", body: n.body, plain: n.plain, media: Object.assign({}, n.media), color: n.color, labels: (n.labels || []).slice(), folder: n.folder });
          await Store.save(copy, true);
          openEditor(copy, {});
          toast("Copy created");
        }
        else if (m === "info") infoSheet(ctl);
        else if (m === "delete") {
          if (!ctl.saved) { ctl.layer.closeLayer(); return; }
          ctl.closed = true;
          await Store.trash([n.id]);
          ctl.layer.closeLayer();
          toast("Moved to Trash", { action: "Undo", onAction: () => Store.restore([n.id]) });
        }
      };
    });
  }

  function infoSheet(ctl) {
    const n = ctl.note;
    const words = (n.plain || "").split(/\s+/).filter(Boolean).length;
    const media = Object.values(n.media || {});
    const state = !ctl.saved ? "Not saved yet" : n.dirty ? "Saved on this phone · waiting to sync" : "Saved in your cloud";
    openSheet(`<h3>Note info</h3>
      <div class="box" style="margin-top:12px">
        <div class="srow">${icon("calendar")}<div class="tx"><div class="t1">Created</div><div class="t2">${esc(fullDate(n.createdAt))}</div></div></div>
        <div class="srow">${icon("edit")}<div class="tx"><div class="t1">Last edited</div><div class="t2">${esc(fullDate(n.updatedAt))}</div></div></div>
        <div class="srow">${icon("note")}<div class="tx"><div class="t1">${words} words · ${(n.plain || "").length} characters</div>
          <div class="t2">${media.filter(m => m.kind === "image").length} images · ${media.filter(m => m.kind === "file").length} files · ${U.size(media.reduce((s, m) => s + (m.size || 0), 0))}</div></div></div>
        <div class="srow">${icon(n.dirty ? "cloud" : "cloudok")}<div class="tx"><div class="t1">${esc(state)}</div></div></div>
      </div>`);
  }

  function labelSheet(ids, ctl) {
    const notes = ids.map(id => Store.notes.get(id)).filter(Boolean);
    const draw = (el, filter) => {
      const labels = [...Store.labels.values()].filter(l => !l.deleted && l.kind === "label").sort((a, b) => a.name.localeCompare(b.name));
      const f = (filter || "").trim().toLowerCase();
      const shown = labels.filter(l => !f || l.name.toLowerCase().includes(f));
      const exact = labels.some(l => l.name.toLowerCase() === f);
      $(".list", el).innerHTML = shown.map(l => {
        const on = notes.length && notes.every(n => (n.labels || []).includes(l.id));
        return `<button class="mi" data-l="${l.id}">${icon("label")}${esc(l.name)}${on ? `<span class="chk">${icon("check")}</span>` : ""}</button>`;
      }).join("") + (f && !exact ? `<button class="mi" data-new>${icon("plus")}Create “${esc(filter.trim())}”</button>` : "") +
        (!labels.length && !f ? `<p class="sub">No labels yet. Type a name above to create one.</p>` : "");
    };
    openSheet(`<h3>Labels</h3><input class="field" placeholder="Find or create a label" autocomplete="off" style="margin:10px 0 8px"><div class="list"></div>`, (el) => {
      const input = $("input", el);
      draw(el, "");
      input.oninput = () => draw(el, input.value);
      el.onclick = async e => {
        const b = e.target.closest("[data-l], [data-new]");
        if (!b) return;
        let id = b.dataset.l;
        if (b.dataset.new !== undefined) {
          const l = Store.newLabel(input.value.trim().slice(0, 200), "label");
          await Store.saveLabel(l);
          id = l.id;
          input.value = "";
        }
        const has = notes.every(n => (n.labels || []).includes(id));
        const fields = n => ({ labels: has ? (n.labels || []).filter(x => x !== id) : [...new Set([...(n.labels || []), id])] });
        if (ctl) ctl.metaChange(fields(ctl.note));
        else await Store.patch(ids, fields);
        draw(el, input.value);
      };
    });
  }

  function folderSheet(ctl) {
    const folders = [...Store.labels.values()].filter(l => !l.deleted && l.kind === "folder").sort((a, b) => a.position - b.position || a.name.localeCompare(b.name));
    const cur = ctl.note.folder || "";
    openSheet(`<h3>Move to folder</h3>
      <button class="mi" data-f="">${icon("note")}No folder${!cur ? `<span class="chk">${icon("check")}</span>` : ""}</button>
      ${folders.map(f => `<button class="mi" data-f="${f.id}">${icon("folder")}${esc(f.name)}${cur === f.id ? `<span class="chk">${icon("check")}</span>` : ""}</button>`).join("")}
      <button class="mi" data-new>${icon("plus")}New folder</button>`, (el, close) => {
      el.onclick = async e => {
        const b = e.target.closest("[data-f], [data-new]");
        if (!b) return;
        close();
        if (b.dataset.new !== undefined) {
          const name = await promptSheet({ title: "New folder", placeholder: "Folder name", ok: "Create" });
          if (!name) return;
          const l = Store.newLabel(name.slice(0, 200), "folder");
          await Store.saveLabel(l);
          ctl.metaChange({ folder: l.id }, "Moved to " + name);
        } else {
          const f = b.dataset.f || null;
          ctl.metaChange({ folder: f }, f ? "Moved to " + Store.labels.get(f).name : "Removed from folder");
        }
      };
    });
  }

  function reminderSheet(ctl) {
    const n = ctl.note;
    const d = new Date();
    const at = (days, hour) => { const x = new Date(d.getFullYear(), d.getMonth(), d.getDate() + days, hour, 0, 0); return x.getTime(); };
    const opts = [];
    if (d.getHours() < 17) opts.push(["Later today", at(0, 18)]);
    else if (d.getHours() < 20) opts.push(["Later today", Math.ceil((Date.now() + 2 * 3600000) / 900000) * 900000]);
    opts.push(["Tomorrow morning", at(1, 9)]);
    const toMon = ((8 - d.getDay()) % 7) || 7;
    opts.push(["Next week", at(toMon, 9)]);
    const local = ms => { const x = new Date(ms - new Date(ms).getTimezoneOffset() * 60000); return x.toISOString().slice(0, 16); };
    openSheet(`<h3>Reminder</h3><p class="sub">${n.reminderAt ? "Currently " + esc(whenText(n.reminderAt)) : "Get a notification on this phone and your other devices."}</p>
      ${opts.map(([label, ms]) => `<button class="mi" data-t="${ms}">${icon("clock")}${label}<span class="r">${esc(whenText(ms))}</span></button>`).join("")}
      <label class="flabel">Pick a date and time</label>
      <div style="display:flex;gap:10px"><input class="field" type="datetime-local" value="${local(n.reminderAt || at(1, 9))}" min="${local(Date.now())}"><button class="btn primary" data-pick>Set</button></div>
      ${n.reminderAt ? `<div class="acts"><button class="btn danger" data-clear>Remove reminder</button></div>` : ""}`, (el, close) => {
      el.onclick = async e => {
        const b = e.target.closest("[data-t], [data-pick], [data-clear]");
        if (!b) return;
        let ms = null;
        if (b.dataset.t) ms = +b.dataset.t;
        else if (b.dataset.pick !== undefined) {
          const v = $("input", el).value;
          ms = v ? new Date(v).getTime() : null;
          if (!ms || ms < Date.now()) { toast("Pick a time in the future"); return; }
        }
        close();
        ctl.metaChange({ reminderAt: ms }, ms ? "Reminder set for " + whenText(ms) : "Reminder removed");
        if (ms) {
          try {
            const p = await Native.call("notifications");
            if (p && p.granted === false) toast("Allow notifications in Settings to get reminders", { action: "Settings", onAction: openSettings });
          } catch (x) { /* not critical */ }
        }
      };
    });
  }

  function pushReminders() {
    if (!S.user) return;
    const soon = Date.now() - 60000;
    const list = [...Store.notes.values()].filter(n => !n.deleted && !n.trashedAt && n.reminderAt && n.reminderAt > soon)
      .map(n => ({ id: n.id, at: n.reminderAt, title: n.title || "Reminder", text: (n.plain || "").split("\n")[0].slice(0, 140) }));
    Native.send("setReminders", list);
  }

  function noteText(n) {
    return [n.title, n.plain].filter(Boolean).join("\n\n");
  }

  async function shareNote(n) {
    try {
      const media = Object.entries(n.media || {}).map(([id, m]) => ({ id, name: m.name, mime: m.mime, kind: m.kind }));
      await Native.call("shareNote", { title: n.title || "Note", text: noteText(n), media });
    } catch (e) { toast(e.message || "Couldn't share"); }
  }

  async function exportPdf(n) {
    const body = Sanitize.clean(n.body).replace(/<figure class="img" data-id="([0-9a-f-]{36})" data-w="(\d+)"><img>/g,
      (m, id, w) => `<figure class="img" style="width:${w}%"><img src="https://appassets.androidplatform.net/media/${id}">`)
      .replace(/<div class="file" data-id="([0-9a-f-]{36})"><\/div>/g, (m, id) => {
        const f = (n.media || {})[id] || {};
        return `<div class="file">\u{1F4CE} ${esc(f.name || "File")} · ${U.size(f.size)}</div>`;
      });
    const html = `<!DOCTYPE html><html><head><meta charset="utf-8"><title>${esc(n.title || "Note")}</title><style>
      @page { margin: 18mm 16mm; } body { font: 11.5pt/1.6 Roboto, "Noto Sans", sans-serif; color: #1c1325; }
      h1.t { font: 600 22pt/1.2 "Noto Serif", Georgia, serif; margin: 0 0 4pt; } .meta { color: #85799a; font-size: 9pt; margin-bottom: 16pt; }
      h1 { font-size: 17pt; } h2 { font-size: 14pt; } h3 { font-size: 10pt; letter-spacing: .08em; text-transform: uppercase; color: #594c69; }
      a { color: #6d3fd0; } figure { margin: 10pt auto; page-break-inside: avoid; } figure img { width: 100%; border-radius: 6pt; }
      figcaption { text-align: center; font-size: 9pt; color: #85799a; margin-top: 4pt; }
      ul.checklist { list-style: none; padding-left: 0; } ul.checklist li::before { content: "☐  "; }
      ul.checklist li[data-checked="true"] { color: #85799a; text-decoration: line-through; } ul.checklist li[data-checked="true"]::before { content: "☑  "; }
      .file { border: 1px solid #e9e1f3; border-radius: 6pt; padding: 6pt 10pt; margin: 8pt 0; font-size: 10pt; }
      </style></head><body><h1 class="t">${esc(n.title || "Untitled note")}</h1><div class="meta">Edited ${esc(fullDate(n.updatedAt))}</div>${body}</body></html>`;
    try {
      await Native.call("printNote", { title: (n.title || "Note").slice(0, 80), html });
    } catch (e) { toast(e.message || "Couldn't create the PDF"); }
  }

  // ================================================================ image viewer

  function openViewer(editor, startId) {
    const figs = $$("figure.img", editor.root);
    const ids = figs.map(f => f.getAttribute("data-id"));
    let idx = Math.max(0, ids.indexOf(startId));
    const v = h(`<div class="viewer"><div class="vbar"><button class="ib" data-x aria-label="Close">${icon("close")}</button>
      <div class="count"></div><button class="ib" data-share aria-label="Share">${icon("share")}</button></div>
      <div class="stage"><img alt=""></div><div class="cap"></div></div>`);
    document.body.appendChild(v);
    const img = $("img", v), cap = $(".cap", v), count = $(".count", v), stage = $(".stage", v);
    let sc = 1, tx = 0, ty = 0;
    const apply = () => { img.style.transform = `translate(-50%, -50%) translate(${tx}px, ${ty}px) scale(${sc})`; };
    const show = () => {
      sc = 1; tx = 0; ty = 0; apply();
      img.src = U.mediaUrl(ids[idx]);
      const c = figs[idx].querySelector("figcaption");
      cap.textContent = c ? c.textContent : "";
      count.textContent = ids.length > 1 ? (idx + 1) + " / " + ids.length : "";
    };
    show();
    const close = () => { v.classList.add("out"); setTimeout(() => v.remove(), 180); dropBack(entry); };
    const entry = pushBack(close);
    $("[data-x]", v).onclick = close;
    $("[data-share]", v).onclick = () => {
      const m = (editor.allMedia() || {})[ids[idx]] || {};
      Native.call("shareNote", { title: m.name || "Image", text: cap.textContent || "", media: [{ id: ids[idx], name: m.name, mime: m.mime || "image/jpeg", kind: "image" }] }).catch(e => toast(e.message));
    };
    const pts = new Map();
    let start = null, lastTap = 0;
    stage.addEventListener("pointerdown", e => {
      stage.setPointerCapture(e.pointerId);
      pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
      const arr = [...pts.values()];
      if (arr.length === 2) start = { d: Math.hypot(arr[0].x - arr[1].x, arr[0].y - arr[1].y), sc, tx, ty };
      else start = { x: e.clientX, y: e.clientY, tx, ty, sc, t: Date.now() };
    });
    stage.addEventListener("pointermove", e => {
      if (!pts.has(e.pointerId) || !start) return;
      pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
      const arr = [...pts.values()];
      if (arr.length === 2 && start.d) {
        sc = Math.max(1, Math.min(5, start.sc * Math.hypot(arr[0].x - arr[1].x, arr[0].y - arr[1].y) / start.d));
        apply();
      } else if (arr.length === 1 && start.x != null) {
        if (sc > 1) { tx = start.tx + e.clientX - start.x; ty = start.ty + e.clientY - start.y; apply(); }
        else { tx = (e.clientX - start.x) * .9; apply(); }
      }
    });
    const end = e => {
      pts.delete(e.pointerId);
      if (pts.size || !start) return;
      if (start.x != null && sc === 1) {
        const dx = e.clientX - start.x;
        if (Math.abs(dx) > 70 && ids.length > 1) { idx = (idx + (dx < 0 ? 1 : -1) + ids.length) % ids.length; show(); }
        else { tx = 0; apply(); }
        if (Math.abs(dx) < 8 && Date.now() - start.t < 250) {
          if (Date.now() - lastTap < 320) { sc = 2.5; tx = 0; ty = 0; apply(); lastTap = 0; } else lastTap = Date.now();
        }
      } else if (start.x != null && sc > 1 && Math.abs(e.clientX - start.x) < 8 && Date.now() - start.t < 250) {
        if (Date.now() - lastTap < 320) { sc = 1; tx = 0; ty = 0; apply(); lastTap = 0; } else lastTap = Date.now();
      }
      start = null;
    };
    stage.addEventListener("pointerup", end);
    stage.addEventListener("pointercancel", end);
  }

  // ================================================================ search

  function openSearch() {
    const el = h(`<div class="srch">
      <div class="sbar"><button class="ib" data-a="back" aria-label="Back">${icon("back")}</button>
        <input type="search" placeholder="Search notes" autocomplete="off" enterkeyhint="search"><button class="ib hidden" data-a="clear" aria-label="Clear">${icon("close")}</button></div>
      <div class="filters" id="sFilters"></div>
      <div class="scroll"><div class="notes" id="sResults"></div></div></div>`);
    openLayer(el, { fade: true });
    const input = $("input", el), res = $("#sResults", el);
    const f = { type: "", label: "", color: "" };
    const labels = [...Store.labels.values()].filter(l => !l.deleted && l.kind === "label");
    const drawFilters = () => {
      const chip = (k, v, label, ic) => `<button class="chip${f[k] === v ? " on" : ""}" data-k="${k}" data-v="${v}">${ic ? icon(ic) : ""}${esc(label)}</button>`;
      $("#sFilters", el).innerHTML = chip("type", "image", "Images", "image") + chip("type", "check", "Checklists", "checklist") +
        chip("type", "file", "Files", "attach") + chip("type", "remind", "Reminders", "bell") + chip("type", "link", "Links", "link") +
        labels.map(l => chip("label", l.id, l.name, "label")).join("") +
        NOTE_COLORS.filter(c => c.id).map(c => `<button class="chip${f.color === c.id ? " on" : ""}" data-k="color" data-v="${c.id}"><span style="width:12px;height:12px;border-radius:50%;background:${c.dot}"></span>${c.name}</button>`).join("");
    };
    const run = () => {
      const q = input.value.trim().toLowerCase();
      $('[data-a="clear"]', el).classList.toggle("hidden", !q);
      const terms = q.split(/\s+/).filter(Boolean);
      const active = terms.length || f.type || f.label || f.color;
      if (!active) { res.innerHTML = `<div class="empty"><div class="art">${icon("search")}</div><h2>Find anything</h2><p>Search titles and text, or tap a filter.</p></div>`; return; }
      const list = [...Store.notes.values()].filter(n => {
        if (n.deleted || n.trashedAt) return false;
        const hay = ((n.title || "") + "\n" + (n.plain || "")).toLowerCase();
        if (!terms.every(t => hay.includes(t))) return false;
        const media = Object.values(n.media || {});
        if (f.type === "image" && !media.some(m => m.kind === "image")) return false;
        if (f.type === "file" && !media.some(m => m.kind === "file")) return false;
        if (f.type === "check" && !/class="checklist"/.test(n.body)) return false;
        if (f.type === "remind" && !n.reminderAt) return false;
        if (f.type === "link" && !/<a href/.test(n.body)) return false;
        if (f.label && !(n.labels || []).includes(f.label)) return false;
        if (f.color && n.color !== f.color) return false;
        return true;
      }).sort((a, b) => b.updatedAt - a.updatedAt);
      if (!list.length) { res.innerHTML = `<div class="empty"><div class="art">${icon("search")}</div><h2>No matches</h2><p>Try a different word or filter.</p></div>`; return; }
      res.innerHTML = `<div class="sect">${list.length} result${list.length === 1 ? "" : "s"}</div><div class="listv">` + list.map(n => {
        let html = cardHTML(n);
        if (terms.length) html = highlight(html, terms);
        return html;
      }).join("") + "</div>";
      wireCards(res, true);
    };
    drawFilters();
    run();
    input.addEventListener("input", U.debounce(run, 120));
    el.onclick = e => {
      const b = e.target.closest("[data-a], [data-k]");
      if (!b) return;
      if (b.dataset.a === "back") el.closeLayer();
      else if (b.dataset.a === "clear") { input.value = ""; run(); input.focus(); }
      else if (b.dataset.k) { f[b.dataset.k] = f[b.dataset.k] === b.dataset.v ? "" : b.dataset.v; drawFilters(); run(); }
    };
    setTimeout(() => input.focus(), 260);
    S.refreshSearch = run;
  }

  function highlight(html, terms) {
    const re = new RegExp("(" + terms.map(t => t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|") + ")", "gi");
    return html.replace(/(<(?:h3|div class="(?:tx|ck|ck done)")>)([^<]*)/g, (m, tag, text) => tag + text.replace(re, "<mark>$1</mark>"));
  }

  // ================================================================ settings

  function openSettings() {
    const el = h(`<div><div class="bar"><button class="ib" data-a="back" aria-label="Back">${icon("back")}</button><div class="title">Settings</div></div>
      <div class="scroll"><div class="set" id="setBody"></div></div></div>`);
    openLayer(el);
    el.onclick = e => { const b = e.target.closest('[data-a="back"]'); if (b) el.closeLayer(); };
    drawSettings(el);
  }

  function drawSettings(el) {
    const u = S.user || {};
    const p = S.prefs;
    const i = S.info;
    const lock = Native.get("lockInfo") || {};
    const alarm = Native.get("alarmInfo") || {};
    const seg = (key, opts) => `<div class="segs" data-pref="${key}">${opts.map(([v, label, ic]) => `<button class="${p[key] === v ? "on" : ""}" data-v="${v}">${ic ? icon(ic) : ""}${label}</button>`).join("")}</div>`;
    const toggle = (key, on) => `<span class="sw-toggle${on ? " on" : ""}" data-tog="${key}"></span>`;
    const trashCount = visibleNotes({ type: "trash" }).length;
    const cloudBytes = (() => { const seen = new Map(); for (const n of Store.notes.values()) if (!n.deleted) for (const [id, m] of Object.entries(n.media || {})) seen.set(id, m.size || 0); return [...seen.values()].reduce((a, b) => a + b, 0); })();
    $("#setBody", el).innerHTML = `
      ${u.guest ? `<div class="acct">
        <div class="who">${avatar(u, "lg")}<div style="min-width:0"><div class="nm">Guest</div><div class="em">Notes are saved on this phone only</div></div></div>
        <div class="banner">${icon("info")}<div>Guest notes aren't backed up and are deleted if you uninstall the app. Sign in with Google to keep them safe and use them on your other phones.</div></div>
        <div class="row2"><button class="btn primary" data-s="gsign">Sign in with Google</button><button class="btn ghost" data-s="leaveguest">${icon("logout")}Leave</button></div>
      </div>` : `<div class="acct">
        <div class="who">${avatar(u, "lg")}<div style="min-width:0"><div class="nm">${esc(u.name || "Your account")}</div><div class="em">${esc(u.email || "")}</div></div></div>
        <div class="row2"><button class="btn soft" data-s="switch">${icon("switch")}Switch account</button><button class="btn ghost" data-s="signout">${icon("logout")}Sign out</button></div>
      </div>`}

      <div class="grp">Sync</div>
      <div class="box">
        ${u.guest ? `<div class="srow">${icon("cloudoff")}<div class="tx"><div class="t1">Not syncing</div><div class="t2" id="setSync"></div></div></div>` : `
        <div class="srow">${icon("cloud")}<div class="tx"><div class="t1">Cloud sync</div><div class="t2" id="setSync"></div></div><button class="btn soft" data-s="sync" style="height:38px">Sync now</button></div>
        <div class="srow">${icon("shield")}<div class="tx"><div class="t2">Notes and images are stored in your own private space in the cloud. Only you can read them, on any phone you sign in on.</div></div></div>`}
      </div>

      <div class="grp">Appearance</div>
      <div class="box">
        <div class="srow col"><div class="t1">Theme</div>${seg("theme", [["system", "System", "phone"], ["dark", "Dark", "moon"], ["light", "Light", "sun"]])}</div>
        <div class="srow col"><div class="t1">Layout</div>${seg("layout", [["grid", "Grid", "grid"], ["list", "List", "list"]])}</div>
        <div class="srow col"><div class="t1">Text size</div>${seg("text", [["sm", "Small"], ["md", "Default"], ["lg", "Large"], ["xl", "Larger"]])}</div>
      </div>

      <div class="grp">Privacy & security</div>
      <div class="box">
        <button class="srow" data-s="lock">${icon(p.lock && p.lockMethod === "pin" ? "lock" : "finger")}<div class="tx"><div class="t1">App lock</div><div class="t2">${!p.lock ? "Ask for a PIN or fingerprint when the app opens"
          : p.lockMethod === "pin" ? "On · 4-digit PIN" + (p.lockBio ? " or fingerprint" : "") : "On · fingerprint, face or screen lock"}</div></div>${toggle("lock", p.lock)}</button>
        ${p.lock ? `
        <button class="srow" data-s="lockmethod">${icon("settings")}<div class="tx"><div class="t1">Unlock with</div><div class="t2">${p.lockMethod === "pin" ? "4-digit PIN" : "Fingerprint, face or screen lock"}</div></div>${icon("chev")}</button>
        ${p.lockMethod === "pin" ? `<button class="srow" data-s="changepin">${icon("edit")}<div class="tx"><div class="t1">Change PIN</div></div>${icon("chev")}</button>
        ${lock.available ? `<button class="srow" data-s="lockbio">${icon("finger")}<div class="tx"><div class="t1">Also unlock with fingerprint</div><div class="t2">Or face or screen lock, as set up on this phone</div></div>${toggle("lockBio", p.lockBio)}</button>` : ""}` : ""}
        <div class="srow col"><div class="t1">Lock after leaving the app</div>${seg("lockAfter", [[0, "Immediately"], [60000, "1 min"], [300000, "5 min"], [1800000, "30 min"]])}</div>` : ""}
        <button class="srow" data-s="recents">${icon("eye")}<div class="tx"><div class="t1">Hide content in recent apps</div><div class="t2">Also blocks screenshots</div></div>${toggle("hideRecents", p.hideRecents)}</button>
      </div>

      <div class="grp">Reminders</div>
      <div class="box">
        <button class="srow" data-s="notif">${icon("bell")}<div class="tx"><div class="t1">Notifications</div><div class="t2">${alarm.notifications === false ? "Off. Tap to allow reminder notifications" : "Allowed"}</div></div></button>
        <button class="srow" data-s="exact">${icon("clock")}<div class="tx"><div class="t1">On-time reminders</div><div class="t2">${alarm.exact === false ? "Reminders may arrive a few minutes late. Tap to allow exact timing" : "Reminders arrive exactly on time"}</div></div></button>
      </div>

      <div class="grp">Backup & restore</div>
      <div class="box">
        <button class="srow" data-s="export">${icon("download")}<div class="tx"><div class="t1">Export a backup</div><div class="t2">Saves all notes, labels, images and files in one .zip file</div></div></button>
        <button class="srow" data-s="import">${icon("upload")}<div class="tx"><div class="t1">Restore from a backup</div><div class="t2">Adds notes from a backup file; newer versions win</div></div></button>
      </div>

      <div class="grp">Storage</div>
      <div class="box">
        <div class="srow">${icon("phone")}<div class="tx"><div class="t1">On this phone</div><div class="t2" id="stLocal">Checking…</div></div><button class="btn ghost" data-s="clearcache" style="height:38px">Free up</button></div>
        ${u.guest ? "" : `<div class="srow">${icon("db")}<div class="tx"><div class="t1">In your cloud</div><div class="t2">${U.size(cloudBytes)} of images and files</div></div><button class="btn ghost" data-s="cleanup" style="height:38px">Clean up</button></div>`}
        <button class="srow" data-s="trash">${icon("trash")}<div class="tx"><div class="t1">Empty Trash</div><div class="t2">${trashCount} note(s) in Trash</div></div></button>
      </div>

      <div class="grp">About</div>
      <div class="box">
        <button class="srow" data-s="update">${icon("sparkle")}<div class="tx"><div class="t1">${esc(appName())} ${esc(i.versionName || "")}</div><div class="t2" id="upd">Tap to check for updates</div></div></button>
        <button class="srow" data-s="copysha">${icon("info")}<div class="tx"><div class="t1">App signing details</div><div class="t2 mono">${esc(i.package || "")}<br>SHA-1 ${esc(i.sha1 || "unknown")}</div></div>${icon("copy")}</button>
        ${u.guest ? `<button class="srow danger" data-s="deleteguest">${icon("trash")}<div class="tx"><div class="t1">Delete guest notes</div><div class="t2">Erase everything you made as a guest from this phone</div></div></button>`
          : `<button class="srow danger" data-s="delete">${icon("trash")}<div class="tx"><div class="t1">Delete account</div><div class="t2">Erase all your notes, images and your account from the cloud</div></div></button>`}
      </div>`;
    updateSyncUI();
    Native.call("storage").then(r => {
      const t = $("#stLocal", el);
      if (t) t.textContent = U.size(r.localBytes) + " in " + r.localFiles + " file(s)" + (r.pending ? " · " + r.pending + " waiting to upload" : "");
    }).catch(() => { const t = $("#stLocal", el); if (t) t.textContent = "Unknown"; });

    $("#setBody", el).onclick = async e => {
      const sg = e.target.closest(".segs button");
      if (sg) {
        const key = sg.parentNode.dataset.pref;
        const raw = sg.dataset.v;
        p[key] = key === "lockAfter" ? +raw : raw;
        savePrefs();
        if (key === "theme" || key === "text") applyTheme();
        if (key === "lockAfter") saveLock();
        if (key === "layout") renderHome();
        drawSettings(el);
        return;
      }
      const b = e.target.closest("[data-s]");
      if (!b) return;
      const a = b.dataset.s;
      if (a === "sync") { const ok = await Sync.run(); toast(ok ? "Everything is synced" : (Sync.status.message || "Couldn't sync")); }
      else if (a === "switch") signOut(true);
      else if (a === "signout") { if (await confirmSheet({ title: "Sign out?", text: "Your notes stay safe in your cloud. They'll be removed from this phone until you sign in again.", ok: "Sign out" })) signOut(false); }
      else if (a === "gsign") upgradeGuest();
      else if (a === "leaveguest") leaveGuestMode();
      else if (a === "deleteguest") deleteGuestData();
      else if (a === "lock") {
        if (!p.lock) {
          await chooseLockMethod();
        } else {
          if (!(await confirmIdentity("Turn off app lock"))) return;
          Object.assign(p, { lock: false, lockMethod: "device", lockBio: false });
          saveLock();
          toast("App lock is off");
        }
        drawSettings(el);
      }
      else if (a === "lockmethod") {
        if (!(await confirmIdentity("Change how you unlock"))) return;
        await chooseLockMethod();
        drawSettings(el);
      }
      else if (a === "changepin") {
        if (!(await confirmIdentity("Enter your current PIN"))) return;
        const pin = await pinPad({ mode: "setup", title: "Choose a new PIN" });
        if (pin) toast("PIN changed");
      }
      else if (a === "lockbio") {
        if (!p.lockBio) {
          try { await Native.call("unlock", "Use fingerprint to unlock " + appName()); } catch (x) { if (x.code !== "cancelled") toast(x.message); return; }
        }
        p.lockBio = !p.lockBio;
        saveLock();
        drawSettings(el);
      }
      else if (a === "recents") { p.hideRecents = !p.hideRecents; saveLock(); drawSettings(el); }
      else if (a === "notif") { try { const r = await Native.call("notifications"); toast(r.granted ? "Notifications are on" : "Notifications are off"); } catch (x) { toast(x.message); } drawSettings(el); }
      else if (a === "exact") { Native.send("openAlarmSettings"); }
      else if (a === "export") exportBackup();
      else if (a === "import") importBackup(el);
      else if (a === "clearcache") {
        if (!(await confirmSheet({ title: "Free up space?", text: "Images and files that are already in your cloud are removed from this phone. They download again when you open them.", ok: "Free up" }))) return;
        try { const r = await Native.call("clearCache"); toast("Freed " + U.size(r.freed)); } catch (x) { toast(x.message); }
        drawSettings(el);
      }
      else if (a === "cleanup") {
        const used = new Set();
        for (const n of Store.notes.values()) if (!n.deleted) Object.keys(n.media || {}).forEach(k => used.add(k));
        if (Store.unsynced) { await Sync.run(); }
        if (Store.unsynced) { toast("Sync first, then clean up"); return; }
        try { const r = await Native.call("mediaCleanup", { used: [...used] }); toast(r.removed ? "Removed " + r.removed + " unused file(s), " + U.size(r.bytes) : "No unused files found"); }
        catch (x) { toast(x.message); }
      }
      else if (a === "trash") { await emptyTrash(); drawSettings(el); }
      else if (a === "update") checkUpdate(el);
      else if (a === "copysha") { Native.send("copyText", (i.package || "") + "\nSHA-1: " + (i.sha1 || "")); toast("Copied"); }
      else if (a === "delete") deleteAccount();
    };
  }

  async function checkUpdate(el) {
    const t = $("#upd", el);
    t.textContent = "Checking…";
    try {
      const r = await Native.call("checkUpdate");
      if (r.versionCode > (S.info.versionCode || 0)) {
        t.innerHTML = `<b style="color:var(--accent)">Version ${esc(r.versionName)} is available</b> · tap to download`;
        $('[data-s="update"]', el).dataset.s = "download";
        $('[data-s="download"]', el).onclick = ev => { ev.stopPropagation(); Native.send("openUrl", r.url); };
      } else {
        t.textContent = "You have the latest version";
      }
    } catch (e) {
      t.textContent = e.message || "Couldn't check for updates";
    }
  }

  async function exportBackup() {
    toast("Preparing backup…");
    const notes = [...Store.notes.values()].filter(n => !n.deleted).map(n => ({
      id: n.id, title: n.title, body: n.body, plain: n.plain, color: n.color, pinned: n.pinned, archived: n.archived,
      trashedAt: n.trashedAt, labels: n.labels, folder: n.folder, reminderAt: n.reminderAt, media: n.media,
      createdAt: n.createdAt, updatedAt: n.updatedAt }));
    const labels = [...Store.labels.values()].filter(l => !l.deleted).map(l => ({ id: l.id, name: l.name, kind: l.kind, color: l.color, position: l.position, updatedAt: l.updatedAt }));
    try {
      const r = await Native.call("exportBackup", { app: "notes", format: 1, exportedAt: new Date().toISOString(), account: S.user.email, notes, labels });
      if (r.cancelled) return;
      toast("Backup saved" + (r.missing ? " (" + r.missing + " file(s) couldn't be included)" : ""));
    } catch (e) { toast(e.message || "Backup failed"); }
  }

  async function importBackup(el) {
    try {
      const r = await Native.call("importBackup");
      if (r.cancelled) return;
      if (!r.data || r.data.app !== "notes") throw new Error("That isn't a backup from this app.");
      const res = await Store.importBackup(r.data);
      toast("Restored: " + res.added + " new, " + res.updated + " updated");
      drawSettings(el);
    } catch (e) { toast(e.message || "Restore failed"); }
  }

  async function deleteAccount() {
    const ok = await confirmSheet({ title: "Delete your account?", text: "All your notes, labels, images and files will be erased from the cloud and from this phone. This can't be undone.", ok: "Continue", danger: true });
    if (!ok) return;
    const typed = await promptSheet({ title: "Type DELETE to confirm", placeholder: "DELETE", ok: "Delete everything" });
    if (!typed || typed.toUpperCase() !== "DELETE") { if (typed !== null) toast("Account not deleted"); return; }
    toast("Deleting…");
    try {
      await Native.call("deleteAccount");
      const uid = S.user.id;
      $$(".layer").forEach(l => l.remove());
      S.stack = [];
      await Store.close();
      await DB.destroy(uid);
      renderSignin();
      toast("Your account and notes were deleted");
    } catch (e) { toast(e.message || "Couldn't delete the account"); }
  }

  // ================================================================ lock screen

  let lockEl = null, pinLockOpen = false;
  async function showLock() {
    if (lockEl || pinLockOpen) return;
    if (S.prefs.lockMethod === "pin") {
      pinLockOpen = true;
      await pinPad({ mode: "unlock" });
      pinLockOpen = false;
      return;
    }
    lockEl = h(`<div class="lock"><svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg><h2>${esc(appName())} is locked</h2>
      <p>Unlock to see your notes</p><button class="btn primary">${icon("finger")}Unlock</button></div>`);
    document.body.appendChild(lockEl);
    const go = async () => {
      try {
        await Native.call("unlock", "Unlock " + appName());
        if (lockEl) { lockEl.remove(); lockEl = null; }
      } catch (e) {
        if (e.code !== "cancelled") toast(e.message || "Couldn't unlock");
      }
    };
    $("button", lockEl).onclick = go;
    setTimeout(go, 250);
  }

  /** Sheet: choose PIN or fingerprint/screen lock, then set it up. Resolves the method or null. */
  function chooseLockMethod() {
    const lock = Native.get("lockInfo") || {};
    return new Promise(resolve => {
      let done = false;
      openSheet(`<h3>Choose how to unlock</h3><p class="sub">You'll be asked each time you open ${esc(appName())}.</p>
        <button class="mi" data-m="pin">${icon("lock")}<span class="tx2"><b>4-digit PIN</b><small>A PIN just for this app</small></span></button>
        <button class="mi" data-m="device"${lock.available ? "" : " disabled"}>${icon("finger")}<span class="tx2"><b>Fingerprint or screen lock</b>
          <small>${lock.available ? "Your phone's fingerprint, face, pattern or PIN" : "Set up a screen lock in Android Settings first"}</small></span></button>`, (el, close) => {
        el.onclick = async e => {
          const b = e.target.closest("[data-m]");
          if (!b || b.disabled) return;
          done = true;
          close();
          const p = S.prefs;
          if (b.dataset.m === "pin") {
            const pin = await pinPad({ mode: "setup", title: "Create a 4-digit PIN" });
            if (!pin) { resolve(null); return; }
            Object.assign(p, { lock: true, lockMethod: "pin", lockBio: false });
          } else {
            try { await Native.call("unlock", "Turn on app lock"); }
            catch (x) { if (x.code !== "cancelled") toast(x.message); resolve(null); return; }
            Object.assign(p, { lock: true, lockMethod: "device", lockBio: false });
          }
          saveLock();
          toast("App lock is on");
          resolve(p.lockMethod);
          const set = $(".layer #setBody");
          if (set) drawSettings(set.closest(".layer"));
        };
        const mo = new MutationObserver(() => { if (!el.isConnected) { mo.disconnect(); if (!done) resolve(null); } });
        mo.observe(document.body, { childList: true });
      });
    });
  }

  /** Asks for the current PIN (or fingerprint/screen lock) before changing lock settings. */
  async function confirmIdentity(reason) {
    const p = S.prefs;
    if (!p.lock) return true;
    if (p.lockMethod === "pin") return !!(await pinPad({ mode: "verify", title: reason || "Enter your PIN" }));
    try { await Native.call("unlock", reason || "Confirm it's you"); return true; }
    catch (x) { if (x.code !== "cancelled") toast(x.message); return false; }
  }

  /**
   * Full-screen PIN pad.
   *   mode "unlock": the lock screen (can't be dismissed; Back leaves the app)
   *   mode "verify": confirm the current PIN (resolves true, or null if cancelled)
   *   mode "setup":  enter a new PIN twice and save it (resolves the PIN, or null)
   */
  function pinPad(o) {
    return new Promise(resolve => {
      const info = Native.get("lockInfo") || {};
      const bio = o.mode !== "setup" && S.prefs.lockBio && info.available;
      const el = h(`<div class="pinpad" role="dialog" aria-label="PIN">
        <div class="pp-top">${o.mode === "unlock" ? "" : `<button class="ib" data-k="cancel" aria-label="Cancel">${icon("close")}</button>`}</div>
        <div class="pp-head"><svg class="mark" viewBox="0 0 64 64"><use href="#logo"/></svg>
          <h2 class="pp-title"></h2><p class="sub pp-sub"></p>
          <div class="dots" aria-hidden="true"><i></i><i></i><i></i><i></i></div>
          <p class="msg" aria-live="polite"></p></div>
        <div class="keys">${[1, 2, 3, 4, 5, 6, 7, 8, 9].map(d => `<button type="button" data-k="${d}">${d}</button>`).join("")}
          ${bio ? `<button type="button" data-k="bio" class="fn" aria-label="Use fingerprint">${icon("finger")}</button>` : "<span></span>"}
          <button type="button" data-k="0">0</button>
          <button type="button" data-k="del" class="fn" aria-label="Delete">${icon("back")}</button></div>
        <div class="pp-foot">${o.mode === "setup" ? "" : `<button type="button" class="link" data-k="forgot">Forgot PIN?</button>`}</div></div>`);
      document.body.appendChild(el);
      const title = $(".pp-title", el), sub = $(".pp-sub", el), msg = $(".msg", el), dotsBox = $(".dots", el), dots = $$(".dots i", el);
      let entry = "", first = null, busy = false, waitTimer = 0, closed = false;
      const text = (t, st) => { title.textContent = t; sub.textContent = st || ""; };
      if (o.mode === "setup") text(o.title || "Create a 4-digit PIN", "You'll enter it each time you open the app");
      else if (o.mode === "unlock") text(appName() + " is locked", "Enter your PIN");
      else text(o.title || "Enter your PIN", "");
      const paint = () => dots.forEach((d, i) => d.classList.toggle("on", i < entry.length));
      const onBack = () => {
        if (o.mode === "unlock") { backEntry = pushBack(onBack); Native.send("exit"); }
        else finish(null);
      };
      let backEntry = pushBack(onBack);
      const onKey = e => { if (/^[0-9]$/.test(e.key)) press(e.key); else if (e.key === "Backspace") press("del"); };
      document.addEventListener("keydown", onKey);
      function finish(v) {
        if (closed) return;
        closed = true;
        clearInterval(waitTimer);
        dropBack(backEntry);
        document.removeEventListener("keydown", onKey);
        el.classList.add("out");
        setTimeout(() => el.remove(), 200);
        resolve(v);
      }
      function shake() {
        dotsBox.classList.remove("shake");
        void dotsBox.offsetWidth;
        dotsBox.classList.add("shake");
        haptic();
      }
      function startWait(secs) {
        clearInterval(waitTimer);
        let left = secs;
        el.classList.add("wait");
        const tick = () => {
          if (left <= 0) { clearInterval(waitTimer); el.classList.remove("wait"); msg.textContent = ""; return; }
          msg.textContent = "Too many wrong tries. Try again in " + (left >= 60 ? Math.ceil(left / 60) + " min" : left + " s") + ".";
          left--;
        };
        tick();
        waitTimer = setInterval(tick, 1000);
      }
      if (o.mode !== "setup" && info.wait) startWait(info.wait);
      async function complete() {
        busy = true;
        const pin = entry;
        if (o.mode === "setup") {
          if (!first) {
            first = pin; entry = ""; paint();
            text("Enter it again", "To make sure it's right");
            msg.textContent = "";
          } else if (pin !== first) {
            first = null; entry = ""; shake(); setTimeout(paint, 250);
            text(o.title || "Create a 4-digit PIN", "");
            msg.textContent = "The PINs didn't match. Try again.";
          } else {
            try { await Native.call("setPin", pin); finish(pin); return; }
            catch (e) { msg.textContent = e.message; first = null; entry = ""; paint(); }
          }
          busy = false;
          return;
        }
        let r;
        try { r = await Native.call("verifyPin", pin); } catch (e) { r = { ok: false, error: e.message }; }
        if (r.ok) { finish(true); return; }
        entry = "";
        shake();
        setTimeout(paint, 250);
        if (r.wait) startWait(r.wait);
        else msg.textContent = r.error || ("Wrong PIN." + (r.left ? " " + r.left + (r.left === 1 ? " try" : " tries") + " left before a short wait." : ""));
        busy = false;
      }
      async function press(k) {
        if (busy || closed) return;
        if (k === "cancel") { finish(null); return; }
        if (k === "forgot") { if (await forgotPin()) finish(true); return; }
        if (k === "bio") {
          try { await Native.call("unlock", "Unlock " + appName()); finish(true); }
          catch (e) { if (e.code !== "cancelled") msg.textContent = e.message; }
          return;
        }
        if (el.classList.contains("wait")) return;
        if (k === "del") { entry = entry.slice(0, -1); paint(); return; }
        if (/^[0-9]$/.test(k) && entry.length < 4) {
          entry += k;
          paint();
          if (entry.length === 1 && o.mode !== "setup") msg.textContent = "";
          if (entry.length === 4) setTimeout(complete, 120);
        }
      }
      el.addEventListener("click", e => { const b = e.target.closest("[data-k]"); if (b) press(b.dataset.k); });
      if (bio && o.mode === "unlock") setTimeout(() => press("bio"), 350);
    });
  }

  /** "Forgot PIN?": confirm it's the owner, then choose a new PIN. Resolves true when the app may open. */
  async function forgotPin() {
    const lock = Native.get("lockInfo") || {};
    const google = !!(S.user && !S.user.guest);
    const choice = await new Promise(resolve => {
      let done = false;
      openSheet(`<h3>Forgot your PIN?</h3><p class="sub">Confirm it's you, then choose a new PIN.</p>
        ${lock.available ? `<button class="mi" data-f="device">${icon("finger")}<span class="tx2"><b>Use your phone's screen lock</b><small>Fingerprint, face, pattern or phone PIN</small></span></button>` : ""}
        ${google ? `<button class="mi" data-f="google">${icon("user")}<span class="tx2"><b>Confirm with Google</b><small>${esc(S.user.email)}</small></span></button>` : ""}
        ${!lock.available && !google ? `<p class="sub">This phone has no screen lock and you're using the app as a guest, so it can't check it's you. The only way back in is to delete the guest notes and start again.</p>
          <div class="acts"><button class="btn danger" data-f="reset">Delete guest notes</button></div>` : ""}`, (el, close) => {
        el.onclick = e => { const b = e.target.closest("[data-f]"); if (!b) return; done = true; close(); resolve(b.dataset.f); };
        const mo = new MutationObserver(() => { if (!el.isConnected) { mo.disconnect(); if (!done) resolve(null); } });
        mo.observe(document.body, { childList: true });
      }, { top: true });
    });
    if (!choice) return false;
    if (choice === "reset") {
      const sure = await confirmSheet({ title: "Delete everything?", text: "All guest notes, images and files on this phone will be erased. This can't be undone.", ok: "Delete everything", danger: true, top: true });
      if (!sure) return false;
      Object.assign(S.prefs, { lock: false, lockMethod: "device", lockBio: false });
      saveLock();
      await wipeGuest();
      return true;
    }
    try { await Native.call("verifyOwner", choice); }
    catch (e) { if (e.code !== "cancelled") toast(e.message || "Couldn't confirm it's you"); return false; }
    const pin = await pinPad({ mode: "setup", title: "Choose a new PIN" });
    if (pin) toast("New PIN set");
    else {
      Object.assign(S.prefs, { lock: false, lockMethod: "device", lockBio: false });
      saveLock();
      toast("App lock is off. You can turn it on again in Settings.");
    }
    return true;
  }

  // ================================================================ start

  window.addEventListener("resize", U.debounce(() => { if (S.prefs.layout === "grid") refreshList(); }, 200));
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "visible" && S.user) Sync.soon(300); });
  Store.on("change", () => { if (S.refreshSearch && $(".srch")) S.refreshSearch(); });

  boot();
})();
