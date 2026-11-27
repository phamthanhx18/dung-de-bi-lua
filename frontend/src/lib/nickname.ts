/** Biệt danh người chơi: nhớ ở máy này để lần sau khỏi gõ lại. Máy chủ mới là nơi kiểm tra cuối cùng. */

const STORAGE_KEY = "ddbl.nickname";
export const NICKNAME_MIN = 2;
export const NICKNAME_MAX = 16;

export function loadNickname(): string {
  try {
    return window.localStorage.getItem(STORAGE_KEY) ?? "";
  } catch {
    return "";
  }
}

export function saveNickname(nickname: string): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, nickname);
  } catch {
    // Trình duyệt chặn bộ nhớ (chế độ riêng tư): lần sau gõ lại.
  }
}

/** Lời nhắc khi biệt danh chưa hợp lệ; null nếu ổn. Từ cấm do máy chủ kiểm tra. */
export function nicknameProblem(raw: string): string | null {
  const nickname = raw.trim().replace(/\s+/g, " ");
  const length = [...nickname].length;
  if (length < NICKNAME_MIN || length > NICKNAME_MAX) {
    return `Biệt danh dài từ ${NICKNAME_MIN} đến ${NICKNAME_MAX} ký tự.`;
  }
  if (!/^[\p{L}\p{N} ]+$/u.test(nickname)) {
    return "Chỉ dùng chữ cái, chữ số và dấu cách.";
  }
  return null;
}
