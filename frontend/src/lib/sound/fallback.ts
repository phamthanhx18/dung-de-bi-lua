// Âm thay thế tạm, sinh bằng Web Audio (ghi thẳng mẫu vào AudioBuffer), cho các file chưa có trong public/audio.
// Có file thật thì file thật được dùng; các âm ở đây chỉ để nghe thử trong lúc chờ file CC0.
// Mọi con số để chỉnh nằm ở đầu file: tần số (Hz), độ dài (giây), âm lượng (0..1).

const CHUYEN_KHOAN_NOTES = [1047, 1319, 1568];
const CHUYEN_KHOAN_STEP = 0.09;
const CHUYEN_KHOAN_VOLUME = 0.3;

const KET_VUI_NOTES = [523, 659, 784, 1047];
const KET_BUON_NOTES = [392, 311, 262];
const KET_SECONDS = 2;
const KET_VOLUME = 0.25;

const RUNG_HZ = 160;
const RUNG_PULSE = 0.32;
const RUNG_GAP = 0.12;
const RUNG_VOLUME = 0.35;

// Chuông cuộc gọi đến: hai tần số luân phiên thật nhanh, reo hai hồi rồi nghỉ.
const CHUONG_HZ = [1300, 1600];
const CHUONG_TRILL_HZ = 16;
const CHUONG_PATTERN = [0.4, 0.2, 0.4, 2.0]; // reo, nghỉ, reo, nghỉ
const CHUONG_VOLUME = 0.18;

// Tút chờ: 425 Hz, 1 giây kêu, 4 giây nghỉ.
const TUT_HZ = 425;
const TUT_ON = 1;
const TUT_OFF = 4;
const TUT_VOLUME = 0.2;

const CUP_MAY_BEEPS = 3;
const CUP_MAY_ON = 0.15;
const CUP_MAY_OFF = 0.1;
const CUP_MAY_VOLUME = 0.2;

const GO_CUA_KNOCKS = 3;
const GO_CUA_STEP = 0.22;
const GO_CUA_HZ = 140;
const GO_CUA_VOLUME = 0.5;

// Bước chân trên sỏi khi chuyển địa điểm: mỗi bước gót rồi mũi, to dần rồi nhỏ dần như đang đi xa.
const BUOC_CHAN_STEPS = 6;
const BUOC_CHAN_STEP = 0.3;
const BUOC_CHAN_TOE_DELAY = 0.05;
const BUOC_CHAN_VOLUME = 0.22;
/** Độ to từng bước (nhân với BUOC_CHAN_VOLUME). */
const BUOC_CHAN_LEVELS = [0.55, 0.8, 1, 1, 0.75, 0.5];

// Kim đồng hồ chạy nhanh: 8 tiếng tích tắc mỗi giây, lặp.
// Tích tắc lúc tua giờ: tiếng gõ gỗ trầm, hai tiếng mỗi giây, rất nhỏ (bản cũ 8 tiếng/giây ở 3 kHz nghe chói).
const DONG_HO_TICKS_PER_SECOND = 2;
const DONG_HO_HZ = [820, 640];
const DONG_HO_VOLUME = 0.07;

const MAT_TIEN_HZ = 110;
const MAT_TIEN_SECONDS = 1.3;
const MAT_TIEN_WOBBLE_HZ = 3;
const MAT_TIEN_VOLUME = 0.45;

const DONG_DAU_FROM_HZ = 75;
const DONG_DAU_TO_HZ = 40;
const DONG_DAU_SECONDS = 0.35;
const DONG_DAU_VOLUME = 0.65;

// Tiếng nền ngày: gió, xe xa (tiếng xì lọc thấp) và vài tiếng chim. Đêm: ù trầm và dế.
const NEN_SECONDS = 12;
const NEN_FADE_SECONDS = 1;
const NEN_NGAY_VOLUME = 0.35;
const NEN_NGAY_BIRDS = 5;
const NEN_DEM_VOLUME = 0.35;
const NEN_DEM_CRICKET_HZ = 4400;

type Fill = (data: Float32Array, rate: number) => void;

function render(context: BaseAudioContext, seconds: number, fill: Fill): AudioBuffer {
  const length = Math.max(1, Math.round(context.sampleRate * seconds));
  const buffer = context.createBuffer(1, length, context.sampleRate);
  fill(buffer.getChannelData(0), context.sampleRate);
  return buffer;
}

