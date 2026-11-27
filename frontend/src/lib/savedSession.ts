// Nhớ ván đang dở để tải lại trang vẫn chơi tiếp được. Chỉ giữ sessionId; mọi đọc ghi bọc try/catch.

const KEY = "ddbl.session";

export function loadSavedSession(): string | null {
  try {
    return window.localStorage.getItem(KEY);
  } catch {
    return null;
  }
}

export function saveSession(sessionId: string): void {
  try {
    window.localStorage.setItem(KEY, sessionId);
  } catch {
    // Trình duyệt chặn lưu trữ: tải lại trang thì mất ván, không sao.
  }
}

export function clearSavedSession(): void {
  try {
    window.localStorage.removeItem(KEY);
  } catch {
    // Như trên.
  }
}
