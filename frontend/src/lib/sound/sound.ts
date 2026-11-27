// Lớp quản lý âm thanh dùng chung: phát theo tên sự kiện, hai kênh âm lượng (hiệu ứng, tiếng nền).
// Âm thanh không bao giờ được lộ sự thật: người thật và kẻ lừa dùng chung mọi âm; vui/buồn chỉ có ở biên bản.

import { AUDIO_FILES } from "./audio-manifest.generated";
import { fallbackBuffer } from "./fallback";
import { SYNTHS, type SynthName, type Voice } from "./synth";

/** File đặt trong public/audio/<tên>.mp3 (CC0, xem public/audio/CREDITS.md). Thiếu file nào thì dùng âm sinh tạm. */
const FILE_NAMES = [
  "chuyen-khoan",
  "ket-vui",
  "ket-buon",
  "rung",
  "chuong-goi",
  "tut-cho",
  "cup-may",
  "go-cua",
  "buoc-chan",
  "dong-ho",
  "mat-tien",
  "dong-dau",
  "nen-ngay",
  "nen-dem",
] as const;

type FileName = (typeof FILE_NAMES)[number];
type AmbienceName = "nen-ngay" | "nen-dem";
export type EffectName = SynthName | Exclude<FileName, AmbienceName>;
/** Âm lặp tới khi tắt: chuông cuộc gọi đến, tút chờ, kim đồng hồ khi thời gian trôi. */
export type LoopName = "chuong-goi" | "tut-cho" | "dong-ho";

export interface SoundSettings {
  muted: boolean;
  /** 0..1 */
  effects: number;
  /** 0..1 */
  music: number;
}

const STORAGE_KEY = "ddbl.sound";
const DEFAULT_SETTINGS: SoundSettings = { muted: false, effects: 0.8, music: 0.25 };
/** Khoảng cách tối thiểu giữa hai lần phát cùng một âm (ms). */
const MIN_GAP_MS: Partial<Record<EffectName, number>> = { "tin-den": 250, rung: 600, "bam-nut": 40 };
/** Tiếng nền giảm còn chừng này khi có cuộc gọi hoặc đang mở biên bản. */
const DUCKED = 0.5;
/** Hằng số thời gian (giây) khi đổi âm lượng tiếng nền, để không nghe tiếng "bụp". */
const RAMP_SECONDS = 0.25;
/** Tiếng nền chuyển từ ngày sang đêm trong khoảng giờ game này (phút tính từ 00:00). */
const DUSK_FROM = 17 * 60 + 30;
const DUSK_TO = 19 * 60;

/** Tỉ lệ đêm (0 là ngày, 1 là đêm) theo giờ trong game. */
export function nightWeight(minute: number): number {
  return Math.min(1, Math.max(0, (minute - DUSK_FROM) / (DUSK_TO - DUSK_FROM)));
}

function loadSettings(): SoundSettings {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return DEFAULT_SETTINGS;
    }
    const value = JSON.parse(raw) as Partial<SoundSettings>;
    const level = (x: unknown, fallback: number) =>
      typeof x === "number" && Number.isFinite(x) ? Math.min(1, Math.max(0, x)) : fallback;
    return {
      muted: value.muted === true,
      effects: level(value.effects, DEFAULT_SETTINGS.effects),
      music: level(value.music, DEFAULT_SETTINGS.music),
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

function saveSettings(settings: SoundSettings): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // Trình duyệt chặn lưu trữ: lần sau về mặc định.
  }
}

interface Clip {
  buffer: AudioBuffer;
  /** Đoạn có tiếng thật (bỏ khoảng lặng mà bộ mã hóa mp3 chèn ở hai đầu) để lặp không vấp. */
  loopStart: number;
  loopEnd: number;
}

