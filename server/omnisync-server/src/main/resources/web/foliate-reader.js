/* OmniRead foliate-js integration (vendored pinned MIT donor 78914aef). */
import './foliate/view.js';

const token = localStorage.getItem('omniread_token') || '';
const view = document.getElementById('fview');
const select = document.getElementById('bookSelect');
const msg = document.getElementById('msg');
const themes = ['paper', 'sepia', 'night', 'eink'];
let books = [];

function setTheme(name) {
  document.body.setAttribute('data-theme', name);
  localStorage.setItem('omniread_theme', name);
  if (view.renderer && view.renderer.setStyles) {
    const css = getComputedStyle(document.body);
    view.renderer.setStyles('body{color:' + css.getPropertyValue('--ink') + ';background:' + css.getPropertyValue('--paper') + ';}');
  }
}
function authHeaders() { return token ? { Authorization: 'Bearer ' + token } : {}; }

async function loadBooks() {
  if (!token) {
    msg.textContent = 'Сначала войдите на странице /reader — токен сохранится и здесь.';
    return;
  }
  try {
    const r = await fetch('/api/books', { headers: authHeaders() });
    if (!r.ok) throw new Error('HTTP ' + r.status);
    books = (await r.json()).books || [];
    select.innerHTML = '';
    books.forEach(function (b, i) {
      const opt = document.createElement('option');
      opt.value = String(i);
      opt.textContent = (b.title || b.id) + ' (' + (b.format || '').toUpperCase() + ')';
      select.appendChild(opt);
    });
    msg.textContent = books.length ? 'Книг: ' + books.length : 'На сервере нет книг';
    if (books.length) openBook(0);
  } catch (e) {
    msg.textContent = 'Ошибка полки: ' + e.message;
  }
}
async function openBook(index) {
  const b = books[index];
  if (!b) return;
  try {
    msg.textContent = 'Загрузка «' + (b.title || b.id) + '»…';
    const r = await fetch('/api/books/' + encodeURIComponent(b.id) + '/raw', { headers: authHeaders() });
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const buf = await r.arrayBuffer();
    await view.open(buf);
    msg.textContent = b.title || b.id;
    if (view.renderer && view.renderer.next) await view.renderer.next();
    setTheme(localStorage.getItem('omniread_theme') || 'paper');
  } catch (e) {
    msg.textContent = 'foliate-js: ' + e.message;
  }
}

document.getElementById('prev').addEventListener('click', function () { if (view.renderer && view.renderer.prev) view.renderer.prev(); });
document.getElementById('next').addEventListener('click', function () { if (view.renderer && view.renderer.next) view.renderer.next(); });
select.addEventListener('change', function () { openBook(Number(select.value)); });
document.getElementById('theme').addEventListener('click', function () {
  const cur = document.body.getAttribute('data-theme') || 'paper';
  setTheme(themes[(themes.indexOf(cur) + 1) % themes.length]);
});
document.addEventListener('keydown', function (e) {
  if (e.key === 'ArrowRight' || e.key === 'PageDown' || e.key === ' ') { e.preventDefault(); if (view.renderer && view.renderer.next) view.renderer.next(); }
  if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); if (view.renderer && view.renderer.prev) view.renderer.prev(); }
});
setTheme(localStorage.getItem('omniread_theme') || 'paper');
loadBooks();
