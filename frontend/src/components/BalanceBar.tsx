import { lower, usePlayer } from "@/lib/character";
import { formatMoney } from "@/lib/format";

import styles from "./BalanceBar.module.css";
import { Icon } from "./Icon";

interface BalanceBarProps {
  balance: number;
  rent: number;
  rentDeadline: string;
  /** Tiền trọ đã tới tay cô Sáu. */
  rentPaid?: boolean;
  /** Khoản vừa bị lừa mất; có giá trị thì thanh chuyển sang trạng thái đỏ. */
  justLost?: number;
}

/** Số dư tài khoản của nhân vật và khoản bắt buộc phải lo trong ngày (tiền trọ, tiền nhập hàng...). */
export function BalanceBar({ balance, rent, rentDeadline, rentPaid, justLost = 0 }: BalanceBarProps) {
  const lost = justLost > 0;
  const { obligationName } = usePlayer();
  return (
    <div className={`${styles.bar} ${lost ? styles.lost : ""}`}>
      <Icon name={lost ? "tru-tien" : "tien"} size={32} />
      <div className={styles.text}>
        <span className={styles.label}>{lost ? `Số dư · vừa mất ${formatMoney(-justLost)}` : "Số dư"}</span>
        <span className={styles.amount}>{formatMoney(balance)}</span>
        {rentPaid ? (
          <span className={styles.paid}>
            <Icon name="da-xac-minh" size={16} /> Đã trả {lower(obligationName)} {formatMoney(rent)}
          </span>
        ) : (
          <span className={styles.label}>
            {obligationName} {formatMoney(rent)} · hạn {rentDeadline}
          </span>
        )}
      </div>
    </div>
  );
}
