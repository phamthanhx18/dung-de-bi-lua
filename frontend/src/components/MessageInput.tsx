"use client";

import { type FormEvent, useId, useRef, useState } from "react";

import { Icon } from "./Icon";
import styles from "./MessageInput.module.css";

const MAX_LENGTH = 500;

interface MessageInputProps {
  /** Lý do đang khóa ô nhập ("Đang chờ tin nhắn…", "Cuộc trò chuyện đã kết thúc."); null là đang mở. */
  lockedReason: string | null;
  placeholder?: string;
  onSend: (text: string) => void;
}

/** Ô để người chơi tự gõ câu trả lời. */
export function MessageInput({ lockedReason, placeholder = "Nhập câu trả lời…", onSend }: MessageInputProps) {
  const [text, setText] = useState("");
  const input = useRef<HTMLInputElement>(null);
  const inputId = useId();
  const locked = lockedReason !== null;

  function submit(event: FormEvent) {
    event.preventDefault();
    const message = text.trim();
    if (!message || locked) {
      return;
    }
    onSend(message);
    setText("");
  }

  return (
    <>
      <form className={styles.bar} onSubmit={submit}>
        <label htmlFor={inputId} className={styles.hiddenLabel}>
          Câu trả lời
        </label>
        {locked ? (
          <div className={styles.locked}>{lockedReason}</div>
        ) : (
          <input
            ref={input}
            id={inputId}
            className={styles.input}
            value={text}
            onChange={(event) => setText(event.target.value)}
            maxLength={MAX_LENGTH}
            placeholder={placeholder}
            autoComplete="off"
            enterKeyHint="send"
          />
        )}
        <button className={styles.send} type="submit" disabled={locked || !text.trim()} aria-label="Gửi">
          <Icon name="gui" size={24} />
        </button>
      </form>
    </>
  );
}