/** Cộng một nốt tắt dần vào data, bắt đầu ở giây start. */
function addNote(data: Float32Array, rate: number, start: number, hz: number, seconds: number, volume: number, decay = 6) {
  const from = Math.round(start * rate);
  const length = Math.round(seconds * rate);
  for (let i = 0; i < length && from + i < data.length; i++) {
    const t = i / rate;
    const attack = Math.min(1, t / 0.005);
    data[from + i] += Math.sin(2 * Math.PI * hz * t) * volume * attack * Math.exp(-decay * t);
  }
}

/** Cộng một tiếng "bịch" (tiếng xì lọc thấp tắt nhanh) và một nốt trầm, cho tiếng gõ, bước chân, đóng dấu. */
function addThump(data: Float32Array, rate: number, start: number, hz: number, volume: number, cutoff = 0.08, decay = 30) {
  const from = Math.round(start * rate);
  const length = Math.round(0.25 * rate);
  let low = 0;
  for (let i = 0; i < length && from + i < data.length; i++) {
    const t = i / rate;
    low += cutoff * (Math.random() * 2 - 1 - low);
    const envelope = Math.exp(-decay * t);
    data[from + i] += (low * 2.5 + Math.sin(2 * Math.PI * hz * t) * 0.6) * volume * envelope;
  }
}

/** Cộng một tiếng "lạo xạo" (sỏi dưới chân): tiếng xì lọc dải giữa, rời rạc thành hạt, tắt nhanh. */
function addCrunch(data: Float32Array, rate: number, start: number, volume: number) {
  const from = Math.max(0, Math.round(start * rate));
  const length = Math.round(0.14 * rate);
  let wide = 0;
  let narrow = 0;
  let grain = 1;
  for (let i = 0; i < length && from + i < data.length; i++) {
    const t = i / rate;
    const white = Math.random() * 2 - 1;
    wide += 0.18 * (white - wide);
    narrow += 0.03 * (white - narrow);
    if (i % 90 === 0) {
      grain = 0.35 + Math.random() * 0.65;
    }
    const envelope = Math.min(1, t / 0.003) * Math.exp(-38 * t);
    data[from + i] += (wide - narrow) * 2.2 * grain * envelope * volume;
  }
}

/** Gấp đoạn cuối vào đoạn đầu để lặp không nghe chỗ nối (cho tiếng xì liên tục). */
function loopable(data: Float32Array, fadeSamples: number): Float32Array {
  const length = data.length - fadeSamples;
  const out = new Float32Array(length);
  out.set(data.subarray(0, length));
  for (let i = 0; i < fadeSamples; i++) {
    const k = i / fadeSamples;
    out[i] = data[i] * Math.sqrt(k) + data[length + i] * Math.sqrt(1 - k);
  }
  return out;
}

function ambience(context: BaseAudioContext, fill: Fill): AudioBuffer {
  const rate = context.sampleRate;
  const fade = Math.round(NEN_FADE_SECONDS * rate);
  const raw = new Float32Array(Math.round(NEN_SECONDS * rate) + fade);
  fill(raw, rate);
  const looped = loopable(raw, fade);
  const buffer = context.createBuffer(1, looped.length, rate);
  buffer.getChannelData(0).set(looped);
  return buffer;
}

