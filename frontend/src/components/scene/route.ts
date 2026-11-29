/**
 * Đường đi giữa các nơi trong xóm, để chuyển cảnh khi di chuyển đi qua những cảnh nằm giữa (sân, cổng và con hẻm).
 * Không nhập three: Game.tsx dùng file này mà không kéo cảnh 3D vào gói chính.
 */

/** Nơi kề phía "trong" của mỗi nơi: phòng ra sân, sân ra cổng, các nơi ngoài đầu ngõ về cổng. */
const PARENT: Record<string, string> = {
  PHONG: "SAN",
  SAN: "CONG",
  HIEU_SACH: "CONG",
  NGAN_HANG: "CONG",
  TRUONG: "CONG",
};

function chain(place: string): string[] {
  const path = [place];
  let at = place;
  while (PARENT[at] && path.length < 8) {
    at = PARENT[at];
    path.push(at);
  }
  return path;
}

/** Các nơi lần lượt đi qua, kể cả nơi đi và nơi tới. Nơi lạ thì đi thẳng. */
export function travelRoute(from: string, to: string): string[] {
  if (from === to) return [to];
  const up = chain(from);
  const down = chain(to);
  const meet = up.find((place) => down.includes(place));
  if (!meet) return [from, to];
  return [...up.slice(0, up.indexOf(meet) + 1), ...down.slice(0, down.indexOf(meet)).reverse()];
}
