"use client";

import { useRef, useState } from "react";

import { renderShareImage, shareText, type ShareContent } from "@/lib/shareImage";

import styles from "./ReportCard.module.css";
import { FramedAvatar } from "./RankBadge";
import { Stamp } from "./Stamp";

/** Thẻ chia sẻ kết quả: con dấu danh hiệu, biệt danh, điểm xếp hạng, câu trêu. Lưu được thành ảnh. */
export function ShareCard({ content }: { content: ShareContent }) {
  const headingRef = useRef<HTMLSpanElement>(null);
  const bodyRef = useRef<HTMLDivElement>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const fonts = () => ({
    heading: headingRef.current ? getComputedStyle(headingRef.current).fontFamily : "sans-serif",
    body: bodyRef.current ? getComputedStyle(bodyRef.current).fontFamily : "sans-serif",
  });

  const saveImage = async () => {
    setBusy(true);
    setStatus(null);
    try {
      const blob = await renderShareImage(content, fonts());
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `dung-de-bi-lua-${content.nickname.replace(/\s+/g, "-")}.png`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      setStatus("Đã lưu ảnh.");
    }
    catch {
      setStatus("Không tạo được ảnh trên trình duyệt này.");
    }
    finally {
      setBusy(false);
    }
  };

  const share = async () => {
    setStatus(null);
    const text = shareText(content);
    try {
      if (navigator.share) {
        let files: File[] = [];
        try {
          const blob = await renderShareImage(content, fonts());
          const file = new File([blob], "dung-de-bi-lua.png", { type: "image/png" });
          files = navigator.canShare?.({ files: [file] }) ? [file] : [];
        }
        catch {
          files = [];
        }
        await navigator.share(files.length ? { text, files } : { text });
        return;
      }
      await navigator.clipboard.writeText(text);
      setStatus("Đã chép kết quả, dán vào đâu cũng được.");
    }
    catch (error) {
      if (!(error instanceof DOMException && error.name === "AbortError")) {
        setStatus("Không chia sẻ được. Hãy thử Lưu ảnh.");
      }
    }
  };

  return (
    <section className={styles.section} aria-labelledby="share-heading">
      <h2 id="share-heading">Thẻ chia sẻ</h2>
      <div ref={bodyRef} className={styles.share}>
        <Stamp
          image={content.stamp}
          label={content.titleLabel}
          ink={content.victim ? "danger" : "primary"}
          size={128}
        />
        {content.frame && content.portrait && (
          <FramedAvatar image={content.portrait} name={content.nickname} frame={content.frame} size={64} />
        )}
        <span ref={headingRef} className={styles.shareName}>
          {content.nickname}
        </span>
        {content.honor && <span className={styles.muted}>{content.honor}</span>}
        <span className={styles.sharePoints}>{content.points.toLocaleString("vi-VN")} điểm</span>
        {content.tease && (
          <p className={styles.shareTease}>
            {content.tease}
          </p>
        )}
      </div>
      <div className={styles.shareButtons}>
        <button type="button" className={styles.secondary} onClick={saveImage} disabled={busy}>
          {busy ? "Đang tạo ảnh…" : "Lưu ảnh"}
        </button>
        <button type="button" className={styles.secondary} onClick={share}>
          Chia sẻ
        </button>
      </div>
      {status && (
        <p className={styles.muted} role="status">
          {status}
        </p>
      )}
    </section>
  );
}