const FALLBACKS: Record<string, (context: BaseAudioContext) => AudioBuffer> = {
  "chuyen-khoan": (c) =>
    render(c, CHUYEN_KHOAN_NOTES.length * CHUYEN_KHOAN_STEP + 0.5, (d, r) =>
      CHUYEN_KHOAN_NOTES.forEach((hz, i) => addNote(d, r, i * CHUYEN_KHOAN_STEP, hz, 0.5, CHUYEN_KHOAN_VOLUME, 7)),
    ),
  "ket-vui": (c) =>
    render(c, KET_SECONDS, (d, r) => {
      KET_VUI_NOTES.forEach((hz, i) => addNote(d, r, i * 0.15, hz, 0.4, KET_VOLUME, 5));
      // Hợp âm ngân ở cuối.
      KET_VUI_NOTES.forEach((hz) => addNote(d, r, 0.7, hz, KET_SECONDS - 0.7, KET_VOLUME * 0.5, 2.2));
    }),
  "ket-buon": (c) =>
    render(c, KET_SECONDS, (d, r) =>
      KET_BUON_NOTES.forEach((hz, i) => {
        addNote(d, r, i * 0.45, hz, KET_SECONDS - i * 0.45, KET_VOLUME, 2.5);
        addNote(d, r, i * 0.45, hz / 2, KET_SECONDS - i * 0.45, KET_VOLUME * 0.4, 2.5);
      }),
    ),
  rung: (c) =>
    render(c, 2 * RUNG_PULSE + RUNG_GAP, (d, r) => {
      for (let i = 0; i < d.length; i++) {
        const t = i / r;
        const inPulse = t < RUNG_PULSE || (t > RUNG_PULSE + RUNG_GAP && t < 2 * RUNG_PULSE + RUNG_GAP);
        if (!inPulse) continue;
        // Sóng gần vuông cho tiếng ù của mô-tơ, thêm tiếng lạch cạch trên mặt bàn.
        const buzz = Math.tanh(4 * Math.sin(2 * Math.PI * RUNG_HZ * t));
        const rattle = (Math.random() * 2 - 1) * 0.3 * (Math.sin(2 * Math.PI * RUNG_HZ * 2 * t) > 0.6 ? 1 : 0);
        d[i] = (buzz * 0.7 + rattle) * RUNG_VOLUME;
      }
    }),
  "chuong-goi": (c) => {
    const total = CHUONG_PATTERN.reduce((a, b) => a + b, 0);
    return render(c, total, (d, r) => {
      const rings: [number, number][] = [
        [0, CHUONG_PATTERN[0]],
        [CHUONG_PATTERN[0] + CHUONG_PATTERN[1], CHUONG_PATTERN[2]],
      ];
      for (const [start, length] of rings) {
        const from = Math.round(start * r);
        for (let i = 0; i < Math.round(length * r); i++) {
          const t = i / r;
          const hz = Math.floor(t * CHUONG_TRILL_HZ * 2) % 2 === 0 ? CHUONG_HZ[0] : CHUONG_HZ[1];
          const edge = Math.min(1, t / 0.01, (length - t) / 0.01);
          d[from + i] = Math.sin(2 * Math.PI * hz * t) * CHUONG_VOLUME * edge;
        }
      }
    });
  },
  "tut-cho": (c) =>
    render(c, TUT_ON + TUT_OFF, (d, r) => {
      for (let i = 0; i < Math.round(TUT_ON * r); i++) {
        const t = i / r;
        const edge = Math.min(1, t / 0.02, (TUT_ON - t) / 0.02);
        d[i] = Math.sin(2 * Math.PI * TUT_HZ * t) * TUT_VOLUME * edge;
      }
    }),
  "cup-may": (c) =>
    render(c, CUP_MAY_BEEPS * (CUP_MAY_ON + CUP_MAY_OFF) + 0.1, (d, r) => {
      addThump(d, r, 0, 200, 0.4, 0.3, 60);
      for (let b = 0; b < CUP_MAY_BEEPS; b++) {
        const from = Math.round((0.1 + b * (CUP_MAY_ON + CUP_MAY_OFF)) * r);
        for (let i = 0; i < Math.round(CUP_MAY_ON * r); i++) {
          const t = i / r;
          const edge = Math.min(1, t / 0.01, (CUP_MAY_ON - t) / 0.01);
          d[from + i] += Math.sin(2 * Math.PI * TUT_HZ * t) * CUP_MAY_VOLUME * edge;
        }
      }
    }),
  "go-cua": (c) =>
    render(c, GO_CUA_KNOCKS * GO_CUA_STEP + 0.3, (d, r) => {
      for (let k = 0; k < GO_CUA_KNOCKS; k++) {
        addThump(d, r, k * GO_CUA_STEP, GO_CUA_HZ, GO_CUA_VOLUME, 0.2, 35);
      }
    }),
  "buoc-chan": (c) =>
    render(c, BUOC_CHAN_STEPS * BUOC_CHAN_STEP + 0.3, (d, r) => {
      for (let k = 0; k < BUOC_CHAN_STEPS; k++) {
        const level = BUOC_CHAN_VOLUME * (BUOC_CHAN_LEVELS[k] ?? 1) * (0.9 + Math.random() * 0.2);
        const start = k * BUOC_CHAN_STEP + (Math.random() - 0.5) * 0.02;
        addCrunch(d, r, start, level);
        addCrunch(d, r, start + BUOC_CHAN_TOE_DELAY, level * 0.6);
      }
    }),
  "dong-ho": (c) =>
    render(c, 1, (d, r) => {
      for (let k = 0; k < DONG_HO_TICKS_PER_SECOND; k++) {
        addNote(d, r, k / DONG_HO_TICKS_PER_SECOND, DONG_HO_HZ[k % 2], 0.06, DONG_HO_VOLUME, 70);
      }
    }),
  "mat-tien": (c) =>
    render(c, MAT_TIEN_SECONDS, (d, r) => {
      let phase = 0;
      for (let i = 0; i < d.length; i++) {
        const t = i / r;
        const hz = MAT_TIEN_HZ * (1 + 0.12 * Math.sin(2 * Math.PI * MAT_TIEN_WOBBLE_HZ * t));
        phase += (2 * Math.PI * hz) / r;
        const edge = Math.min(1, t / 0.05, (MAT_TIEN_SECONDS - t) / 0.3);
        d[i] = (Math.tanh(2 * Math.sin(phase)) * 0.7 + Math.sin(phase / 2) * 0.3) * MAT_TIEN_VOLUME * edge;
      }
    }),
  "dong-dau": (c) =>
    render(c, DONG_DAU_SECONDS + 0.1, (d, r) => {
      let phase = 0;
      for (let i = 0; i < Math.round(DONG_DAU_SECONDS * r); i++) {
        const t = i / r;
        const hz = DONG_DAU_FROM_HZ + (DONG_DAU_TO_HZ - DONG_DAU_FROM_HZ) * (t / DONG_DAU_SECONDS);
        phase += (2 * Math.PI * hz) / r;
        d[i] = Math.sin(phase) * DONG_DAU_VOLUME * Math.exp(-12 * t);
      }
      addThump(d, r, 0, 0, DONG_DAU_VOLUME * 0.5, 0.35, 60);
    }),
  "nen-ngay": (c) =>
    ambience(c, (d, r) => {
      let low = 0;
      let slow = 0;
      for (let i = 0; i < d.length; i++) {
        low += 0.02 * (Math.random() * 2 - 1 - low);
        slow += 0.0002 * (Math.random() * 2 - 1 - slow);
        d[i] = low * 3 * (0.7 + 6 * Math.abs(slow)) * NEN_NGAY_VOLUME;
      }
      for (let b = 0; b < NEN_NGAY_BIRDS; b++) {
        const start = 0.5 + Math.random() * (NEN_SECONDS - 1.5);
        const base = 2600 + Math.random() * 1400;
        for (let chirp = 0; chirp < 3; chirp++) {
          const from = Math.round((start + chirp * 0.12) * r);
          let phase = 0;
          for (let i = 0; i < Math.round(0.08 * r) && from + i < d.length; i++) {
            const t = i / r;
            phase += (2 * Math.PI * (base + 6000 * t)) / r;
            d[from + i] += Math.sin(phase) * Math.sin((Math.PI * t) / 0.08) * NEN_NGAY_VOLUME * 0.25;
          }
        }
      }
    }),
  "nen-dem": (c) =>
    ambience(c, (d, r) => {
      let low = 0;
      for (let i = 0; i < d.length; i++) {
        low += 0.008 * (Math.random() * 2 - 1 - low);
        const t = i / r;
        // Dế: tiếng rít cao, rung 30 lần mỗi giây, thành từng chuỗi ngắn.
        const burst = t % 0.7 < 0.25 ? 1 : 0;
        const pulse = Math.max(0, Math.sin(2 * Math.PI * 30 * t));
        const cricket = Math.sin(2 * Math.PI * NEN_DEM_CRICKET_HZ * t) * pulse * burst * 0.08;
        d[i] = (low * 4 + cricket) * NEN_DEM_VOLUME;
      }
    }),
};

/**
 * Tiếng nền sinh tạm (tiếng xì lọc thấp) nghe như tiếng nhiễu, khó chịu khi lặp suốt ván: tắt, chờ file thật.
 * Đổi thành true để nghe thử lại.
 */
const AMBIENCE_FALLBACK = false;

/** Âm thay thế cho một file còn thiếu; null nếu tên không có trong danh sách. */
export function fallbackBuffer(name: string, context: BaseAudioContext): AudioBuffer | null {
  if (!AMBIENCE_FALLBACK && (name === "nen-ngay" || name === "nen-dem")) {
    return null;
  }
  const make = FALLBACKS[name];
  if (!make) {
    return null;
  }
  try {
    return make(context);
  } catch {
    return null;
  }
}