/** Tìm đoạn có tiếng: bỏ khoảng gần như im lặng ở đầu và cuối. */
function trimmed(buffer: AudioBuffer): Clip {
  const data = buffer.getChannelData(0);
  const threshold = 0.0005;
  let first = 0;
  while (first < data.length && Math.abs(data[first]) < threshold) first++;
  let last = data.length - 1;
  while (last > first && Math.abs(data[last]) < threshold) last--;
  if (last - first < buffer.sampleRate * 0.1) {
    return { buffer, loopStart: 0, loopEnd: buffer.duration };
  }
  return { buffer, loopStart: first / buffer.sampleRate, loopEnd: (last + 1) / buffer.sampleRate };
}

function whole(buffer: AudioBuffer): Clip {
  return { buffer, loopStart: 0, loopEnd: buffer.duration };
}

interface Ambience {
  active: boolean;
  night: number;
  ducked: boolean;
}

class SoundManager {
  private context: AudioContext | null = null;
  private master: GainNode | null = null;
  private effectsBus: GainNode | null = null;
  private musicBus: GainNode | null = null;
  private duckBus: GainNode | null = null;
  private layers: Partial<Record<AmbienceName, { gain: GainNode; source: AudioBufferSourceNode }>> = {};
  private clips = new Map<FileName, Clip | null>();
  private loading: Promise<void> | null = null;
  private voices = new Set<Voice>();
  private loops = new Map<LoopName, AudioBufferSourceNode>();
  private lastPlayed = new Map<EffectName, number>();
  private ambienceWanted: Ambience = { active: false, night: 0, ducked: false };
  private settings: SoundSettings = DEFAULT_SETTINGS;
  private settingsLoaded = false;
  private listeners = new Set<() => void>();

  // ------------------------------------------------------------------ cài đặt

  getSettings = (): SoundSettings => {
    if (!this.settingsLoaded && typeof window !== "undefined") {
      this.settingsLoaded = true;
      this.settings = loadSettings();
    }
    return this.settings;
  };

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  update(change: Partial<SoundSettings>): void {
    this.settings = { ...this.getSettings(), ...change };
    saveSettings(this.settings);
    this.applyLevels();
    if (this.settings.muted) {
      // Âm lặp và tiếng nền vẫn chạy (kênh tổng về 0) để bật tiếng lại là nghe tiếp đúng chỗ.
      this.voices.forEach((voice) => voice.stop());
      this.voices.clear();
    }
    this.listeners.forEach((listener) => listener());
  }

  // ------------------------------------------------------------------ khởi động

  /**
   * Tạo AudioContext. Chỉ gọi trong lúc người chơi bấm (Bắt đầu, Tiếp tục ván đang dở), vì trình duyệt chặn âm
   * thanh tự phát. Gọi lại thì chỉ đánh thức context đang ngủ.
   */
  unlock(): void {
    try {
      if (!this.context) {
        const context = new AudioContext();
        this.context = context;
        this.master = context.createGain();
        this.master.connect(context.destination);
        this.effectsBus = context.createGain();
        this.effectsBus.connect(this.master);
        this.musicBus = context.createGain();
        this.musicBus.connect(this.master);
        this.duckBus = context.createGain();
        this.duckBus.connect(this.musicBus);
        this.applyLevels();
        document.addEventListener("visibilitychange", this.onVisibility);
      }
      // Tiếng nền đã được yêu cầu trước khi mở khóa: phát luôn.
      this.applyAmbience();
      if (this.context.state === "suspended" && !document.hidden) {
        void this.context.resume().catch(() => undefined);
      }
    } catch {
      // Trình duyệt không có Web Audio: chơi không tiếng.
      this.context = null;
    }
  }

