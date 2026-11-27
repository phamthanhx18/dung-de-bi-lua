"use client";

import { useState } from "react";

import { artUrl, hasArt, initialOf } from "@/lib/format";

import styles from "./Avatar.module.css";

interface AvatarProps {
  name: string;
  /** Đường dẫn trong art/export/. Thiếu thì dùng hình tròn có chữ cái đầu. */
  image?: string | null;
  /** 48 trong danh sách và tiêu đề, 32 cạnh bong bóng tin nhắn. */
  size?: number;
  /** Kẻ lừa đã bị lộ: nền đỏ nhạt. */
  exposed?: boolean;
}

export function Avatar({ name, image, size = 48, exposed }: AvatarProps) {
  // Hình chưa vẽ (thiếu file trong art/export/) thì quay về chữ cái đầu thay vì ảnh vỡ.
  const [failed, setFailed] = useState<string | null>(null);
  const showImage = hasArt(image) && failed !== image;
  return (
    <span
      className={`${styles.avatar} ${exposed ? styles.exposed : ""}`}
      style={{ width: size, height: size, fontSize: size * 0.42 }}
      aria-hidden
    >
      {showImage ? <img src={artUrl(image)} alt="" onError={() => setFailed(image)} /> : initialOf(name)}
    </span>
  );
}
