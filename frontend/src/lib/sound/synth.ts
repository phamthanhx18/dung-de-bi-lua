// Năm âm thanh sinh bằng Web Audio API, không dùng file. Mọi con số để chỉnh nằm ở đầu file:
// tần số (Hz), độ dài (giây), âm lượng (0..1, trước khi nhân với âm lượng kênh hiệu ứng).

// tin-den: tiếng "tinh" hai nốt cho mỗi bong bóng tin nhắn đến.
const TIN_DEN_NOTES = [1319, 1760];
const TIN_DEN_NOTE_SECONDS = 0.11;
const TIN_DEN_GAP_SECONDS = 0.07;
const TIN_DEN_VOLUME = 0.22;

// gui-tin: tiếng "vút" ngắn khi gửi câu trả lời (tiếng xì lọc dải, quét từ thấp lên cao).
const GUI_TIN_FROM_HZ = 500;
const GUI_TIN_TO_HZ = 3200;
const GUI_TIN_SECONDS = 0.16;
const GUI_TIN_VOLUME = 0.3;

// bam-nut: tiếng tách rất nhẹ cho các nút chính.
const BAM_NUT_HZ = 2200;
const BAM_NUT_SECONDS = 0.025;
const BAM_NUT_VOLUME = 0.07;

// chot: tiếng "cộc" chắc khi xác nhận một quyết định (chung cho Làm theo, Hẹn lại, Từ chối, Chặn và báo cáo).
const CHOT_FROM_HZ = 220;
const CHOT_TO_HZ = 95;
const CHOT_SECONDS = 0.14;
const CHOT_VOLUME = 0.5;
const CHOT_CLICK_VOLUME = 0.15;

// nhac-han: hai tiếng bíp trầm khi còn 15 phút trong game tới một hạn chờ.
const NHAC_HAN_HZ = 330;
const NHAC_HAN_BEEP_SECONDS = 0.15;
const NHAC_HAN_GAP_SECONDS = 0.12;
const NHAC_HAN_VOLUME = 0.22;

/** Một âm đã lên lịch: gọi stop để dừng ngay (khi tạm dừng, rời ván). */
export interface Voice {
  stop: () => void;
  /** Thời điểm (theo đồng hồ AudioContext) âm tự hết. */
  endsAt: number;
}

export type SynthName = "tin-den" | "gui-tin" | "bam-nut" | "chot" | "nhac-han";

function voiceOf(sources: AudioScheduledSourceNode[], endsAt: number): Voice {
  return {
    endsAt,
    stop: () => {
      for (const source of sources) {
        try {
          source.stop();
        } catch {
          // Đã dừng rồi.
        }
      }
    },
  };
}

/** Một nốt sóng sin (hoặc loại khác), lên nhanh rồi tắt dần theo hàm mũ. */
function tone(
  context: AudioContext,
  output: AudioNode,
  start: number,
  frequency: number,
  seconds: number,
  volume: number,
  type: OscillatorType = "sine",
): OscillatorNode {
  const oscillator = context.createOscillator();
  oscillator.type = type;
  oscillator.frequency.setValueAtTime(frequency, start);
  const gain = context.createGain();
  gain.gain.setValueAtTime(0.0001, start);
  gain.gain.exponentialRampToValueAtTime(volume, start + 0.005);
  gain.gain.exponentialRampToValueAtTime(0.0001, start + seconds);
  oscillator.connect(gain).connect(output);
  oscillator.start(start);
  oscillator.stop(start + seconds + 0.02);
  return oscillator;
}

/** Một đoạn tiếng xì trắng dài chừng ấy giây. */
function noise(context: AudioContext, seconds: number): AudioBufferSourceNode {
  const length = Math.max(1, Math.round(context.sampleRate * seconds));
  const buffer = context.createBuffer(1, length, context.sampleRate);
  const data = buffer.getChannelData(0);
  for (let i = 0; i < length; i++) {
    data[i] = Math.random() * 2 - 1;
  }
  const source = context.createBufferSource();
  source.buffer = buffer;
  return source;
}

