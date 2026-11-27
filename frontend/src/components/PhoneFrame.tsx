import type { ReactNode } from "react";

import { DayClock } from "./DayClock";
import { Icon } from "./Icon";
import styles from "./PhoneFrame.module.css";

interface PhoneFrameProps {
  /** Giờ trong ván, dạng "HH:mm". null khi chưa bắt đầu. */
  time: string | null;
  children: ReactNode;
  /** Cất máy vào túi; null khi không cho cất (ví dụ đang xem lại sau khi hết ngày). */
  onClose: (() => void) | null;
}

/** Khung điện thoại của Khang. Trên màn hình hẹp, khung chiếm trọn màn hình. */
export function PhoneFrame({ time, children, onClose }: PhoneFrameProps) {
  return (
    <div className={styles.phone}>
      <div className={styles.statusBar}>
        <DayClock time={time} />
        {onClose && (
          <button type="button" className={styles.stow} onClick={onClose} title="Cất máy (Esc)">
            <Icon name="dong" size={16} />
            Cất máy
          </button>
        )}
        <span className={styles.statusIcons}>
          <Icon name="song-manh" size={16} />
          <Icon name="wifi" size={16} />
          <Icon name="pin-day" size={18} />
        </span>
      </div>
      <div className={styles.screen}>{children}</div>
    </div>
  );
}