  /** Nạp trước mọi file trong public/audio. File thiếu hoặc hỏng thì ghi null và không bao giờ phát. */
  preload(): Promise<void> {
    const context = this.context;
    if (!context) {
      return Promise.resolve();
    }
    this.loading ??= Promise.all(
      FILE_NAMES.map(async (name) => {
        if (!AUDIO_FILES.has(name)) {
          this.clips.set(name, this.standIn(name, context));
          return;
        }
        try {
          const response = await fetch(`/audio/${name}.mp3`);
          if (!response.ok) {
            this.clips.set(name, this.standIn(name, context));
            return;
          }
          const buffer = await context.decodeAudioData(await response.arrayBuffer());
          // Chỉ tiếng nền mới cắt khoảng lặng hai đầu; chuông, tút chờ cần giữ khoảng nghỉ trong nhịp.
          this.clips.set(name, name === "nen-ngay" || name === "nen-dem" ? trimmed(buffer) : whole(buffer));
        } catch {
          this.clips.set(name, this.standIn(name, context));
        }
      }),
    ).then(() => this.applyAmbience());
    return this.loading;
  }

  /** File thiếu hoặc hỏng: dùng âm sinh tạm (lib/sound/fallback.ts). */
  private standIn(name: FileName, context: AudioContext): Clip | null {
    const buffer = fallbackBuffer(name, context);
    return buffer ? whole(buffer) : null;
  }

  private ready(): AudioContext | null {
    const context = this.context;
    if (!context || context.state === "closed" || document.hidden) {
      return null;
    }
    return context;
  }

  // ------------------------------------------------------------------ hiệu ứng

  /** Phát một hiệu ứng theo tên sự kiện. Chưa mở khóa, đang tắt tiếng, thiếu file: im lặng. */
  play(name: EffectName): void {
    const context = this.ready();
    const output = this.effectsBus;
    if (!context || !output || this.getSettings().muted) {
      return;
    }
    const now = performance.now();
    const gap = MIN_GAP_MS[name] ?? 0;
    if (gap > 0 && now - (this.lastPlayed.get(name) ?? -Infinity) < gap) {
      return;
    }
    this.lastPlayed.set(name, now);
    try {
      if (name in SYNTHS) {
        this.track(SYNTHS[name as SynthName](context, output), context);
        return;
      }
      const clip = this.clips.get(name as FileName);
      if (!clip) {
        return;
      }
      const source = context.createBufferSource();
      source.buffer = clip.buffer;
      source.connect(output);
      source.start();
      this.track(
        {
          endsAt: context.currentTime + clip.buffer.duration,
          stop: () => {
            try {
              source.stop();
            } catch {
              // Đã dừng.
            }
          },
        },
        context,
      );
    } catch {
      // Âm thanh hỏng không được làm hỏng game.
    }
  }

  private track(voice: Voice, context: AudioContext): void {
    this.voices.add(voice);
    const left = Math.max(0, voice.endsAt - context.currentTime) * 1000 + 100;
    setTimeout(() => this.voices.delete(voice), left);
  }

  /** Bật hoặc tắt một âm lặp (chuông cuộc gọi đến, tút chờ, kim đồng hồ). */
  loop(name: LoopName, on: boolean): void {
    const playing = this.loops.get(name);
    if (!on) {
      if (playing) {
        this.loops.delete(name);
        try {
          playing.stop();
        } catch {
          // Đã dừng.
        }
      }
      return;
    }
    const context = this.ready();
    const clip = this.clips.get(name);
    if (playing || !context || !this.effectsBus || !clip) {
      return;
    }
    try {
      const source = context.createBufferSource();
      source.buffer = clip.buffer;
      source.loop = true;
      source.loopStart = clip.loopStart;
      source.loopEnd = clip.loopEnd;
      source.connect(this.effectsBus);
      source.start(0, clip.loopStart);
      this.loops.set(name, source);
    } catch {
      // Bỏ qua.
    }
  }

  // ------------------------------------------------------------------ tiếng nền

  /**
   * Trạng thái tiếng nền mong muốn: có phát không, tỉ lệ đêm (0..1, trộn nen-ngay với nen-dem) và có giảm một nửa
   * không. Gọi bao nhiêu lần cũng được; chỉ đổi âm lượng, không phát lại từ đầu.
   */
  ambience(wanted: Ambience): void {
    this.ambienceWanted = wanted;
    this.applyAmbience();
  }

