import { useEffect, useState } from "react";

import type { MessageView, TypingView } from "./types";

/**
 * Thời gian "đang nhập" trước một bong bóng: (base + perChar × số ký tự) × nhịp gõ, kẹp trong [min, max].
 * Công thức giống hệt backend (TypingRules), vì backend giữ đồng hồ trong ván đứng đúng chừng đó.
 */
export function typingDelay(message: MessageView, typing: TypingView, pace: number): number {
  const characters = message.card ? typing.cardCharacters : message.text.length;
  const raw = (typing.baseMs + typing.perCharMs * characters) * pace;
  return Math.round(Math.max(typing.minMs, Math.min(typing.maxMs, raw)));
}

const REDUCED_MOTION = "(prefers-reduced-motion: reduce)";

/** Người chơi có bật giảm chuyển động trong hệ điều hành không. */
export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(false);
  useEffect(() => {
    const query = window.matchMedia(REDUCED_MOTION);
    setReduced(query.matches);
    const onChange = () => setReduced(query.matches);
    query.addEventListener("change", onChange);
    return () => query.removeEventListener("change", onChange);
  }, []);
  return reduced;
}
