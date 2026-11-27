"use client";

import { usePlayer } from "@/lib/character";
import { useEffect, useState } from "react";

import { formatMoney } from "@/lib/format";
import type { ActionView, ConversationView } from "@/lib/types";

import { Avatar } from "./Avatar";
import { Button } from "./Button";
import { Icon } from "./Icon";
import styles from "./PhoneHome.module.css";

/** Màn đang hiện trong máy khi chưa mở cuộc trò chuyện nào. */
export type PhoneScreen = "lock" | "home" | "messages" | "contacts" | "notes" | "bank" | "browser";

/** Một lệnh trong tin nhắn (chuyển khoản, đường link) kèm cuộc trò chuyện chứa nó. */
export interface PendingAction {
  conversation: ConversationView;
  action: ActionView;
}

const PREVIEW_LENGTH = 42;

/** Vài chữ đầu của tin mới nhất, như dòng xem trước trên màn hình khóa. */
export function previewOf(conversation: ConversationView): string {
  const last = conversation.messages.filter((message) => message.author === "SENDER").pop();
  if (!last) {
    return "Tin nhắn mới";
  }
  if (last.card) {
    return "Đã gửi thông tin chuyển khoản";
  }
  if (last.attachment) {
    return "Đã gửi một ảnh";
  }
  return last.text.length > PREVIEW_LENGTH ? `${last.text.slice(0, PREVIEW_LENGTH).trimEnd()}…` : last.text;
}

function AppHeader({ title, icon, onBack }: { title: string; icon: string; onBack: () => void }) {
  return (
    <header className={styles.header}>
      <button type="button" className={styles.back} onClick={onBack} aria-label="Về màn hình chính">
        <Icon name="quay-lai" size={20} />
      </button>
      <Icon name={icon} size={24} />
      <h1>{title}</h1>
    </header>
  );
}

interface LockScreenProps {
  time: string | null;
  /** Cuộc có tin chưa đọc, mới nhất ở cuối. */
  notifications: ConversationView[];
  muted: ReadonlySet<string>;
  onOpen: (code: string) => void;
  onToggleMute: (code: string) => void;
  onUnlock: () => void;
}

/**
 * Màn hình khóa: đọc lướt vài chữ đầu mà người gửi không biết là đã xem, ẩn bớt thông báo, tắt tiếng một người.
 * Tắt tiếng chỉ là thẻ nhắc trên màn hình không bật lên nữa; tin vẫn tới và hạn chờ vẫn chạy.
 */
export function LockScreen({ time, notifications, muted, onOpen, onToggleMute, onUnlock }: LockScreenProps) {
  const [hidden, setHidden] = useState<ReadonlySet<string>>(new Set());
  const shown = [...notifications].reverse().filter((c) => !hidden.has(c.code));
  return (
    <div className={`${styles.app} ${styles.lock}`}>
      <div className={styles.lockClock}>
        <Icon name="khoa" size={20} />
        <strong>{time ?? "--:--"}</strong>
      </div>
      <ul className={styles.notifications} aria-label="Thông báo">
        {shown.length === 0 && <li className={styles.empty}>Không còn thông báo nào.</li>}
        {shown.map((conversation) => (
          <li key={conversation.code} className={styles.notification}>
            <button type="button" className={styles.notificationMain} onClick={() => onOpen(conversation.code)}>
              <Avatar name={conversation.sender} image={conversation.avatar} size={40} />
              <span className={styles.notificationText}>
                <strong>{conversation.sender}</strong>
                <span>{previewOf(conversation)}</span>
              </span>
            </button>
            <div className={styles.notificationTools}>
              <button type="button" onClick={() => onToggleMute(conversation.code)}>
                <Icon name={muted.has(conversation.code) ? "am-thanh-tat" : "am-thanh-bat"} size={16} />
                {muted.has(conversation.code) ? "Bật tiếng" : "Tắt tiếng"}
              </button>
              <button type="button" onClick={() => setHidden(new Set([...hidden, conversation.code]))}>
                <Icon name="dong" size={16} />
                Ẩn
              </button>
            </div>
          </li>
        ))}
      </ul>
      <p className={styles.lockHint}>Đọc lướt ở đây thì người gửi chưa thấy "đã xem".</p>
      <Button className={styles.unlock} onClick={onUnlock}>
        Mở khóa
      </Button>
    </div>
  );
}

