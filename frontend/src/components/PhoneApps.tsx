import { formatMoney } from "@/lib/format";
import type { ActionView, ConversationView } from "@/lib/types";

import { Avatar } from "./Avatar";
import { Button } from "./Button";
import { KeyText } from "./EvidenceCard";
import { Icon } from "./Icon";
import { lower, usePlayer } from "@/lib/character";
import styles from "./PhoneApps.module.css";

interface CallScreenProps {
  conversation: ConversationView;
  /** Kết quả cuộc gọi do máy chủ trả về; null là còn đang đổ chuông. */
  lines: string[] | null;
  onClose: () => void;
}

/** Gọi xác minh: đổ chuông, rồi người kia bắt máy hoặc không. */
export function CallScreen({ conversation, lines, onClose }: CallScreenProps) {
  const ringing = lines === null;
  return (
    <div className={`${styles.app} ${styles.call}`}>
      <span className={styles.caption}>{ringing ? "Đang gọi…" : "Cuộc gọi đã kết thúc"}</span>
      <div className={ringing ? styles.ringing : undefined}>
        <Avatar name={conversation.sender} image={conversation.avatar} size={96} />
      </div>
      <h2>{conversation.callTarget}</h2>
      {ringing ? (
        <p className={styles.caption}>Gọi qua số đã lưu trong danh bạ, không phải số vừa nhắn tới.</p>
      ) : (
        <div className={styles.result} role="status">
          {lines.length > 0 ? lines.map((line) => <KeyText key={line} text={line} />) : <p>Không có ai bắt máy.</p>}
        </div>
      )}
      <Button className={styles.bottom} variant={ringing ? "secondary" : "primary"} disabled={ringing} onClick={onClose}>
        <Icon name="goi" size={20} /> {ringing ? "Đang đổ chuông" : "Quay lại trò chuyện"}
      </Button>
    </div>
  );
}

interface IncomingCallScreenProps {
  conversation: ConversationView;
  answerMinutes: number;
  busy: boolean;
  onAnswer: (accept: boolean) => void;
}

/**
 * Cuộc gọi đến. Nghe máy tốn vài phút; từ chối hay để chuông reo hết thì người gọi nhắn lại đúng những lời đó.
 * Không có nút nào ngầm cho biết người gọi thật hay giả.
 */
export function IncomingCallScreen({ conversation, answerMinutes, busy, onAnswer }: IncomingCallScreenProps) {
  return (
    <div className={`${styles.app} ${styles.call}`}>
      <span className={styles.caption}>Cuộc gọi đến</span>
      <div className={styles.ringing}>
        <Avatar name={conversation.sender} image={conversation.avatar} size={96} />
      </div>
      <h2>{conversation.sender}</h2>
      <p className={styles.caption}>
        Nghe máy tốn {answerMinutes} phút. Không nghe thì người gọi sẽ nhắn tin lại.
      </p>
      <div className={styles.callButtons}>
        <Button variant="secondary" disabled={busy} onClick={() => onAnswer(false)}>
          <Icon name="dong" size={20} /> Từ chối
        </Button>
        <Button disabled={busy} onClick={() => onAnswer(true)}>
          <Icon name="goi" size={20} /> Nghe
        </Button>
      </div>
    </div>
  );
}

const LINK_PATTERN = /(https?:\/\/\S+|\b[\w-]+(?:\.[\w-]+)+(?:\/\S*)?)/;

interface ActionScreenProps {
  conversation: ConversationView;
  action: ActionView;
  balance: number;
  busy: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}

/**
 * Ba ứng dụng trong máy mà một hành động có thể mở ra: ngân hàng (chuyển khoản),
 * tin báo mã (gửi OTP) và trình duyệt (bấm link). Mọi tổ chức đều hư cấu.
 */
