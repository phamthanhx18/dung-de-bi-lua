"use client";

import { useEffect } from "react";

import content from "@/content/home.vi.json";
import { artUrl, hasArt } from "@/lib/format";

import { Button } from "./Button";
import styles from "./HomeModals.module.css";

/** Chữ của trang chủ, Hướng dẫn, Giới thiệu: sửa ở src/content/home.vi.json. */
export const HOME_TEXT = content;

/** "Mục tiêu: …" → phần in đậm trước dấu hai chấm, phần còn lại. */
function split(rule: string): [string, string] {
  const colon = rule.indexOf(":");
  return colon < 0 ? ["", rule] : [rule.slice(0, colon + 1), rule.slice(colon + 1)];
}

/** Năm luật chơi (dùng ở Hướng dẫn và ở bảng luật trước ván đầu). */
export function RulesList() {
  return (
    <ol className={styles.rules}>
      {content.huong_dan.luat.muc.map((rule, index) => {
        const [head, body] = split(rule);
        return (
          <li key={index}>
            <span className={styles.number}>{index + 1}</span>
            <p>
              <strong>{head}</strong>
              {body}
            </p>
          </li>
        );
      })}
    </ol>
  );
}

/** Esc đóng bảng. */
function useEscape(onClose: () => void) {
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        onClose();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);
}

/** Bảng "Hướng dẫn": luật chơi, rồi từng thao tác kèm ảnh chụp đúng chỗ đó trong game. */
export function GuideModal({ onClose, closeLabel }: { onClose: () => void; closeLabel?: string }) {
  useEscape(onClose);
  const guide = content.huong_dan;
  return (
    <section className={styles.modal} role="dialog" aria-modal="true" aria-label={guide.tieu_de}>
      <h1>{guide.tieu_de}</h1>
      <div className={styles.body}>
        <h2>{guide.luat.tieu_de}</h2>
        <RulesList />
        <h2>{guide.thao_tac.tieu_de}</h2>
        <ul className={styles.steps}>
          {guide.thao_tac.muc.map((item) => (
            <li key={item.ten}>
              {hasArt(item.anh) && <img src={artUrl(item.anh)} alt="" loading="lazy" />}
              <p>
                <strong>{item.ten}:</strong> {item.mo_ta}
              </p>
            </li>
          ))}
        </ul>
      </div>
      <Button onClick={onClose}>{closeLabel ?? guide.dong}</Button>
    </section>
  );
}

/** Bảng "Giới thiệu": tên, phiên bản, về trò chơi, phi thương mại, tác giả, miễn trừ trách nhiệm, góp ý. */
export function AboutModal({ onClose }: { onClose: () => void }) {
  useEscape(onClose);
  const about = content.gioi_thieu;
  return (
    <section className={styles.modal} role="dialog" aria-modal="true" aria-label={about.tieu_de}>
      <h1>{about.ten_tro_choi}</h1>
      <p className={styles.version}>
        {about.dong_phien_ban
          .replace("{phien_ban}", process.env.NEXT_PUBLIC_APP_VERSION ?? "")
          .replace("{ngay}", process.env.NEXT_PUBLIC_BUILD_DATE ?? "")}
      </p>
      <div className={styles.body}>
        {about.muc.map((item, index) =>
          "gop_y" in item ? (
            <a
              key={index}
              className={styles.feedback}
              href={about.gop_y.lien_ket}
              target="_blank"
              rel="noopener noreferrer"
            >
              {about.gop_y.nhan}
            </a>
          ) : (
            <div key={index} className={styles.section}>
              <h2>{item.tieu_de}</h2>
              {"noi_dung" in item && item.noi_dung && <p>{item.noi_dung}</p>}
              {"danh_sach" in item && item.danh_sach && (
                <ul className={styles.list}>
                  {item.danh_sach.map((line) => (
                    <li key={line}>{line}</li>
                  ))}
                </ul>
              )}
            </div>
          ),
        )}
      </div>
      <Button variant="secondary" onClick={onClose}>
        {about.dong}
      </Button>
    </section>
  );
}
