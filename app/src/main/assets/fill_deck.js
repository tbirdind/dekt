// Fills in a deck site's own "new deck" form. It never presses Create, and does nothing on a sign-in page.
// Called every second or so with {name, format: [names], visibility, list, force}, or {describe: true}.
// Sites that work differently also send {asks: [parts], newForm: [headings], game: [names], opener: [buttons]}.
// Slower steps carry on after it returns, and the next call reports how they went.
(function (deck) {
  try { return main(); } catch (e) {
    return JSON.stringify({ signIn: false, busy: false, done: [], error: String(e && e.stack || e).slice(0, 800) });
  }
  function main() {
  const SAVED = 'dektFilled';
  const load = () => { try { return JSON.parse(sessionStorage.getItem(SAVED)) || {}; } catch (e) { return {}; } };
  const state = window.__dekt = window.__dekt || { done: load(), auto: new WeakMap(), pasted: new WeakSet(), clicked: {}, busy: false, log: [] };
  const mark = (key, on) => {
    if (on) state.done[key] = true; else delete state.done[key];
    try { sessionStorage.setItem(SAVED, JSON.stringify(state.done)); } catch (e) { }
  };
  const log = text => { state.log.push(text); if (state.log.length > 60) state.log.shift(); };
  // The start of an element's code, for the log, without anything typed into it.
  const brief = el => el ? el.cloneNode(false).outerHTML.replace(/ (value|href|src|style)="[^"]*"/g, '').slice(0, 220) : 'none';
  const report = signIn => JSON.stringify({ signIn: signIn, busy: state.busy, done: Object.keys(state.done) });
  const wait = ms => new Promise(r => setTimeout(r, ms));
  const norm = s => (s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
  const shown = el => {
    const r = el.getBoundingClientRect(), s = getComputedStyle(el);
    return r.width > 1 && r.height > 1 && s.visibility !== 'hidden' && s.display !== 'none';
  };
  const FIELDS = 'input, select, textarea, [role=combobox], [role=listbox], [role=switch], [aria-haspopup=listbox]';
  const PRESSABLE = 'select, button, input:not([type=hidden]), [role=combobox], [role=button], [role=listbox], [aria-haspopup], [tabindex]';
  const FORMATS = ['standard', 'modern', 'commander', 'commander edh', 'edh', 'pioneer', 'legacy', 'vintage', 'pauper', 'custom'];
  const follows = (a, b) => (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;

  // A page can hold several pop-ups (menus, ads, cookie notices), so use the one that has the form in it.
  const dialogs = [...document.querySelectorAll('[role=dialog], dialog[open], .modal')].filter(shown).reverse();
  const root = dialogs.find(d => nameBoxIn(d)) || (nameBoxIn(document) ? document : dialogs[0] || document);
  const all = css => [...root.querySelectorAll(css)].filter(el => !el.disabled);

  // Decks are named in a "Deck name" box on some sites and a plain "Name" box on others.
  function saysDeckName(el) { return /\b(deck name|decklist name|name of your deck|name for your decklist)\b/.test(hints(el)); }
  function nameBoxIn(where) {
    const boxes = [...where.querySelectorAll('input, textarea')].filter(el => !el.disabled && shown(el) &&
      !/^(hidden|password|checkbox|radio|email|number|submit|button|reset|image|file|date|time|range|color|tel|url)$/.test(el.type));
    return boxes.find(el => saysDeckName(el) && !/\b(search|filter)\b/.test(hints(el))) || boxes.find(el => el.type === 'text' &&
      /\b(name|deck title|title)\b/.test(hints(el)) && !/\b(user|username|first|last|folder|search|tag|card|commander|email)\b/.test(hints(el)));
  }
  // Everything on the page that says what a control is for.
  function hints(el) {
    const by = (el.getAttribute('aria-labelledby') || '').split(/\s+/).map(id => id && document.getElementById(id)).filter(Boolean);
    const parts = [el.getAttribute('aria-label'), el.getAttribute('placeholder'), el.getAttribute('name'), el.id]
      .concat([...(el.labels || [])].concat(by).map(l => textOf(l)));
    let box = el.parentElement;
    for (let i = 0; box && i < 3; i++, box = box.parentElement) {
      if ([...box.querySelectorAll(FIELDS)].some(c => c !== el && !el.contains(c) && !c.contains(el))) break;
      const text = textOf(box);
      if (text && text.length < 80) { parts.push(text); break; }
    }
    return norm(parts.join(' ').replace(/([a-z])([A-Z])/g, '$1 $2'));
  }
  function textOf(el) {
    const copy = el.cloneNode(true);
    copy.querySelectorAll('select, option, textarea, [role=option], script, style').forEach(x => x.remove());
    return copy.textContent.trim();
  }
  // Visible elements that directly hold exactly this text.
  function reading(where, names) {
    return [...where.querySelectorAll('*')].filter(el => {
      if (/^(SCRIPT|STYLE|OPTION|SELECT|TEXTAREA)$/.test(el.tagName)) return false;
      const own = [...el.childNodes].filter(n => n.nodeType === 3).map(n => n.data).join('');
      return own && own.length < 60 && names.includes(norm(own)) && shown(el);
    });
  }
  function type(el, value) {
    const proto = { TEXTAREA: HTMLTextAreaElement, SELECT: HTMLSelectElement }[el.tagName] || HTMLInputElement;
    Object.getOwnPropertyDescriptor(proto.prototype, 'value').set.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  // Some pages put their own text back a moment later, so check, and type it like a keyboard would if needed.
  async function write(find, value) {
    let el = find();
    if (!el) return false;
    type(el, value);
    await wait(150);
    el = find();
    if (el && el.value !== value) {
      log('text did not stay, typing it instead');
      el.focus();
      el.select();
      document.execCommand('insertText', false, value);
      await wait(200);
      el = find();
    }
    return !!el && el.value === value;
  }
  function choose(select, names) {
    const option = names.map(n => [...select.options].find(o => norm(o.textContent) === n)).find(Boolean);
    if (!option) return false;
    type(select, option.value);
    return select.value === option.value;
  }
  const offers = (select, names) => names.every(n => [...select.options].some(o => norm(o.textContent) === n));

  const isMenu = c => !(c.tagName === 'INPUT' && /^(checkbox|radio|submit|button|file|password)$/.test(c.type)) && !c.matches('[role=checkbox], [role=radio], [role=switch]');
  const beside = (label, c) => {
    const l = label.getBoundingClientRect(), r = c.getBoundingClientRect();
    return r.bottom > l.top - 10 && r.top - l.bottom < 90;
  };

  // The control that comes right after a heading such as "Format", however it was built.
  function controlAfter(headings, values) {
    for (const label of reading(root, headings)) {
      if (label.closest('table')) continue; // A column heading, not a form field.
      let box = label.parentElement;
      for (let i = 0; box && i < 4; i++, box = box.parentElement) {
        const after = [...new Set([...box.querySelectorAll(PRESSABLE), ...reading(box, values)])]
          .filter(c => c !== label && follows(label, c) && isMenu(c) && shown(c) && beside(label, c)).sort((a, b) => follows(a, b) ? -1 : 1);
        if (after.length) return after[0];
        if (box === root) break;
      }
    }
    // The code may be in a different order from the screen, so take what's just below the heading.
    for (const label of reading(root, headings)) {
      if (label.closest('table')) continue;
      const l = label.getBoundingClientRect();
      const below = [...new Set([...all(PRESSABLE), ...reading(root, values)])].filter(c => c !== label && !c.contains(label) && isMenu(c) && shown(c))
        .map(c => ({ c: c, r: c.getBoundingClientRect() }))
        .filter(x => x.r.top >= l.top + l.height / 2 && x.r.top - l.bottom < 70 && x.r.left < l.right && x.r.right > l.left)
        .sort((a, b) => a.r.top - b.r.top || b.r.width - a.r.width);
      if (below.length) return below[0].c;
    }
    return null;
  }
  const formatSelect = () => all('select').find(s => offers(s, ['modern', 'standard']));
  const findFormat = () => formatSelect() || controlAfter(['format', 'deck format', 'game format'], FORMATS) ||
    all('[role=combobox], [aria-haspopup]').find(m => shown(m) && /\bformat\b/.test(hints(m))) || formatBelowName();
  // A menu with no heading at all still shows a format, just below the deck's name.
  function formatBelowName() {
    const box = nameBoxIn(root);
    if (!box) return null;
    const top = box.getBoundingClientRect().bottom;
    return reading(root, FORMATS).find(el => { const y = el.getBoundingClientRect().top; return y >= top && y - top < 220 && !el.closest('table'); });
  }

  const games = (deck.game || []).map(norm);
  const findGame = () => all('select').find(s => games.some(g => offers(s, [g]))) || controlAfter(['game type', 'game'], games);

  // Some menus answer to a click and others to a finger press, so both are tried.
  function press(el, how) {
    if (how === 'click') { el.click(); return; }
    if (how === 'key') {
      const at = el.matches(PRESSABLE) ? el : el.closest(PRESSABLE) || el;
      if (at.focus) at.focus();
      for (const key of ['ArrowDown', 'Enter']) {
        if (at.getAttribute('aria-expanded') === 'true') break;
        const code = key === 'Enter' ? 13 : 40;
        at.dispatchEvent(new KeyboardEvent('keydown', { key: key, code: key, keyCode: code, which: code, bubbles: true, cancelable: true }));
      }
      return;
    }
    const r = el.getBoundingClientRect();
    const at = { bubbles: true, cancelable: true, composed: true, view: window, button: 0, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
    for (const [kind, Kind] of [['pointerdown', PointerEvent], ['mousedown', MouseEvent], ['pointerup', PointerEvent], ['mouseup', MouseEvent]]) {
      el.dispatchEvent(new Kind(kind, Object.assign({ pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: /down/.test(kind) ? 1 : 0 }, at)));
    }
    if (el.isConnected) el.click();
  }
  async function pick(find, names) {
    let menu = find();
    log('menu ' + brief(menu));
    if (!menu) return false;
    if (menu.tagName === 'SELECT') return choose(menu, names);
    const current = () => {
      let el = find();
      for (let i = 0; el && i < 3; i++, el = el.parentElement) {
        const text = norm(el.tagName === 'INPUT' ? el.value : textOf(el));
        if (text) return text;
      }
      return '';
    };
    if (names.includes(current())) return true;
    const before = new Set(reading(document, names));
    const options = () => {
      const open = [...document.querySelectorAll('[role=option], [role=menuitem], [role=menuitemradio]')].filter(shown)
        .concat(reading(document, names).filter(el => !before.has(el)));
      return names.map(n => open.find(o => norm(textOf(o)) === n)).find(Boolean);
    };
    for (const how of ['click', 'press', 'key']) {
      menu = find();
      if (menu && !options()) {
        press(menu, how);
        for (let i = 0; i < 6 && !options(); i++) await wait(120);
      }
      // A menu you can type in may only list what matches.
      const typing = document.activeElement;
      if (!options() && typing && typing !== nameBoxIn(root) && typing.tagName === 'INPUT' && typing.type !== 'checkbox' && menu && (menu.contains(typing) || typing.getAttribute('role') === 'combobox')) {
        type(typing, deck.format.includes(names[0]) ? names[0] : names[0].replace(/^./, c => c.toUpperCase()));
        for (let i = 0; i < 6 && !options(); i++) await wait(120);
      }
      if (options()) { log('opened by ' + how + ', option ' + brief(options())); break; }
    }
    if (!options()) log('menu did not open, or has no ' + names.join('/'));
    for (const how of ['click', 'press']) {
      const option = options();
      if (!option) break;
      press(option, how);
      await wait(300);
      if (names.includes(current())) return true;
    }
    menu = find();
    if (menu && menu.getAttribute('aria-expanded') === 'true') press(menu, 'press'); // Don't leave it hanging open.
    return names.includes(current());
  }

  const labelOf = r => norm((r.labels && r.labels[0] && textOf(r.labels[0])) || textOf(r) || r.getAttribute('aria-label') || hints(r));
  const isOn = b => /^(checkbox|radio)$/.test(b.type) ? b.checked : b.getAttribute('aria-checked') === 'true' || b.getAttribute('data-state') === 'checked';
  const radios = () => all('input[type=radio], [role=radio]');

  async function setVisibility(wanted) {
    const select = all('select').find(s => offers(s, ['public', 'private']));
    if (select) return choose(select, [wanted]);

    const radio = v => radios().find(r => labelOf(r) === v || norm(r.value) === v);
    if (radio('public') && radio('private')) {
      if (!radio(wanted)) return false;
      radio(wanted).click();
      await wait(100);
      return isOn(radio(wanted));
    }

    // Separate "Private" and "Unlisted" tick boxes, where neither one means public.
    const CHECKS = 'input[type=checkbox], [role=checkbox], [role=switch]';
    const card = v => {
      for (const heading of reading(root, [v])) {
        let box = heading;
        for (let i = 0; box && box !== root && i < 6; i++, box = box.parentElement) {
          const checks = box.matches(CHECKS) ? [box] : [...box.querySelectorAll(CHECKS)];
          if (checks.length > 1) {
            // Boxes kept apart from their words: take the one level with this heading.
            const y = c => { const r = (shown(c) ? c : c.parentElement).getBoundingClientRect(); return r.top + r.height / 2; };
            const near = checks.sort((a, b) => Math.abs(y(a) - y(heading)) - Math.abs(y(b) - y(heading)))[0];
            if (Math.abs(y(near) - y(heading)) < 70) return { check: near };
            break;
          }
          if (checks.length) return { check: checks[0] };
          if (i && box.querySelector('svg, img, i, input') && getComputedStyle(box).cursor === 'pointer') return { plain: box };
        }
        // Nothing marks it as a tick box, so press the words and watch the area around them.
        box = heading;
        while (box.parentElement && box.parentElement !== root && !reading(box.parentElement, ['private', 'unlisted', 'theorycrafted'].filter(x => x !== v)).length) box = box.parentElement;
        if (box !== heading && box.contains(heading) && !nameBoxIn(box)) return { plain: box, words: heading };
      }
      return null;
    };
    if (card('private') || card('unlisted')) {
      if (wanted !== 'public' && !card(wanted)) return false;
      let ok = true;
      for (const v of ['private', 'unlisted'].sort(x => x === wanted ? 1 : -1)) {
        const on = v === wanted, c = card(v);
        log(v + ' box ' + brief(c && (c.check || c.plain)));
        if (!c) continue;
        if (c.check) {
          if (isOn(c.check) !== on) { c.check.click(); await wait(150); }
          const now = card(v);
          ok = ok && !!now && !!now.check && isOn(now.check) === on;
        } else if (!!state.clicked[v] !== on) {
          // Nothing says whether this box is ticked, so look for the picture changing.
          const look = c.plain.outerHTML;
          (c.words || c.plain).click();
          await wait(200);
          const changed = !!card(v) && !!card(v).plain && card(v).plain.outerHTML !== look;
          if (changed) state.clicked[v] = on;
          ok = ok && changed;
        }
      }
      return ok;
    }
    return pick(() => controlAfter(['visibility', 'privacy', 'deck visibility'], ['public', 'private', 'unlisted']), [wanted]);
  }

  const findList = () => all('textarea').filter(shown).find(el => el !== nameBoxIn(root) && !/\b(description|comment|notes?|primer|bio|message)\b/.test(hints(el)));

  // A button that opens the box for the cards, such as "Text Editor".
  const findOpener = () => reading(root, (deck.opener || []).map(norm))[0];

  async function addList() {
    const opener = !findList() && findOpener();
    if (opener) {
      state.pasted.add(opener);
      press(opener, 'click');
      for (let i = 0; i < 15 && !findList(); i++) await wait(200);
      await wait(400);
      // Cards already in the box belong to an existing deck.
      if (findList() && findList().value.trim() && !deck.force) return;
    } else if (!findList()) {
      const paste = radios().find(r => /^paste\b/.test(labelOf(r)));
      if (!paste) return;
      if (!isOn(paste)) paste.click();
      for (let i = 0; i < 10 && !findList(); i++) await wait(200);
    }
    const box = findList();
    if (!box) return;
    state.pasted.add(box);
    mark('list', await write(findList, deck.list) || (!!findList() && findList().value.trim().length > 0));
  }

  const nameBox = nameBoxIn(root);
  if (deck.describe) return describe();
  // Never touch a page with a password on it, unless it's plainly the deck form with a hidden sign-in box.
  if (!(nameBox && saysDeckName(nameBox)) && [...document.querySelectorAll('input[type=password]')].some(shown)) return report(true);
  if (state.busy) return report(false);

  // Without being asked, only touch an empty new-deck form, so an existing deck is never changed.
  const tries = nameBox ? state.auto.get(nameBox) || 0 : 0;
  const asks = deck.asks || ['name', 'format', 'visibility'];
  const isNew = !deck.newForm || reading(root, deck.newForm.map(norm)).length > 0;
  const blankForm = nameBox && !nameBox.value && tries < 2 && isNew && (saysDeckName(nameBox) || !!findFormat());
  if (blankForm || (deck.force && (nameBox || formatSelect()))) {
    if (blankForm) { state.auto.set(nameBox, tries + 1); state.clicked = {}; }
    for (const key of Object.keys(state.done)) mark(key, false);
    run(async () => {
      log((deck.force ? 'asked' : 'auto') + ', name box ' + brief(nameBox));
      if (nameBox) await step('name', () => write(() => nameBoxIn(root), deck.name));
      if (asks.includes('game')) {
        await step('game', () => pick(findGame, games));
        // The formats belong to the game, so give the new ones time to arrive.
        for (let i = 0; i < 12 && !formatSelect(); i++) await wait(250);
      }
      await step('format', () => pick(findFormat, deck.format.map(norm)));
      if (asks.includes('visibility')) await step('visibility', () => setVisibility(norm(deck.visibility)));
      // Some forms redraw when a menu changes and lose the name.
      const again = nameBoxIn(root);
      if (again && !again.value) await step('name', () => write(() => nameBoxIn(root), deck.name));
      await addList();
    });
  } else {
    const box = findList();
    const target = box || findOpener();
    if (target && (deck.force || (state.done.name && !state.done.list && !(box && box.value) && !state.pasted.has(target)))) run(addList);
  }
  return report(false);

  function run(work) {
    state.busy = true;
    work().catch(e => log('stopped: ' + (e && e.stack || e))).then(() => { state.busy = false; });
  }
  async function step(key, work) {
    try { mark(key, await work()); } catch (e) { mark(key, false); log(key + ' failed: ' + (e && e.stack || e)); }
    log(key + ': ' + (state.done[key] ? 'done' : 'not done'));
  }

  // How the form is built, without anything typed into it, to help fix a form Dekt can't fill.
  function describe() {
    const format = reading(root, ['format', 'deck format'])[0];
    let box = nameBox || format || root;
    while (box.parentElement && ((format && !box.contains(format)) || box === nameBox || box === format)) box = box.parentElement;
    for (let i = 0; i < 2 && box.parentElement && box.parentElement !== document.body; i++) box = box.parentElement;
    const copy = (box === document ? document.body : box).cloneNode(true);
    copy.querySelectorAll('script, style, iframe, img, path, noscript').forEach(x => x.remove());
    [copy, ...copy.querySelectorAll('*')].forEach(el => [...el.attributes].forEach(a => {
      if (/^(value|href|src|srcset|style|d)$/.test(a.name)) el.removeAttribute(a.name);
    }));
    copy.querySelectorAll('textarea').forEach(t => { t.textContent = ''; });
    const fields = [...document.querySelectorAll('input, select, textarea, [contenteditable=true], [role=combobox], [role=listbox]')].slice(0, 40)
      .map(el => (shown(el) ? '' : '(hidden) ') + brief(el));
    // Without the form in view, leave out the page's words, which could be about anything.
    const found = nameBox || format;
    return JSON.stringify({
      page: location.host + location.pathname, browser: navigator.userAgent, frames: document.querySelectorAll('iframe').length,
      log: state.log, fields: fields, form: found ? copy.outerHTML.replace(/\s+/g, ' ').slice(0, 14000) : ''
    });
  }
  }
})