export function tinDen(context: AudioContext, output: AudioNode): Voice {
  const start = context.currentTime;
  const sources = TIN_DEN_NOTES.map((frequency, index) =>
    tone(
      context,
      output,
      start + index * (TIN_DEN_NOTE_SECONDS + TIN_DEN_GAP_SECONDS),
      frequency,
      TIN_DEN_NOTE_SECONDS,
      TIN_DEN_VOLUME,
    ),
  );
  return voiceOf(sources, start + TIN_DEN_NOTES.length * (TIN_DEN_NOTE_SECONDS + TIN_DEN_GAP_SECONDS));
}

export function guiTin(context: AudioContext, output: AudioNode): Voice {
  const start = context.currentTime;
  const source = noise(context, GUI_TIN_SECONDS);
  const filter = context.createBiquadFilter();
  filter.type = "bandpass";
  filter.Q.value = 4;
  filter.frequency.setValueAtTime(GUI_TIN_FROM_HZ, start);
  filter.frequency.exponentialRampToValueAtTime(GUI_TIN_TO_HZ, start + GUI_TIN_SECONDS);
  const gain = context.createGain();
  gain.gain.setValueAtTime(0.0001, start);
  gain.gain.exponentialRampToValueAtTime(GUI_TIN_VOLUME, start + GUI_TIN_SECONDS * 0.4);
  gain.gain.exponentialRampToValueAtTime(0.0001, start + GUI_TIN_SECONDS);
  source.connect(filter).connect(gain).connect(output);
  source.start(start);
  return voiceOf([source], start + GUI_TIN_SECONDS);
}

export function bamNut(context: AudioContext, output: AudioNode): Voice {
  const start = context.currentTime;
  const oscillator = tone(context, output, start, BAM_NUT_HZ, BAM_NUT_SECONDS, BAM_NUT_VOLUME, "triangle");
  return voiceOf([oscillator], start + BAM_NUT_SECONDS);
}

export function chot(context: AudioContext, output: AudioNode): Voice {
  const start = context.currentTime;
  const oscillator = context.createOscillator();
  oscillator.type = "sine";
  oscillator.frequency.setValueAtTime(CHOT_FROM_HZ, start);
  oscillator.frequency.exponentialRampToValueAtTime(CHOT_TO_HZ, start + CHOT_SECONDS);
  const gain = context.createGain();
  gain.gain.setValueAtTime(0.0001, start);
  gain.gain.exponentialRampToValueAtTime(CHOT_VOLUME, start + 0.004);
  gain.gain.exponentialRampToValueAtTime(0.0001, start + CHOT_SECONDS);
  oscillator.connect(gain).connect(output);
  oscillator.start(start);
  oscillator.stop(start + CHOT_SECONDS + 0.02);
  // Tiếng gõ ngắn ở đầu cho chắc tay.
  const click = noise(context, 0.012);
  const clickGain = context.createGain();
  clickGain.gain.value = CHOT_CLICK_VOLUME;
  click.connect(clickGain).connect(output);
  click.start(start);
  return voiceOf([oscillator, click], start + CHOT_SECONDS);
}

export function nhacHan(context: AudioContext, output: AudioNode): Voice {
  const start = context.currentTime;
  const sources = [0, 1].map((index) =>
    tone(
      context,
      output,
      start + index * (NHAC_HAN_BEEP_SECONDS + NHAC_HAN_GAP_SECONDS),
      NHAC_HAN_HZ,
      NHAC_HAN_BEEP_SECONDS,
      NHAC_HAN_VOLUME,
      "triangle",
    ),
  );
  return voiceOf(sources, start + 2 * (NHAC_HAN_BEEP_SECONDS + NHAC_HAN_GAP_SECONDS));
}

export const SYNTHS: Record<SynthName, (context: AudioContext, output: AudioNode) => Voice> = {
  "tin-den": tinDen,
  "gui-tin": guiTin,
  "bam-nut": bamNut,
  chot,
  "nhac-han": nhacHan,
};
