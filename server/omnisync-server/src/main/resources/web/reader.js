/* OmniRead LAN Web-Reader (vanilla JS, no external dependencies). */
(function () {
  'use strict';
  var state = {
    token: localStorage.getItem('omniread_token') || '',
    books: [],
    book: null,
    pages: [],
    page: 0,
    saveTimer: null
  };
  var $ = function (id) { return document.getElementById(id); };
  var themes = ['paper', 'sepia', 'night', 'eink'];

  function setTheme(name) {
    document.body.setAttribute('data-theme', name);
    localStorage.setItem('omniread_theme', name);
  }
  function cycleTheme() {
    var cur = document.body.getAttribute('data-theme') || 'paper';
    setTheme(themes[(themes.indexOf(cur) + 1) % themes.length]);
  }
  function setFont(delta) {
    var cur = parseInt(localStorage.getItem('omniread_font') || '20', 10);
    cur = Math.max(14, Math.min(32, cur + delta));
    localStorage.setItem('omniread_font', String(cur));
    document.documentElement.style.setProperty('--reader-font', cur + 'px');
  }
  function show(view) {
    $('loginView').hidden = view !== 'login';
    $('shelfView').hidden = view !== 'shelf';
    $('readerView').hidden = view !== 'reader';
  }
  function esc(s) {
    var d = document.createElement('div');
    d.textContent = s;
    return d.innerHTML;
  }
  function decodeEntities(s) {
    var ta = document.createElement('textarea');
    ta.innerHTML = s;
    return ta.value;
  }
  function plainTextFromMarkup(raw) {
    if (raw.indexOf('<') === -1) return raw;
    var cleaned = raw
      .replace(/<\?xml[^>]*\?>/gi, ' ')
      .replace(/<(script|style)[^>]*>[\s\S]*?<\/\1>/gi, ' ')
      .replace(/<\/(p|div|h[1-6]|li|br|tr|section)>/gi, '\n')
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<[^>]+>/g, ' ');
    return decodeEntities(cleaned).replace(/[ \t]+/g, ' ').replace(/\n\s*\n+/g, '\n\n').trim();
  }
  function paginate(text, size) {
    var paras = text.split(/\n+/).map(function (p) { return p.trim(); }).filter(Boolean);
    var pages = [], cur = '';
    paras.forEach(function (p) {
      if (cur && cur.length + p.length + 2 > size) {
        pages.push(cur);
        cur = '';
      }
      if (p.length > size) {
        var rest = p;
        while (rest.length > size) {
          if (cur) { pages.push(cur); cur = ''; }
          var cut = rest.lastIndexOf(' ', size);
          if (cut < size * 0.5) cut = size;
          pages.push(rest.slice(0, cut).trim());
          rest = rest.slice(cut).trim();
        }
        cur = rest;
      } else {
        cur = cur ? cur + '\n\n' + p : p;
      }
    });
    if (cur) pages.push(cur);
    return pages.length ? pages : ['(пустой текст)'];
  }
  function api(path, opts) {
    opts = opts || {};
    opts.headers = opts.headers || {};
    if (state.token) opts.headers['Authorization'] = 'Bearer ' + state.token;
    return fetch(path, opts).then(function (r) {
      if (!r.ok) return r.text().then(function (t) { throw new Error('HTTP ' + r.status + ': ' + t.slice(0, 160)); });
      return r;
    });
  }
  function login() {
    var login = $('login').value.trim().toLowerCase();
    var proof = $('proof').value.trim();
    $('loginMsg').textContent = 'Вход…';
    fetch('/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ login: login, authProof: proof })
    }).then(function (r) {
      return r.json().then(function (j) { return { ok: r.ok, body: j }; });
    }).then(function (res) {
      if (!res.ok || !res.body.token) throw new Error(res.body.error || 'unauthorized');
      state.token = res.body.token;
      localStorage.setItem('omniread_token', state.token);
      $('loginMsg').textContent = '';
      loadShelf();
    }).catch(function (e) {
      $('loginMsg').textContent = 'Ошибка входа: ' + e.message;
    });
  }
  function loadShelf() {
    api('/api/books').then(function (r) { return r.json(); }).then(function (j) {
      state.books = j.books || [];
      renderShelf();
      show('shelf');
    }).catch(function (e) {
      state.token = '';
      localStorage.removeItem('omniread_token');
      show('login');
      $('loginMsg').textContent = 'Сессия истекла или сервер недоступен: ' + e.message;
    });
  }
  function renderShelf() {
    var list = $('bookList');
    list.innerHTML = '';
    $('shelfMsg').textContent = state.books.length ? '' : 'На сервере пока нет книг. Загрузите книгу через POST /api/upload.';
    state.books.forEach(function (b) {
      var el = document.createElement('div');
      el.className = 'bookCard';
      el.innerHTML = '<div><div style="font-size:19px">' + esc(b.title || b.id) + '</div>' +
        '<div class="bookMeta">' + esc(b.author || 'неизвестный автор') + ' · ' + esc((b.format || 'epub').toUpperCase()) + '</div></div>' +
        '<div class="bookMeta">читать →</div>';
      el.addEventListener('click', function () { openBook(b); });
      list.appendChild(el);
    });
  }
  function openBook(book) {
    $('shelfMsg').textContent = 'Загрузка книги…';
    api('/api/books/' + encodeURIComponent(book.id) + '/file').then(function (r) { return r.text(); }).then(function (raw) {
      state.book = book;
      $('bookTitle').textContent = book.title || book.id;
      state.pages = paginate(plainTextFromMarkup(raw), 1400);
      state.page = 0;
      show('reader');
      api('/api/progress/' + encodeURIComponent(book.id)).then(function (r) { return r.text(); }).then(function (t) {
        try {
          var p = JSON.parse(t || '{}');
          if (typeof p.page === 'number' && p.page >= 0 && p.page < state.pages.length) state.page = p.page;
        } catch (e) { /* ignore */ }
        renderPage();
      }).catch(function () { renderPage(); });
    }).catch(function (e) {
      $('shelfMsg').textContent = 'Не удалось открыть книгу: ' + e.message;
    });
  }
  function renderPage() {
    var text = state.pages[state.page] || '';
    $('pageContent').innerHTML = text.split(/\n\n+/).map(function (p) { return '<p>' + esc(p) + '</p>'; }).join('');
    var total = state.pages.length;
    $('pageInfo').textContent = 'Страница ' + (state.page + 1) + ' из ' + total;
    var pct = total > 1 ? Math.round(state.page * 100 / (total - 1)) : 100;
    $('progressLabel').textContent = pct + '%';
    $('prevBtn').disabled = state.page <= 0;
    $('nextBtn').disabled = state.page >= total - 1;
    saveProgress(pct);
    window.scrollTo(0, 0);
  }
  function saveProgress(pct) {
    if (!state.book) return;
    if (state.saveTimer) clearTimeout(state.saveTimer);
    var body = JSON.stringify({ percent: pct / 100, page: state.page, pages: state.pages.length, updatedAt: Date.now() });
    state.saveTimer = setTimeout(function () {
      api('/api/progress/' + encodeURIComponent(state.book.id), { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: body }).catch(function () { /* offline-tolerant */ });
    }, 400);
  }
  function nextPage() { if (state.page < state.pages.length - 1) { state.page++; renderPage(); } }
  function prevPage() { if (state.page > 0) { state.page--; renderPage(); } }

  setTheme(localStorage.getItem('omniread_theme') || 'paper');
  setFont(0);
  $('loginBtn').addEventListener('click', login);
  $('proof').addEventListener('keydown', function (e) { if (e.key === 'Enter') login(); });
  $('themeBtn').addEventListener('click', cycleTheme);
  $('fontInc').addEventListener('click', function () { setFont(2); });
  $('fontDec').addEventListener('click', function () { setFont(-2); });
  $('nextBtn').addEventListener('click', nextPage);
  $('prevBtn').addEventListener('click', prevPage);
  $('backBtn').addEventListener('click', function () { state.book = null; show('shelf'); loadShelf(); });
  document.addEventListener('keydown', function (e) {
    if ($('readerView').hidden) return;
    if (e.key === 'ArrowRight' || e.key === 'PageDown' || e.key === ' ') { e.preventDefault(); nextPage(); }
    if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); prevPage(); }
  });
  if (state.token) loadShelf(); else show('login');
})();
