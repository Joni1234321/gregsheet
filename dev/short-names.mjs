// Shortens names the code repeats, and puts wrapped lines that now fit in 160 characters back on one line:
//   Toggle.ON -> ON, CoreModelRecipe.Stack -> Stack (also Searchable, Page, ConnectionEdge, Anchoring, Facing, Naming), Stack.Type -> StackType,
//   try { } catch (ignored: Throwable) {} -> attempt { }, getPage(id).orElse(null) -> getPage(id), Notice.show(label("x")) -> notice("gui.gregsheet.x").
// Text in quotes is never touched (${...} in it is code). Safe to run again; run it on a branch made before the change, and commit, before rebasing it.
// Usage, from the project folder: node dev/short-names.mjs
import fs from "node:fs";
import path from "node:path";

const WIDTH = 160;
const CODE = 0, COMMENT = 1, TEXT = 2;
const SHORT = { CoreModelRecipe: ["Stack", "Searchable"], CoreStoragePages: ["Page"], CoreModelGraph: ["ConnectionEdge"], CoreModelNode: ["Anchoring", "Facing", "Naming"] };

/** For every character: is it code, a comment, or text in quotes? */
function kinds(src) {
  const kind = new Uint8Array(src.length);
  let i = 0;
  const mark = (to, k) => { kind.fill(k, i, to); i = to; };
  const code = nested => {
    for (let depth = 0; i < src.length;) {
      const c = src[i];
      if (src.startsWith("//", i)) { const end = src.indexOf("\n", i); mark(end < 0 ? src.length : end, COMMENT); }
      else if (src.startsWith("/*", i)) { mark(src.indexOf("*/", i + 2) + 2, COMMENT); }
      else if (src.startsWith('"""', i)) { string('"""'); }
      else if (c === '"') { string('"'); }
      else if (c === "'") { let end = i + 1; while (src[end] !== "'") end += src[end] === "\\" ? 2 : 1; mark(end + 1, TEXT); }
      else if (nested && c === "}" && depth === 0) return;
      else { if (c === "{") depth++; else if (c === "}") depth--; i++; }
    }
  };
  const string = quote => {
    mark(i + quote.length, TEXT);
    while (!src.startsWith(quote, i)) {
      if (quote === '"' && src[i] === "\\") mark(i + 2, TEXT);
      else if (src.startsWith("${", i)) { mark(i + 2, TEXT); code(true); mark(i + 1, TEXT); }
      else mark(i + 1, TEXT);
    }
    mark(i + quote.length, TEXT);
  };
  code(false);
  return kind;
}

/** Replaces matches that start in code (or also in comments). `make` gets the match and what is around it, and may answer null to leave it. */
function replace(src, pattern, make, comments = false) {
  const kind = kinds(src);
  return src.replace(pattern, (...m) => {
    const at = m.find(x => typeof x === "number");
    return kind[at] === CODE || comments && kind[at] === COMMENT ? make(m, at) ?? m[0] : m[0];
  });
}

/** Where the bracket opened at `at` closes. */
function closing(src, kind, at) {
  const open = src[at], close = { "(": ")", "{": "}", "[": "]" }[open];
  for (let i = at, depth = 0; i < src.length; i++) {
    if (kind[i] !== CODE) continue;
    if (src[i] === open) depth++;
    else if (src[i] === close && --depth === 0) return i;
  }
  return -1;
}

/** Runs one rewrite at a time until none is left: `find` gives [start, end, new text] of the next one after `from`, or null. */
function rewrite(src, find) {
  for (let from = 0; ;) {
    const found = find(src, kinds(src), from);
    if (!found) return src;
    src = src.slice(0, found[0]) + found[2] + src.slice(found[1]);
    from = found[0];
  }
}