interface HomeScreenProps {
  unreadCount: number;
  balance: number;
  links: number;
  onOpen: (screen: PhoneScreen) => void;
}

/** Màn hình chính với năm ứng dụng. */
export function HomeScreen({ unreadCount, balance, links, onOpen }: HomeScreenProps) {
  const apps: { screen: PhoneScreen; icon: string; label: string; badge: string | null }[] = [
    { screen: "messages", icon: "gui", label: "Tin nhắn", badge: unreadCount > 0 ? String(unreadCount) : null },
    { screen: "bank", icon: "tien", label: "Ngân hàng", badge: null },
    { screen: "browser", icon: "link", label: "Trình duyệt", badge: links > 0 ? String(links) : null },
    { screen: "contacts", icon: "danh-ba", label: "Danh bạ", badge: null },
    { screen: "notes", icon: "ghi-chu", label: "Ghi chú", badge: null },
  ];
  return (
    <div className={`${styles.app} ${styles.home}`}>
      <p className={styles.homeBalance}>
        <span>Số dư</span>
        <strong>{formatMoney(balance)}</strong>
      </p>
      <ul className={styles.grid}>
        {apps.map((app) => (
          <li key={app.screen}>
            <button type="button" className={styles.appButton} onClick={() => onOpen(app.screen)}>
              <span className={styles.appIcon}>
                <Icon name={app.icon} size={32} />
                {app.badge && <span className={styles.badge}>{app.badge}</span>}
              </span>
              {app.label}
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}

interface ContactsAppProps {
  /** Cuộc trò chuyện hôm nay với người đã lưu trong danh bạ. */
  contacts: ConversationView[];
  roommate: string;
  callMinutes: number;
  readOnly: boolean;
  busy: boolean;
  onMessage: (code: string) => void;
  onCall: (code: string) => void;
  onBack: () => void;
}

/** Danh bạ: gọi lại đúng số đã lưu (gọi xác minh), hoặc mở tin nhắn với người đó. */
export function ContactsApp({ contacts, roommate, callMinutes, readOnly, busy, onMessage, onCall, onBack }: ContactsAppProps) {
  const sorted = [...contacts].sort((a, b) => a.sender.localeCompare(b.sender, "vi"));
  return (
    <div className={styles.app}>
      <AppHeader title="Danh bạ" icon="danh-ba" onBack={onBack} />
      <ul className={styles.rows}>
        {sorted.map((contact) => (
          <li key={contact.code} className={styles.row}>
            <Avatar name={contact.sender} image={contact.avatar} size={40} />
            <span className={styles.rowText}>
              <strong>{contact.sender}</strong>
              <span className={styles.caption}>{contact.callTarget}</span>
            </span>
            <span className={styles.rowTools}>
              <button type="button" className={styles.round} onClick={() => onMessage(contact.code)} aria-label={`Nhắn ${contact.sender}`}>
                <Icon name="gui" size={20} />
              </button>
              <button
                type="button"
                className={styles.round}
                disabled={readOnly || busy || contact.status !== "OPEN"}
                onClick={() => onCall(contact.code)}
                aria-label={`Gọi ${contact.sender}, ${callMinutes} phút`}
                title={`Gọi xác minh · ${callMinutes} phút`}
              >
                <Icon name="goi" size={20} />
              </button>
            </span>
          </li>
        ))}
        <li className={styles.row}>
          <span className={styles.initial}>{roommate.charAt(0)}</span>
          <span className={styles.rowText}>
            <strong>{roommate}</strong>
            <span className={styles.caption}>Bạn cùng phòng · hỏi trực tiếp khi ở phòng</span>
          </span>
        </li>
      </ul>
      <p className={styles.footnote}>
        Gọi từ danh bạ là gọi số đã lưu từ trước, không phải số vừa nhắn tới. Gọi tốn {callMinutes} phút.
      </p>
    </div>
  );
}

interface NotesAppProps {
  /** Khóa lưu trong trình duyệt, theo từng ván. */
  storageKey: string;
  onBack: () => void;
}

/** Ghi chú: người chơi tự ghi manh mối. Chỉ lưu trong trình duyệt này, không gửi đi đâu. */
export function NotesApp({ storageKey, onBack }: NotesAppProps) {
  const [text, setText] = useState("");
  const [saved, setSaved] = useState(true);

  useEffect(() => {
    try {
      setText(window.localStorage.getItem(storageKey) ?? "");
    } catch {
      setText("");
    }
  }, [storageKey]);

  useEffect(() => {
    if (saved) {
      return;
    }
    const timer = window.setTimeout(() => {
      try {
        window.localStorage.setItem(storageKey, text);
      } catch {
        // Trình duyệt chặn lưu thì ghi chú chỉ còn tới khi tải lại trang.
      }
      setSaved(true);
    }, 400);
    return () => window.clearTimeout(timer);
  }, [text, saved, storageKey]);

  return (
    <div className={styles.app}>
      <AppHeader title="Ghi chú" icon="ghi-chu" onBack={onBack} />
      <label className={styles.notes}>
        <span className={styles.hiddenLabel}>Ghi chú manh mối</span>
        <textarea
          value={text}
          maxLength={2000}
          placeholder={"Ghi lại manh mối: số tài khoản, ai đã gọi được, điều gì nghe lạ…"}
          onChange={(event) => {
            setText(event.target.value);
            setSaved(false);
          }}
        />
      </label>
      <p className={styles.footnote}>{saved ? "Đã lưu trong máy này." : "Đang lưu…"}</p>
    </div>
  );
}

interface BankAppProps {
  balance: number;
  rent: number;
  rentDeadline: string;
  rentPaid: boolean;
  transfers: PendingAction[];
  onOpen: (item: PendingAction) => void;
  onBack: () => void;
}

/** Ứng dụng ngân hàng (hư cấu): số dư, tiền trọ, các lệnh chuyển khoản người khác gửi tới. */
export function BankApp({ balance, rent, rentDeadline, rentPaid, transfers, onOpen, onBack }: BankAppProps) {
  const { obligationName } = usePlayer();
  return (
    <div className={styles.app}>
      <AppHeader title="Ngân hàng" icon="tien" onBack={onBack} />
      <section className={styles.bankCard}>
        <span>Số dư khả dụng</span>
        <strong>{formatMoney(balance)}</strong>
        <span>
          {obligationName} {formatMoney(rent)} · {rentPaid ? "đã trả" : `hạn ${rentDeadline}`}
        </span>
      </section>
      <h2 className={styles.section}>Lệnh chuyển trong tin nhắn</h2>
      <ul className={styles.rows}>
        {transfers.length === 0 && <li className={styles.empty}>Chưa ai gửi thông tin chuyển khoản.</li>}
        {transfers.map((item) => (
          <li key={`${item.conversation.code}:${item.action.code}`} className={styles.row}>
            <span className={styles.rowText}>
              <strong>{item.action.holder ?? item.action.label}</strong>
              <span className={styles.caption}>
                {item.action.bank ?? "Ngân hàng"} · {item.action.accountNumber ?? ""} · từ {item.conversation.sender}
              </span>
            </span>
            <button type="button" className={styles.open} onClick={() => onOpen(item)}>
              {item.action.amount !== null ? formatMoney(item.action.amount) : "Xem"}
            </button>
          </li>
        ))}
      </ul>
      <p className={styles.footnote}>Mở một lệnh là vào màn soát lại trước khi chuyển; chưa có tiền nào đi cả.</p>
    </div>
  );
}

interface BrowserAppProps {
  links: PendingAction[];
  onOpen: (item: PendingAction) => void;
  onBack: () => void;
}

/** Trình duyệt (giả): các đường link nhận được trong tin nhắn. Không bao giờ mở trang thật. */
export function BrowserApp({ links, onOpen, onBack }: BrowserAppProps) {
  return (
    <div className={styles.app}>
      <AppHeader title="Trình duyệt" icon="link" onBack={onBack} />
      <h2 className={styles.section}>Đường link trong tin nhắn</h2>
      <ul className={styles.rows}>
        {links.length === 0 && <li className={styles.empty}>Chưa ai gửi đường link nào.</li>}
        {links.map((item) => (
          <li key={`${item.conversation.code}:${item.action.code}`} className={styles.row}>
            <Icon name="link-la" size={24} />
            <span className={styles.rowText}>
              <strong className={styles.url}>{item.action.link ?? item.action.label}</strong>
              <span className={styles.caption}>Từ {item.conversation.sender}</span>
            </span>
            <button type="button" className={styles.open} onClick={() => onOpen(item)}>
              Mở
            </button>
          </li>
        ))}
      </ul>
      <p className={styles.footnote}>Mở link cũng là một quyết định: trang mở ra có thể đòi đăng nhập hay mã OTP.</p>
    </div>
  );
}
