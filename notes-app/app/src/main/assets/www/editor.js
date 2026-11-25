/* The note editor: rich text with headings, lists, checklists, alignment, colours, links,
   images (resizable, captioned, placed between paragraphs), attached files and undo/redo. */
(function () {
  "use strict";

  // ---- small shared helpers (also used by app.js)
  const U = {
    esc: s => String(s == null ? "" : s).replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c])),
    icon: (id, cls) => `<svg class="i${cls ? " " + cls : ""}" aria-hidden="true"><use href="#i-${id}"/></svg>`,
    size(b) {
      b = +b || 0;
      if (b < 1024) return b + " B";
      if (b < 1048576) return Math.round(b / 1024) + " KB";
      if (b < 1073741824) return (b / 1048576).toFixed(b < 10485760 ? 1 : 0) + " MB";
      return (b / 1073741824).toFixed(2) + " GB";
    },
    mediaUrl: id => "/media/" + id,
    debounce(fn, ms) { let t; const d = (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); }; d.flush = () => { clearTimeout(t); fn(); }; d.cancel = () => clearTimeout(t); return d; }
  };
  window.U = U;

  const DEFAULT_COLOR = "#010203";       // marker used to remove text colour
  const BLOCK_TAGS = /^(P|H1|H2|H3|LI|BLOCKQUOTE|DIV|FIGURE)$/;
  const WIDTHS = { s: 33, m: 50, l: 75, f: 100 };
  let separatorSet = false;

  function create(opts) {
    const root = opts.root;
    const readOnly = !!opts.readOnly;
    let media = Object.assign({}, opts.media || {});
    let history = [], hi = -1, typing = 0, savedRange = null, suppressTap = false, destroyed = false, selFrame = 0;

    if (!separatorSet) {
      try { document.execCommand("defaultParagraphSeparator", false, "p"); } catch (e) { /* older engines */ }
      separatorSet = true;
    }

    root.classList.add("rte");
    root.contentEditable = readOnly ? "false" : "true";
    root.spellcheck = true;
    root.innerHTML = Sanitize.clean(opts.html || "");
    normalize();
    hydrate(root);
    record();

    // ---------------------------------------------------------- rendering

    function hydrate(scope) {
      scope.querySelectorAll("figure.img").forEach(hydrateFigure);
      scope.querySelectorAll("div.file").forEach(hydrateFile);
      scope.querySelectorAll("a").forEach(a => { a.rel = "noopener"; });
    }

    function hydrateFigure(f) {
      const id = f.getAttribute("data-id");
      const m = media[id] || {};
      f.contentEditable = "false";
      f.style.width = (parseInt(f.getAttribute("data-w"), 10) || 100) + "%";
      let img = f.querySelector("img");
      if (!img) { img = document.createElement("img"); f.prepend(img); }
      img.alt = m.name || "";
      img.draggable = false;
      if (m.w && m.h) img.style.aspectRatio = m.w + " / " + m.h;
      img.onerror = () => { f.classList.add("missing"); if (opts.onMediaMissing) opts.onMediaMissing(id); };
      img.onload = () => f.classList.remove("missing");
      if (!img.getAttribute("src")) img.src = U.mediaUrl(id);
      let cap = f.querySelector("figcaption");
      if (!cap) { cap = document.createElement("figcaption"); f.appendChild(cap); }
      cap.contentEditable = readOnly ? "false" : "true";
      cap.setAttribute("data-ph", readOnly ? "" : "Add a caption");
      cap.spellcheck = true;
    }

    function hydrateFile(d) {
      const id = d.getAttribute("data-id");
      const m = media[id] || {};
      d.contentEditable = "false";
      d.innerHTML = `<span class="f-ic">${U.icon("file")}</span><span class="f-tx"><span class="f-nm">${U.esc(m.name || "File")}</span>` +
        `<span class="f-sz">${U.esc(fileKind(m))} · ${U.size(m.size)}</span></span><span class="f-op">${U.icon("open")}</span>`;
    }

    function fileKind(m) {
      const n = (m.name || "").split(".");
      return n.length > 1 ? n.pop().toUpperCase().slice(0, 5) : ((m.mime || "file").split("/").pop() || "file").toUpperCase().slice(0, 5);
    }

    /** Top level must be blocks, with a paragraph at the end so there's always room to type. */
    function normalize() {
      for (const node of Array.from(root.childNodes)) {
        if (node.nodeType === 3) {
          if (!node.nodeValue.trim() && node.nodeValue.indexOf(" ") < 0) { node.remove(); continue; }
          const p = document.createElement("p");
          node.before(p);
          p.appendChild(node);
        } else if (node.nodeType === 1 && node.tagName === "DIV" && !node.classList.contains("file")) {
          const p = document.createElement("p");
          p.innerHTML = node.innerHTML;
          node.replaceWith(p);
        } else if (node.nodeType === 1 && node.tagName === "BR") {
          node.replaceWith(Object.assign(document.createElement("p"), { innerHTML: "<br>" }));
        }
      }
      const last = root.lastElementChild;
      if (!last || last.matches("figure, div.file, hr")) root.appendChild(emptyP());
      root.querySelectorAll("ul.checklist > li:not([data-checked])").forEach(li => li.setAttribute("data-checked", "false"));
      root.querySelectorAll("p:empty, h1:empty, h2:empty, h3:empty, li:empty").forEach(el => el.appendChild(document.createElement("br")));
    }

    function emptyP() { const p = document.createElement("p"); p.appendChild(document.createElement("br")); return p; }

    // ---------------------------------------------------------- output

    function html() { return Sanitize.clean(root.innerHTML); }

    function usedMedia() {
      const out = {};
      root.querySelectorAll("figure.img[data-id], div.file[data-id]").forEach(el => {
        const id = el.getAttribute("data-id");
        if (media[id]) out[id] = media[id];
      });
      return out;
    }

    // ---------------------------------------------------------- history (undo / redo)

    function snapshot() {
      const clone = root.cloneNode(true);
      clone.querySelectorAll(".fig-ui, .fig-handle").forEach(x => x.remove());
      clone.querySelectorAll(".sel").forEach(x => x.classList.remove("sel"));
      return { html: clone.innerHTML, sel: saveSel() };
    }

    function record() {
      clearTimeout(typing);
      typing = 0;
      const s = snapshot();
      if (hi >= 0 && history[hi].html === s.html) { history[hi].sel = s.sel; return; }
      history = history.slice(0, hi + 1);
      history.push(s);
      if (history.length > 200) history.shift();
      hi = history.length - 1;
      fireSelect();
    }

    function restore(s) {
      root.innerHTML = s.html;
      hydrate(root);
      restoreSel(s.sel);
      changed();
      fireSelect();
    }

    function undo() {
      if (typing) record();
      if (hi <= 0) return;
      hi--;
      restore(history[hi]);
    }

    function redo() {
      if (hi >= history.length - 1) return;
      hi++;
      restore(history[hi]);
    }

    function textOffset(node, offset) {
      const r = document.createRange();
      r.setStart(root, 0);
      try { r.setEnd(node, offset); } catch (e) { return 0; }
      return r.toString().length;
    }

    function saveSel() {
      const s = getSelection();
      if (!s.rangeCount || !root.contains(s.anchorNode)) return null;
      return { a: textOffset(s.anchorNode, s.anchorOffset), f: textOffset(s.focusNode, s.focusOffset) };
    }

    function pointAt(chars) {
      const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
      let n, left = chars, last = null;
      while ((n = w.nextNode())) {
        last = n;
        if (left <= n.nodeValue.length) return [n, left];
        left -= n.nodeValue.length;
      }
      if (last) return [last, last.nodeValue.length];
      const p = root.querySelector("p") || root;
      return [p, 0];
    }

    function restoreSel(sel) {
      if (!sel || readOnly) return;
      try {
        const [an, ao] = pointAt(sel.a);
        const [fn, fo] = pointAt(sel.f);
        const s = getSelection();
        s.removeAllRanges();
        const r = document.createRange();
        r.setStart(an, ao);
        r.collapse(true);
        s.addRange(r);
        if (sel.a !== sel.f) s.extend(fn, fo);
      } catch (e) { /* selection is best effort */ }
    }

    // ---------------------------------------------------------- selection helpers

    function inRoot(node) { return node && (node === root || root.contains(node)); }

    function range() {
      const s = getSelection();
      if (s.rangeCount && inRoot(s.anchorNode)) return s.getRangeAt(0);
      return null;
    }

    function keepRange() {
      const r = range();
      if (r) savedRange = r.cloneRange();
    }

    function ensureRange() {
      if (readOnly) return false;
      if (range()) return true;
      root.focus({ preventScroll: true });
      const s = getSelection();
      s.removeAllRanges();
      if (savedRange && inRoot(savedRange.startContainer)) {
        s.addRange(savedRange);
      } else {
        const r = document.createRange();
        const last = root.lastElementChild || root;
        r.selectNodeContents(last);
        r.collapse(false);
        s.addRange(r);
      }
      return true;
    }

    function topBlock(node) {
      while (node && node.parentNode !== root) node = node.parentNode;
      return node && node.parentNode === root ? node : null;
    }

    function closestBlock(node) {
      let n = node && node.nodeType === 3 ? node.parentNode : node;
      while (n && n !== root) {
        if (n.nodeType === 1 && BLOCK_TAGS.test(n.tagName)) return n;
        n = n.parentNode;
      }
      return null;
    }

    function state() {
      const r = range();
      if (!r) return { inside: false, canUndo: hi > 0 || !!typing, canRedo: hi < history.length - 1 };
      const block = closestBlock(r.startContainer);
      const list = block && block.closest("ul, ol");
      const q = c => { try { return document.queryCommandState(c); } catch (e) { return false; } };
      const align = block ? (block.style.textAlign || getComputedStyle(block).textAlign) : "left";
      const link = (r.startContainer.nodeType === 3 ? r.startContainer.parentNode : r.startContainer).closest("a");
      return {
        inside: true, bold: q("bold"), italic: q("italic"), underline: q("underline"), strike: q("strikeThrough"),
        block: block ? block.tagName.toLowerCase() : "p",
        list: list ? (list.classList.contains("checklist") ? "check" : list.tagName.toLowerCase()) : "",
        align: /center/.test(align) ? "center" : /right|end/.test(align) ? "right" : "left",
        link: link && inRoot(link) ? link : null,
        canUndo: hi > 0 || !!typing, canRedo: hi < history.length - 1
      };
    }

    function fireSelect() {
      if (selFrame || !opts.onSelect) return;
      selFrame = requestAnimationFrame(() => { selFrame = 0; if (!destroyed) opts.onSelect(state()); });
    }

    function changed() {
      if (opts.onChange) opts.onChange();
    }

    function after(immediate) {
      normalize();
      hydrate(root);
      if (immediate) record();
      changed();
      fireSelect();
    }

    // ---------------------------------------------------------- formatting commands

    function exec(cmd, value) {
      if (!ensureRange()) return;
      if (typing) record();
      document.execCommand(cmd, false, value == null ? null : value);
      after(true);
    }

    function setBlock(tag) {
      if (!ensureRange()) return;
      const st = state();
      exec("formatBlock", st.block === tag ? "p" : tag);
    }

    function setList(kind) {
      if (!ensureRange()) return;
      if (typing) record();
      const st = state();
      const r = range();
      const ul = r && closestBlock(r.startContainer) && closestBlock(r.startContainer).closest("ul, ol");
      if (kind === "check") {
        if (st.list === "check") {
          ul.classList.remove("checklist");
          ul.querySelectorAll("li").forEach(li => li.removeAttribute("data-checked"));
          document.execCommand("insertUnorderedList");
        } else if (st.list === "ul" && ul) {
          ul.classList.add("checklist");
        } else {
          if (st.list === "ol") document.execCommand("insertOrderedList");
          document.execCommand("insertUnorderedList");
          const r2 = range();
          const made = r2 && closestBlock(r2.startContainer);
          const list = made && made.closest("ul");
          if (list) list.classList.add("checklist");
        }
      } else if (kind === "ul") {
        if (st.list === "check" && ul) {
          ul.classList.remove("checklist");
          ul.querySelectorAll("li").forEach(li => li.removeAttribute("data-checked"));
        } else {
          document.execCommand("insertUnorderedList");
        }
      } else {
        if (st.list === "check" && ul) { ul.classList.remove("checklist"); ul.querySelectorAll("li").forEach(li => li.removeAttribute("data-checked")); }
        document.execCommand("insertOrderedList");
      }
      after(true);
    }

    function setAlign(a) {
      exec(a === "center" ? "justifyCenter" : a === "right" ? "justifyRight" : "justifyLeft");
    }

    function setColor(color) {
      if (!ensureRange()) return;
      if (typing) record();
      document.execCommand("styleWithCSS", false, true);
      document.execCommand("foreColor", false, color || DEFAULT_COLOR);
      document.execCommand("styleWithCSS", false, false);
      if (!color) {
        root.querySelectorAll("span[style], font[color]").forEach(el => {
          const c = (el.style.color || el.getAttribute("color") || "").replace(/\s/g, "").toLowerCase();
          if (c === "rgb(1,2,3)" || c === DEFAULT_COLOR) {
            el.style.removeProperty("color");
            el.removeAttribute("color");
            if (!el.getAttribute("style")) el.replaceWith(...Array.from(el.childNodes));
          }
        });
      }
      after(true);
    }

    function insertLink(url, text) {
      url = Sanitize.safeUrl(url);
      if (!url || !ensureRange()) return;
      if (typing) record();
      const r = range();
      const st = state();
      if (st.link) {
        st.link.setAttribute("href", url);
        if (text && text !== st.link.textContent) st.link.textContent = text;
      } else if (r && !r.collapsed) {
        document.execCommand("createLink", false, url);
      } else {
        document.execCommand("insertHTML", false, `<a href="${U.esc(url)}">${U.esc(text || url)}</a>&nbsp;`);
      }
      after(true);
    }

    function removeLink(a) {
      if (!a || !inRoot(a)) return;
      if (typing) record();
      a.replaceWith(...Array.from(a.childNodes));
      after(true);
    }

    // ---------------------------------------------------------- images and files

    /** Inserts images/files where the cursor is: between paragraphs, never inside one. */
    function insertMedia(items) {
      if (readOnly || !items || !items.length) return;
      if (typing) record();
      ensureRange();
      const r = range();
      const nodes = items.map(m => {
        media[m.id] = { kind: m.kind, name: m.name || "", mime: m.mime || "", size: m.size || 0, w: m.w || 0, h: m.h || 0 };
        let el;
        if (m.kind === "image") {
          el = document.createElement("figure");
          el.className = "img";
          el.setAttribute("data-id", m.id);
          el.setAttribute("data-w", "100");
          el.appendChild(document.createElement("img"));
          el.appendChild(document.createElement("figcaption"));
        } else {
          el = document.createElement("div");
          el.className = "file";
          el.setAttribute("data-id", m.id);
        }
        return el;
      });
      let block = r ? topBlock(r.startContainer) : null;
      if (!block) {
        nodes.forEach(n => root.appendChild(n));
      } else if (!block.textContent.trim() && !block.querySelector("figure, div.file") && block.tagName === "P") {
        block.before(...nodes);                 // empty line: images go here, cursor stays below
      } else if (r && atStart(block, r)) {
        block.before(...nodes);
      } else {
        block.after(...nodes);
        const tail = nodes[nodes.length - 1];
        const next = tail.nextElementSibling;
        if (!next || next.matches("figure, div.file, ul, ol")) tail.after(emptyP());
      }
      const lastNode = nodes[nodes.length - 1];
      const target = lastNode.nextElementSibling;
      normalize();
      hydrate(root);
      if (target) {
        const s = getSelection();
        const rr = document.createRange();
        rr.selectNodeContents(target);
        rr.collapse(true);
        s.removeAllRanges();
        s.addRange(rr);
      }
      lastNode.scrollIntoView({ block: "nearest", behavior: "smooth" });
      record();
      changed();
    }

    function atStart(block, r) {
      const pre = document.createRange();
      pre.selectNodeContents(block);
      try { pre.setEnd(r.startContainer, r.startOffset); } catch (e) { return false; }
      return pre.toString().length === 0;
    }

    function selectFigure(f) {
      root.querySelectorAll("figure.sel").forEach(x => { if (x !== f) unselectFigure(x); });
      if (!f || readOnly || f.classList.contains("sel")) return;
      f.classList.add("sel");
      const w = parseInt(f.getAttribute("data-w"), 10) || 100;
      const ui = document.createElement("div");
      ui.className = "fig-ui";
      ui.contentEditable = "false";
      ui.innerHTML = ["s", "m", "l", "f"].map(k =>
        `<button type="button" data-fa="${k}" class="${WIDTHS[k] === w ? "on" : ""}">${k === "f" ? "Full" : k.toUpperCase()}</button>`).join("") +
        `<span class="sep"></span><button type="button" data-fa="up" aria-label="Move up">${U.icon("up")}</button>` +
        `<button type="button" data-fa="down" aria-label="Move down">${U.icon("down")}</button>` +
        `<button type="button" data-fa="view" aria-label="View full screen">${U.icon("expand")}</button>` +
        `<button type="button" data-fa="del" class="danger" aria-label="Remove image">${U.icon("trash")}</button>`;
      const handle = document.createElement("div");
      handle.className = "fig-handle";
      handle.setAttribute("aria-hidden", "true");
      f.appendChild(ui);
      f.appendChild(handle);
      placeFigureUi(f);
    }

    /** Keeps the image toolbar inside the page, even over a narrow image. */
    function placeFigureUi(f) {
      const ui = f.querySelector(".fig-ui");
      if (!ui) return;
      const fr = f.getBoundingClientRect(), rr = root.getBoundingClientRect(), uw = ui.offsetWidth;
      let left = fr.width / 2 - uw / 2;
      left = Math.max(rr.left + 8 - fr.left, Math.min(rr.right - 8 - uw - fr.left, left));
      ui.style.left = left + "px";
      ui.style.transform = "none";
    }

    function unselectFigure(f) {
      f.classList.remove("sel");
      f.querySelectorAll(".fig-ui, .fig-handle").forEach(x => x.remove());
    }

    function setWidth(f, w) {
      w = Math.max(20, Math.min(100, Math.round(w / 5) * 5));
      f.setAttribute("data-w", String(w));
      f.style.width = w + "%";
      f.querySelectorAll(".fig-ui [data-fa]").forEach(b => b.classList.toggle("on", WIDTHS[b.dataset.fa] === w));
      placeFigureUi(f);
    }

    function figureAction(f, act) {
      if (typing) record();
      if (WIDTHS[act]) { setWidth(f, WIDTHS[act]); record(); changed(); return; }
      if (act === "view") { if (opts.onOpenImage) opts.onOpenImage(f.getAttribute("data-id")); return; }
      if (act === "del") {
        const next = f.nextElementSibling;
        f.remove();
        normalize();
        if (next) placeCaret(next);
        record(); changed(); return;
      }
      if (act === "up" || act === "down") {
        const sib = act === "up" ? f.previousElementSibling : f.nextElementSibling;
        if (!sib) return;
        if (act === "up") sib.before(f); else sib.after(f);
        normalize();
        f.scrollIntoView({ block: "nearest", behavior: "smooth" });
        record(); changed();
      }
    }

    function placeCaret(el) {
      if (readOnly) return;
      const r = document.createRange();
      r.selectNodeContents(el);
      r.collapse(true);
      const s = getSelection();
      s.removeAllRanges();
      s.addRange(r);
    }

    function refreshMedia(id) {
      root.querySelectorAll(`figure.img[data-id="${id}"] img`).forEach(img => {
        img.src = U.mediaUrl(id) + "?t=" + Date.now();
      });
    }

    // ---------------------------------------------------------- events

    function onInput(e) {
      if (e.inputType === "insertParagraph") {
        const r = range();
        const li = r && closestBlock(r.startContainer);
        if (li && li.tagName === "LI" && li.parentNode.classList.contains("checklist")) li.setAttribute("data-checked", "false");
      }
      normalize();
      clearTimeout(typing);
      typing = setTimeout(record, 500);
      changed();
      fireSelect();
    }

    function onBeforeInput(e) {
      if (e.inputType === "historyUndo") { e.preventDefault(); undo(); }
      else if (e.inputType === "historyRedo") { e.preventDefault(); redo(); }
    }

    function onKey(e) {
      const mod = e.ctrlKey || e.metaKey;
      if (mod && e.key.toLowerCase() === "z") { e.preventDefault(); if (e.shiftKey) redo(); else undo(); }
      else if (mod && e.key.toLowerCase() === "y") { e.preventDefault(); redo(); }
      else if (mod && e.key.toLowerCase() === "b") { e.preventDefault(); exec("bold"); }
      else if (mod && e.key.toLowerCase() === "i") { e.preventDefault(); exec("italic"); }
      else if (mod && e.key.toLowerCase() === "u") { e.preventDefault(); exec("underline"); }
    }

    function onPaste(e) {
      if (readOnly) return;
      const cd = e.clipboardData;
      if (!cd) return;
      e.preventDefault();
      if (typing) record();
      const h = cd.getData("text/html");
      const inCaption = e.target.closest && e.target.closest("figcaption");
      if (h && !inCaption) {
        const clean = Sanitize.clean(h).replace(/<figure[\s\S]*?<\/figure>|<div class="file"[^>]*><\/div>/g, "");
        document.execCommand("insertHTML", false, clean);
      } else {
        document.execCommand("insertText", false, cd.getData("text/plain"));
      }
      after(true);
    }

    function checkboxHit(e) {
      if (readOnly) return null;
      const li = e.target.closest && e.target.closest("ul.checklist > li");
      if (!li || !inRoot(li)) return null;
      const rect = li.getBoundingClientRect();
      const x = e.clientX - rect.left;
      return x >= -4 && x <= 34 ? li : null;
    }

    function onPointerDown(e) {
      const li = checkboxHit(e);
      if (li) {
        e.preventDefault();
        suppressTap = true;
        if (typing) record();
        li.setAttribute("data-checked", li.getAttribute("data-checked") === "true" ? "false" : "true");
        if (navigator.vibrate) { try { navigator.vibrate(8); } catch (x) { /* optional */ } }
        record();
        changed();
        return;
      }
      const handle = e.target.closest && e.target.closest(".fig-handle");
      if (handle) {
        e.preventDefault();
        const f = handle.closest("figure");
        const startX = e.clientX;
        const startW = parseInt(f.getAttribute("data-w"), 10) || 100;
        const total = root.clientWidth || 1;
        handle.setPointerCapture(e.pointerId);
        const move = ev => setWidth(f, startW + ((ev.clientX - startX) * 2 / total) * 100);
        const up = () => {
          handle.removeEventListener("pointermove", move);
          handle.removeEventListener("pointerup", up);
          handle.removeEventListener("pointercancel", up);
          record(); changed();
        };
        handle.addEventListener("pointermove", move);
        handle.addEventListener("pointerup", up);
        handle.addEventListener("pointercancel", up);
      }
    }

    function stopIfSuppressed(e) {
      if (suppressTap) {
        e.preventDefault();
        if (e.type === "click") suppressTap = false;
      }
    }

    function onClick(e) {
      if (suppressTap) { e.preventDefault(); suppressTap = false; return; }
      const fa = e.target.closest && e.target.closest(".fig-ui [data-fa]");
      if (fa) { e.preventDefault(); figureAction(fa.closest("figure"), fa.dataset.fa); return; }
      const file = e.target.closest && e.target.closest("div.file");
      if (file && inRoot(file)) {
        e.preventDefault();
        if (opts.onOpenFile) opts.onOpenFile(file.getAttribute("data-id"));
        return;
      }
      const f = e.target.closest && e.target.closest("figure.img");
      if (f && inRoot(f) && !e.target.closest("figcaption")) {
        e.preventDefault();
        if (readOnly || f.classList.contains("sel")) { if (opts.onOpenImage) opts.onOpenImage(f.getAttribute("data-id")); }
        else selectFigure(f);
        return;
      }
      if (!f) root.querySelectorAll("figure.sel").forEach(unselectFigure);
      const a = e.target.closest && e.target.closest("a[href]");
      if (a && inRoot(a)) {
        e.preventDefault();
        if (opts.onLink) opts.onLink(a);
      }
    }

    function onSelectionChange() {
      if (destroyed) return;
      const r = range();
      if (r) savedRange = r.cloneRange();
      fireSelect();
    }

    root.addEventListener("input", onInput);
    root.addEventListener("beforeinput", onBeforeInput);
    root.addEventListener("keydown", onKey);
    root.addEventListener("paste", onPaste);
    root.addEventListener("pointerdown", onPointerDown);
    root.addEventListener("mousedown", stopIfSuppressed);
    root.addEventListener("touchend", stopIfSuppressed, { passive: false });
    root.addEventListener("click", onClick);
    document.addEventListener("selectionchange", onSelectionChange);

    return {
      root,
      html,
      plain: () => Sanitize.plain(html()),
      media: usedMedia,
      allMedia: () => media,
      state,
      undo, redo,
      exec, setBlock, setList, setAlign, setColor, insertLink, removeLink, insertMedia,
      keepRange, ensureRange, refreshMedia, record,
      flushHistory() { if (typing) record(); },
      isEmpty() { return !root.textContent.trim() && !root.querySelector("figure, div.file"); },
      destroy() {
        destroyed = true;
        clearTimeout(typing);
        document.removeEventListener("selectionchange", onSelectionChange);
      }
    };
  }

  window.Editor = { create };
})();