  private applyAmbience(): void {
    const { active, night, ducked } = this.ambienceWanted;
    const context = this.ready();
    if (!active || !context || !this.duckBus) {
      this.stopAmbience();
      return;
    }
    const now = context.currentTime;
    this.duckBus.gain.setTargetAtTime(ducked ? DUCKED : 1, now, RAMP_SECONDS);
    // Trộn công suất bằng nhau: lúc giao nhau không bị hụt tiếng.
    const levels: Record<AmbienceName, number> = {
      "nen-ngay": Math.cos((night * Math.PI) / 2),
      "nen-dem": Math.sin((night * Math.PI) / 2),
    };
    for (const name of ["nen-ngay", "nen-dem"] as const) {
      let layer = this.layers[name];
      const clip = this.clips.get(name);
      if (!layer && clip) {
        try {
          const gain = context.createGain();
          gain.gain.value = 0;
          gain.connect(this.duckBus);
          const source = context.createBufferSource();
          source.buffer = clip.buffer;
          source.loop = true;
          source.loopStart = clip.loopStart;
          source.loopEnd = clip.loopEnd;
          source.connect(gain);
          source.start(0, clip.loopStart);
          layer = { gain, source };
          this.layers[name] = layer;
        } catch {
          continue;
        }
      }
      layer?.gain.gain.setTargetAtTime(levels[name], now, RAMP_SECONDS);
    }
  }

  private stopAmbience(): void {
    for (const name of ["nen-ngay", "nen-dem"] as const) {
      const layer = this.layers[name];
      if (layer) {
        try {
          layer.source.stop();
        } catch {
          // Đã dừng.
        }
        layer.gain.disconnect();
        delete this.layers[name];
      }
    }
  }

  // ------------------------------------------------------------------ dừng

  private stopEffects(): void {
    this.voices.forEach((voice) => voice.stop());
    this.voices.clear();
    for (const name of [...this.loops.keys()]) {
      this.loop(name, false);
    }
  }

  /**
   * Dừng hẳn mọi âm đang phát, kể cả tiếng nền và chuông đang đổ (tạm dừng, ẩn tab, rời ván, hết ngày). Tiếng nền
   * chỉ phát lại khi màn chơi gọi ambience với active = true.
   */
  stopAll(): void {
    this.stopEffects();
    this.ambienceWanted = { ...this.ambienceWanted, active: false };
    this.stopAmbience();
  }

  /**
   * Hết ngày: tắt tiếng lặp (chuông, tút chờ, tích tắc) và tiếng nền, nhưng để các tiếng ngắn đang phát (chuyển
   * khoản, gửi tin) kêu nốt. Dừng hẳn mọi thứ thì tiếng của lệnh cuối cùng bị cắt ngay khi vừa phát.
   */
  stopLoops(): void {
    for (const name of [...this.loops.keys()]) {
      this.loop(name, false);
    }
    this.ambienceWanted = { ...this.ambienceWanted, active: false };
    this.stopAmbience();
  }

  private onVisibility = () => {
    if (document.hidden) {
      this.stopEffects();
      this.stopAmbience();
      void this.context?.suspend().catch(() => undefined);
    } else if (this.context) {
      void this.context
        .resume()
        .then(() => this.applyAmbience())
        .catch(() => undefined);
    }
  };

  private applyLevels(): void {
    const context = this.context;
    if (!context || !this.master || !this.effectsBus || !this.musicBus) {
      return;
    }
    const { muted, effects, music } = this.getSettings();
    const now = context.currentTime;
    this.master.gain.setTargetAtTime(muted ? 0 : 1, now, 0.02);
    this.effectsBus.gain.setTargetAtTime(effects, now, 0.02);
    this.musicBus.gain.setTargetAtTime(music, now, 0.02);
  }
}

/** Một bộ âm thanh cho cả trang; mọi nhân vật dùng chung. */
export const sound = new SoundManager();
