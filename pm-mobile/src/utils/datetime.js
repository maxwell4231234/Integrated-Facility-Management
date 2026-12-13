/**
 * 后端全局 ObjectMapper 只认 `yyyy-MM-dd HH:mm:ss`。
 *
 * 踩过的坑（2026-12-13 无头浏览器实测）：
 * - `new Date().toISOString().slice(0, 19)` 出来是 `2026-12-13T22:42:00`，带 `T`
 *   直接被判「请求体格式错误」，整单提交必失败；
 * - 即使补成空格，`toISOString()` 仍是 **UTC**，现场（CST）会差 8 小时，
 *   后端拿它判任务时间窗就会判错。
 *
 * 所以凡是往接口里送「客户端时间/日期」，都用这里的函数而不是 toISOString()。
 */

const pad = (n) => String(n).padStart(2, '0')

/** `2026-12-13 22:42:00`（本地时间） */
export function localDateTime(d = new Date()) {
  return (
    `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ` +
    `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
  )
}

/** `2026-12-13`（本地日期，避免 UTC 把凌晨的日期算成前一天） */
export function localDate(d = new Date()) {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
