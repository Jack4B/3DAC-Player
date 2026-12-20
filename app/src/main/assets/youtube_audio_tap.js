// 3DAC Player – YouTube audio tap.
// Runs inside YouTube's own web player page (embed or mobile watch page) loaded in an off-screen
// WebView. It does not fetch or decode anything itself: it takes the sound the YouTube player has
// already decoded (Web Audio MediaElementSource, the same way browser equalizer extensions work),
// silences the page's own output and hands the PCM to the app, which plays it through the 3DAC
// DSP chain. The bridge object (window.DAC3) is provided by the app. Placeholders BIN and TAP are
// replaced by the app before injection.
(function () {
  'use strict';
  if (window.__dac3) return;
  window.__dac3 = true;
  var BIN = __BIN__;   // ArrayBuffer messages supported by the WebView
  var TAP = __TAP__;   // false: fallback, let the page play the sound itself
  var bridge = window.DAC3;
  if (!bridge) return;

  // The page stays "visible": the app is a background audio player, the WebView is never on screen.
  try {
    Object.defineProperty(Document.prototype, 'hidden', { configurable: true, get: function () { return false; } });
    Object.defineProperty(Document.prototype, 'visibilityState', { configurable: true, get: function () { return 'visible'; } });
  } catch (e) { /* ignore */ }
  var stop = function (e) { e.stopImmediatePropagation(); };
  window.addEventListener('visibilitychange', stop, true);
  document.addEventListener('visibilitychange', stop, true);

  function send(o) { try { bridge.postMessage(JSON.stringify(o)); } catch (e) { /* ignore */ } }

  var ctx = null;
  var tapped = [];          // video elements routed into the tap
  var video = null;
  var wantPlay = true;      // what the app asked for last
  var readySent = false;
  var heard = false;        // a non-silent sample came through the tap
  var playedWhileSilent = 0;
  var lastT = -1;
  var errSent = false;

  function b64(u8) {
    var s = '', CH = 0x8000;
    for (var i = 0; i < u8.length; i += CH) s += String.fromCharCode.apply(null, u8.subarray(i, i + CH));
    return btoa(s);
  }

  function ensureContext() {
    if (ctx) return ctx;
    var AC = window.AudioContext || window.webkitAudioContext;
    try { ctx = new AC({ sampleRate: 48000 }); } catch (e) { ctx = new AC(); }
    var proc = ctx.createScriptProcessor(4096, 2, 2);
    proc.onaudioprocess = function (e) {
      var ob = e.outputBuffer;
      for (var c = 0; c < ob.numberOfChannels; c++) ob.getChannelData(c).fill(0);
      var v = video;
      // Nothing to hand over while paused or stalled: the processor only sees silence then.
      if (!v || v.paused || v.readyState < 3) return;
      var ib = e.inputBuffer;
      var L = ib.getChannelData(0);
      var R = ib.numberOfChannels > 1 ? ib.getChannelData(1) : L;
      var n = L.length, out = new Int16Array(n * 2), peak = 0;
      for (var i = 0; i < n; i++) {
        var l = L[i], r = R[i];
        var a = l < 0 ? -l : l; if (a > peak) peak = a;
        a = r < 0 ? -r : r; if (a > peak) peak = a;
        l = l > 1 ? 1 : (l < -1 ? -1 : l);
        r = r > 1 ? 1 : (r < -1 ? -1 : r);
        out[2 * i] = l < 0 ? l * 32768 : l * 32767;
        out[2 * i + 1] = r < 0 ? r * 32768 : r * 32767;
      }
      if (peak > 1e-5) heard = true;
      try {
        if (BIN) bridge.postMessage(out.buffer); else bridge.postMessage('B:' + b64(new Uint8Array(out.buffer)));
      } catch (err) { /* ignore */ }
    };
    proc.connect(ctx.destination);
    ctx.__proc = proc;
    send({ k: 'fmt', rate: ctx.sampleRate });
    return ctx;
  }

  function tap(v) {
    if (!TAP || tapped.indexOf(v) >= 0) return;
    tapped.push(v);
    var c = ensureContext();
    try { c.createMediaElementSource(v).connect(c.__proc); } catch (e) { send({ k: 'log', m: 'tap: ' + e }); }
  }

  bridge.onmessage = function (ev) {
    var m = ev.data;
    if (typeof m !== 'string') return;
    if (m === 'play') { wantPlay = true; if (video) video.play().catch(function () {}); }
    else if (m === 'pause') { wantPlay = false; if (video) video.pause(); }
    else if (m.indexOf('seek:') === 0) {
      var t = parseFloat(m.substring(5));
      if (video && isFinite(t)) { video.currentTime = t; lastT = t; }
    }
  };

  function isAd() {
    var p = document.querySelector('.html5-video-player');
    return !!(p && (p.classList.contains('ad-showing') || p.classList.contains('ad-interrupting')));
  }

  function errorText() {
    var e = document.querySelector('.ytp-error, .ytp-error-content-wrap, .player-unavailable');
    if (!e) return '';
    var st = window.getComputedStyle(e);
    if (st.display === 'none' || st.visibility === 'hidden') return '';
    return (e.textContent || 'error').replace(/\s+/g, ' ').trim().slice(0, 200);
  }

  setInterval(function () {
    var v = document.querySelector('video');
    if (v && v !== video) { video = v; tap(v); }
    if (ctx && ctx.state === 'suspended') ctx.resume().catch(function () {});
    if (!video) {
      var err0 = errorText();
      if (err0 && !errSent) { errSent = true; send({ k: 'err', m: err0 }); }
      return;
    }
    if (wantPlay && video.paused && !video.ended) video.play().catch(function () {});
    var ad = isAd();
    var d = video.duration;
    if (!readySent && !ad && video.readyState >= 1 && (d === Infinity || (isFinite(d) && d > 0))) {
      readySent = true;
      send({ k: 'ready', dur: isFinite(d) ? d : -1, rate: ctx ? ctx.sampleRate : 0, title: document.title });
    }
    var t = video.currentTime;
    send({ k: 'st', t: t, p: video.paused, ad: ad, e: video.ended && !ad });
    // Fallback: the tap stays silent while the video clearly plays (e.g. protected media).
    if (TAP && !heard && !video.paused && !ad && lastT >= 0 && t > lastT && t - lastT < 2) {
      playedWhileSilent += t - lastT;
      if (playedWhileSilent > 6) { playedWhileSilent = -1e9; send({ k: 'silent', t: t }); }
    }
    lastT = t;
    var err = errorText();
    if (err && !errSent) { errSent = true; send({ k: 'err', m: err }); }
  }, 250);
})();
