// Fills in a deck site's own "new deck" form. It never presses Create, and does nothing on a sign-in page.
// Called with {name, format: [names], visibility, list, force}. Returns what has been filled so far.
(function (deck) {
  const state = window.__dekt = window.__dekt || { done: {}, tried: new WeakSet() };
  const norm = s => (s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
  const shown = el => {
    const r = el.getBoundingClientRect(), s = getComputedStyle(el);
    return r.width > 1 && r.height > 1 && s.visibility !== 'hidden' && s.display !== 'none';
  };
  const report = signIn => JSON.stringify({ signIn: signIn, done: Object.keys(state.done).filter(k => state.done[k]) });
  if ([...document.querySelectorAll('input[type=password]')].some(shown)) return report(true);

  const dialogs = [...document.querySelectorAll('[role=dialog], dialog[open], .modal')].filter(shown);
  const root = dialogs.length ? dialogs[dialogs.length - 1] : document;
  const all = css => [...root.querySelectorAll(css)].filter(el => !el.disabled);
  const CONTROLS = 'input, select, textarea, [role=combobox], [role=listbox], [role=switch], [aria-haspopup=listbox]';

  // Everything on the page that says what a control is for.
  function hints(el) {
    const by = (el.getAttribute('aria-labelledby') || '').split(/\s+/).map(id => id && document.getElementById(id)).filter(Boolean);
    const parts = [el.getAttribute('aria-label'), el.getAttribute('placeholder'), el.getAttribute('name'), el.id]
      .concat([...(el.labels || [])].concat(by).map(l => ownText(l)));
    let box = el.parentElement;
    for (let i = 0; box && i < 3; i++, box = box.parentElement) {
      if ([...box.querySelectorAll(CONTROLS)].some(c => c !== el && !el.contains(c) && !c.contains(el))) break;
      const text = ownText(box);
      if (text && text.length < 80) { parts.push(text); break; }
    }
    return norm(parts.join(' ').replace(/([a-z])([A-Z])/g, '$1 $2'));
  }
  function ownText(el) {
    const copy = el.cloneNode(true);
    copy.querySelectorAll('select, option, textarea, [role=option], script, style').forEach(x => x.remove());
    return copy.textContent.trim();
  }
  function type(el, value) {
    const proto = { TEXTAREA: HTMLTextAreaElement, SELECT: HTMLSelectElement }[el.tagName] || HTMLInputElement;
    Object.getOwnPropertyDescriptor(proto.prototype, 'value').set.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  function choose(select, names) {
    const option = names.map(n => [...select.options].find(o => norm(o.textContent) === n)).find(Boolean);
    if (!option) return false;
    type(select, option.value);
    return select.value === option.value;
  }
  const offers = (select, names) => names.every(n => [...select.options].some(o => norm(o.textContent) === n));

  const texts = all('input:not([type]), input[type=text]').filter(shown);
  const nameBox = texts.find(el => /\b(deck name|name|deck title|title)\b/.test(hints(el)) &&
    !/\b(user|username|first|last|folder|search|tag|card|commander|email)\b/.test(hints(el)));
  const selects = all('select');
  const menus = all('[role=combobox], [role=listbox], [aria-haspopup=listbox]').filter(shown);
  const formats = selects.find(s => offers(s, ['modern', 'standard']));
  const formatMenu = formats ? null : menus.find(m => /\bformat\b/.test(hints(m)));
  const listBox = all('textarea').filter(shown).find(el => !/\b(description|comment|notes?|primer|bio|message)\b/.test(hints(el)));

  // Without being asked, only touch an empty new-deck form, so an existing deck is never changed.
  const blankForm = nameBox && !nameBox.value && (formats || formatMenu);
  if (blankForm) state.done = {};
  const go = deck.force || blankForm;
  const formatNames = deck.format.map(norm), visibility = norm(deck.visibility);

  // Opens a custom drop-down and picks from it. The result shows up in the next report.
  function pickFromMenu(menu, names, key) {
    if (state.tried.has(menu) && !deck.force) return;
    state.tried.add(menu);
    menu.click();
    setTimeout(() => {
      const options = [...document.querySelectorAll('[role=option]')].filter(shown);
      const option = names.map(n => options.find(o => norm(o.textContent) === n)).find(Boolean);
      if (option) { option.click(); state.done[key] = true; } else if (menu.getAttribute('aria-expanded') === 'true') menu.click();
    }, 350);
  }

  if (go) {
    if (nameBox) { type(nameBox, deck.name); state.done.name = true; }
    if (formats) state.done.format = choose(formats, formatNames);
    else if (formatMenu) pickFromMenu(formatMenu, formatNames, 'format');
    setVisibility();
  }
  if (listBox && (deck.force || (state.done.name && !listBox.value && !state.tried.has(listBox)))) {
    state.tried.add(listBox);
    type(listBox, deck.list);
    state.done.list = true;
  }
  return report(false);

  function setVisibility() {
    const select = selects.find(s => offers(s, ['public', 'private']));
    if (select) { state.done.visibility = choose(select, [visibility]); return; }

    const radios = all('input[type=radio], [role=radio]');
    const radio = v => radios.find(r => norm(ownText((r.labels && r.labels[0]) || r) || r.value) === v);
    if (radio('public') && radio('private')) {
      const r = radio(visibility);
      if (r) { r.click(); state.done.visibility = true; }
      return;
    }

    const boxes = all('input[type=checkbox], [role=switch]');
    const box = v => boxes.find(b => new RegExp('\\b' + v + '\\b').test(hints(b)));
    const isOn = b => b.type === 'checkbox' ? b.checked : b.getAttribute('aria-checked') === 'true';
    const only = { private: box('private'), unlisted: box('unlisted') };
    if (only.private || only.unlisted) {
      if (visibility !== 'public' && !only[visibility]) return;
      for (const v of ['private', 'unlisted']) if (only[v] && isOn(only[v]) !== (v === visibility)) only[v].click();
      state.done.visibility = true;
      return;
    }

    const menu = menus.find(m => /\b(visibility|privacy)\b/.test(hints(m)));
    if (menu) setTimeout(() => pickFromMenu(menu, [visibility], 'visibility'), 800);
  }
})
