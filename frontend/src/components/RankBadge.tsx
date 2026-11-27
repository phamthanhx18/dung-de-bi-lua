import { palette } from "@/styles/palette.generated";

/** Màu mực của huy hiệu và khung avatar theo hạng: 1 vàng đèn, 2 đen chì nhạt, 3 nâu gỗ. */
export const RANK_COLORS: Record<number, string> = {
  1: palette.vangDenChuan,
  2: palette.denChiSang,
  3: palette.goChuan,
};

/** Chữ trên huy hiệu tối (đen chì nhạt, nâu gỗ) dùng màu ngà; trên vàng đèn dùng đen chì. */
function inkOn(rank: number): string {
  return rank === 1 ? palette.denChiDam : palette.ngaSang;
}

/**
 * Huy hiệu hạng 1, 2, 3: con dấu tròn cùng phong cách con dấu danh hiệu (vành ngoài, vành răng cưa trong, số ở giữa,
 * hơi nghiêng). Vẽ bằng SVG, màu lấy từ bảng màu chuẩn.
 */
export function RankBadge({ rank, size = 48 }: { rank: 1 | 2 | 3; size?: number }) {
  const fill = RANK_COLORS[rank];
  const ink = inkOn(rank);
  const teeth = 20;
  const points = Array.from({ length: teeth * 2 }, (_, i) => {
    const angle = (Math.PI * i) / teeth;
    const radius = i % 2 === 0 ? 34 : 31;
    return `${50 + radius * Math.cos(angle)},${50 + radius * Math.sin(angle)}`;
  }).join(" ");
  return (
    <svg width={size} height={size} viewBox="0 0 100 100" role="img" aria-label={`Hạng ${rank}`}>
      <g transform="rotate(-10 50 50)">
        <circle cx="50" cy="50" r="45" fill={fill} stroke={palette.denChiDam} strokeWidth="6" />
        <polygon points={points} fill="none" stroke={ink} strokeWidth="2.5" strokeLinejoin="round" opacity="0.75" />
        <text
          x="50"
          y="51"
          textAnchor="middle"
          dominantBaseline="central"
          fill={ink}
          style={{ font: "700 40px var(--font-tieu-de)" }}
        >
          {rank}
        </text>
      </g>
    </svg>
  );
}

/** Khung avatar riêng cho người giữ danh hiệu thời hạn hạng 1, 2, 3 (vành màu theo hạng, viền đen chì). */
export function FramedAvatar({ image, name, frame, size = 40 }: { image: string; name: string; frame: number; size?: number }) {
  const ring = RANK_COLORS[frame] ?? palette.denChiSang;
  return (
    <span
      aria-label={`${name}, khung hạng ${frame}`}
      role="img"
      style={{
        display: "inline-flex",
        flex: "none",
        width: size,
        height: size,
        padding: Math.max(3, Math.round(size / 12)),
        borderRadius: "50%",
        background: ring,
        border: `3px solid ${palette.denChiDam}`,
      }}
    >
      <img
        src={image}
        alt=""
        style={{ width: "100%", height: "100%", borderRadius: "50%", background: palette.ngaSang, objectFit: "cover" }}
      />
    </span>
  );
}
