"use client";

import { Icon } from "@/components/Icon";
import type { PlanView, TaskView } from "@/lib/types";

import styles from "./TaskNote.module.css";

const STATUS_ICON: Record<TaskView["status"], string> = {
  HANDLED: "da-gui",
  OVERDUE: "canh-bao",
  PENDING: "dong-ho",
  WAITING: "dong-ho",
};

const STATUS_TEXT: Record<TaskView["status"], (task: TaskView) => string> = {
  HANDLED: (task) => `đã xử lý lúc ${task.at}`,
  OVERDUE: (task) => `quá hạn ${task.deadline}`,
  PENDING: (task) => (task.deadline ? `hạn ${task.deadline}` : "đang chờ bạn"),
  WAITING: (task) => (task.deadline ? `hạn ${task.deadline}` : "chưa tới"),
};

/**
 * Việc bắt buộc trong ngày ("Hôm nay của …"): khoản phải trả in đậm, dấu đã xử lý theo việc người chơi đã chốt.
 * compact: tờ ghi chú nhỏ trên màn chơi; không thì danh sách ở màn mở đầu ngày.
 */
export function TaskNote({
  owner,
  tasks,
  plans = [],
  compact = false,
}: {
  owner: string;
  tasks: TaskView[];
  /** Kế hoạch riêng (không bắt buộc); bị hủy thì gạch đi. */
  plans?: PlanView[];
  compact?: boolean;
}) {
  if (tasks.length === 0 && plans.length === 0) {
    return null;
  }
  return (
    <div className={`${styles.note} ${compact ? styles.compact : ""}`}>
      <span className={styles.title}>Hôm nay của {owner}</span>
      <ul className={styles.list}>
        {tasks.map((task) => (
          <li key={task.conversation} className={`${styles.item} ${styles[task.status]}`}>
            <Icon name={STATUS_ICON[task.status]} size={compact ? 16 : 20} />
            <span className={task.main ? styles.main : undefined}>{task.text}</span>
            <span className={styles.when}>{STATUS_TEXT[task.status](task)}</span>
          </li>
        ))}
        {plans.map((plan) => (
          <li key={plan.code} className={`${styles.item} ${plan.cancelled ? styles.cancelled : styles.plan}`}>
            <Icon name="dong-ho" size={compact ? 16 : 20} />
            <span>{plan.text}</span>
            <span className={styles.when}>{plan.cancelled ? "đã hủy" : plan.time}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
