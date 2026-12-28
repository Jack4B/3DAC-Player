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
  var wantRate = __RATE__;  // playback speed asked by the app (pitch kept by the browser)
  var workletPort = null;
  var readySent = false;
  var heard = false;        // a non-silent sample came through the tap
  var playedWhileSilent = 0;
  var lastT = -1;
  var lastTickAt = performance.now();
  var errSent = false;

  // Nobody sees the picture: while it is not drawn, playing costs far less battery. It comes back
  // for adverts, and for good when the video does not go on without it.
  var pictureOff = false;
  var pictureNeeded = false;
  var movingTicks = 0;
  var dueSec = 0;           // how far the video should have come without its picture, and has
  var doneSec = 0;
  function showPicture() {
    movingTicks = 0;
    dueSec = doneSec = 0;
    if (!pictureOff) return;
    pictureOff = false;
    video.style.removeProperty('display');
  }
  function watchPicture(ad, step, sinceSec) {
    if (pictureNeeded) return;
    if (ad || video.ended) { showPicture(); return; }
    if (!wantPlay) { dueSec = doneSec = 0; return; }
    var moved = step > 0 && step < 5;
    if (!pictureOff) {
      if (moved) movingTicks++;
      if (movingTicks < 12) return;
      pictureOff = true;
    }
    // the page may write the style anew
    if (video.style.display !== 'none') video.style.setProperty('display', 'none', 'important');
    if (moved) doneSec += step;
    // waiting for the network is no fault of the picture, unless it takes very long
    dueSec += Math.min(sinceSec, 1) * (video.readyState >= 3 ? 1 : 0.25);
    if (dueSec < 4) return;
    if (doneSec < dueSec / 3) {
      showPicture();
      pictureNeeded = true;
      send({ k: 'log', m: 'film stanął bez obrazu, obraz wraca' });
    }
    dueSec = doneSec = 0;
  }

  // Paused: the sound graph would go on working out silence, so it sleeps until the next play.
  var pausedTicks = 0;
  function tellTap(m) {
    if (workletPort) { try { workletPort.postMessage(m); } catch (e) { /* closed */ } }
  }
  function wake() {
    pausedTicks = 0;
    if (ctx && ctx.state !== 'running') ctx.resume().catch(function () {});
  }

  function b64(u8) {
    var s = '', CH = 0x8000;
    for (var i = 0; i < u8.length; i += CH) s += String.fromCharCode.apply(null, u8.subarray(i, i + CH));
    return btoa(s);
  }

  // Chunks to the app. Silence while the player is paused or stalled is dropped, so ExoPlayer
  // only receives the programme itself.
  var lastAd = false;
  var gapCount = 0;         // diagnostics: gaps in the sound since the last report
  var gapTicks = 0;
  function forward(buffer, peak, gaps) {
    var v = video;
    var playing = v && !v.paused && v.readyState >= 3;
    if (playing && gaps) gapCount += gaps;
    if (playing || peak >= 1e-5) {
      if (peak > 1e-5) heard = true;
      try {
        if (BIN) bridge.postMessage(buffer); else bridge.postMessage('B:' + b64(new Uint8Array(buffer)));
      } catch (err) { /* ignore */ }
    }
    if (workletPort && buffer && buffer.byteLength > 0) {
      try { workletPort.postMessage(buffer, [buffer]); } catch (e) { /* detached or closed */ }
    }
  }

  // Fallback sink when AudioWorklet is unavailable: runs on the page's main thread, so a busy
  // page can lose audio blocks. The largest buffer makes that rarer.
  function scriptProcessorSink(c) {
    var proc = c.createScriptProcessor(16384, 2, 2);
    proc.onaudioprocess = function (e) {
      var ob = e.outputBuffer;
      for (var ch = 0; ch < ob.numberOfChannels; ch++) ob.getChannelData(ch).fill(0);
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
      forward(out.buffer, peak, 0);
    };
    proc.connect(c.destination);
    return proc;
  }

  function useSink(c, node, kind) {
    c.__sink = node;
    c.__pending.forEach(function (src) { src.connect(node); });
    c.__pending = [];
    send({ k: 'log', m: 'tap sink: ' + kind });
  }

  function ensureContext() {
    if (ctx) return ctx;
    var AC = window.AudioContext || window.webkitAudioContext;
    try { ctx = new AC({ sampleRate: 48000, latencyHint: 'playback' }); } catch (e) { ctx = new AC(); }
    var c = ctx;
    c.__sink = null;
    c.__pending = [];
    send({ k: 'fmt', rate: c.sampleRate });
    // Preferred: an AudioWorklet on the real-time audio thread. Its module is served by the app
    // under the page's own origin (the page's security policy allows only its own scripts).
    var started = false;
    try {
      if (c.audioWorklet && window.AudioWorkletNode) {
        var url = location.origin + '/__3dac/tap-worklet.js';
        if (window.trustedTypes) {
          if (trustedTypes.createPolicy) {
            try { url = trustedTypes.createPolicy('dac3-tap', { createScriptURL: function (u) { return u; } }).createScriptURL(url); } catch (e) { /* blocked by allowlist */ }
          }
          if (typeof url === 'string' && trustedTypes.defaultPolicy && trustedTypes.defaultPolicy.createScriptURL) {
            try { url = trustedTypes.defaultPolicy.createScriptURL(url); } catch (e) { /* ignore */ }
          }
        }
        c.audioWorklet.addModule(url).then(function () {
          var node = new AudioWorkletNode(c, 'dac3-tap', {
            numberOfInputs: 1, numberOfOutputs: 1, outputChannelCount: [2],
            channelCount: 2, channelCountMode: 'explicit'
          });
          workletPort = node.port;
          node.port.onmessage = function (e) { forward(e.data.b, e.data.p, e.data.g); };
          node.connect(c.destination);
          useSink(c, node, 'worklet');
        }).catch(function (err) {
          workletPort = null;
          send({ k: 'log', m: 'worklet failed: ' + err });
          useSink(c, scriptProcessorSink(c), 'script-processor');
        });
        started = true;
      }
    } catch (e) { send({ k: 'log', m: 'worklet error: ' + e }); }
    if (!started) useSink(c, scriptProcessorSink(c), 'script-processor');
    return c;
  }

  function tap(v) {
    if (!TAP || tapped.indexOf(v) >= 0) return;
    tapped.push(v);
    var c = ensureContext();
    try {
      var src = c.createMediaElementSource(v);
      if (c.__sink) src.connect(c.__sink); else c.__pending.push(src);
    } catch (e) { send({ k: 'log', m: 'tap: ' + e }); }
  }

  bridge.onmessage = function (ev) {
    var m = ev.data;
    if (typeof m !== 'string') return;
    if (m === 'play') { wantPlay = true; wake(); if (video) video.play().catch(function () {}); }
    else if (m === 'pause') { wantPlay = false; if (video) video.pause(); tellTap('hold'); }
    else if (m.indexOf('rate:') === 0) {
      var r = parseFloat(m.substring(5));
      if (isFinite(r) && r >= 0.5 && r <= 3) { wantRate = r; applyRate(); }
    }
    else if (m.indexOf('seek:') === 0) {
      var t = parseFloat(m.substring(5));
      pausedTicks = 0; // the new place is reported at once
      if (video && isFinite(t)) { tellTap('drop'); video.currentTime = t; lastT = t; }
    }
  };

  function applyRate() {
    if (!video) return;
    try {
      if (video.preservesPitch !== true) video.preservesPitch = true;
      // YouTube's player may set its own rate on new segments: keep ours (ads stay at 1x)
      var r = isAd() ? 1 : wantRate;
      if (Math.abs(video.playbackRate - r) > 0.01) video.playbackRate = r;
    } catch (e) { /* ignore */ }
  }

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
    if (v && v !== video) {
      if (video) showPicture();
      video = v;
      tap(v);
    }
    if (!wantPlay && video && video.paused) {
      pausedTicks++;
      if (pausedTicks === 8 && ctx) ctx.suspend().catch(function () {});
      if (pausedTicks > 8 && pausedTicks % 8 !== 0) return; // every 2 s is enough
    } else {
      wake();
    }
    if (!video) {
      var err0 = errorText();
      if (err0 && !errSent) { errSent = true; send({ k: 'err', m: err0 }); }
      return;
    }
    if (wantPlay && video.paused && !video.ended) video.play().catch(function () {});
    applyRate();
    var ad = isAd();
    var d = video.duration;
    if (!readySent && !ad && video.readyState >= 1 && (d === Infinity || (isFinite(d) && d > 0))) {
      readySent = true;
      send({ k: 'ready', dur: isFinite(d) ? d : -1, rate: ctx ? ctx.sampleRate : 0, title: document.title });
    }
    var t = video.currentTime;
    var now = performance.now();
    if (wantPlay && !video.paused && t > lastT) tellTap('go');
    watchPicture(ad, lastT >= 0 ? t - lastT : 0, (now - lastTickAt) / 1000);
    lastTickAt = now;
    send({ k: 'st', t: t, p: video.paused, ad: ad, e: video.ended && !ad, w: !video.paused && video.readyState < 3 });
    if (ad !== lastAd) { lastAd = ad; send({ k: 'log', m: ad ? 'reklama YouTube: start' : 'reklama YouTube: koniec' }); }
    // Fallback: the tap stays silent while the video clearly plays (e.g. protected media).
    if (TAP && !heard && !video.paused && !ad && lastT >= 0 && t > lastT && t - lastT < 2) {
      playedWhileSilent += t - lastT;
      if (playedWhileSilent > 6) { playedWhileSilent = -1e9; send({ k: 'silent', t: t }); }
    }
    lastT = t;
    if (++gapTicks >= 40) { // every 10 s: how often the page's own sound broke up
      gapTicks = 0;
      if (gapCount > 0) send({ k: 'log', m: 'przerwy w dźwięku strony: ' + gapCount + ' w 10 s' });
      gapCount = 0;
    }
    var err = errorText();
    if (err && !errSent) { errSent = true; send({ k: 'err', m: err }); }
  }, 250);
})();
