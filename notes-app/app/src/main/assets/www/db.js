/* Local storage on the phone (IndexedDB). One database per signed-in account, so notes work
   offline and different accounts never mix. */
(function () {
  "use strict";
  let db = null;
  let name = "";

  function req(r) {
    return new Promise((resolve, reject) => {
      r.onsuccess = () => resolve(r.result);
      r.onerror = () => reject(r.error);
    });
  }

  async function open(uid) {
    close();
    name = "notes-" + uid;
    const r = indexedDB.open(name, 1);
    r.onupgradeneeded = () => {
      const d = r.result;
      if (!d.objectStoreNames.contains("notes")) d.createObjectStore("notes", { keyPath: "id" });
      if (!d.objectStoreNames.contains("labels")) d.createObjectStore("labels", { keyPath: "id" });
      if (!d.objectStoreNames.contains("meta")) d.createObjectStore("meta");
    };
    db = await req(r);
    db.onversionchange = () => close();
  }

  function close() {
    if (db) { try { db.close(); } catch (e) { /* already closed */ } }
    db = null;
  }

  function store(s, mode) {
    if (!db) throw new Error("Storage isn't open");
    return db.transaction(s, mode).objectStore(s);
  }

  function done(tx) {
    return new Promise((resolve, reject) => {
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
      tx.onabort = () => reject(tx.error || new Error("Storage write was cancelled"));
    });
  }

  const all = s => req(store(s, "readonly").getAll());
  const get = (s, k) => req(store(s, "readonly").get(k));

  async function put(s, value) {
    const tx = db.transaction(s, "readwrite");
    tx.objectStore(s).put(value);
    return done(tx);
  }

  async function putMany(s, values) {
    if (!values.length) return;
    const tx = db.transaction(s, "readwrite");
    const os = tx.objectStore(s);
    values.forEach(v => os.put(v));
    return done(tx);
  }

  async function del(s, key) {
    const tx = db.transaction(s, "readwrite");
    tx.objectStore(s).delete(key);
    return done(tx);
  }

  async function delMany(s, keys) {
    if (!keys.length) return;
    const tx = db.transaction(s, "readwrite");
    const os = tx.objectStore(s);
    keys.forEach(k => os.delete(k));
    return done(tx);
  }

  const meta = k => get("meta", k);

  async function setMeta(k, v) {
    const tx = db.transaction("meta", "readwrite");
    tx.objectStore("meta").put(v, k);
    return done(tx);
  }

  /** Removes an account's local copy (after sign-out). */
  async function destroy(uid) {
    if (name === "notes-" + uid) close();
    await new Promise(resolve => {
      const r = indexedDB.deleteDatabase("notes-" + uid);
      r.onsuccess = r.onerror = r.onblocked = () => resolve();
    });
  }

  window.DB = { open, close, all, get, put, putMany, del, delMany, meta, setMeta, destroy, get isOpen() { return !!db; } };
})();
