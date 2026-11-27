"use client";

import { useId, useState, useSyncExternalStore } from "react";

import { sound, type SoundSettings } from "@/lib/sound/sound";

import styles from "./SoundControls.module.css";

const SERVER_SETTINGS: SoundSettings = { muted: false, effects: 0.8, music: 0.25 };

function useSoundSettings(): SoundSettings {
  return useSyncExternalStore(sound.subscribe, sound.getSettings, () => SERVER_SETTINGS);
}

function Sliders({ settings }: { settings: SoundSettings }) {
  const id = useId();
  return (
    <>
      <label className={styles.slider} htmlFor={`${id}-effects`}>
        <span>Hiệu ứng</span>
        <input
          id={`${id}-effects`}
          type="range"
          min={0}
          max={100}
          step={5}
          value={Math.round(settings.effects * 100)}
          onChange={(event) => sound.update({ effects: Number(event.target.value) / 100 })}
        />
        <span className={styles.value}>{Math.round(settings.effects * 100)}%</span>
      </label>
      <label className={styles.slider} htmlFor={`${id}-music`}>
        <span>Tiếng nền</span>
        <input
          id={`${id}-music`}
          type="range"
          min={0}
          max={100}
          step={5}
          value={Math.round(settings.music * 100)}
          onChange={(event) => sound.update({ music: Number(event.target.value) / 100 })}
        />
        <span className={styles.value}>{Math.round(settings.music * 100)}%</span>
      </label>
    </>
  );
}

/**
 * Tắt tiếng và âm lượng hai kênh. Bản gọn (góc màn hình): nút tắt tiếng và nút mở bảng âm lượng; bản đầy đủ (bảng
 * tạm dừng): nút tắt tiếng và hai thanh trượt. Lựa chọn lưu ở localStorage.
 */
export function SoundControls({ compact = false }: { compact?: boolean }) {
  const settings = useSoundSettings();
  const [open, setOpen] = useState(false);
  const mute = (
    <button
      type="button"
      className={styles.button}
      aria-pressed={settings.muted}
      onClick={() => sound.update({ muted: !settings.muted })}
    >
      {settings.muted ? "Bật tiếng" : "Tắt tiếng"}
    </button>
  );
  if (!compact) {
    return (
      <div className={styles.full} role="group" aria-label="Âm thanh">
        {mute}
        <Sliders settings={settings} />
      </div>
    );
  }
  return (
    <div className={styles.compact}>
      {mute}
      <button type="button" className={styles.button} aria-expanded={open} onClick={() => setOpen((value) => !value)}>
        Âm lượng
      </button>
      {open && (
        <div className={styles.popover} role="group" aria-label="Âm lượng">
          <Sliders settings={settings} />
        </div>
      )}
    </div>
  );
}
