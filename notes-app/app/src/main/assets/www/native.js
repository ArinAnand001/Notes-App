/* Talks to the Android side (NotesNative, added by MainActivity). Async calls pass a callback
   id; Android answers through Native._cb(id, json). Android events arrive via Native._event. */
(function () {
  "use strict";
  const N = window.NotesNative;
  const pending = new Map();
  const listeners = {};
  let seq = 0;

  function arg(a) {
    if (a === undefined || a === null) return "";
    return typeof a === "string" ? a : JSON.stringify(a);
  }

  /** Calls an async Android method; resolves with its JSON result. */
  function call(method, ...args) {
    return new Promise((resolve, reject) => {
      if (!N || typeof N[method] !== "function") {
        reject(Object.assign(new Error("This needs the Android app."), { code: "unavailable" }));
        return;
      }
      const id = "c" + (++seq);
      pending.set(id, { resolve, reject });
      try {
        N[method](id, ...args.map(arg));
      } catch (e) {
        pending.delete(id);
        reject(e);
      }
    });
  }

  /** Calls a quick Android method that answers straight away. */
  function get(method, ...args) {
    if (!N || typeof N[method] !== "function") return null;
    try {
      const r = N[method](...args.map(arg));
      return r ? JSON.parse(r) : null;
    } catch (e) {
      console.warn("Native." + method, e);
      return null;
    }
  }

  /** Fire-and-forget Android method. */
  function send(method, ...args) {
    if (!N || typeof N[method] !== "function") return;
    try { N[method](...args.map(arg)); } catch (e) { console.warn("Native." + method, e); }
  }

  function _cb(id, json) {
    const p = pending.get(id);
    if (!p) return;
    pending.delete(id);
    let v = null;
    try { v = json ? JSON.parse(json) : null; } catch (e) { v = null; }
    if (v && v.error) {
      const e = new Error(v.error);
      e.code = v.code || "";
      e.detail = v.detail || "";
      p.reject(e);
    } else {
      p.resolve(v || {});
    }
  }

  function on(name, fn) {
    (listeners[name] = listeners[name] || []).push(fn);
  }

  function _event(name, json) {
    let data = {};
    try { data = json ? JSON.parse(json) : {}; } catch (e) { data = {}; }
    (listeners[name] || []).forEach(fn => {
      try { fn(data); } catch (e) { console.error("event " + name, e); }
    });
  }

  window.Native = { call, get, send, on, _cb, _event, available: !!N };
})();
