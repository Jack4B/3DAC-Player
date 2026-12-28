// 3DAC Player – audio-thread half of the YouTube audio tap (see youtube_audio_tap.js).
// Runs on the browser's real-time audio thread, so a busy or throttled page cannot drop samples:
// it packs what YouTube's player outputs into 16-bit stereo chunks and posts them to the page,
// which forwards them to the app. Its own output stays silent.
class Dac3Tap extends AudioWorkletProcessor {
  constructor() {
    super();
    this.frames = 4096;
    // Small recycled buffer pool so the real-time audio thread avoids per-block allocations/GC.
    this.pool = [
      new Int16Array(this.frames * 2),
      new Int16Array(this.frames * 2),
      new Int16Array(this.frames * 2)
    ];
    this.buf = new Int16Array(this.frames * 2);
    this.n = 0;
    this.peak = 0;
    // Diagnostics: short runs of exact silence inside sound are gaps (the decoder fell behind).
    this.zeroRun = 0;
    this.prevAmp = 0;
    this.gaps = 0;
    // While the player is paused its output is silence that belongs to no moment of the video:
    // left in, it would cut the sound in two (heard as a click) when playing goes on.
    this.hold = false;
    this.port.onmessage = (e) => {
      if (e.data === 'hold') {
        this.hold = true;
        this.n = Math.max(0, this.n - this.zeroRun); // the silence that came before this message
        this.zeroRun = 0;
        return;
      }
      if (e.data === 'go') { this.hold = false; return; }
      if (e.data === 'drop') { this.n = 0; this.peak = 0; this.zeroRun = 0; return; } // moved elsewhere
      if (e.data instanceof ArrayBuffer && e.data.byteLength === this.frames * 4 && this.pool.length < 8) {
        this.pool.push(new Int16Array(e.data));
      }
    };
  }

  process(inputs) {
    const input = inputs[0];
    if (!input || input.length === 0) return true;
    const L = input[0];
    const R = input.length > 1 ? input[1] : input[0];
    for (let i = 0; i < L.length; i++) {
      let l = L[i];
      let r = R[i];
      if (this.hold && l === 0 && r === 0) continue;
      const al = l < 0 ? -l : l;
      const ar = r < 0 ? -r : r;
      if (al > this.peak) this.peak = al;
      if (ar > this.peak) this.peak = ar;
      if (l === 0 && r === 0) {
        this.zeroRun++;
      } else {
        if (this.zeroRun >= 48 && this.zeroRun <= 2400 && this.prevAmp > 0.003) this.gaps++;
        this.zeroRun = 0;
        this.prevAmp = al > ar ? al : ar;
      }
      l = l > 1 ? 1 : (l < -1 ? -1 : l);
      r = r > 1 ? 1 : (r < -1 ? -1 : r);
      this.buf[2 * this.n] = l < 0 ? l * 32768 : l * 32767;
      this.buf[2 * this.n + 1] = r < 0 ? r * 32768 : r * 32767;
      if (++this.n === this.frames) {
        this.port.postMessage({ b: this.buf.buffer, p: this.peak, g: this.gaps }, [this.buf.buffer]);
        this.gaps = 0;
        this.buf = this.pool.length ? this.pool.pop() : new Int16Array(this.frames * 2);
        this.n = 0;
        this.peak = 0;
      }
    }
    return true;
  }
}

registerProcessor('dac3-tap', Dac3Tap);
