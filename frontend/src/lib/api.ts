import { playerId } from "./playerId";
import type { DecisionCode, HonorHolders, Leaderboard, LeaderboardScope, ModeView, Report, TurnResult } from "./types";

/** Lỗi backend trả về: code để xử lý trong code, message để hiện cho người chơi. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

const NETWORK_MESSAGE = "Không kết nối được máy chủ. Bạn kiểm tra mạng rồi thử lại nhé.";

// Luôn gọi đường dẫn tương đối /api/... để frontend và backend cùng origin.
async function request<T>(path: string, body?: unknown): Promise<T> {
  return requestAt<T>(`/api/game/${path}`, body);
}

async function requestAt<T>(url: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, body === undefined
      ? { method: "GET" }
      : { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
  } catch {
    throw new ApiError(0, "NETWORK", NETWORK_MESSAGE);
  }
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(response.status, data?.error ?? "UNKNOWN", data?.message ?? NETWORK_MESSAGE);
  }
  return data as T;
}

const post = <T,>(path: string, body: unknown) => request<T>(path, body);

export const api = {
  modes: () => request<ModeView[]>("modes"),
  start: (mode: string, nickname: string, day = 1, character = "khang") =>
    post<TurnResult>("start", { mode, nickname, day, character, playerId: playerId() }),
  leaderboard: (scope: LeaderboardScope, mode: string, day = 1, character = "khang") =>
    requestAt<Leaderboard>(
      `/api/leaderboard?scope=${scope}&mode=${encodeURIComponent(mode)}&day=${day}&character=${encodeURIComponent(character)}&player=${encodeURIComponent(playerId())}`,
    ),
  /** Người đang giữ danh hiệu Mắt thần của tuần và của tháng. */
  holders: () => requestAt<HonorHolders>("/api/leaderboard/holders"),
  /** Dựng lại màn chơi sau khi tải lại trang (không đổi gì ở máy chủ ngoài việc ghi nhận trình duyệt quay lại). */
  currentState: (sessionId: string) => requestAt<TurnResult>(`/api/game/state?sessionId=${encodeURIComponent(sessionId)}`),
  /** Hủy ván đang dở: không tính điểm, không lên bảng xếp hạng. */
  abandon: (sessionId: string) => post<{ abandoned: boolean }>("abandon", { sessionId }),
  /** Đóng tab: báo máy chủ dừng đồng hồ ngay (không chờ phản hồi). */
  pauseBeacon: (sessionId: string) => {
    try {
      const body = new Blob([JSON.stringify({ sessionId })], { type: "application/json" });
      return navigator.sendBeacon("/api/game/pause", body);
    } catch {
      return false;
    }
  },
  /** Đồng bộ đồng hồ; tin mới, lời giục, hết hạn chờ đều tới qua đây. */
  state: (sessionId: string) => post<TurnResult>("state", { sessionId }),
  pause: (sessionId: string) => post<TurnResult>("pause", { sessionId }),
  resume: (sessionId: string) => post<TurnResult>("resume", { sessionId }),
  sendMessage: (sessionId: string, conversation: string, text: string) =>
    post<TurnResult>("message", { sessionId, conversation, text }),
  useTool: (sessionId: string, conversation: string, tool: string, lookup?: string) =>
    post<TurnResult>("tool", { sessionId, conversation, tool, lookup }),
  performAction: (sessionId: string, conversation: string, action: string, channel: "QUAY" | null = null) =>
    post<TurnResult>("action", { sessionId, conversation, action, channel }),
  /** Cuộc gọi đến: nghe máy (accept) hoặc từ chối. */
  answer: (sessionId: string, conversation: string, accept: boolean) =>
    post<TurnResult>("answer", { sessionId, conversation, accept }),
  /** Nút quyết định: chốt tình huống một lần (Chặn và báo cáo cũng đi qua đây được). */
  decide: (sessionId: string, conversation: string, decision: DecisionCode) =>
    post<TurnResult>("decide", { sessionId, conversation, decision }),
  move: (sessionId: string, place: string) => post<TurnResult>("move", { sessionId, place }),
  talk: (sessionId: string, person: string, text: string) => post<TurnResult>("talk", { sessionId, person, text }),
  /** Nhận hàng tận tay từ người đang đứng chờ (shipper ở cổng). */
  receive: (sessionId: string, person: string) => post<TurnResult>("receive", { sessionId, person }),
  inspect: (sessionId: string, object: string) => post<TurnResult>("inspect", { sessionId, object }),
  waitForNext: (sessionId: string) => post<TurnResult>("wait", { sessionId }),
  end: (sessionId: string) => post<Report>("end", { sessionId }),
  /** "Sang ngày mới": mở ván ngày kế tiếp, cùng biệt danh. */
  next: (sessionId: string) => post<TurnResult>("next", { sessionId }),
};
