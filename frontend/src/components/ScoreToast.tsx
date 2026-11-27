import { Icon } from "./Icon";
import styles from "./ScoreToast.module.css";

export interface Toast {
  id: number;
  label: string;
  points: number;
}

interface ScoreToastProps {
  toasts: Toast[];
}

/**
 * Thông báo việc vừa xảy ra (đã kiểm chứng, bỏ lửng...), hiện vài giây rồi tự tắt. Trong ván không hiện số điểm.
 * Màu chỉ nằm ở huy hiệu tròn và số điểm trừ, nên chữ luôn đủ tương phản.
 */
export function ScoreToast({ toasts }: ScoreToastProps) {
  return (
    <div className={styles.stack} role="status" aria-live="polite">
      {toasts.map((toast) => {
        const loss = toast.points < 0;
        return (
          <div key={toast.id} className={styles.toast}>
            <span className={`${styles.badge} ${loss ? styles.badgeLoss : styles.badgeGain}`}>
              <Icon name={loss ? "canh-bao" : "them"} size={16} />
            </span>
            <span>{toast.label}</span>
          </div>
        );
      })}
    </div>
  );
}
