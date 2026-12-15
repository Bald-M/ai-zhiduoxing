/**
 * 课时视频输入的即时校验，规则与后端一致（API 设计 ADM-28）：BV 号或 B 站视频地址，
 * 地址中的 ?p=N 作为分 P；不支持 b23.tv 短链（展开需要请求 B 站）。最终以后端校验为准。
 */
export const VIDEO_INPUT_MAX_LENGTH = 500

const BVID = /^BV[0-9A-Za-z]{10}$/
const VIDEO_URL =
  /^(?:https?:\/\/)?(?:www\.|m\.)?bilibili\.com\/video\/(BV[0-9A-Za-z]{10})\/?(?:\?([^#]*))?(?:#.*)?$/
/** 协议、域名不区分大小写，BV 号区分：只把域名部分转小写后再匹配 */
const HOST_PART = /^(?:https?:\/\/)?(?:www\.|m\.)?bilibili\.com/i
const PAGE_NO = /^[1-9][0-9]{0,8}$/

export interface ParsedVideo {
  bvid: string
  /** 地址中 p 参数给出的分 P，没有时为 null */
  pageNo: number | null
}

/** 无法识别时返回 null */
export function parseBilibiliVideo(input: string): ParsedVideo | null {
  const value = input.trim()
  if (!value || value.length > VIDEO_INPUT_MAX_LENGTH) return null
  if (BVID.test(value)) return { bvid: value, pageNo: null }
  const normalized = value.replace(HOST_PART, (host) => host.toLowerCase())
  const match = VIDEO_URL.exec(normalized)
  if (!match) return null
  let pageNo: number | null = null
  for (const pair of (match[2] ?? '').split('&')) {
    const equals = pair.indexOf('=')
    const key = equals < 0 ? pair : pair.slice(0, equals)
    if (key !== 'p') continue
    const raw = equals < 0 ? '' : pair.slice(equals + 1)
    if (!PAGE_NO.test(raw)) return null
    pageNo = Number(raw)
    break
  }
  return { bvid: match[1]!, pageNo }
}

export const VIDEO_INVALID_MESSAGE =
  '请填写 BV 号或浏览器地址栏中的完整视频地址（不支持 b23.tv 短链）'
