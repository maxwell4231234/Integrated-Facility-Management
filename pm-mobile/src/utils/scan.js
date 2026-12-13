/**
 * 扫码：优先用浏览器原生 `BarcodeDetector`，不可用时退到 `jsQR` 逐帧解。
 *
 * 为什么不用 Capacitor 扫码插件：
 *   现场是纯内网 HTTP，壳里页面是 `https://localhost`，`getUserMedia` 可用；
 *   而 `BarcodeDetector` 在 Android WebView 上并非都有，所以必须有 jsQR 兜底。
 *   插件留到以后真有性能问题时再换（换的时候只动这个文件）。
 *
 * 权限被拒不是异常流程：调用方拿到 `denied` 就直接亮手输编号，绝不能让页面卡在
 * 「正在打开相机…」上 —— 现场师傅不会等，他会以为 App 坏了。
 */
import jsQR from 'jsqr'

export const SCAN_ERROR = {
  DENIED: 'denied',
  NO_CAMERA: 'nocamera',
  UNSUPPORTED: 'unsupported',
  UNKNOWN: 'unknown'
}

/**
 * 打开相机并持续解码。
 *
 * @param {HTMLVideoElement} video 用于预览的 video 元素
 * @param {(text: string) => void} onCode 命中一次后自动停止
 * @param {{ interval?: number }} [opts]
 * @returns {Promise<{ stop: () => void, using: 'native'|'jsqr' }>}
 */
export async function startScanner(video, onCode, opts = {}) {
  const interval = opts.interval || 260

  if (!navigator.mediaDevices?.getUserMedia) {
    throw scanError(SCAN_ERROR.UNSUPPORTED, '当前环境不支持调用相机')
  }

  let stream
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false
    })
  } catch (e) {
    const name = e?.name || ''
    if (name === 'NotAllowedError' || name === 'SecurityError') {
      throw scanError(SCAN_ERROR.DENIED, '相机权限被拒绝')
    }
    if (name === 'NotFoundError' || name === 'OverconstrainedError') {
      throw scanError(SCAN_ERROR.NO_CAMERA, '没有找到可用的摄像头')
    }
    throw scanError(SCAN_ERROR.UNKNOWN, e?.message || '打开相机失败')
  }

  video.setAttribute('playsinline', 'true')
  video.muted = true
  video.srcObject = stream
  try {
    await video.play()
  } catch {
    /* 某些 WebView 要等元数据，接着走定时器也行 */
  }

  const canvas = document.createElement('canvas')
  const ctx = canvas.getContext('2d', { willReadFrequently: true })
  const detector = await makeDetector()
  let stopped = false
  let timer = null

  const finish = (text) => {
    if (stopped) return
    stop()
    onCode?.(text)
  }

  const tick = async () => {
    if (stopped) return
    try {
      const w = video.videoWidth
      const h = video.videoHeight
      if (w && h) {
        if (detector) {
          const codes = await detector.detect(video)
          const text = codes?.[0]?.rawValue?.trim()
          if (text) return finish(text)
        } else {
          // 缩到 640 宽再解，弱一点的机器也能跑到 4 帧/秒
          const scale = Math.min(1, 640 / w)
          canvas.width = Math.round(w * scale)
          canvas.height = Math.round(h * scale)
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height)
          const img = ctx.getImageData(0, 0, canvas.width, canvas.height)
          const hit = jsQR(img.data, img.width, img.height, { inversionAttempts: 'dontInvert' })
          const text = hit?.data?.trim()
          if (text) return finish(text)
        }
      }
    } catch {
      /* 单帧解码失败无所谓，下一帧继续 */
    }
    timer = setTimeout(tick, interval)
  }

  function stop() {
    stopped = true
    if (timer) clearTimeout(timer)
    timer = null
    stream?.getTracks?.().forEach((t) => t.stop())
    if (video) video.srcObject = null
  }

  timer = setTimeout(tick, interval)
  return { stop, using: detector ? 'native' : 'jsqr' }
}

async function makeDetector() {
  if (typeof window === 'undefined' || !('BarcodeDetector' in window)) return null
  try {
    const supported = await window.BarcodeDetector.getSupportedFormats?.()
    if (Array.isArray(supported) && !supported.includes('qr_code')) return null
    return new window.BarcodeDetector({ formats: ['qr_code'] })
  } catch {
    return null
  }
}

function scanError(code, message) {
  const e = new Error(message)
  e.code = code
  return e
}
