/* Rich text cleaning: every note body passes through here before it is shown, saved or
   synced, so pasted or synced HTML can only contain the formatting the editor supports. */
(function () {
  "use strict";

  const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
  const KEEP = new Set(["P", "H1", "H2", "H3", "UL", "OL", "LI", "BLOCKQUOTE", "BR", "HR",
    "B", "STRONG", "I", "EM", "U", "S", "STRIKE", "DEL", "SPAN", "A", "SUB", "SUP"]);
  const BLOCKS = new Set(["P", "H1", "H2", "H3", "UL", "OL", "BLOCKQUOTE", "HR", "FIGURE", "DIV"]);
  const DROP = new Set(["SCRIPT", "STYLE", "IFRAME", "OBJECT", "EMBED", "SVG", "MATH", "VIDEO", "AUDIO",
    "CANVAS", "FORM", "INPUT", "BUTTON", "SELECT", "TEXTAREA", "LINK", "META", "TITLE", "HEAD", "NOSCRIPT",
    "TEMPLATE", "IMG", "PICTURE", "SOURCE", "TRACK", "MAP", "AREA", "FRAME", "FRAMESET", "APPLET", "BASE"]);
  const RENAME = { STRONG: "B", EM: "I", STRIKE: "S", DEL: "S", DIV: "P" };
  const ALIGN = new Set(["left", "center", "right", "justify"]);
  const COLOR = /^(#[0-9a-f]{3,8}|rgba?\(\s*\d{1,3}\s*,\s*\d{1,3}\s*,\s*\d{1,3}\s*(,\s*(0|1|0?\.\d+)\s*)?\)|[a-z]{3,20})$/i;

  function safeUrl(href) {
    href = String(href || "").trim();
    if (/^(https?:|mailto:|tel:)/i.test(href)) return href;
    return "";
  }

  function styleProp(el, name) {
    const v = el.style && el.style.getPropertyValue(name);
    return v ? v.trim().toLowerCase() : "";
  }

  /** Returns a clean copy of `html`. */
  function clean(html) {
    const doc = new DOMParser().parseFromString("<body>" + (html || "") + "</body>", "text/html");
    const out = document.createElement("div");
    copyChildren(doc.body, out, 0);
    tidy(out);
    return out.innerHTML;
  }

  function copyChildren(src, dst, depth) {
    if (depth > 40) return;
    for (const node of Array.from(src.childNodes)) {
      if (node.nodeType === 3) {
        dst.appendChild(document.createTextNode(node.nodeValue));
      } else if (node.nodeType === 1) {
        copyElement(node, dst, depth);
      }
    }
  }

  function copyElement(el, dst, depth) {
    const tag = el.tagName.toUpperCase();
    if (DROP.has(tag)) return;

    if (tag === "FIGURE") {
      const id = el.getAttribute("data-id");
      if (!id || !UUID.test(id)) return;
      const f = document.createElement("figure");
      f.className = "img";
      f.setAttribute("data-id", id.toLowerCase());
      const w = parseInt(el.getAttribute("data-w"), 10);
      f.setAttribute("data-w", String(isFinite(w) ? Math.min(100, Math.max(20, w)) : 100));
      f.appendChild(document.createElement("img"));
      const cap = el.querySelector("figcaption");
      const text = cap ? cap.textContent.replace(/\s+/g, " ").trim().slice(0, 500) : "";
      const fc = document.createElement("figcaption");
      fc.textContent = text;
      f.appendChild(fc);
      dst.appendChild(f);
      return;
    }

    if (tag === "DIV" && el.classList.contains("file")) {
      const id = el.getAttribute("data-id");
      if (!id || !UUID.test(id)) return;
      const d = document.createElement("div");
      d.className = "file";
      d.setAttribute("data-id", id.toLowerCase());
      dst.appendChild(d);
      return;
    }

    if (tag === "FONT") {
      const color = (el.getAttribute("color") || "").trim();
      if (COLOR.test(color)) {
        const s = document.createElement("span");
        s.style.color = color;
        copyChildren(el, s, depth + 1);
        dst.appendChild(s);
      } else {
        copyChildren(el, dst, depth + 1);
      }
      return;
    }

    let name = RENAME[tag] || tag;
    if (!KEEP.has(name) && name !== "P") {
      // Unknown wrapper (section, table, etc.): keep its content, as a paragraph if it was a block.
      if (/^(SECTION|ARTICLE|HEADER|FOOTER|MAIN|ASIDE|NAV|TABLE|TR|TD|TH|H4|H5|H6|PRE|ADDRESS|DL|DT|DD)$/.test(tag)) {
        const p = document.createElement(/^(H4|H5|H6)$/.test(tag) ? "h3" : "p");
        copyChildren(el, p, depth + 1);
        dst.appendChild(p);
      } else {
        copyChildren(el, dst, depth + 1);
      }
      return;
    }

    if (name === "A") {
      const href = safeUrl(el.getAttribute("href"));
      if (!href) { copyChildren(el, dst, depth + 1); return; }
      const a = document.createElement("a");
      a.setAttribute("href", href);
      copyChildren(el, a, depth + 1);
      dst.appendChild(a);
      return;
    }

    const n = document.createElement(name.toLowerCase());
    if (name === "SPAN") {
      const c = styleProp(el, "color");
      if (c && COLOR.test(c.replace(/\s+/g, ""))) n.style.color = c;
      else if (c && /^rgb/.test(c)) n.style.color = c;
      if (!n.getAttribute("style")) { copyChildren(el, dst, depth + 1); return; }
    }
    if (/^(P|H1|H2|H3|LI|BLOCKQUOTE)$/.test(name)) {
      const a = styleProp(el, "text-align") || (el.getAttribute("align") || "").toLowerCase();
      if (ALIGN.has(a) && a !== "left") n.style.textAlign = a;
    }
    if (name === "UL" && el.classList.contains("checklist")) n.className = "checklist";
    if (name === "LI") {
      const parent = el.parentElement;
      if (parent && parent.classList && parent.classList.contains("checklist")) {
        n.setAttribute("data-checked", el.getAttribute("data-checked") === "true" ? "true" : "false");
      }
    }
    // Colour set on another inline tag (e.g. <b style="color:…">): keep it on an inner span.
    let inner = n;
    if (/^(B|I|U|S|A|SUB|SUP)$/.test(name)) {
      const c = styleProp(el, "color");
      if (c && (COLOR.test(c.replace(/\s+/g, "")) || /^rgb/.test(c))) {
        inner = document.createElement("span");
        inner.style.color = c;
        n.appendChild(inner);
      }
    }
    if (name !== "BR" && name !== "HR") copyChildren(el, inner, depth + 1);
    dst.appendChild(n);
  }

  /** Top-level content must be blocks: wrap loose text and inline runs in paragraphs. */
  function tidy(root) {
    let run = null;
    for (const node of Array.from(root.childNodes)) {
      const isBlock = node.nodeType === 1 && (BLOCKS.has(node.tagName) || node.classList.contains("file"));
      if (isBlock) { run = null; continue; }
      if (node.nodeType === 3 && !node.nodeValue.trim() && !run) { node.remove(); continue; }
      if (node.nodeType === 1 && node.tagName === "BR" && !run) { node.replaceWith(document.createElement("p")); continue; }
      if (!run) { run = document.createElement("p"); node.before(run); }
      run.appendChild(node);
    }
    // Lists may only contain list items.
    root.querySelectorAll("ul, ol").forEach(list => {
      for (const c of Array.from(list.childNodes)) {
        if (c.nodeType === 1 && (c.tagName === "LI" || c.tagName === "UL" || c.tagName === "OL")) continue;
        if (c.nodeType === 3 && !c.nodeValue.trim()) { c.remove(); continue; }
        const li = document.createElement("li");
        if (list.classList.contains("checklist")) li.setAttribute("data-checked", "false");
        c.before(li);
        li.appendChild(c);
      }
      if (!list.children.length) list.remove();
    });
    // Figures and files belong at the top level.
    root.querySelectorAll("figure.img, div.file").forEach(el => {
      if (el.parentNode !== root) {
        let top = el;
        while (top.parentNode && top.parentNode !== root) top = top.parentNode;
        if (top.parentNode === root) top.after(el);
      }
    });
    root.querySelectorAll("p").forEach(p => {
      if (p.parentNode !== root && p.parentNode.tagName !== "LI" && p.parentNode.tagName !== "BLOCKQUOTE") {
        // nested paragraph inside inline element: unwrap
        p.replaceWith(...Array.from(p.childNodes));
      }
    });
  }

  /** Plain text of a body, with one line per block (checklist items get ☐ / ☑). */
  function plain(html) {
    const doc = new DOMParser().parseFromString("<body>" + (html || "") + "</body>", "text/html");
    const lines = [];
    let cur = "";
    const flush = () => { const t = cur.replace(/[ \t ]+/g, " ").trim(); if (t) lines.push(t); cur = ""; };
    (function walk(node) {
      for (const n of node.childNodes) {
        if (n.nodeType === 3) { cur += n.nodeValue; continue; }
        if (n.nodeType !== 1) continue;
        const t = n.tagName;
        if (t === "BR") { flush(); continue; }
        if (t === "FIGURE") { flush(); const c = n.querySelector("figcaption"); if (c && c.textContent.trim()) lines.push(c.textContent.trim()); continue; }
        if (t === "DIV" && n.classList.contains("file")) { flush(); continue; }
        const block = /^(P|DIV|H1|H2|H3|LI|UL|OL|BLOCKQUOTE|HR)$/.test(t);
        if (block) flush();
        if (t === "LI" && n.hasAttribute("data-checked")) cur += (n.getAttribute("data-checked") === "true" ? "☑ " : "☐ ");
        walk(n);
        if (block) flush();
      }
    })(doc.body);
    flush();
    return lines.join("\n");
  }

  /** Ids of images and files used in a body, in order. */
  function mediaIds(html) {
    const ids = [];
    const re = /<(?:figure|div)\b[^>]*\bdata-id="([0-9a-f-]{36})"/gi;
    let m;
    while ((m = re.exec(html || ""))) if (!ids.includes(m[1])) ids.push(m[1]);
    return ids;
  }

  window.Sanitize = { clean, plain, mediaIds, safeUrl, UUID };
})();
