import { Icon } from "./Icon";
import styles from "./ToolButton.module.css";

interface ToolButtonProps {
  icon: string;
  label: string;
  /** Số phút trong ván mà công cụ này tiêu tốn; 0 thì không hiện. */
  minutes?: number;
  /** Đang dùng: nền nhấn, lún 4px, bỏ bóng. */
  active?: boolean;
  disabled?: boolean;
  onClick: () => void;
}

/**
 * Nút công cụ: gọi xác minh, tra cứu, hỏi bạn cùng phòng, chặn và báo cáo.
 * "Chặn và báo cáo" không dùng màu đỏ: đó là hành động an toàn của người chơi.
 */
export function ToolButton({ icon, label, minutes = 0, active, disabled, onClick }: ToolButtonProps) {
  return (
    <button
      type="button"
      className={`${styles.button} ${active ? styles.active : ""}`}
      disabled={disabled}
      onClick={onClick}
      aria-pressed={active}
    >
      <Icon name={icon} size={24} />
      <span className={styles.label}>{label}</span>
      {disabled ? (
        <span className={styles.lock}>
          <Icon name="khoa" size={20} />
        </span>
      ) : (
        minutes > 0 && <span className={styles.cost}>{minutes} phút</span>
      )}
    </button>
  );
}
