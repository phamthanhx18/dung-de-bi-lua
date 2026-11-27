"use client";

import { createContext, useContext } from "react";
import type { PlayerView } from "./types";

/** Nhân vật mặc định khi chưa có ván (màn chủ, xem lại). */
export const DEFAULT_PLAYER: PlayerView = {
  code: "khang",
  name: "Minh Khang",
  shortName: "Khang",
  roommate: "Phúc",
  obligationName: "Tiền trọ",
  obligationRecipient: "cô Sáu",
  obligationConversation: "CO_SAU",
};

const PlayerContext = createContext<PlayerView>(DEFAULT_PLAYER);

export const PlayerProvider = PlayerContext.Provider;

/** Nhân vật của ván đang chơi: tên, bạn cùng phòng, khoản bắt buộc. */
export function usePlayer(): PlayerView {
  return useContext(PlayerContext);
}

/** "Tiền nhập hàng" thành "tiền nhập hàng" để dùng giữa câu. */
export function lower(text: string): string {
  return text.charAt(0).toLowerCase() + text.slice(1);
}

/**
 * Ảnh của bạn cùng phòng. Thiếu hình riêng thì trả null để hiện chữ cái đầu.
 * Hình có sẵn ở art/export/nguoi-nhan-tin/128/ và bia-dung/.
 */
const ROOMMATE_ART: Record<string, string | null> = {
  khang: "phuc",
  vy: "linh",
  han: "chi_my",
};

export function roommateArt(code: string): string {
  return ROOMMATE_ART[code] ?? "phuc";
}


/** Tên bạn cùng phòng của nhân vật đang chơi, để chèn giữa câu. */
export function RoommateName() {
  return <>{usePlayer().roommate}</>;
}

/** Khoản bắt buộc viết thường ("tiền trọ", "tiền nhập hàng"), để chèn giữa câu. */
export function ObligationText() {
  return <>{lower(usePlayer().obligationName)}</>;
}
