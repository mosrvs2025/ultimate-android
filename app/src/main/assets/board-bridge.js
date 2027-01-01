/* Between Board (Lumen, a website) and the phone. Runs before it, in the app and in a computer's browser. */
(function () {
  'use strict';
  var phone = window.BoardPhone;
  var base = new URL('./', location.href.split('#')[0]).href;
  var read = function (k) { try { return JSON.parse(localStorage.getItem(k) || '{}'); } catch (e) { return {}; } };
  try {
    // Live sharing goes through the phone: no relay on the internet.
    var s = read('lumen:settings'); s.collabUrl = phone ? 'wss://board.ultimate.local' : base.replace(/^http/, 'ws').replace(/\/$/, '');
    localStorage.setItem('lumen:settings', JSON.stringify(s)); localStorage.setItem('lumen:onboarded', '1');
  } catch (e) {}
  if (!phone) return;

  // The phone is the relay itself, so its own page needs no socket: messages go straight to the app.
  var sock = null;
  // Nothing stays shared from last time: only a sharing started just now survives the page starting again.
  var wanted = sessionStorage.getItem('board:room'); if (!wanted) try { localStorage.removeItem('lumen:rooms'); } catch (e) {}
  // Whatever asks for a live room, Board's own "Share live" too, opens the computer panel for it.
  function Socket(url) { var me = this; me.readyState = 0; sock = me; var room = String(url).split('/room/')[1]; if (room) { sessionStorage.setItem('board:room', room); phone.room(room); } setTimeout(function () { if (me.readyState === 0) { me.readyState = 1; if (me.onopen) me.onopen(); } }, 0); }
  Socket.CONNECTING = 0; Socket.OPEN = 1; Socket.CLOSING = 2; Socket.CLOSED = 3;
  Socket.prototype.send = function (d) { phone.send(String(d)); };
  Socket.prototype.close = function () { this.readyState = 3; if (sock === this) sock = null; };
  window.WebSocket = Socket;
  window.boardHear = function (t) { if (sock && sock.onmessage) sock.onmessage({ data: t }); };

  // Share the board that is open in a room, or stop (an empty room). The page starts again so that it takes.
  window.boardShare = function (room) {
    var open = localStorage.getItem('lumen:current'); if (!open) return false;
    var rooms = read('lumen:rooms'); sessionStorage.setItem('board:room', room); if ((rooms[open] || '') === room) return true;
    if (room) rooms[open] = room; else delete rooms[open];
    localStorage.setItem('lumen:rooms', JSON.stringify(rooms)); location.reload(); return true;
  };
  // The watch turns through slides.
  window.boardStep = function (n) { if (document.querySelector('.app.presenting')) window.dispatchEvent(new KeyboardEvent('keydown', { key: n > 0 ? 'ArrowRight' : 'ArrowLeft', bubbles: true, cancelable: true })); };

  // The one button Board does not have: open this board on a computer.
  addEventListener('DOMContentLoaded', function () {
    if (!phone.sharing()) return;
    var css = document.createElement('style');
    css.textContent = '#board-computer{position:fixed;z-index:6;bottom:calc(18px + env(safe-area-inset-bottom));left:50%;transform:translateX(-50%);height:40px;padding:0 16px;border:0;border-radius:20px;background:#5b5bd6;color:#fff;font:600 14px system-ui}@media (min-width:730px){#board-computer{left:auto;right:64px;transform:none}}body:has(.app.presenting) #board-computer{display:none}';
    var b = document.createElement('button'); b.id = 'board-computer'; b.textContent = 'Computer'; b.setAttribute('aria-label', 'Open this board on a computer');
    b.onclick = function () { phone.share(); };
    document.head.appendChild(css); document.body.appendChild(b);
  });

  // A page in an app cannot "download": what would be is handed to the phone to keep.
  function keep(a) {
    if (!a.download || !/^(blob|data):/.test(a.href)) return false;
    var name = a.download;
    fetch(a.href).then(function (r) { return r.blob(); }).then(function (b) { var f = new FileReader(); f.onload = function () { phone.file(name, String(f.result)); }; f.readAsDataURL(b); });
    return true;
  }
  var click = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () { if (!keep(this)) click.call(this); };
  addEventListener('click', function (e) { var a = e.target.closest && e.target.closest('a[download]'); if (a && keep(a)) e.preventDefault(); }, true);
})();
