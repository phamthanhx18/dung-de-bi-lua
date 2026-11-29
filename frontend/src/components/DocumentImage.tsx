"use client";

import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { artUrl } from "@/lib/format";
import styles from "./DocumentImage.module.css";

/** Một ô chữ trong khung giấy tờ (rect id="o_…" trong file SVG ở art/export/giay-to). */
interface Box {
  id: string;
  x: number;
  y: number;
  width: number;
  height: number;
}

interface Frame {
  width: number;
  height: number;
  boxes: Box[];
}

const frames = new Map<string, Promise<Frame>>();

/** Đọc vị trí các ô từ chính file khung (khung chỉ có viền, chữ do kịch bản điền). */
function loadFrame(path: string): Promise<Frame> {
  let frame = frames.get(path);
  if (!frame) {
    frame = fetch(artUrl(path))
      .then((response) => response.text())
      .then((text) => {
        const svg = new DOMParser().parseFromString(text, "image/svg+xml");
        const view = (svg.documentElement.getAttribute("viewBox") ?? "0 0 800 1100").split(/\s+/).map(Number);
        const boxes = [...svg.querySelectorAll("rect[id^='o_']")].map((rect) => ({
          id: rect.id,
          x: Number(rect.getAttribute("x")),
          y: Number(rect.getAttribute("y")),
          width: Number(rect.getAttribute("width")),
          height: Number(rect.getAttribute("height")),
        }));
        return { width: view[2], height: view[3], boxes };
      });
    frames.set(path, frame);
  }
  return frame;
}

/** Kiểu chữ theo loại ô: tiêu đề to, con dấu đỏ xoay nghiêng, chữ ký và biểu tượng căn giữa. */
function boxClass(id: string): string {
  if (id.includes("con_dau")) return styles.stamp;
  if (id.includes("tieu_de")) return styles.heading;
  if (id.includes("so_tien") || id.includes("thu_ho")) return styles.amount;
  if (id.includes("chu_ky")) return styles.signature;
  if (id.includes("chu_ky") || id.includes("bieu_tuong") || id.includes("dau_trang") || id.includes("the_xe")) {
    return styles.centered;
  }
  return styles.body;
}

function Sheet({ path, text, frame }: { path: string; text: Record<string, string>; frame: Frame }) {
  return (
    <svg className={styles.sheet} viewBox={`0 0 ${frame.width} ${frame.height}`} role="img" aria-label="Ảnh giấy tờ">
      <rect className={styles.paper} x={0} y={0} width={frame.width} height={frame.height} rx={32} />
      <image href={artUrl(path)} x={0} y={0} width={frame.width} height={frame.height} />
      {frame.boxes.map((box) =>
        text[box.id] ? (
          <foreignObject key={box.id} x={box.x} y={box.y} width={box.width} height={box.height}>
            <div className={`${styles.box} ${boxClass(box.id)}`}>
              {text[box.id].split("\n").map((line, index) => (
                <span key={index}>{line}</span>
              ))}
            </div>
          </foreignObject>
        ) : null,
      )}
    </svg>
  );
}

/**
 * Ảnh giấy tờ người gửi đính kèm: khung trong art/export kèm chữ của kịch bản. Bấm để xem to; không có chữ thì hiện
 * khung như ảnh thường.
 */
export function DocumentImage({ path, text }: { path: string; text: Record<string, string> | null }) {
  const [frame, setFrame] = useState<Frame | null>(null);
  const [zoomed, setZoomed] = useState(false);
  useEffect(() => {
    if (!text) return;
    let alive = true;
    loadFrame(path)
      .then((loaded) => alive && setFrame(loaded))
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [path, text]);
  useEffect(() => {
    if (!zoomed) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.stopPropagation();
        setZoomed(false);
      }
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [zoomed]);
  if (!text || !frame) {
    // eslint-disable-next-line @next/next/no-img-element
    return <img className={styles.plain} src={artUrl(path)} alt="Ảnh giấy tờ được gửi kèm" />;
  }
  return (
    <>
      <button type="button" className={styles.thumb} onClick={() => setZoomed(true)} aria-label="Xem to ảnh giấy tờ">
        <Sheet path={path} text={text} frame={frame} />
        <span className={styles.hint}>Bấm để xem to</span>
      </button>
      {zoomed &&
        createPortal(
          <div className={styles.overlay} role="dialog" aria-label="Ảnh giấy tờ" onClick={() => setZoomed(false)}>
            <div className={styles.large}>
              <Sheet path={path} text={text} frame={frame} />
            </div>
            <button type="button" className={styles.close} onClick={() => setZoomed(false)}>
              Đóng
            </button>
          </div>,
          document.body,
        )}
    </>
  );
}
