/**
 * Ngày đã mở của Ngày đầy đủ: chơi xong ngày nào thì ngày kế được mở. Chỉ nhớ ở máy này cho tiện, không phải luật
 * chơi (máy chủ cho vào ngày nào cũng được).
 */

const STORAGE_KEY = "ddbl.unlockedDay";

export function loadUnlockedDay(): number {
  try {
    const value = Number(window.localStorage.getItem(STORAGE_KEY));
    return Number.isInteger(value) && value > 1 ? value : 1;
  } catch {
    return 1;
  }
}

/** Ghi nhận đã mở tới ngày number; trả về ngày lớn nhất đã mở. */
export function unlockDay(number: number): number {
  const best = Math.max(loadUnlockedDay(), number);
  try {
    window.localStorage.setItem(STORAGE_KEY, String(best));
  } catch {
    // Trình duyệt chặn bộ nhớ: lần sau lại bắt đầu từ Ngày 1.
  }
  return best;
}
