/* Notes and labels in memory + on the phone (Store), and two-way cloud sync with Supabase (Sync).
   Every change is saved on the phone first and marked "dirty"; Sync uploads dirty items, then
   downloads anything changed on other devices since the last sync. */
(function () {
  "use strict";

  const PAGE = 500;
  const OVERLAP_MS = 120000;     // re-read the last two minutes, in case a write committed late
  const TRASH_DAYS = 30;
  const now = () => Date.now();
  const iso = ms => (ms ? new Date(ms).toISOString() : null);
  const ms = s => (s ? Date.parse(s) : null);
  const uuid = () => (crypto.randomUUID ? crypto.randomUUID() :
    "10000000-1000-4000-8000-100000000000".replace(/[018]/g, c =>
      (c ^ (crypto.getRandomValues(new Uint8Array(1))[0] & (15 >> (c / 4)))).toString(16)));

  // ------------------------------------------------------------------ Store

  const listeners = {};
  function emit(name, data) { (listeners[name] || []).forEach(fn => { try { fn(data); } catch (e) { console.error(e); } }); }

  const Store = {
    uid: "",
    notes: new Map(),
    labels: new Map(),
    on(name, fn) { (listeners[name] = listeners[name] || []).push(fn); },
    uuid,

    async init(uid) {
      this.uid = uid;
      await DB.open(uid);
      const [notes, labels] = await Promise.all([DB.all("notes"), DB.all("labels")]);
      this.notes = new Map(notes.map(n => [n.id, n]));
      this.labels = new Map(labels.map(l => [l.id, l]));
      emit("change", { all: true });
    },

    async close() {
      DB.close();
      this.uid = "";
      this.notes = new Map();
      this.labels = new Map();
    },

    blank(fields) {
      const t = now();
      return Object.assign({
        id: uuid(), title: "", body: "", plain: "", color: "", pinned: false, archived: false,
        trashedAt: null, labels: [], folder: null, reminderAt: null, media: {},
        createdAt: t, updatedAt: t, deleted: false,
        rev: 0, crev: 0, mrev: 0, dirty: false, cdirty: false, mdirty: false, ver: 0, syncedAt: ""
      }, fields || {});
    },

    /** Saves a note. content=true when the title, text or attachments changed. */
    async save(note, content) {
      note.ver = (note.ver || 0) + 1;
      note.dirty = true;
      if (content) note.cdirty = true;
      note.updatedAt = now();
      this.notes.set(note.id, note);
      await DB.put("notes", note);
      emit("change", { ids: [note.id] });
      Sync.soon();
    },

    /** Changes settings (pin, colour, archive, labels…) of several notes at once. */
    async patch(ids, fields) {
      const changed = [];
      for (const id of ids) {
        const n = this.notes.get(id);
        if (!n || n.deleted) continue;
        const f = typeof fields === "function" ? fields(n) : fields;
        if (!f) continue;
        Object.assign(n, f);
        n.ver = (n.ver || 0) + 1;
        n.dirty = true;
        n.mdirty = true;
        n.updatedAt = now();
        changed.push(n);
      }
      if (!changed.length) return;
      await DB.putMany("notes", changed);
      emit("change", { ids: changed.map(n => n.id) });
      Sync.soon();
    },

    trash(ids) { return this.patch(ids, { trashedAt: now(), pinned: false, reminderAt: null }); },
    restore(ids) { return this.patch(ids, { trashedAt: null }); },

    /** Deletes notes for good (from Trash), here and on every device. */
    async purge(ids) {
      const gone = [], keep = [], mediaIds = [];
      for (const id of ids) {
        const n = this.notes.get(id);
        if (!n) continue;
        mediaIds.push(...Object.keys(n.media || {}));
        if (!n.rev) { gone.push(n); continue; }   // never reached the cloud
        Object.assign(n, { deleted: true, title: "", body: "", plain: "", media: {}, labels: [], folder: null,
          reminderAt: null, pinned: false, archived: false, trashedAt: null, color: "",
          dirty: true, cdirty: false, ver: (n.ver || 0) + 1, updatedAt: now() });
        keep.push(n);
      }
      gone.forEach(n => this.notes.delete(n.id));
      await DB.delMany("notes", gone.map(n => n.id));
      await DB.putMany("notes", keep);
      this.dropMedia(mediaIds, true);
      emit("change", { ids });
      Sync.soon();
    },

    async emptyTrash() {
      const ids = [...this.notes.values()].filter(n => !n.deleted && n.trashedAt).map(n => n.id);
      if (ids.length) await this.purge(ids);
      return ids.length;
    },

    /** Notes in Trash for more than 30 days are deleted for good. */
    async purgeOldTrash() {
      const limit = now() - TRASH_DAYS * 86400000;
      const ids = [...this.notes.values()].filter(n => !n.deleted && n.trashedAt && n.trashedAt < limit).map(n => n.id);
      if (ids.length) await this.purge(ids);
    },

    /** Deletes media that no remaining note uses. */
    dropMedia(ids, cloud) {
      if (!ids.length) return;
      const used = new Set();
      for (const n of this.notes.values()) if (!n.deleted) Object.keys(n.media || {}).forEach(k => used.add(k));
      const unused = [...new Set(ids)].filter(id => !used.has(id));
      if (unused.length) Native.send("mediaDelete", { ids: unused, cloud: !!cloud });
    },

    async saveLabel(label) {
      label.ver = (label.ver || 0) + 1;
      label.dirty = true;
      label.updatedAt = now();
      this.labels.set(label.id, label);
      await DB.put("labels", label);
      emit("change", { labels: true });
      Sync.soon();
    },

    newLabel(name, kind) {
      const list = [...this.labels.values()].filter(l => !l.deleted && l.kind === kind);
      return { id: uuid(), name, kind, color: "", position: list.length ? Math.max(...list.map(l => l.position || 0)) + 1 : 1,
        updatedAt: now(), deleted: false, rev: 0, dirty: false, ver: 0 };
    },

    async deleteLabel(id) {
      const l = this.labels.get(id);
      if (!l) return;
      if (l.kind === "folder") await this.patch([...this.notes.values()].filter(n => n.folder === id).map(n => n.id), { folder: null });
      else await this.patch([...this.notes.values()].filter(n => (n.labels || []).includes(id)).map(n => n.id),
        n => ({ labels: n.labels.filter(x => x !== id) }));
      if (!l.rev) {
        this.labels.delete(id);
        await DB.del("labels", id);
      } else {
        l.deleted = true;
        await this.saveLabel(l);
      }
      emit("change", { labels: true });
    },

    /** True while some change hasn't reached the cloud yet. */
    get unsynced() {
      let n = 0;
      for (const x of this.notes.values()) if (x.dirty) n++;
      for (const x of this.labels.values()) if (x.dirty) n++;
      return n;
    },

    /** Merges notes and labels from a backup file. Newer versions win; nothing is deleted. */
    async importBackup(data) {
      let added = 0, updated = 0;
      const notes = [], labels = [];
      for (const l of (data.labels || [])) {
        if (!l || !Sanitize.UUID.test(l.id) || l.deleted) continue;
        const cur = this.labels.get(l.id);
        if (cur && !cur.deleted && (cur.updatedAt || 0) >= (l.updatedAt || 0)) continue;
        labels.push(Object.assign({}, l, { rev: cur ? cur.rev : 0, dirty: true, ver: ((cur && cur.ver) || 0) + 1, deleted: false }));
      }
      for (const n of (data.notes || [])) {
        if (!n || !Sanitize.UUID.test(n.id) || n.deleted) continue;
        const cur = this.notes.get(n.id);
        if (cur && !cur.deleted && (cur.updatedAt || 0) >= (n.updatedAt || 0)) continue;
        const body = Sanitize.clean(n.body || "");
        notes.push(this.blank(Object.assign({}, n, {
          body, plain: Sanitize.plain(body), title: String(n.title || "").slice(0, 2000),
          rev: cur ? cur.rev : 0, crev: cur ? cur.crev : 0, mrev: cur ? cur.mrev : 0, dirty: true, cdirty: true, mdirty: true,
          ver: ((cur && cur.ver) || 0) + 1, deleted: false, syncedAt: cur ? cur.syncedAt : ""
        })));
        if (cur) updated++; else added++;
      }
      labels.forEach(l => this.labels.set(l.id, l));
      notes.forEach(n => this.notes.set(n.id, n));
      await DB.putMany("labels", labels);
      await DB.putMany("notes", notes);
      emit("change", { all: true });
      Sync.soon();
      return { added, updated };
    }
  };

  // ------------------------------------------------------------------ Sync

  let cfg = null;
  let token = null, tokenUntil = 0;
  let running = false, again = false, timer = 0, retryMs = 0, retryTimer = 0, current = null;
  let online = true;
  let guest = false;

  const Sync = {
    status: { state: "idle", message: "", at: 0 },
    lastSync: 0,

    configure(info) {
      cfg = info && info.supabaseUrl && info.supabaseKey
        ? { url: info.supabaseUrl.replace(/\/+$/, ""), key: info.supabaseKey } : null;
    },
    get configured() { return !!cfg; },

    /** Guests keep everything on the phone: nothing is ever uploaded. */
    setGuest(v) { guest = !!v; if (guest) setStatus("guest"); },
    get guest() { return guest; },

    setOnline(v) {
      const was = online;
      online = !!v;
      if (guest) return;
      if (online && !was) this.soon(300);
      if (!online) setStatus("offline");
    },

    forgetToken() { token = null; tokenUntil = 0; },

    soon(delay) {
      clearTimeout(timer);
      timer = setTimeout(() => this.run(), delay == null ? 1500 : delay);
    },

    /** Syncs now. If a sync is already running, it runs once more afterwards; the promise
        resolves (true = everything synced) when that finishes. */
    run() {
      if (guest) { setStatus("guest"); return Promise.resolve(true); }
      if (!Store.uid || !cfg) { setStatus(cfg ? "idle" : "off"); return Promise.resolve(false); }
      if (running) { again = true; return current; }
      current = this._run();
      return current;
    },

    async _run() {
      running = true;
      clearTimeout(retryTimer);
      setStatus("syncing");
      try {
        do {
          again = false;
          await once();
        } while (again);
        retryMs = 0;
        this.lastSync = now();
        await DB.setMeta("lastSync", this.lastSync);
        setStatus("ok");
        return true;
      } catch (e) {
        console.warn("sync", e);
        if (e.code === "offline") setStatus("offline");
        else if (e.code === "auth") setStatus("auth", e.message);
        else setStatus("error", e.message);
        if (e.code !== "auth") {
          retryMs = Math.min(retryMs ? retryMs * 2 : 15000, 300000);
          retryTimer = setTimeout(() => this.run(), retryMs);
        }
        return false;
      } finally {
        running = false;
      }
    }
  };

  function setStatus(state, message) {
    Sync.status = { state, message: message || "", at: now() };
    emit("status", Sync.status);
  }

  function err(message, code) { return Object.assign(new Error(message), { code: code || "" }); }

  async function getToken(force) {
    if (!force && token && now() < tokenUntil - 60000) return token;
    let r;
    try {
      r = await Native.call("token", force ? "true" : "false");
    } catch (e) {
      throw err(e.message || "Sign-in problem", e.code === "network" ? "offline" : (e.code === "auth" ? "auth" : ""));
    }
    token = r.token;
    tokenUntil = r.expiresAt || now() + 300000;
    return token;
  }

  async function api(path, opts) {
    opts = opts || {};
    for (let attempt = 0; attempt < 2; attempt++) {
      const t = await getToken(attempt > 0);
      let res;
      try {
        res = await fetch(cfg.url + path, {
          method: opts.method || "GET",
          headers: {
            apikey: cfg.key,
            Authorization: "Bearer " + t,
            "Content-Type": "application/json",
            Accept: "application/json"
          },
          body: opts.body ? JSON.stringify(opts.body) : undefined,
          cache: "no-store"
        });
      } catch (e) {
        throw err("No connection to the cloud", "offline");
      }
      if (res.status === 401 && attempt === 0) continue;
      if (res.ok) return res.status === 204 ? null : res.json();
      let body = {};
      try { body = await res.json(); } catch (e) { body = {}; }
      throw describe(res.status, body);
    }
    throw err("Your sign-in has expired. Sign in again to keep syncing.", "auth");
  }

  function describe(status, body) {
    const code = body.code || "";
    const msg = body.message || body.msg || body.error_description || body.error || "";
    if (status === 401) return err("Your sign-in has expired. Sign in again to keep syncing.", "auth");
    if (code === "PGRST202" || code === "PGRST205" || code === "42P01" || code === "42883" || /does not exist|Could not find/i.test(msg))
      return err("The cloud database isn't set up yet. Run supabase/setup.sql in your Supabase project (see README).", "setup");
    if (status === 402 || status === 540 || /paused/i.test(msg))
      return err("The Supabase project is paused. Open the Supabase dashboard and restore it.", "paused");
    if (status >= 500) return err("The cloud service had a problem (" + status + "). It will try again shortly.", "server");
    return err((msg || "Cloud error") + " (" + status + ")", "http");
  }

  // ---- Conversions between the phone's format and the database's

  function metaFromRow(r) {
    return {
      color: r.color || "", pinned: !!r.pinned, archived: !!r.archived, trashedAt: ms(r.trashed_at),
      labels: r.labels || [], folder: r.folder_id || null, reminderAt: ms(r.reminder_at),
      createdAt: ms(r.created_at) || now(), updatedAt: ms(r.updated_at) || now()
    };
  }

  function fromRow(r) {
    const body = Sanitize.clean(r.body || "");
    return Store.blank(Object.assign(metaFromRow(r), {
      id: r.id, title: r.title || "", body, plain: r.plain || Sanitize.plain(body), media: r.media || {},
      deleted: !!r.deleted, rev: r.rev, crev: r.crev, mrev: r.mrev || 0, syncedAt: r.synced_at,
      dirty: false, cdirty: false, mdirty: false, ver: 0
    }));
  }

  function toItem(n) {
    const content = !!(n.cdirty || !n.rev);
    const meta = !!(n.mdirty || !n.rev || n.deleted);
    const item = {
      id: n.id, color: n.color || "", pinned: !!n.pinned, archived: !!n.archived,
      trashed_at: iso(n.trashedAt), labels: n.labels || [], folder_id: n.folder || null,
      reminder_at: iso(n.reminderAt), created_at: iso(n.createdAt), updated_at: iso(n.updatedAt),
      deleted: !!n.deleted, base_rev: n.rev || null, base_crev: n.crev || null, base_mrev: n.mrev || null,
      content_dirty: content, meta_dirty: meta
    };
    if (content) Object.assign(item, { title: n.title || "", body: n.body || "", plain: n.plain || "", media: n.media || {} });
    return item;
  }

  function conflictCopy(n) {
    const t = now();
    return Store.blank({
      title: (n.title || "Untitled") + " (conflicted copy)", body: n.body, plain: n.plain, media: Object.assign({}, n.media),
      color: n.color, labels: (n.labels || []).slice(), folder: n.folder, archived: n.archived,
      createdAt: t, updatedAt: t, dirty: true, cdirty: true, ver: 1
    });
  }

  function* batches(list, maxItems, maxBytes) {
    let cur = [], size = 0;
    for (const x of list) {
      const s = JSON.stringify(x).length;
      if (cur.length && (cur.length >= maxItems || size + s > maxBytes)) { yield cur; cur = []; size = 0; }
      cur.push(x); size += s;
    }
    if (cur.length) yield cur;
  }

  // ---- One full sync: upload, then download

  async function once() {
    if (!online) throw err("Offline", "offline");
    await pushLabels();
    await pushNotes();
    await pull("labels", applyLabel);
    await pull("notes", applyNote);
    const images = [];
    for (const n of Store.notes.values()) {
      if (n.deleted || n.trashedAt) continue;
      for (const [id, m] of Object.entries(n.media || {})) if (m && m.kind === "image") images.push(id);
    }
    if (images.length) Native.send("mediaEnsure", images);
  }

  async function pushNotes() {
    const dirty = [...Store.notes.values()].filter(n => n.dirty).sort((a, b) => a.updatedAt - b.updatedAt);
    let conflicts = 0;
    for (const batch of batches(dirty, 50, 1500000)) {
      const sent = new Map(batch.map(n => [n.id, { ver: n.ver, crev: n.crev }]));
      const res = await api("/rest/v1/rpc/push_notes", { method: "POST", body: { items: batch.map(toItem) } });
      const put = [], del = [];
      for (const r of res || []) {
        const n = Store.notes.get(r.id);
        const s = sent.get(r.id);
        if (!n || !s) continue;
        const row = r.row || {};
        if (r.status === "ok") {
          if (row.deleted) { del.push(n.id); continue; }
          if ("body" in row && row.crev !== s.crev) {
            // We only sent settings; the text was changed on another device.
            if (n.cdirty) { put.push(conflictCopy(n)); conflicts++; }
            const body = Sanitize.clean(row.body || "");
            Object.assign(n, { title: row.title || "", body, plain: row.plain || Sanitize.plain(body), media: row.media || {}, cdirty: false });
          }
          n.rev = row.rev;
          n.crev = row.crev;
          n.mrev = row.mrev || 0;
          n.syncedAt = row.synced_at;
          if (n.ver === s.ver) {
            n.dirty = false;
            n.cdirty = false;
            n.mdirty = false;
            Object.assign(n, metaFromRow(row));
          }
          put.push(n);
        } else if (r.status === "conflict") {
          put.push(conflictCopy(n), fromRow(row));
          conflicts++;
        } else if (r.status === "gone") {
          if (n.cdirty && (n.title || n.plain)) { put.push(conflictCopy(n)); conflicts++; }
          del.push(n.id);
        }
      }
      await commit(put, del);
    }
    if (conflicts) emit("conflict", { count: conflicts });
  }

  async function pushLabels() {
    const dirty = [...Store.labels.values()].filter(l => l.dirty);
    for (const batch of batches(dirty, 400, 1000000)) {
      const sent = new Map(batch.map(l => [l.id, l.ver]));
      const items = batch.map(l => ({ id: l.id, name: l.name, kind: l.kind, color: l.color || "", position: l.position || 0,
        updated_at: iso(l.updatedAt), deleted: !!l.deleted, base_rev: l.rev || null }));
      const res = await api("/rest/v1/rpc/push_labels", { method: "POST", body: { items } });
      const put = [], del = [];
      for (const r of res || []) {
        const l = Store.labels.get(r.id);
        if (!l) continue;
        const row = r.row || {};
        if (row.deleted || r.status === "gone") { del.push(l.id); continue; }
        if (r.status === "stale" || sent.get(l.id) === l.ver) put.push(labelFromRow(row));
        else { l.rev = row.rev; put.push(l); }
      }
      del.forEach(id => Store.labels.delete(id));
      put.forEach(l => Store.labels.set(l.id, l));
      await DB.delMany("labels", del);
      await DB.putMany("labels", put);
      if (put.length || del.length) emit("change", { labels: true });
    }
  }

  function labelFromRow(r) {
    return { id: r.id, name: r.name || "", kind: r.kind || "label", color: r.color || "", position: r.position || 0,
      updatedAt: ms(r.updated_at) || now(), deleted: !!r.deleted, rev: r.rev, dirty: false, ver: 0 };
  }

  async function commit(put, del) {
    const dropped = [];
    for (const id of del) {
      const n = Store.notes.get(id);
      if (n) dropped.push(...Object.keys(n.media || {}));
      Store.notes.delete(id);
    }
    put.forEach(n => Store.notes.set(n.id, n));
    await DB.delMany("notes", del);
    await DB.putMany("notes", put);
    if (dropped.length) Store.dropMedia(dropped, false);
    if (put.length || del.length) emit("change", { ids: put.map(n => n.id).concat(del), remote: true });
  }

  function applyNote(r, put, del) {
    const n = Store.notes.get(r.id);
    if (n && n.dirty) return;                     // local edits are uploaded first
    if (n && (n.rev || 0) >= r.rev) return;       // already have this version
    if (r.deleted) { if (n) del.push(n.id); return; }
    put.push(fromRow(r));
  }

  function applyLabel(r, put, del) {
    const l = Store.labels.get(r.id);
    if (l && l.dirty) return;
    if (l && (l.rev || 0) >= r.rev) return;
    if (r.deleted) { if (l) del.push(l.id); return; }
    put.push(labelFromRow(r));
  }

  async function pull(table, apply) {
    const key = "cursor:" + table;
    const cursor = await DB.meta(key);
    let after = null;                                    // keyset position {ts, id}
    let from = cursor ? new Date(Date.parse(cursor) - OVERLAP_MS).toISOString() : null;
    let last = cursor || null;
    for (;;) {
      let q = "/rest/v1/" + table + "?select=*&order=synced_at.asc,id.asc&limit=" + PAGE;
      if (after) {
        q += "&or=" + encodeURIComponent('(synced_at.gt."' + after.ts + '",and(synced_at.eq."' + after.ts + '",id.gt.' + after.id + "))");
      } else if (from) {
        q += "&synced_at=gte." + encodeURIComponent(from);
      }
      const rows = await api(q);
      const put = [], del = [];
      for (const r of rows) apply(r, put, del);
      if (table === "notes") await commit(put, del);
      else {
        del.forEach(id => Store.labels.delete(id));
        put.forEach(l => Store.labels.set(l.id, l));
        await DB.delMany("labels", del);
        await DB.putMany("labels", put);
        if (put.length || del.length) emit("change", { labels: true, remote: true });
      }
      if (rows.length) {
        const z = rows[rows.length - 1];
        after = { ts: z.synced_at, id: z.id };
        if (!last || Date.parse(z.synced_at) >= Date.parse(last)) last = z.synced_at;
      }
      if (rows.length < PAGE) break;
    }
    if (last) await DB.setMeta(key, last);
  }

  window.Store = Store;
  window.Sync = Sync;
})();
