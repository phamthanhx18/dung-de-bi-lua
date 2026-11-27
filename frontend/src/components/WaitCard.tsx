import { hasArt } from "@/lib/format";

import { Icon } from "./Icon";
import styles from "./WaitCard.module.css";

export interface WaitCardProps {
  /** Dòng chính: việc nhân vật làm ("Ăn sáng rồi ôn bài"), "Đi ngủ", hoặc "Chờ tới HH:MM". */
  label: string;
  /** Dòng phụ: "tới 09:30", hoặc "Trâm đang chờ bạn tới 10:15". */
  caption: string;
  /** Tên icon trong art/export/icon/; thiếu file thì dùng đồng hồ. */
  icon: string | null;
  /** wait: tua giờ; sleep: đi ngủ (nền xanh mực tối, trăng). */
  kind: "wait" | "sleep";
  /** Còn việc chưa chốt mà hạn chờ rơi trước giờ tua tới: viền vàng đèn. */
  urgent: boolean;
  /** Phần đã trôi từ sự kiện trước tới sự kiện kế (0–1); null thì không vẽ vòng. */
  progress: number | null;
  /** Đổi giá trị thì thẻ nhấp nhẹ một lần. */
  pulse: number;
  disabled: boolean;
  onClick: () => void;
}

const RING_RADIUS = 21;
const RING_LENGTH = 2 * Math.PI * RING_RADIUS;

/**
 * Thẻ đẩy thời gian: cụm riêng, nền xanh mực đặc (nút nền đặc duy nhất trên màn), icon việc đang làm kèm vòng vàng
 * đèn đầy dần tới sự kiện kế. Phím tắt Space do Game.tsx gắn.
 */
export function WaitCard({ label, caption, icon, kind, urgent, progress, pulse, disabled, onClick }: WaitCardProps) {
  const name = icon && hasArt(`icon/icon-${icon}.svg`) ? icon : kind === "sleep" ? "trang" : "dong-ho";
  const shown = hasArt(`icon/icon-${name}.svg`) ? name : "giuong";
  const hint = `${label}, ${caption}. Phím tắt: Space`;
  return (
    <button
      key={pulse}
      type="button"
      className={`${styles.card} ${kind === "sleep" ? styles.sleep : ""} ${urgent ? styles.urgent : ""} ${pulse > 0 ? styles.pulse : ""}`}
      disabled={disabled}
      onClick={onClick}
      aria-label={hint}
      aria-keyshortcuts="Space"
      title={hint}
    >
      <span className={styles.badge} aria-hidden>
        {progress !== null && (
          <svg className={styles.ring} viewBox="0 0 48 48">
            <circle className={styles.track} cx="24" cy="24" r={RING_RADIUS} />
            <circle
              className={styles.fill}
              cx="24"
              cy="24"
              r={RING_RADIUS}
              strokeDasharray={RING_LENGTH}
              strokeDashoffset={RING_LENGTH * (1 - Math.min(1, Math.max(0, progress)))}
            />
          </svg>
        )}
        <Icon name={shown} size={24} />
      </span>
      <span className={styles.text}>
        <span className={styles.label}>{label}</span>
        <span className={styles.caption}>{caption}</span>
      </span>
      <kbd className={styles.key} aria-hidden>
        Space
      </kbd>
    </button>
  );
}
