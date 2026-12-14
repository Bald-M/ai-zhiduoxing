const pad = (value: number) => String(value).padStart(2, '0')

/** 2026-12-08 15:02:11（本地时间，原型 A15） */
export function formatDateTime(value: string) {
  const time = new Date(value)
  return (
    `${time.getFullYear()}-${pad(time.getMonth() + 1)}-${pad(time.getDate())} ` +
    `${pad(time.getHours())}:${pad(time.getMinutes())}:${pad(time.getSeconds())}`
  )
}