export function ActionScreen({ conversation, action, balance, busy, onConfirm, onCancel }: ActionScreenProps) {
  const player = usePlayer();
  if (action.type === "OPEN_LINK") {
    // Chỉ là chữ hiển thị trong trình duyệt giả của game: không có thẻ <a> hay lệnh điều hướng nào ra ngoài.
    const link =
      action.link ??
      [...conversation.messages]
        .reverse()
        .map((message) => (message.author === "SENDER" ? message.text.match(LINK_PATTERN)?.[0] : undefined))
        .find(Boolean);
    return (
      <div className={styles.app}>
        <header className={styles.addressBar}>
          <Icon name="link-la" size={20} />
          <span>{link ?? "Liên kết trong tin nhắn"}</span>
        </header>
        <div className={styles.body}>
          <h2>Mở liên kết này?</h2>
          <p>
            {conversation.sender} gửi cho bạn một đường link. Trang sẽ mở trong trình duyệt của máy và có thể hỏi thông
            tin của bạn.
          </p>
          <p className={styles.field}>{action.label}</p>
        </div>
        <Footer busy={busy} confirmLabel="Mở trang" onConfirm={onConfirm} onCancel={onCancel} />
      </div>
    );
  }

  if (action.type === "SHIP_GOODS") {
    // Gửi hàng cho khách: không trừ số dư, nhưng gửi đi rồi thì không lấy lại được món hàng.
    return (
      <div className={styles.app}>
        <header className={styles.bankBar}>
          <Icon name="da-gui" size={24} />
          <h2>Gửi hàng</h2>
        </header>
        <div className={styles.body}>
          <div className={styles.field}>
            <span className={styles.caption}>Người nhận</span>
            <strong>{conversation.sender}</strong>
          </div>
          <p className={styles.field}>{action.label}</p>
          <p className={styles.caption}>Hàng đã giao cho shipper thì không gọi lại được.</p>
        </div>
        <Footer busy={busy} confirmLabel="Gửi hàng đi" onConfirm={onConfirm} onCancel={onCancel} />
      </div>
    );
  }

  const otp = action.type === "SEND_OTP";
  const short = action.rentShortfall;
  const obligation = lower(player.obligationName);
  return (
    <div className={styles.app}>
      <header className={styles.bankBar}>
        <Icon name={otp ? "otp" : "khien"} size={24} />
        <h2>{otp ? "Mã xác thực" : "Ngân hàng số"}</h2>
      </header>
      <div className={styles.body}>
        {otp ? (
          <p>Mã OTP mở khóa giao dịch trên tài khoản của bạn. Ngân hàng không bao giờ hỏi mã này qua tin nhắn.</p>
        ) : (
          <div className={styles.field}>
            <span className={styles.caption}>Số dư khả dụng</span>
            <span className={styles.amount}>{formatMoney(balance)}</span>
          </div>
        )}
        {otp || !action.accountNumber ? (
          <div className={styles.field}>
            <span className={styles.caption}>{otp ? "Gửi mã cho" : "Lệnh chuyển tiền"}</span>
            <strong>{otp ? conversation.sender : action.label}</strong>
          </div>
        ) : (
          // Soát lại trước khi chuyển: đủ bốn thông tin, không màu hay nhãn nào gợi ý đúng sai.
          <dl className={styles.transfer}>
            <dt>Số tài khoản</dt>
            <dd className={styles.transferNumber}>{action.accountNumber}</dd>
            <dt>Ngân hàng</dt>
            <dd>{action.bank}</dd>
            <dt>Chủ tài khoản</dt>
            <dd>{action.holder}</dd>
            <dt>Số tiền</dt>
            <dd className={styles.transferNumber}>{action.amount !== null ? formatMoney(action.amount) : "—"}</dd>
            <dt>Nội dung</dt>
            <dd>{action.label}</dd>
          </dl>
        )}
        {!otp && short !== null && (
          <p className={styles.warning} role="alert">
            <Icon name="canh-bao" size={24} />
            <span>
              Chuyển xong bạn còn <strong>{formatMoney(balance - (action.amount ?? 0))}</strong>, thiếu{" "}
              <strong>{formatMoney(short)}</strong> {obligation}, kể cả khi nhận đủ các khoản còn chờ hôm nay. Cuối ngày
              sẽ không đủ tiền đóng.
            </span>
          </p>
        )}
        {!otp && <p className={styles.caption}>Tiền đã chuyển thì không lấy lại được.</p>}
      </div>
      <Footer
        busy={busy}
        confirmLabel={otp ? "Gửi mã OTP" : short !== null ? "Vẫn chuyển" : "Xác nhận chuyển"}
        onConfirm={onConfirm}
        onCancel={onCancel}
      />
    </div>
  );
}

function Footer({
  busy,
  confirmLabel,
  onConfirm,
  onCancel,
}: {
  busy: boolean;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <div className={styles.footer}>
      <Button variant="secondary" disabled={busy} onClick={onCancel}>
        Thôi, quay lại
      </Button>
      <Button disabled={busy} onClick={onConfirm}>
        {busy ? "Đang xử lý…" : confirmLabel}
      </Button>
    </div>
  );
}