function attempts(src) {
  return rewrite(src, (s, kind, from) => {
    const pattern = /\btry \{/g;
    pattern.lastIndex = from;
    for (let m; m = pattern.exec(s);) {
      if (kind[m.index] !== CODE || s.slice(0, m.index).endsWith("fun <T> attempt(block: () -> T): T? = ")) continue;
      const open = m.index + m[0].length - 1, end = closing(s, kind, open);
      const head = /^\s*catch \((\w+): Throwable\) \{/.exec(s.slice(end + 1, end + 80));
      if (!head) continue;
      const bodyOpen = end + head[0].length, bodyEnd = closing(s, kind, bodyOpen), body = s.slice(bodyOpen + 1, bodyEnd).trim();
      if (!/^(|""|[A-Za-z_][\w.]*|empty\w+\(\))$/.test(body) || ["return", "continue", "break", head[1]].includes(body)) continue;
      if (/^\s*(catch|finally)\b/.test(s.slice(bodyEnd + 1, bodyEnd + 40))) continue;
      const text = "attempt " + s.slice(open, end + 1) + (body === "" || body === "null" ? "" : " ?: " + body);
      const wrapped = s[m.index - 1] === "(" && !/[\w>]/.test(s[m.index - 2]) && s[bodyEnd + 1] === ")" && (body === "" || body === "null");
      return wrapped ? [m.index - 1, bodyEnd + 2, text] : [m.index, bodyEnd + 1, text];
    }
    return null;
  });
}

function pages(src) {
  return rewrite(src, (s, kind, from) => {
    const pattern = /\bgetPage\(/g;
    pattern.lastIndex = from;
    for (let m; m = pattern.exec(s);) {
      const end = kind[m.index] === CODE ? closing(s, kind, m.index + 7) : -1;
      if (end > 0 && s.startsWith(".orElse(null)", end + 1)) return [end + 1, end + 14, ""];
    }
    return null;
  });
}

function notices(src) {
  return rewrite(src, (s, kind, from) => {
    const pattern = /(?<!vararg args: Any\?\) = )\bClientGuiWidgets\.Notice\.(show|problem)\((Component\.translatable|label)\(/g;
    pattern.lastIndex = from;
    for (let m; m = pattern.exec(s);) {
      const open = m.index + m[0].length - 1, end = kind[m.index] === CODE ? closing(s, kind, open) : -1;
      if (end < 0 || s[end + 1] !== ")" || m[2] === "label" && s[open + 1] !== '"') continue;
      const args = s.slice(open + 1, end + 1);
      return [m.index, end + 2, (m[1] === "show" ? "notice(" : "problem(") + (m[2] === "label" ? '"gui.gregsheet.' + args.slice(1) : args)];
    }
    return null;
  });
}

/** Puts a statement that was wrapped, or a block of one short line, on one line when that fits. */
function join(src) {
  const lines = src.split("\n"), kind = kinds(src), out = [];
  const starts = [];
  lines.reduce((at, l) => { starts.push(at); return at + l.length + 1; }, 0);
  const stack = [];
  const inside = [];
  /** Is the line break after line `k` only there for the width? Also keeps the open brackets up to date. */
  const wraps = lines.map((l, k) => {
    inside[k] = stack[stack.length - 1];
    for (let c = 0; c < l.length; c++) {
      if (kind[starts[k] + c] !== CODE) continue;
      if ("([{".includes(l[c])) stack.push(l[c]);
      else if (")]}".includes(l[c])) stack.pop();
    }
    const next = lines[k + 1]?.trim() ?? "", now = l.trim();
    if (!now || !next || /^(import|package) /.test(now) || [...l].some((_, c) => kind[starts[k] + c] === COMMENT) || kind[starts[k + 1] + lines[k + 1].search(/\S/)] === COMMENT) return false;
    if (kind[starts[k] + l.length] !== CODE) return false;
    const inner = stack[stack.length - 1];
    if (inner === "(" || inner === "[") return true;
    if (/(\|\||&&|\?:|[^-]->|[=*]|[^+]\+)$/.test(now) || /^->$/.test(now)) return !(now.endsWith("->") && unclosed(now));
    return /^(\.|\?\.|\?:|\|\||&&)/.test(next) || /^else (?!\{|if\b|->)/.test(next) && !now.endsWith("}") && /(=|return|\(|->|\?:) if \(/.test(" " + now);
  });
  const hasComment = k => [...lines[k]].some((_, c) => kind[starts[k] + c] === COMMENT);
  for (let k = 0; k < lines.length; k++) {
    let end = k;
    while (wraps[end]) end++;
    const table = k > 0 && inside[k] === "(" && hasComment(k - 1);
    if (end > k && !table && !lines.slice(k, end + 1).some((_, n) => hasComment(k + n))) {
      let one = lines[k].trimEnd();
      for (let n = k + 1; n <= end; n++) {
        const next = lines[n].trim();
        if (/^[)\]]/.test(next)) one = one.replace(/,$/, "") + next;
        else one += (/[(\[]$/.test(one) || /^(\.|\?\.)/.test(next) ? "" : " ") + next;
      }
      if (one.length <= WIDTH) { out.push(one); k = end; continue; }
    }
    if (end > k) {
      const kept = lines.slice(k, end + 1), last = kept[kept.length - 1].trim(), above = kept[kept.length - 2].trimEnd();
      // A short end left alone on the last line goes up when it fits there; rows of a table are longer.
      if (!table && last.length <= 30 && above.trim().length > 60 && /^[^.?&|:]/.test(last) && /,$/.test(above) && above.length + 1 + last.length <= WIDTH &&
          !hasComment(end) && !hasComment(end - 1)) {
        kept.splice(-2, 2, above + " " + last);
      }
      out.push(...kept);
      k = end;
      continue;
    }
    out.push(lines[k]);
  }
  return out.join("\n");
}
/** Does the line open a block it does not close? */
const unclosed = line => {
  let depth = 0;
  for (const c of line) { if (c === "{") depth++; else if (c === "}") depth = Math.max(0, depth - 1); }
  return depth > 0;
};

/** A block of one statement goes on one line with its braces. */
function blocks(src) {
  const lines = src.split("\n"), out = [];
  for (let k = 0; k < lines.length; k++) {
    const [head, body, end] = [lines[k], lines[k + 1] ?? "", lines[k + 2] ?? ""], indent = head.match(/^ */)[0];
    const returns = /\bfun .*\{$/.test(head) && body.trim().startsWith("return ");
    const one = returns ? head.slice(0, -1) + "= " + body.trim().slice(7) : head + " " + body.trim() + " }";
    if (end === indent + "}" && /\{( [\w, ()]+ ->)?$/.test(head) && /^\s+(if|for|while|fun|override fun|else)\b/.test(head) && body.startsWith(indent + "    ") && body.trim() &&
        !/\/\/|\/\*|"""|^\s*(val|var|fun) /.test(body) && !/\/\/|when \{$|object .*\{$/.test(head) && !/[{(\[,=]$|->$/.test(body) && !unclosed(body) && one.length <= WIDTH) {
      out.push(one);
      k += 2;
    }
    else out.push(head);
  }
  return out.join("\n");
}

function shorten(src, name) {
  const inCore = /^package com\.gregsheet\.core$/m.test(src);
  src = replace(src, /(?<!inline val \w+ get\(\) = )\bToggle\.(ON|OFF)\b/g, m => m[1], true);
  for (const [owner, names] of Object.entries(SHORT)) {
    for (const type of names) {
      if (type === "Page" && name === "ClientNotebook") continue;
      src = src.replace(new RegExp(`^import com\\.gregsheet\\.core\\.${owner}\\.${type}\n`, "m"), "");
      src = replace(src, new RegExp(`(?<!\\.|typealias \\w+ = )\\b${owner}\\.${type}\\b(?!\\.Type\\b)`, "g"), () => type, true);
    }
  }
  if (/^import com\.gregsheet\.core\.CoreModelRecipe\.Stack\.Type\n/m.test(src)) {
    src = replace(src.replace(/^import com\.gregsheet\.core\.CoreModelRecipe\.Stack\.Type\n/m, ""), /(?<!\.)\bType\b/g, () => "StackType", true);
  }
  if (name !== "CoreModelRecipe") src = replace(src, /(?<!\.|typealias \w+ = )\b(CoreModelRecipe\.)?Stack\.Type\b/g, () => "StackType", true);
  src = notices(pages(attempts(src)));
  const uses = /\b(ON|OFF|Stack|StackType|Searchable|Page|ConnectionEdge|Anchoring|Facing|Naming|attempt)\b/.test(src);
  if (uses && !inCore && !src.includes("import com.gregsheet.core.*\n")) src = src.replace(/^import /m, "import com.gregsheet.core.*\nimport ");
  if (src.includes("import com.gregsheet.core.*\n")) src = src.replace(/^import com\.gregsheet\.core\.[A-Z]\w+\n/gm, "");
  const body = src.replace(/^import .*\n/gm, "");
  src = src.replace(/^import [\w.]+\.([A-Z]\w*)\n/gm, (line, type) => new RegExp(`\\b${type}\\b`).test(body) ? line : "");
  for (let before; before !== src;) { before = src; src = blocks(join(src)); }
  return src;
}

const files = [];
(function walk(p) { for (const f of fs.readdirSync(p)) { const q = path.join(p, f); if (fs.statSync(q).isDirectory()) walk(q); else if (q.endsWith(".kt")) files.push(q); } })("src");
let changed = 0;
for (const file of files) {
  const raw = fs.readFileSync(file, "utf8"), windows = raw.includes("\r\n"), src = raw.replaceAll("\r\n", "\n");
  const out = shorten(src, path.basename(file, ".kt"));
  if (out !== src) { fs.writeFileSync(file, windows ? out.replaceAll("\n", "\r\n") : out); changed++; }
}
console.log(`${changed} of ${files.length} files changed`);
