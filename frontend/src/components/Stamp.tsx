import { artUrl } from "@/lib/format";

import styles from "./Stamp.module.css";

/** Dấu LỪA ĐẢO đỏ, đóng lên cuộc trò chuyện khi kẻ lừa bị lộ. */
export const SCAM_STAMP = "ke-lua-dao/dau_luadao.svg";

interface StampProps {
  /** Đường dẫn con dấu trong art/export/, ví dụ "con-dau/con-dau-mat-than.svg". */
  image: string;
  /** Chữ trên con dấu, đọc cho trình đọc màn hình. */
  label: string;
  /**
   * Màu mực cho con dấu vẽ bằng currentColor (bộ con-dau/): xanh mực cho danh hiệu,
   * đỏ chỉ khi bị lừa. Bỏ trống với con dấu đã có màu sẵn trong file.
   */
  ink?: "primary" | "danger";
  size?: number;
}

/** Con dấu lấy từ art/export/. Hình gốc đã vẽ nghiêng sẵn nên không xoay thêm. */
export function Stamp({ image, label, ink, size = 176 }: StampProps) {
  const url = artUrl(image);
  if (!ink) {
    return <img className={styles.stamp} src={url} alt={`Con dấu: ${label}`} width={size} height={size} />;
  }
  const mask = `url(${url})`;
  return (
    <span
      role="img"
      aria-label={`Con dấu: ${label}`}
      className={`${styles.stamp} ${styles.inked} ${ink === "danger" ? styles.danger : ""}`}
      style={{ width: size, height: size, maskImage: mask, WebkitMaskImage: mask }}
    />
  );
}
